package com.violetmusic.app.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

class TrackDownloader(
    private val context: Context,
    http: OkHttpClient,
    private val repo: MusicRepository
) {
    private val dlClient: OkHttpClient = http.newBuilder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val pendingPurgeDone = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Удаляет записи MediaStore с IS_PENDING=1 в Music/VioletMusic, созданные
     * больше суток назад. Такие «хвосты» остаются, если приложение убили
     * посреди скачивания: файла в галерее нет, а место он занимает.
     */
    private fun purgeStalePendingMedia() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (!pendingPurgeDone.compareAndSet(false, true)) return
        runCatching {
            val resolver = context.contentResolver
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            val cutoffSec = System.currentTimeMillis() / 1000L - 24L * 60L * 60L
            val selection = "${MediaStore.Audio.Media.IS_PENDING}=1" +
                " AND ${MediaStore.Audio.Media.DATE_ADDED} < ?" +
                " AND ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            val selectionArgs = arrayOf(
                cutoffSec.toString(),
                "${Environment.DIRECTORY_MUSIC}/VioletMusic%"
            )
            val projection = arrayOf(MediaStore.Audio.Media._ID)
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val queryArgs = Bundle().apply {
                    putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
                    // По умолчанию запросы скрывают pending-записи
                    putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
                }
                resolver.query(collection, projection, queryArgs, null)
            } else {
                null // на Android 10 системный фильтр pending не обойти — пропускаем
            }
            cursor?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                while (c.moveToNext()) {
                    val uri = android.content.ContentUris.withAppendedId(collection, c.getLong(idCol))
                    // Чужую/уже удалённую запись не тронем: SecurityException глушим
                    runCatching { resolver.delete(uri, null, null) }
                }
            }
        }
    }

    suspend fun downloadMaxQuality(track: Track): Track = withContext(Dispatchers.IO) {
        if (track.isLocal) return@withContext track

        // Осиротевшие «недокачанные» записи MediaStore (процесс убили посреди
        // записи) не видны в галерее, но занимают место. Чистим один раз за
        // процесс и только записи старше суток — активную загрузку не тронем.
        purgeStalePendingMedia()

        // Проверка свободного места до старта: иначе ENOSPC прилетает посреди записи
        val usable = try {
            context.getExternalFilesDir(null)?.usableSpace ?: context.filesDir.usableSpace
        } catch (_: Throwable) {
            null
        }
        if (usable != null && usable < 40L * 1024 * 1024) {
            throw IllegalStateException("Мало свободного места на устройстве (нужно ≥ 40 МБ)")
        }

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
            try {
                FileOutputStream(outFile).use { out ->
                    if (isHls) {
                        downloadHlsToStream(streamUrl, out)
                    } else {
                        downloadDirectToStream(streamUrl, out)
                    }
                }
            } catch (e: Throwable) {
                // Не оставляем обрезанный файл на диске (pre-Android 10)
                runCatching { outFile.delete() }
                throw e
            }
            Uri.fromFile(outFile)
        }

        val cleanFmt = resolved.formatInfo
            .substringAfter("• ")
            .replace(Regex("""(?i)\s*\bHLS\b\s*"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { ext.uppercase() }
        resolved.copy(
            downloadedUri = savedUri.toString(),
            formatInfo = "Скачано • $cleanFmt"
        )
    }

    private fun downloadDirectToStream(url: String, out: java.io.OutputStream) {
        val req = Request.Builder().url(url).build()
        dlClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val body = resp.body ?: throw IllegalStateException("Пустой ответ сервера")
            // Content-Length сравниваем только когда сервер его прислал и OkHttp
            // не распаковывал gzip (в этом случае длина = -1): так обрыв связи
            // не превратится в «успешно скачанный» обрезанный файл
            val expected = body.contentLength()
            body.byteStream().use { input ->
                var written = 0L
                val buf = ByteArray(16384)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    written += n
                }
                if (expected > 0 && written != expected) {
                    throw IllegalStateException("Загрузка оборвалась: $written из $expected байт")
                }
            }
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

        var initUrl: String? = null
        val mediaUrls = mutableListOf<String>()
        for (raw in playlistText.lines()) {
            val line = raw.trim()
            if (line.startsWith("#EXT-X-MAP:")) {
                val uriMatch = Regex("""URI="([^"]+)"""").find(line)
                if (uriMatch != null) {
                    initUrl = resolveRelativeUrl(baseUrl, uriMatch.groupValues[1])
                }
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                mediaUrls.add(resolveRelativeUrl(baseUrl, line))
            }
        }

        if (mediaUrls.isEmpty()) throw IllegalStateException("Пустой HLS-поток")

        // Шифрованные AES-128 сегменты не умеем дешифровать: лучше явная ошибка,
        // чем запись неиграбельного файла, который потом числится «скачанным»
        val encrypted = playlistText.lines().any { line ->
            val l = line.trim()
            l.startsWith("#EXT-X-KEY:") && !l.contains("METHOD=NONE", ignoreCase = true)
        }
        if (encrypted) {
            throw IllegalStateException("Зашифрованный HLS-поток не поддерживается для скачивания")
        }

        // Ремультиплексируем fMP4-сегменты в полноценный M4A с moov-таблицей (без потери качества и с полной перемоткой)
        val initBytes = initUrl?.let { downloadSegmentWithRetry(it) }
        val stamp = System.currentTimeMillis()
        val tempMuxed = File(context.cacheDir, "vm_mux_$stamp.m4a")
        val tempChunk = File(context.cacheDir, "vm_seg_$stamp.mp4")

        try {
            if (initBytes != null && mediaUrls.isNotEmpty()) {
                val remuxOk = remuxCmafSegmentsToM4a(initBytes, mediaUrls, tempChunk, tempMuxed)
                if (remuxOk && tempMuxed.length() > 4096L) {
                    tempMuxed.inputStream().use { it.copyTo(out, bufferSize = 16384) }
                    return
                }
            }
            if (initBytes != null) out.write(initBytes)
            for (segUrl in mediaUrls) {
                out.write(downloadSegmentWithRetry(segUrl))
            }
        } finally {
            runCatching { tempMuxed.delete() }
            runCatching { tempChunk.delete() }
        }
    }

    private fun remuxCmafSegmentsToM4a(
        initBytes: ByteArray,
        mediaUrls: List<String>,
        tempChunk: File,
        tempMuxed: File
    ): Boolean {
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        var lastPtsUs = -1L
        val buffer = ByteBuffer.allocateDirect(512 * 1024)
        val info = MediaCodec.BufferInfo()

        return try {
            muxer = MediaMuxer(tempMuxed.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            for (segUrl in mediaUrls) {
                val segBytes = downloadSegmentWithRetry(segUrl)
                FileOutputStream(tempChunk).use { fos ->
                    fos.write(initBytes)
                    fos.write(segBytes)
                }
                val extractor = MediaExtractor()
                var segPtsOffsetUs = 0L
                var checkedOffset = false
                try {
                    extractor.setDataSource(tempChunk.absolutePath)
                    var selectedIdx = -1
                    var selectedFmt: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val fmt = extractor.getTrackFormat(i)
                        if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                            selectedIdx = i
                            selectedFmt = fmt
                            break
                        }
                    }
                    if (selectedIdx < 0 || selectedFmt == null) return false
                    extractor.selectTrack(selectedIdx)
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(selectedFmt)
                        muxer.start()
                        muxerStarted = true
                    }
                    while (true) {
                        buffer.clear()
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break
                        var ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                        if (!checkedOffset) {
                            checkedOffset = true
                            if (lastPtsUs >= 0L && ptsUs <= lastPtsUs) {
                                segPtsOffsetUs = (lastPtsUs + 23_220L) - ptsUs
                            }
                        }
                        ptsUs += segPtsOffsetUs
                        if (ptsUs <= lastPtsUs) ptsUs = lastPtsUs + 1L
                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = ptsUs
                        @Suppress("WrongConstant")
                        info.flags = extractor.sampleFlags
                        buffer.position(0)
                        buffer.limit(sampleSize)
                        muxer.writeSampleData(trackIndex, buffer, info)
                        lastPtsUs = ptsUs
                        extractor.advance()
                    }
                } finally {
                    runCatching { extractor.release() }
                }
            }
            if (muxerStarted) {
                muxer.stop()
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        } finally {
            if (muxer != null) {
                runCatching { muxer.release() }
            }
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
