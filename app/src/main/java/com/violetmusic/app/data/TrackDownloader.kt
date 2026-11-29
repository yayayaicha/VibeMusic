package com.violetmusic.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.violetmusic.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.concurrent.TimeUnit

class TrackDownloader(
    private val context: Context,
    http: OkHttpClient,
    private val repo: MusicRepository
) {
    private val dlClient: OkHttpClient = http.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun downloadMaxQuality(track: Track): Track = withContext(Dispatchers.IO) {
        if (track.isLocal) return@withContext track

        val resolved = repo.resolveBestDownloadableStream(track)
        val streamUrl = resolved.streamUrl ?: throw IllegalStateException("Нет ссылки для скачивания")

        val isHls = streamUrl.contains(".m3u8", ignoreCase = true) || resolved.formatInfo.contains("HLS", ignoreCase = true)
        val isMp3 = streamUrl.contains(".mp3", ignoreCase = true) || resolved.formatInfo.contains("MP3", ignoreCase = true)
        val isOpus = resolved.formatInfo.contains("OPUS", ignoreCase = true)

        val ext = when {
            isMp3 -> "mp3"
            isOpus && !isHls -> "ogg"
            else -> "m4a"
        }
        val mime = when (ext) {
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            else -> "audio/mp4"
        }

        val safeBase = "${resolved.artist} - ${resolved.title}"
            .replace(Regex("""[\\/:*?"<>|\r\n\t]"""), "_")
            .trim(' ', '.')
            .take(90)
            .trim(' ', '.')
            .ifBlank { "track_${System.currentTimeMillis()}" }
        val fileName = "$safeBase.$ext"

        val savedUri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.TITLE, resolved.title)
                put(MediaStore.Audio.Media.ARTIST, resolved.artist)
                put(MediaStore.Audio.Media.MIME_TYPE, mime)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/VioletMusic")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Не удалось создать файл в Music/VioletMusic")
            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    if (isHls) {
                        downloadHlsToStream(streamUrl, out)
                    } else {
                        downloadDirectToStream(streamUrl, out)
                    }
                } ?: throw IllegalStateException("Не удалось открыть поток записи")
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                itemUri
            } catch (e: Throwable) {
                resolver.delete(itemUri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "VioletMusic")
            dir.mkdirs()
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { out ->
                if (isHls) {
                    downloadHlsToStream(streamUrl, out)
                } else {
                    downloadDirectToStream(streamUrl, out)
                }
            }
            Uri.fromFile(outFile)
        }

        resolved.copy(
            downloadedUri = savedUri.toString(),
            formatInfo = "Скачано • ${resolved.formatInfo.substringAfter("• ").ifBlank { ext.uppercase() }}"
        )
    }

    private fun downloadDirectToStream(url: String, out: java.io.OutputStream) {
        val req = Request.Builder().url(url).build()
        dlClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            resp.body?.byteStream()?.use { input ->
                input.copyTo(out, bufferSize = 16384)
            } ?: throw IllegalStateException("Пустой ответ сервера")
        }
    }

    private fun downloadHlsToStream(m3u8Url: String, out: java.io.OutputStream) {
        var playlistText = fetchText(m3u8Url)
        var baseUrl = m3u8Url

        if (playlistText.contains("#EXT-X-STREAM-INF")) {
            val lines = playlistText.lines()
            var bestBw = -1L
            var bestVariant: String? = null
            for (i in lines.indices) {
                val line = lines[i].trim()
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val nextLine = lines.getOrNull(i + 1)?.trim()
                    if (!nextLine.isNullOrBlank() && !nextLine.startsWith("#") && bw > bestBw) {
                        bestBw = bw
                        bestVariant = resolveRelativeUrl(baseUrl, nextLine)
                    }
                }
            }
            if (bestVariant != null) {
                baseUrl = bestVariant
                playlistText = fetchText(bestVariant)
            }
        }

        val segmentUrls = mutableListOf<String>()
        for (raw in playlistText.lines()) {
            val line = raw.trim()
            if (line.startsWith("#EXT-X-MAP:")) {
                val uriMatch = Regex("""URI="([^"]+)"""").find(line)
                if (uriMatch != null) {
                    segmentUrls.add(resolveRelativeUrl(baseUrl, uriMatch.groupValues[1]))
                }
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                segmentUrls.add(resolveRelativeUrl(baseUrl, line))
            }
        }

        if (segmentUrls.isEmpty()) throw IllegalStateException("Пустой HLS-поток")

        for (segUrl in segmentUrls) {
            val bytes = downloadSegmentWithRetry(segUrl)
            out.write(bytes)
        }
    }

    private fun downloadSegmentWithRetry(segUrl: String): ByteArray {
        var lastErr: Throwable? = null
        repeat(2) {
            try {
                dlClient.newCall(Request.Builder().url(segUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("Ошибка сегмента HTTP ${resp.code}")
                    return resp.body?.bytes() ?: ByteArray(0)
                }
            } catch (e: Throwable) {
                lastErr = e
            }
        }
        throw lastErr ?: IllegalStateException("Не удалось скачать сегмент")
    }

    private fun fetchText(url: String): String {
        val req = Request.Builder().url(url).build()
        return dlClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            resp.body?.string() ?: ""
        }
    }

    private fun resolveRelativeUrl(base: String, rel: String): String {
        if (rel.startsWith("http://") || rel.startsWith("https://")) return rel
        return URI(base).resolve(rel).toString()
    }
}
