package com.violetmusic.app.data

import android.content.ContentUris
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.MediaStore
import com.violetmusic.app.model.AudioQuality
import com.violetmusic.app.model.CanvasClip
import com.violetmusic.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class MusicRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("violet_music_prefs", Context.MODE_PRIVATE)
    private val storePrefs = context.getSharedPreferences("violet_music_store_v2", Context.MODE_PRIVATE)

    /** Текущий пользовательский выбор качества аудио (Настройки → «Качество аудио»). */
    val audioQuality: AudioQuality
        get() = AudioQuality.fromId(storePrefs.getString("audio_quality", null))

    /** Сбрасывает кэш стримов — вызывать при смене качества, чтобы старые URL не использовались. */
    fun clearStreamCache() {
        streamCache.clear()
    }

    val sharedHttp: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    // Dedicated HTTP client for long-lived audio/video streams & Range seeks (no callTimeout)
    val streamHttp: OkHttpClient = sharedHttp.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private data class CachedStream(val url: String, val format: String, val expiresAtMs: Long)

    @Volatile
    private var cachedClientId: String? = null
    private val clientIdLock = Any()
    private val transcodingCache = ConcurrentHashMap<String, JSONArray>()
    private val streamCache = ConcurrentHashMap<String, CachedStream>()
    private val canvasCache = ConcurrentHashMap<String, CanvasClip>()
    private val canvasMissCache = ConcurrentHashMap<String, Long>()

    /**
     * Ограничивает размер оптимизационного кэша: сначала выбрасывает истёкшие записи,
     * если всё ещё oversized — очищает целиком (кэш — только оптимизация, переполнение
     * медлило бы процесс на длинных сессиях).
     */
    private fun <V> trimCache(cache: ConcurrentHashMap<*, V>, maxEntries: Int, expiryOf: (V) -> Long?) {
        if (cache.size <= maxEntries) return
        val now = System.currentTimeMillis()
        val it = cache.entries.iterator()
        while (it.hasNext()) {
            val exp = expiryOf(it.next().value)
            if (exp != null && exp < now) it.remove()
        }
        if (cache.size > maxEntries) cache.clear()
    }

    suspend fun preWarmConnections() = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext
        try {
            fetchSoundCloudClientId(false)
        } catch (_: Throwable) {
        }
    }

    fun isNetworkAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Throwable) {
            true
        }
    }

    fun isUriReadable(uriStr: String?): Boolean {
        if (uriStr.isNullOrBlank()) return false
        return try {
            context.contentResolver.openAssetFileDescriptor(Uri.parse(uriStr), "r")?.use { true } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    private fun fetchSoundCloudClientId(forceRefresh: Boolean = false): String = synchronized(clientIdLock) {
        if (!forceRefresh) {
            cachedClientId?.let { return it }
            prefs.getString("sc_client_id", null)?.let {
                cachedClientId = it
                return it
            }
        }

        val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        val homeReq = Request.Builder()
            .url("https://soundcloud.com")
            .header("User-Agent", ua)
            .build()
        val html = sharedHttp.newCall(homeReq).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("SoundCloud HTTP ${resp.code}")
            resp.body?.string() ?: ""
        }

        val assetRegex = Regex("""https://a-v2\.sndcdn\.com/assets/[^"'\s]+\.js""")
        val jsUrls = assetRegex.findAll(html).map { it.value }.toList().distinct().reversed()
        val cidRegex = Regex("""client_id\s*[:=]\s*"([a-zA-Z0-9]{20,40})"""")

        for (jsUrl in jsUrls) {
            try {
                val jsReq = Request.Builder().url(jsUrl).header("User-Agent", ua).build()
                val jsBody = sharedHttp.newCall(jsReq).execute().use { it.body?.string() ?: "" }
                val match = cidRegex.find(jsBody)
                if (match != null) {
                    val cid = match.groupValues[1]
                    cachedClientId = cid
                    prefs.edit().putString("sc_client_id", cid).apply()
                    return cid
                }
            } catch (_: Throwable) {
            }
        }
        throw IllegalStateException("Не удалось получить ключ SoundCloud")
    }

    private fun executeSoundCloudGet(urlBuilder: (String) -> String): String {
        val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        var cid = fetchSoundCloudClientId(false)
        var resp = sharedHttp.newCall(Request.Builder().url(urlBuilder(cid)).header("User-Agent", ua).build()).execute()
        if (resp.code == 401 || resp.code == 403 || resp.code == 404) {
            resp.close()
            cid = fetchSoundCloudClientId(true)
            resp = sharedHttp.newCall(Request.Builder().url(urlBuilder(cid)).header("User-Agent", ua).build()).execute()
        }
        return resp.use {
            if (!it.isSuccessful) throw IllegalStateException("SoundCloud API ${it.code}")
            it.body?.string() ?: "{}"
        }
    }

    private fun hasUnencryptedTranscoding(transcodings: JSONArray?): Boolean {
        if (transcodings == null || transcodings.length() == 0) return false
        for (i in 0 until transcodings.length()) {
            val t = transcodings.optJSONObject(i) ?: continue
            if (t.optBoolean("snipped", false)) continue
            val proto = t.optJSONObject("format")?.optString("protocol", "").orEmpty()
            if ((proto == "progressive" || proto == "hls") && t.optString("url").isNotBlank()) {
                return true
            }
        }
        return false
    }

    private fun parseSoundCloudTrackObject(obj: JSONObject?): Track? {
        if (obj == null) return null
        val duration = obj.optLong("duration", 0L)
        val fullDuration = obj.optLong("full_duration", duration)
        if (duration < 15000L) return null
        if (obj.optString("policy") == "SNIP" || (duration <= 31000L && fullDuration > 45000L)) return null

        val transcodings = obj.optJSONObject("media")?.optJSONArray("transcodings")
        // CRITICAL FIX: skip encrypted-only SoundCloud tracks (cbc-encrypted-hls / ctr-encrypted-hls) that ExoPlayer can't play
        if (!hasUnencryptedTranscoding(transcodings)) return null

        val numericId = obj.optLong("id", 0L)
        if (numericId <= 0L) return null
        val id = "sc_$numericId"
        val permalink = obj.optString("permalink_url", "")
        val userObj = obj.optJSONObject("user")
        val artist = userObj?.optString("username")?.takeIf { it.isNotBlank() } ?: "SoundCloud"
        val rawArt = obj.optString("artwork_url", "").takeIf { it.isNotBlank() }
            ?: userObj?.optString("avatar_url", "")?.takeIf { it.isNotBlank() }
        val art = upgradeArtwork(rawArt)

        if (transcodings != null) {
            transcodingCache[id] = transcodings
            trimCache(transcodingCache, 200) { null }
        }

        val plays = obj.optLong("playback_count", 0L)
        val likes = obj.optLong("likes_count", 0L)
        val genre = obj.optString("genre", "").trim()

        return Track(
            id = id,
            title = obj.optString("title", "Без названия"),
            artist = artist,
            artworkUrl = art,
            durationMs = duration,
            sourceUrl = permalink.ifBlank { id },
            isLocal = false,
            formatInfo = "SoundCloud",
            genre = genre,
            popularityScore = plays + likes * 5L
        )
    }

    suspend fun searchOnline(query: String): List<Track> = withContext(Dispatchers.IO) {
        coroutineScope {
            val scJob = async {
                try { searchSoundCloudApi(query, limit = 25) } catch (_: Throwable) { emptyList() }
            }
            val audiusJob = async {
                try { searchAudiusTracks(query, limit = 8) } catch (_: Throwable) { emptyList() }
            }

            val scList = scJob.await()
            val audiusList = audiusJob.await()
            val combined = (scList + audiusList).distinctBy { it.id }
            if (combined.isNotEmpty()) return@coroutineScope combined

            // Fallback via NewPipeExtractor SoundCloud
            try {
                val sc = ServiceList.SoundCloud
                val qh = sc.searchQHFactory.fromQuery(query, listOf("tracks"), "")
                val info = SearchInfo.getInfo(sc, qh)
                return@coroutineScope info.relatedItems.filterIsInstance<StreamInfoItem>()
                    .filter { it.duration > 15 }
                    .map { item ->
                        val thumb = upgradeArtwork(item.thumbnails.maxByOrNull { it.width * it.height }?.url)
                        Track(
                            id = item.url,
                            title = item.name ?: "Без названия",
                            artist = item.uploaderName ?: "SoundCloud",
                            artworkUrl = thumb,
                            durationMs = item.duration * 1000L,
                            sourceUrl = item.url,
                            isLocal = false,
                            formatInfo = "SoundCloud"
                        )
                    }
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    suspend fun searchSoundCloudTracks(query: String, limit: Int = 15): List<Track> = withContext(Dispatchers.IO) {
        try {
            searchSoundCloudApi(query, limit)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun searchSoundCloudApi(query: String, limit: Int = 25): List<Track> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val body = executeSoundCloudGet { cid ->
            "https://api-v2.soundcloud.com/search/tracks?q=$encoded&client_id=$cid&limit=$limit"
        }
        val collection = JSONObject(body).optJSONArray("collection") ?: return emptyList()
        return (0 until collection.length()).mapNotNull { parseSoundCloudTrackObject(collection.optJSONObject(it)) }
    }

    private fun searchAudiusTracks(query: String, limit: Int = 8): List<Track> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://api.audius.co/v1/tracks/search?query=$encoded&app_name=VioletMusic"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            .build()
        val body = sharedHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string() ?: return emptyList()
        }
        val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val list = mutableListOf<Track>()
        for (i in 0 until minOf(data.length(), limit)) {
            val obj = data.optJSONObject(i) ?: continue
            val id = obj.optString("id", "")
            val durSec = obj.optLong("duration", 0L)
            if (id.isBlank() || durSec < 15L) continue
            val title = obj.optString("title", "")
            if (title.isBlank()) continue
            val artist = obj.optJSONObject("user")?.optString("name")?.takeIf { it.isNotBlank() } ?: "Audius"
            val artObj = obj.optJSONObject("artwork")
            val art = artObj?.optString("480x480")?.takeIf { it.isNotBlank() }
                ?: artObj?.optString("1000x1000")?.takeIf { it.isNotBlank() }
                ?: artObj?.optString("150x150")?.takeIf { it.isNotBlank() }
            val plays = obj.optLong("play_count", 0L)
            val favs = obj.optLong("favorite_count", 0L)

            list.add(
                Track(
                    id = "au_$id",
                    title = title,
                    artist = artist,
                    artworkUrl = art,
                    durationMs = durSec * 1000L,
                    streamUrl = "https://api.audius.co/v1/tracks/$id/stream?app_name=VioletMusic",
                    sourceUrl = "audius://$id",
                    isLocal = false,
                    formatInfo = "Audius • MP3 320k",
                    genre = obj.optString("genre", ""),
                    popularityScore = plays + favs * 5L
                )
            )
        }
        return list
    }

    suspend fun fetchRelatedTracks(scNumericId: Long, limit: Int = 15): List<Track> = withContext(Dispatchers.IO) {
        try {
            val body = executeSoundCloudGet { cid ->
                "https://api-v2.soundcloud.com/tracks/$scNumericId/related?client_id=$cid&limit=$limit"
            }
            val collection = JSONObject(body).optJSONArray("collection") ?: return@withContext emptyList()
            (0 until collection.length()).mapNotNull { parseSoundCloudTrackObject(collection.optJSONObject(it)) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun resolveSoundCloudUserProfile(usernameOrUrl: String): Triple<String, String?, List<Track>> =
        withContext(Dispatchers.IO) {
            var clean = usernameOrUrl.trim()
            if (clean.isBlank()) throw IllegalArgumentException("Введите ссылку или ник SoundCloud")

            // Handle mobile share links like https://on.soundcloud.com/xxxxx
            if (clean.contains("on.soundcloud.com", ignoreCase = true) || clean.contains("soundcloud.app.goo.gl", ignoreCase = true)) {
                val urlToFollow = if (clean.startsWith("http", true)) clean else "https://$clean"
                sharedHttp.newCall(
                    Request.Builder()
                        .url(urlToFollow)
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                        .build()
                ).execute().use { r ->
                    clean = r.request.url.toString()
                }
            }

            val canonicalUrl = if (clean.startsWith("http", ignoreCase = true)) {
                val noQuery = clean.substringBefore("?").substringBefore("#")
                    .replace("://m.soundcloud.com", "://soundcloud.com")
                    .trimEnd('/')
                val slugMatch = Regex("""soundcloud\.com/([^/]+)""").find(noQuery)
                if (slugMatch != null) {
                    "https://soundcloud.com/${slugMatch.groupValues[1]}"
                } else {
                    noQuery
                }
            } else {
                "https://soundcloud.com/${clean.trimStart('@', '/')}"
            }

            var userObj: JSONObject? = null
            try {
                val encoded = URLEncoder.encode(canonicalUrl, "UTF-8")
                val userBody = executeSoundCloudGet { cid ->
                    "https://api-v2.soundcloud.com/resolve?url=$encoded&client_id=$cid"
                }
                val parsed = JSONObject(userBody)
                if (parsed.optLong("id", 0L) > 0L) userObj = parsed
            } catch (_: Throwable) {
            }

            // Fallback: search SoundCloud users if /resolve returned 404
            if (userObj == null) {
                val searchName = canonicalUrl.substringAfterLast("/").ifBlank { clean }
                val enc = URLEncoder.encode(searchName, "UTF-8")
                val searchBody = executeSoundCloudGet { cid ->
                    "https://api-v2.soundcloud.com/search/users?q=$enc&client_id=$cid&limit=5"
                }
                val col = JSONObject(searchBody).optJSONArray("collection")
                if (col != null && col.length() > 0) {
                    userObj = col.optJSONObject(0)
                }
            }

            val resolvedUser = userObj ?: throw IllegalStateException("Профиль SoundCloud не найден (проверь ник или ссылку)")
            val userId = resolvedUser.optLong("id", 0L)
            if (userId <= 0L) throw IllegalStateException("Профиль SoundCloud не найден")

            val name = resolvedUser.optString("username").ifBlank {
                resolvedUser.optString("full_name", "SoundCloud User")
            }
            val avatar = upgradeArtwork(resolvedUser.optString("avatar_url").takeIf { it.isNotBlank() })

            val likesBody = executeSoundCloudGet { cid ->
                "https://api-v2.soundcloud.com/users/$userId/likes?client_id=$cid&limit=25"
            }
            val likesArr = JSONObject(likesBody).optJSONArray("collection") ?: JSONArray()
            val likedTracks = (0 until likesArr.length()).mapNotNull { i ->
                val item = likesArr.optJSONObject(i) ?: return@mapNotNull null
                parseSoundCloudTrackObject(item.optJSONObject("track") ?: item)
            }
            Triple(name, avatar, likedTracks)
        }

    suspend fun fetchIndividualArtwork(track: Track): String? = withContext(Dispatchers.IO) {
        // 1. Spotify oEmbed (exact original Spotify album art!)
        val spId = track.spotifyTrackId ?: Regex("""spotify:track:([a-zA-Z0-9]+)""").find(track.id)?.groupValues?.get(1)
        if (!spId.isNullOrBlank()) {
            try {
                val url = "https://open.spotify.com/oembed?url=spotify:track:$spId"
                sharedHttp.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val thumb = JSONObject(resp.body?.string() ?: "{}").optString("thumbnail_url")
                        if (thumb.isNotBlank()) return@withContext thumb
                    }
                }
            } catch (_: Throwable) {
            }
        }

        // 2. Deezer search API (fast 500x500 / 1000x1000 individual track cover!)
        val cleanQ = SmartTrackMatcher.cleanQuery(track.artist, track.title)
        try {
            val enc = URLEncoder.encode(cleanQ, "UTF-8")
            sharedHttp.newCall(Request.Builder().url("https://api.deezer.com/search?q=$enc&limit=1").build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    val data = JSONObject(resp.body?.string() ?: "{}").optJSONArray("data")
                    val album = data?.optJSONObject(0)?.optJSONObject("album")
                    val art = album?.optString("cover_big")?.takeIf { it.isNotBlank() }
                        ?: album?.optString("cover_medium")?.takeIf { it.isNotBlank() }
                    if (!art.isNullOrBlank()) return@withContext art
                }
            }
        } catch (_: Throwable) {
        }

        // 3. iTunes Search API fallback
        try {
            val enc = URLEncoder.encode(cleanQ, "UTF-8")
            sharedHttp.newCall(Request.Builder().url("https://itunes.apple.com/search?term=$enc&media=music&limit=1").build()).execute().use { resp ->
                if (resp.isSuccessful) {
                    val art = JSONObject(resp.body?.string() ?: "{}")
                        .optJSONArray("results")
                        ?.optJSONObject(0)
                        ?.optString("artworkUrl100")
                        ?.replace("100x100bb", "500x500bb")
                    if (!art.isNullOrBlank()) return@withContext art
                }
            }
        } catch (_: Throwable) {
        }

        null
    }

    suspend fun hydrateCovers(tracks: List<Track>): List<Track> = coroutineScope {
        val result = tracks.toMutableList()
        val indicesToHydrate = tracks.indices.filter { idx ->
            val t = tracks[idx]
            !t.isLocal && (t.artworkUrl.isNullOrBlank() || tracks.count { it.artworkUrl == t.artworkUrl } > 1)
        }
        indicesToHydrate.chunked(6).forEach { batch ->
            batch.map { idx ->
                async {
                    val art = fetchIndividualArtwork(tracks[idx])
                    if (!art.isNullOrBlank()) {
                        result[idx] = result[idx].copy(artworkUrl = art)
                    }
                }
            }.awaitAll()
        }
        result
    }

    suspend fun importFromSpotifyOrText(rawInput: String): Pair<String, List<Track>> = withContext(Dispatchers.IO) {
        val input = rawInput.trim()
        if (input.isBlank()) throw IllegalArgumentException("Вставьте ссылку Spotify или список треков")

        val urlMatch = Regex("""https?://\S+""").find(input)
        val scHostNoScheme = if (urlMatch == null && (input.contains("soundcloud.com/", ignoreCase = true) || input.startsWith("on.soundcloud.com/", ignoreCase = true))) {
            "https://$input"
        } else null

        val detectedUrl = (urlMatch?.value ?: scHostNoScheme)?.trimEnd(',', '.', ')', ']', '"')
        if (detectedUrl != null) {
            var targetUrl: String = detectedUrl
            if (targetUrl.contains("spotify.link", ignoreCase = true) ||
                targetUrl.contains("spoti.fi", ignoreCase = true) ||
                targetUrl.contains("on.soundcloud.com", ignoreCase = true) ||
                targetUrl.contains("soundcloud.app.goo.gl", ignoreCase = true)
            ) {
                val redirReq = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .build()
                sharedHttp.newCall(redirReq).execute().use { r ->
                    targetUrl = r.request.url.toString()
                }
            }

            if (targetUrl.contains("soundcloud.com", ignoreCase = true)) {
                return@withContext importFromSoundCloudUrl(targetUrl)
            }

            val spotifyMatch = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?(playlist|album|track)/([a-zA-Z0-9]+)""")
                .find(targetUrl)
                ?: throw IllegalArgumentException("Поддерживаются ссылки SoundCloud и Spotify (плейлист, профиль, альбом, трек)")

            val kind = spotifyMatch.groupValues[1]
            val spId = spotifyMatch.groupValues[2]
            val embedUrl = "https://open.spotify.com/embed/$kind/$spId"
            val html = sharedHttp.newCall(
                Request.Builder()
                    .url(embedUrl)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Spotify вернул HTTP ${resp.code}")
                resp.body?.string() ?: ""
            }

            val nextMatch = Regex("""<script id="__NEXT_DATA__" type="application/json">([^<]+)</script>""")
                .find(html)
                ?: throw IllegalStateException("Не удалось прочитать список треков Spotify (возможно, плейлист приватный)")

            val root = JSONObject(nextMatch.groupValues[1])
            val entity = root.optJSONObject("props")
                ?.optJSONObject("pageProps")
                ?.optJSONObject("state")
                ?.optJSONObject("data")
                ?.optJSONObject("entity")
                ?: throw IllegalStateException("Пустые данные Spotify")

            val sourceName = entity.optString("name").ifBlank { entity.optString("title", "Spotify") }
            val fallbackCover = entity.optJSONObject("coverArt")
                ?.optJSONArray("sources")
                ?.optJSONObject(0)
                ?.optString("url")
                ?.takeIf { it.isNotBlank() }
                ?: entity.optJSONObject("visualIdentity")
                    ?.optJSONArray("image")
                    ?.optJSONObject(0)
                    ?.optString("url")
                    ?.takeIf { it.isNotBlank() }

            val rawTracks = mutableListOf<Track>()
            val trackList = entity.optJSONArray("trackList")
            if (trackList != null && trackList.length() > 0) {
                for (i in 0 until trackList.length()) {
                    val item = trackList.optJSONObject(i) ?: continue
                    val title = item.optString("title", "").trim()
                    if (title.isEmpty()) continue
                    val artist = item.optString("subtitle", "").trim().ifEmpty { "Spotify" }
                    val dur = item.optLong("duration", 0L)
                    val uri = item.optString("uri", "sp_${i}_${title.hashCode()}")
                    val trackIdOnly = uri.substringAfterLast(":").takeIf { uri.contains("spotify:track:") }
                    val cleanQ = SmartTrackMatcher.cleanQuery(artist, title)
                    rawTracks.add(
                        Track(
                            id = "sp_$uri",
                            title = title,
                            artist = artist,
                            artworkUrl = null, // Will be hydrated individually below!
                            durationMs = dur,
                            sourceUrl = "scsearch://$cleanQ",
                            isLocal = false,
                            formatInfo = "Spotify",
                            spotifyTrackId = trackIdOnly
                        )
                    )
                }
            } else if (kind == "track") {
                val title = entity.optString("name").ifBlank { entity.optString("title", "") }.trim()
                val artistsArr = entity.optJSONArray("artists")
                val artistNames = if (artistsArr != null && artistsArr.length() > 0) {
                    (0 until artistsArr.length()).mapNotNull { idx ->
                        artistsArr.optJSONObject(idx)?.optString("name")?.takeIf { it.isNotBlank() }
                    }.joinToString(", ")
                } else {
                    entity.optString("subtitle", "").trim()
                }.ifBlank { "Spotify" }
                val dur = entity.optLong("duration", 0L)
                if (title.isNotEmpty()) {
                    val cleanQ = SmartTrackMatcher.cleanQuery(artistNames, title)
                    rawTracks.add(
                        Track(
                            id = "sp_track_$spId",
                            title = title,
                            artist = artistNames,
                            artworkUrl = fallbackCover,
                            durationMs = dur,
                            sourceUrl = "scsearch://$cleanQ",
                            isLocal = false,
                            formatInfo = "Spotify",
                            spotifyTrackId = spId
                        )
                    )
                }
            }

            if (rawTracks.isEmpty()) throw IllegalStateException("В ссылке Spotify не найдено треков")

            // Hydrate unique per-track artwork in parallel batches
            val hydrated = rawTracks.chunked(6).flatMap { batch ->
                batch.map { t ->
                    async {
                        val art = fetchIndividualArtwork(t) ?: fallbackCover
                        t.copy(artworkUrl = art)
                    }
                }.awaitAll()
            }
            return@withContext sourceName to hydrated
        }

        val parsed = input.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("Track Name", ignoreCase = true) }
            .mapIndexed { idx, line ->
                val parts = line.split(Regex("""\s+[-–—]\s+"""), limit = 2)
                val (artist, title) = if (parts.size == 2) {
                    parts[0].trim() to parts[1].trim()
                } else {
                    "Трек" to line
                }
                val q = SmartTrackMatcher.cleanQuery(artist, title)
                Track(
                    id = "txt_${idx}_${q.hashCode()}",
                    title = title,
                    artist = artist,
                    artworkUrl = null,
                    durationMs = 0L,
                    sourceUrl = "scsearch://$q",
                    isLocal = false,
                    formatInfo = "Импорт"
                )
            }
            .distinctBy { it.artist.lowercase() + "|" + it.title.lowercase() }
        if (parsed.isEmpty()) throw IllegalArgumentException("Список треков пуст")
        val hydratedText = hydrateCovers(parsed)
        "Список" to hydratedText
    }

    private suspend fun importFromSoundCloudUrl(rawUrl: String): Pair<String, List<Track>> {
        val cleanUrl = rawUrl.substringBefore("?").substringBefore("#")
            .replace("://m.soundcloud.com", "://soundcloud.com")
            .trimEnd('/')
        val lower = cleanUrl.lowercase()

        // Try direct resolve first (works for single tracks, /sets/ playlists, and profiles)
        var resolvedObj: JSONObject? = null
        val targetForResolve = when {
            lower.endsWith("/likes") -> cleanUrl.removeSuffix("/likes")
            lower.endsWith("/tracks") -> cleanUrl.removeSuffix("/tracks")
            else -> cleanUrl
        }
        try {
            val enc = URLEncoder.encode(targetForResolve, "UTF-8")
            val body = executeSoundCloudGet { cid -> "https://api-v2.soundcloud.com/resolve?url=$enc&client_id=$cid" }
            val json = JSONObject(body)
            if (json.optLong("id", 0L) > 0L) resolvedObj = json
        } catch (_: Throwable) {
        }

        // Fallback search user if profile /resolve returned 404
        if (resolvedObj == null && !lower.contains("/sets/")) {
            val slug = targetForResolve.substringAfter("soundcloud.com/").substringBefore("/").ifBlank { targetForResolve }
            if (slug.isNotBlank()) {
                val enc = URLEncoder.encode(slug, "UTF-8")
                val searchBody = executeSoundCloudGet { cid ->
                    "https://api-v2.soundcloud.com/search/users?q=$enc&client_id=$cid&limit=3"
                }
                val col = JSONObject(searchBody).optJSONArray("collection")
                if (col != null && col.length() > 0) resolvedObj = col.optJSONObject(0)
            }
        }

        val obj = resolvedObj ?: throw IllegalStateException("Не удалось открыть ссылку SoundCloud")
        val kind = obj.optString("kind", "")

        if (kind == "track" || (obj.has("media") && !obj.has("tracks"))) {
            val tr = parseSoundCloudTrackObject(obj)
                ?: throw IllegalStateException("Этот трек SoundCloud недоступен")
            return "${tr.artist} — ${tr.title}" to listOf(tr)
        }

        if (kind == "playlist" || obj.has("tracks")) {
            val plName = obj.optString("title").ifBlank { "Плейлист SoundCloud" }
            val arr = obj.optJSONArray("tracks") ?: JSONArray()
            val fullMap = linkedMapOf<Long, Track>()
            val missingIds = mutableListOf<Long>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val parsed = parseSoundCloudTrackObject(item)
                val id = item.optLong("id", 0L)
                if (parsed != null && id > 0L) {
                    fullMap[id] = parsed
                } else if (id > 0L) {
                    missingIds.add(id)
                }
            }
            missingIds.chunked(50).forEach { batch ->
                try {
                    val idsStr = batch.joinToString(",")
                    val body = executeSoundCloudGet { cid ->
                        "https://api-v2.soundcloud.com/tracks?ids=$idsStr&client_id=$cid"
                    }
                    val fetched = JSONArray(body)
                    for (j in 0 until fetched.length()) {
                        val tObj = fetched.optJSONObject(j) ?: continue
                        val tId = tObj.optLong("id", 0L)
                        val parsed = parseSoundCloudTrackObject(tObj)
                        if (parsed != null && tId > 0L) fullMap[tId] = parsed
                    }
                } catch (_: Throwable) {
                }
            }
            val ordered = mutableListOf<Track>()
            for (i in 0 until arr.length()) {
                val id = arr.optJSONObject(i)?.optLong("id", 0L) ?: 0L
                fullMap[id]?.let { ordered.add(it) }
            }
            if (ordered.isEmpty()) throw IllegalStateException("В плейлисте SoundCloud нет доступных треков")
            return plName to ordered
        }

        // User profile / tracks / likes
        val userId = obj.optLong("id", 0L)
        if (userId <= 0L) throw IllegalStateException("Профиль SoundCloud не найден")
        val username = obj.optString("username").ifBlank { obj.optString("full_name", "SoundCloud") }
        val collected = mutableListOf<Track>()

        suspend fun fetchCollection(endpoint: String, maxPages: Int = 2) {
            var nextUrl: String? = endpoint
            var page = 0
            while (nextUrl != null && page < maxPages) {
                val cur = nextUrl
                val body = executeSoundCloudGet { cid ->
                    val sep = if (cur.contains("?")) "&" else "?"
                    if (cur.contains("client_id=")) cur else "$cur${sep}client_id=$cid"
                }
                val j = JSONObject(body)
                val col = j.optJSONArray("collection") ?: break
                for (i in 0 until col.length()) {
                    val item = col.optJSONObject(i) ?: continue
                    val trackObj = item.optJSONObject("track") ?: item
                    parseSoundCloudTrackObject(trackObj)?.let { collected.add(it) }
                }
                nextUrl = j.optString("next_href").takeIf { it.isNotBlank() && it != "null" }
                page++
            }
        }

        when {
            lower.endsWith("/likes") -> fetchCollection("https://api-v2.soundcloud.com/users/$userId/likes?limit=100", 3)
            lower.endsWith("/tracks") -> fetchCollection("https://api-v2.soundcloud.com/users/$userId/tracks?limit=100", 3)
            else -> {
                try { fetchCollection("https://api-v2.soundcloud.com/users/$userId/tracks?limit=100", 2) } catch (_: Throwable) {}
                try { fetchCollection("https://api-v2.soundcloud.com/users/$userId/likes?limit=100", 2) } catch (_: Throwable) {}
            }
        }

        val unique = collected.distinctBy { it.id }
        if (unique.isEmpty()) throw IllegalStateException("У пользователя $username нет публичных треков")
        return "$username (SoundCloud)" to unique
    }

    suspend fun resolveStream(
        track: Track,
        forceFresh: Boolean = false,
        bypassUnseekableOffline: Boolean = false,
        forceMaxQuality: Boolean = false
    ): Track = withContext(Dispatchers.IO) {
        if (track.isLocal) return@withContext track
        val quality = if (forceMaxQuality) AudioQuality.MAX else audioQuality
        val netOnline = isNetworkAvailable()
        val isLegacyBrokenHlsDownload = track.formatInfo.contains("HLS", ignoreCase = true)
        if (!forceFresh && !bypassUnseekableOffline && isUriReadable(track.downloadedUri) && (!isLegacyBrokenHlsDownload || !netOnline)) {
            return@withContext track.copy(streamUrl = track.downloadedUri)
        }
        if (!netOnline) {
            if (isUriReadable(track.downloadedUri)) {
                return@withContext track.copy(streamUrl = track.downloadedUri)
            }
            throw IllegalStateException("Нет интернета — этот трек не скачан")
        }

        val now = System.currentTimeMillis()
        if (!forceFresh) {
            streamCache["${track.id}_${quality.name}"]?.let { cached ->
                if (cached.expiresAtMs > now) {
                    return@withContext track.copy(streamUrl = cached.url, formatInfo = cached.format)
                }
            }
        }

        // Audius direct stream
        if (track.id.startsWith("au_") && !track.streamUrl.isNullOrBlank()) {
            return@withContext track
        }

        val src = track.sourceUrl ?: throw IllegalStateException("Нет ссылки на трек")

        try {
            if (src.startsWith("scsearch://")) {
                return@withContext resolveSmartAcrossSources(track, src.removePrefix("scsearch://").trim(), preferHighestBitrate = forceMaxQuality, now = now, quality = quality)
            }
            // Direct SoundCloud track transcoding (fetch /tracks?ids= if cache missed after app restart)
            resolveStreamFromNetwork(track, now, quality, forceMaxQuality)
        } catch (e: Throwable) {
            // Отмена корутины — НЕ сетевая ошибка: при быстром переключении треков
            // старый playJob отменяется внутри resolveStream; fallback не должен
            // «воскрешать» старый трек локальным файлом — пробрасываем отмену выше.
            if (e is java.util.concurrent.CancellationException) throw e
            // Страховка: сетевое резолв упал (просроченный токен SoundCloud, блок региона и т.п.),
            // но трек скачан — играем локальный файл вместо ошибки.
            if (isUriReadable(track.downloadedUri)) {
                return@withContext track.copy(streamUrl = track.downloadedUri)
            }
            throw e
        }
    }

    private suspend fun resolveStreamFromNetwork(
        track: Track,
        now: Long,
        quality: AudioQuality,
        preferMaxQuality: Boolean
    ): Track = withContext(Dispatchers.IO) {
        val src = track.sourceUrl ?: throw IllegalStateException("Нет ссылки на трек")
        var transcodings = transcodingCache[track.id]
        if ((transcodings == null || transcodings.length() == 0) && track.id.startsWith("sc_")) {
            val numericId = track.id.removePrefix("sc_").toLongOrNull()
            if (numericId != null) {
                try {
                    val body = executeSoundCloudGet { cid ->
                        "https://api-v2.soundcloud.com/tracks?ids=$numericId&client_id=$cid"
                    }
                    val arr = JSONArray(body)
                    val obj = arr.optJSONObject(0)
                    val fetchedTc = obj?.optJSONObject("media")?.optJSONArray("transcodings")
                    if (fetchedTc != null && fetchedTc.length() > 0) {
                        transcodingCache[track.id] = fetchedTc
                        trimCache(transcodingCache, 200) { null }
                        transcodings = fetchedTc
                    }
                } catch (_: Throwable) {
                }
            }
        }
        if (transcodings != null && transcodings.length() > 0) {
            try {
                // Prefer HLS (.m3u8) for streaming playback so ExoPlayer seeks cleanly by chunk timestamp instead of VBR byte-guessing
                val resolved = resolveFromTranscodings(transcodings, preferProgressive = false, quality = quality)
                if (resolved != null) {
                    streamCache["${track.id}_${quality.name}"] = CachedStream(resolved.first, resolved.second, now + 8 * 60 * 1000L)
                    trimCache(streamCache, 400) { it.expiresAtMs }
                    return@withContext track.copy(streamUrl = resolved.first, formatInfo = resolved.second)
                }
            } catch (_: Throwable) {
            }
        }

        // Fallback via NewPipe SoundCloud
        try {
            val info = StreamInfo.getInfo(ServiceList.SoundCloud, src)
            val bestAudio = pickBestNewPipeAudio(info.audioStreams, quality)
            if (bestAudio != null) {
                val fmt = "SoundCloud • ${bestAudio.averageBitrate} kbps"
                streamCache["${track.id}_${quality.name}"] = CachedStream(bestAudio.content, fmt, now + 8 * 60 * 1000L)
                trimCache(streamCache, 400) { it.expiresAtMs }
                return@withContext track.copy(streamUrl = bestAudio.content, formatInfo = fmt)
            }
        } catch (_: Throwable) {
        }

        // Last resort: smart search by title/artist, then title alone
        val fallbackQuery = SmartTrackMatcher.cleanQuery(track.artist, track.title)
        try {
            return@withContext resolveSmartAcrossSources(track, fallbackQuery, preferHighestBitrate = preferMaxQuality, now = now, quality = quality)
        } catch (_: Throwable) {
            return@withContext resolveSmartAcrossSources(track, track.title.trim(), preferHighestBitrate = preferMaxQuality, now = now, quality = quality)
        }
    }

    suspend fun resolveBestDownloadableStream(track: Track): Track = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        // If we already have a concrete SoundCloud / Audius track ID, resolve it directly first!
        if (track.id.startsWith("sc_") || track.id.startsWith("au_")) {
            try {
                return@withContext resolveStream(track, forceFresh = true, forceMaxQuality = true)
            } catch (_: Throwable) {
            }
        }
        val q = if (track.sourceUrl?.startsWith("scsearch://") == true) {
            track.sourceUrl.removePrefix("scsearch://").trim()
        } else {
            SmartTrackMatcher.cleanQuery(track.artist, track.title)
        }
        try {
            return@withContext resolveSmartAcrossSources(track, q, preferHighestBitrate = true, now = now, quality = AudioQuality.MAX)
        } catch (_: Throwable) {
            try {
                return@withContext resolveSmartAcrossSources(track, track.title.trim(), preferHighestBitrate = true, now = now, quality = AudioQuality.MAX)
            } catch (_: Throwable) {
                return@withContext resolveStream(track, forceFresh = true, forceMaxQuality = true)
            }
        }
    }

    private suspend fun resolveSmartAcrossSources(
        track: Track,
        query: String,
        preferHighestBitrate: Boolean,
        now: Long,
        quality: AudioQuality
    ): Track = coroutineScope {
        val scDeferred = async {
            try { searchSoundCloudApi(query, limit = 15) } catch (_: Throwable) { emptyList() }
        }
        val audiusDeferred = async {
            try { searchAudiusTracks(query, limit = 6) } catch (_: Throwable) { emptyList() }
        }

        val scCandidates = SmartTrackMatcher.rankCandidates(track.title, track.artist, track.durationMs, scDeferred.await())
        val audiusCandidates = SmartTrackMatcher.rankCandidates(track.title, track.artist, track.durationMs, audiusDeferred.await())

        // If downloading in max quality, prefer Audius 320kbps MP3 if strong title/artist match exists
        if (preferHighestBitrate && audiusCandidates.isNotEmpty()) {
            val topAu = audiusCandidates.first()
            // contains("") у пустого/короткого названия всегда true → играл бы ЧУЖОЙ трек;
            // требует как минимум 3 значимых символа названия
            val titleProbe = track.title.trim().take(5)
            if (titleProbe.length >= 3 &&
                topAu.title.contains(titleProbe, ignoreCase = true) &&
                !topAu.streamUrl.isNullOrBlank()
            ) {
                return@coroutineScope track.copy(
                    streamUrl = topAu.streamUrl,
                    artworkUrl = track.artworkUrl ?: topAu.artworkUrl,
                    durationMs = if (track.durationMs > 0) track.durationMs else topAu.durationMs,
                    formatInfo = "Audius • MP3 320k"
                )
            }
        }

        // Try top 4 unencrypted SoundCloud candidates (HLS preferred for exact seeking)
        for (cand in scCandidates.take(4)) {
            val tc = transcodingCache[cand.id] ?: continue
            try {
                val resolved = resolveFromTranscodings(tc, preferProgressive = false, quality = quality)
                if (resolved != null) {
                    streamCache["${track.id}_${quality.name}"] = CachedStream(resolved.first, resolved.second, now + 8 * 60 * 1000L)
                    trimCache(streamCache, 400) { it.expiresAtMs }
                    return@coroutineScope track.copy(
                        streamUrl = resolved.first,
                        artworkUrl = track.artworkUrl ?: cand.artworkUrl,
                        durationMs = if (cand.durationMs > 0) cand.durationMs else track.durationMs,
                        formatInfo = resolved.second,
                        genre = cand.genre.ifBlank { track.genre }
                    )
                }
            } catch (_: Throwable) {
            }
        }

        // Fallback to Audius 320kbps MP3
        audiusCandidates.firstOrNull { !it.streamUrl.isNullOrBlank() }?.let { au ->
            streamCache["${track.id}_${quality.name}"] = CachedStream(au.streamUrl!!, au.formatInfo, now + 8 * 60 * 1000L)
            trimCache(streamCache, 400) { it.expiresAtMs }
            return@coroutineScope track.copy(
                streamUrl = au.streamUrl,
                artworkUrl = track.artworkUrl ?: au.artworkUrl,
                durationMs = if (au.durationMs > 0) au.durationMs else track.durationMs,
                formatInfo = au.formatInfo
            )
        }

        // Optional fast YouTube Music fallback (works seamlessly if VPN is on or YouTube is reachable)
        val ytTrack = withTimeoutOrNull(5000L) {
            try {
                val yt = ServiceList.YouTube
                val qh = yt.searchQHFactory.fromQuery(query, listOf("music_songs"), "")
                val search = SearchInfo.getInfo(yt, qh)
                val items = search.relatedItems.filterIsInstance<StreamInfoItem>().filter { it.duration > 15 }
                val mapped = items.map { item ->
                    Track(
                        id = item.url,
                        title = item.name ?: "",
                        artist = item.uploaderName ?: "",
                        artworkUrl = item.thumbnails.maxByOrNull { it.width * it.height }?.url,
                        durationMs = item.duration * 1000L,
                        sourceUrl = item.url
                    )
                }
                val bestYt = SmartTrackMatcher.rankCandidates(track.title, track.artist, track.durationMs, mapped).firstOrNull()
                if (bestYt != null) {
                    val info = StreamInfo.getInfo(yt, bestYt.id)
                    val audio = pickBestNewPipeAudio(info.audioStreams, quality)
                    if (audio != null) {
                        val fmt = "YT • ${audio.averageBitrate} kbps"
                        streamCache["${track.id}_${quality.name}"] = CachedStream(audio.content, fmt, now + 8 * 60 * 1000L)
                        trimCache(streamCache, 400) { it.expiresAtMs }
                        track.copy(
                            streamUrl = audio.content,
                            artworkUrl = track.artworkUrl ?: bestYt.artworkUrl,
                            durationMs = if (bestYt.durationMs > 0) bestYt.durationMs else track.durationMs,
                            formatInfo = fmt
                        )
                    } else null
                } else null
            } catch (_: Throwable) {
                null
            }
        }
        if (ytTrack != null) return@coroutineScope ytTrack

        throw IllegalStateException("Трек «$query» не найден ни на одном источнике")
    }

    private fun pickBestNewPipeAudio(
        streams: List<org.schabi.newpipe.extractor.stream.AudioStream>,
        quality: AudioQuality
    ): org.schabi.newpipe.extractor.stream.AudioStream? {
        val valid = streams.filter { !it.content.isNullOrBlank() }
        if (valid.isEmpty()) return null
        return when (quality) {
            // Минимальный трафик: самый низкий битрейт
            AudioQuality.LOW -> valid.minByOrNull { it.averageBitrate.coerceAtLeast(0) }
            // Баланс: самый высокий битрейт в пределах ~160 кбит/с, иначе вообще любой
            AudioQuality.MEDIUM -> valid.filter { it.averageBitrate in 1..160 }
                .maxByOrNull { it.averageBitrate }
                ?: valid.maxByOrNull { it.averageBitrate }
            // Хороший битрейт без учёта codec-приоритета
            AudioQuality.HIGH -> valid.filter { it.averageBitrate > 0 }
                .maxByOrNull { it.averageBitrate } ?: valid.first()
            // Прежнее поведение: opus > aac/mp4, затем максимальный битрейт
            AudioQuality.MAX -> valid.maxWithOrNull(
                compareBy<org.schabi.newpipe.extractor.stream.AudioStream> {
                    val c = it.codec.orEmpty().lowercase()
                    when {
                        c.contains("opus") -> 3
                        c.contains("mp4") || c.contains("aac") -> 2
                        else -> 1
                    }
                }.thenBy { it.averageBitrate }
            )
        }
    }

    private fun resolveFromTranscodings(
        transcodings: JSONArray,
        preferProgressive: Boolean,
        quality: AudioQuality
    ): Pair<String, String>? {
        val list = (0 until transcodings.length()).mapNotNull { transcodings.optJSONObject(it) }
            .filter { t ->
                val proto = t.optJSONObject("format")?.optString("protocol", "").orEmpty()
                !t.optBoolean("snipped", false) &&
                    t.optString("url").isNotBlank() &&
                    (proto == "progressive" || proto == "hls")
            }

        val chosen = list.maxByOrNull { t ->
            val fmt = t.optJSONObject("format")
            val proto = fmt?.optString("protocol", "").orEmpty()
            val mime = fmt?.optString("mime_type", "").orEmpty()
            val preset = t.optString("preset", "").lowercase()
            var score = 0
            // Prefer MP4/AAC HLS and progressive MP3/MP4 for exact duration & instant seeking; deprioritize Ogg/Opus HLS & ABR
            if (preset.contains("aac_160k")) score += 160
            else if (preset.contains("aac_96k") || (mime.contains("mp4") && proto == "hls")) score += 130
            if (proto == "progressive") score += if (preferProgressive) 175 else 100
            if (preset.contains("mp3") && proto == "hls") score += 45
            if (preset.contains("abr") || mime == "audio/mpegurl") score -= 50
            if (mime.contains("opus") && proto == "hls") score -= 80
            // Корректировки под пользовательский выбор качества (Настройки → «Качество аудио»)
            val is64k = preset.contains("64") || mime.contains("opus")
            when (quality) {
                AudioQuality.LOW -> {
                    if (is64k) score += 200
                    if (preset.contains("aac_160k")) score -= 150
                    if (preset.contains("aac_96k")) score -= 60
                }
                AudioQuality.MEDIUM -> {
                    if (preset.contains("aac_96k")) score += 40
                    if (preset.contains("mp3")) score += 25
                    if (is64k) score += 60
                    if (preset.contains("aac_160k")) score -= 40
                }
                AudioQuality.HIGH -> {
                    if (preset.contains("aac_160k")) score += 15
                    if (is64k) score -= 60
                }
                AudioQuality.MAX -> {
                    if (preset.contains("aac_160k")) score += 30
                }
            }
            score
        } ?: return null

        val transcodeUrl = chosen.getString("url")
        val preset = chosen.optString("preset", "SC").uppercase()
        val proto = chosen.optJSONObject("format")?.optString("protocol", "").orEmpty()
        val sep = if (transcodeUrl.contains("?")) "&" else "?"
        val json = executeSoundCloudGet { cid -> "$transcodeUrl${sep}client_id=$cid" }
        val streamUrl = JSONObject(json).optString("url", "")
        if (streamUrl.isBlank()) return null

        val label = when {
            preset.contains("AAC_160") -> if (proto == "hls") "SoundCloud • AAC 160k HLS" else "SoundCloud • AAC 160k"
            preset.contains("OPUS") -> if (proto == "hls") "SoundCloud • Opus HLS" else "SoundCloud • Opus"
            preset.contains("MP3") -> "SoundCloud • MP3"
            proto == "hls" -> "SoundCloud • HLS"
            else -> "SoundCloud • $preset"
        }
        return streamUrl to label
    }

    private fun upgradeArtwork(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return url
            .replace("-large.jpg", "-t500x500.jpg")
            .replace("-large.png", "-t500x500.png")
            .replace("-t300x300.", "-t500x500.")
    }

    private fun cleanForClipSearch(rawTitle: String, rawArtist: String): Pair<String, String> {
        var title = rawTitle
            .replace(Regex("""(?i)[(\[][^)\]]*(?:official|audio|video|lyric|clip|remix|slowed|sped\s*-?\s*up|speed\s*-?\s*up|nightcore|reverb|tiktok|prod\.?|spin|спидап|ускорен|замедлен|\d(?:[.,]\d+)?\s*x|x\s*\d(?:[.,]\d+)?)[^)\]]*[)\]]"""), " ")
            .replace(Regex("""\[[^]]*]"""), " ")
            .replace(Regex("""(?i)\s+(?:feat\.?|ft\.?|prod\.?\s*by)\s+.+$"""), "")
            .replace(Regex("""(?i)(?:\s*[-–—|/+]\s*|\s+)(?:sped\s*-?\s*up|speed\s*-?\s*up|slowed|reverb|nightcore|daycore|спидап\w*|ускорен\w*|замедлен\w*).*$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        var artist = rawArtist
            .replace(Regex("""(?i)\s*(?:feat\.?|ft\.?)\s+.+$"""), "")
            .split(",")
            .firstOrNull()
            ?.trim()
            .orEmpty()
        val splitDash = title.split(Regex("""\s+[–—-]\s+"""), limit = 2)
        if (splitDash.size == 2 && splitDash[0].length in 2..40 && splitDash[1].length >= 2) {
            artist = splitDash[0].trim()
            title = splitDash[1].trim()
        }
        if (Regex("""(?i)(?:sped\s*-?\s*up|speed\s*-?\s*up|nightcore|slowed|unknown|локальный)""").containsMatchIn(artist)) {
            artist = ""
        }
        return artist.trim() to title.ifBlank { rawTitle.trim() }
    }

    /**
     * Resolves a real silent looping video clip (Spotify Canvas style) for the track:
     * 1) Official Apple Music motion cover (.m3u8) from public catalog page
     * 2) Official YouTube music video silent 10s segment via NewPipeExtractor
     * Returns null when no real video clip exists (caller falls back to plain static cover).
     */
    suspend fun resolveCanvasVideoClip(title: String, artist: String): CanvasClip? = withContext(Dispatchers.IO) {
        if (!isNetworkAvailable()) return@withContext null
        val (cleanArtist, cleanTitle) = cleanForClipSearch(title, artist)
        if (cleanTitle.isBlank()) return@withContext null

        val cacheKey = "${cleanArtist.lowercase()}|${cleanTitle.lowercase()}"
        canvasCache[cacheKey]?.let { return@withContext it }
        val missedAt = canvasMissCache[cacheKey]
        if (missedAt != null && System.currentTimeMillis() - missedAt < 5 * 60 * 1000L) {
            return@withContext null
        }

        val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        fun normClipStr(s: String): String = s
            .replace('ё', 'е').replace('Ё', 'Е')
            .lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        fun clipTitleMatches(candTitle: String, targetTitle: String): Boolean {
            val ct = normClipStr(candTitle)
            val tt = normClipStr(targetTitle)
            if (ct.isBlank() || tt.isBlank()) return false
            if (ct == tt || ct.contains(tt)) return true
            val tTokens = tt.split(" ").filter { it.length >= 2 }
            val cTokens = ct.split(" ").filter { it.length >= 2 }.toSet()
            if (tTokens.isEmpty()) return false
            val hits = tTokens.count { t -> cTokens.any { it == t || (t.length >= 4 && it.contains(t)) } }
            return hits.toDouble() / tTokens.size >= 0.85
        }

        fun clipArtistMatches(candArtistOrTitle: String, candUploader: String, targetArtist: String): Boolean {
            val ta = normClipStr(targetArtist)
            if (ta.isBlank()) return false
            val haystack = "${normClipStr(candArtistOrTitle)} ${normClipStr(candUploader)}"
            if (haystack.contains(ta)) return true
            val aTokens = ta.split(" ").filter { it.length >= 2 }
            val hTokens = haystack.split(" ").filter { it.length >= 2 }.toSet()
            if (aTokens.isEmpty()) return false
            val hits = aTokens.count { t -> hTokens.any { it == t } }
            return hits == aTokens.size || (aTokens.size >= 2 && hits.toDouble() / aTokens.size >= 0.5)
        }

        // 1. Official Apple Music animated album art (.m3u8) — ТОЛЬКО при точном совпадении названия и артиста
        val appleMotion = withTimeoutOrNull(3800L) {
            try {
                val term = URLEncoder.encode("$cleanArtist $cleanTitle".trim(), "UTF-8")
                val searchReq = Request.Builder()
                    .url("https://itunes.apple.com/search?term=$term&entity=song&limit=5")
                    .header("User-Agent", ua)
                    .build()
                val albumUrl = sharedHttp.newCall(searchReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val results = JSONObject(resp.body?.string() ?: "{}").optJSONArray("results") ?: return@use null
                    var pickedUrl: String? = null
                    for (i in 0 until results.length()) {
                        val item = results.optJSONObject(i) ?: continue
                        val cUrl = item.optString("collectionViewUrl", "")
                        if (!cUrl.startsWith("https://music.apple.com/")) continue
                        val tName = item.optString("trackName", "")
                        val aName = item.optString("artistName", "")
                        val titleOk = clipTitleMatches(tName, cleanTitle)
                        val artistOk = cleanArtist.isBlank() || clipArtistMatches(aName, tName, cleanArtist)
                        if (titleOk && artistOk) {
                            pickedUrl = cUrl
                            break
                        }
                    }
                    pickedUrl
                } ?: return@withTimeoutOrNull null

                val pageReq = Request.Builder().url(albumUrl).header("User-Agent", ua).build()
                val html = sharedHttp.newCall(pageReq).execute().use { resp ->
                    if (!resp.isSuccessful) "" else resp.body?.string() ?: ""
                }
                if (html.isNotEmpty()) {
                    val mvodUrls = Regex("""https://mvod\.itunes\.apple\.com/[^"'\\\s<>]+\.m3u8[^"'\\\s<>]*""")
                        .findAll(html)
                        .map { it.value.replace("\\u002F", "/") }
                        .distinct()
                        .toList()
                    val bestM3u8 = mvodUrls.firstOrNull {
                        it.contains("Portrait", ignoreCase = true) || it.contains("Tall", ignoreCase = true) || it.contains("3x4", ignoreCase = true)
                    } ?: mvodUrls.firstOrNull()
                    if (!bestM3u8.isNullOrBlank()) {
                        CanvasClip(videoUrl = bestM3u8, clipStartMs = 0L, clipEndMs = -1L, sourceLabel = "Apple Motion")
                    } else null
                } else null
            } catch (_: Throwable) {
                null
            }
        }
        if (appleMotion != null) {
            canvasCache[cacheKey] = appleMotion
            trimCache(canvasCache, 30) { null }
            return@withContext appleMotion
        }

        // 2. Real YouTube Official Music Video clip — ТОЛЬКО при жёстком совпадении И артиста, И полного названия
        if (cleanArtist.isNotBlank()) {
            val ytClip = withTimeoutOrNull(5200L) {
                try {
                    val yt = ServiceList.YouTube
                    val searchQ = "$cleanArtist $cleanTitle official music video"
                    val qh = yt.searchQHFactory.fromQuery(searchQ, listOf("videos"), "")
                    val search = SearchInfo.getInfo(yt, qh)
                    val rejectRegex = Regex("""(?i)(?:\btopic\b|official\s*audio|\baudio\b|lyric\s*video|\blyrics\b|текст|cover|кавер|remix|ремикс|sped\s*-?\s*up|speed\s*-?\s*up|slowed|reverb|nightcore|instrumental|karaoke|type\s*beat|reaction|реакция|podcast|interview|live|концерт|ai\b|нейросеть|shorts|fan\s*video|1\s*hour)""")

                    val candidates = search.relatedItems.filterIsInstance<StreamInfoItem>()
                        .filter { it.duration in 40L..480L }
                        .mapNotNull { item ->
                            val vName = item.name.orEmpty()
                            val uploader = item.uploaderName.orEmpty()
                            if (rejectRegex.containsMatchIn("$vName $uploader")) return@mapNotNull null
                            if (!clipTitleMatches(vName, cleanTitle)) return@mapNotNull null
                            if (!clipArtistMatches(vName, uploader, cleanArtist)) return@mapNotNull null

                            val isOfficialVideo = Regex("""(?i)(?:official\s*(?:music\s*)?video|music\s*video|\bmv\b|клип)""").containsMatchIn(vName)
                            val isOfficialChannel = uploader.contains("VEVO", ignoreCase = true) ||
                                clipArtistMatches(uploader, "", cleanArtist)
                            if (!isOfficialVideo && !isOfficialChannel) return@mapNotNull null

                            var score = 100
                            if (normClipStr(vName).contains(normClipStr(cleanTitle))) score += 40
                            if (isOfficialVideo) score += 80
                            if (isOfficialChannel) score += 60
                            if (item.viewCount > 200_000L) score += 20
                            item to score
                        }
                        .filter { it.second >= 180 }
                        .sortedByDescending { it.second }

                    val bestItem = candidates.firstOrNull()?.first ?: return@withTimeoutOrNull null
                    val info = StreamInfo.getInfo(yt, bestItem.url)
                    val chosenVideo = pickBestCanvasVideoStream(info.videoOnlyStreams)
                        ?: pickBestCanvasVideoStream(info.videoStreams)
                        ?: return@withTimeoutOrNull null

                    // Проигрываем без искусственной обрезки clipEndMs, чтобы видео не замирало посередине
                    CanvasClip(videoUrl = chosenVideo.content, clipStartMs = 0L, clipEndMs = -1L, sourceLabel = "Клип")
                } catch (_: Throwable) {
                    null
                }
            }
            if (ytClip != null) {
                canvasCache[cacheKey] = ytClip
                trimCache(canvasCache, 30) { null }
                return@withContext ytClip
            }
        }

        canvasMissCache[cacheKey] = System.currentTimeMillis()
        trimCache(canvasMissCache, 200) { it }
        null
    }

    private fun pickBestCanvasVideoStream(streams: List<VideoStream>): VideoStream? {
        return streams.filter { !it.content.isNullOrBlank() }
            .maxWithOrNull(
                compareBy<VideoStream> { vs ->
                    val res = vs.resolution.orEmpty().filter { it.isDigit() }.toIntOrNull() ?: 0
                    val isMp4 = (vs.format?.suffix.orEmpty().equals("mp4", ignoreCase = true)) ||
                        vs.codec.orEmpty().contains("avc", ignoreCase = true) ||
                        vs.codec.orEmpty().contains("h264", ignoreCase = true)
                    var score = if (isMp4) 1000 else 0
                    score += when (res) {
                        in 480..720 -> 400
                        in 360..479 -> 280
                        in 721..1080 -> 240
                        else -> 80
                    }
                    score
                }
            )
    }

    suspend fun loadLocalTracks(): List<Track> = withContext(Dispatchers.IO) {
        val list = mutableListOf<Track>()
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.MIME_TYPE
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 10000"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        try {
            context.contentResolver.query(uri, projection, selection, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(uri, id)
                    val albumId = cursor.getLong(albumCol)
                    val artUri = if (albumId > 0L) ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId
                    ).toString() else null
                    val mime = cursor.getString(mimeCol)?.substringAfter("/")?.uppercase() ?: "LOCAL"

                    list.add(
                        Track(
                            id = "local_$id",
                            title = cursor.getString(titleCol) ?: "Unknown",
                            artist = cursor.getString(artistCol)?.takeIf { it != "<unknown>" } ?: "Локальный файл",
                            artworkUrl = artUri,
                            durationMs = cursor.getLong(durCol),
                            streamUrl = contentUri.toString(),
                            isLocal = true,
                            formatInfo = "LOCAL • $mime"
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        list
    }
}
