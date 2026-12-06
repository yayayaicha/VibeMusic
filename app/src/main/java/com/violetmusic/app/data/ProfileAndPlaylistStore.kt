package com.violetmusic.app.data

import android.content.Context
import com.violetmusic.app.model.AudioQuality
import com.violetmusic.app.model.Track
import com.violetmusic.app.model.UserPlaylist
import com.violetmusic.app.model.UserProfile
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ProfileAndPlaylistStore(context: Context) {
    /** Все мутации read-modify-write идут через этот лок: параллельные записи (downloadTrack vs downloadPlaylist, быстрые переключения треков) не должны терять данные */
    private val writeLock = Any()
    private val prefs = context.getSharedPreferences("violet_music_store_v2", Context.MODE_PRIVATE)
    private val legacyPrefs = context.getSharedPreferences("violet_music_prefs", Context.MODE_PRIVATE)

    private val stopWords = setOf(
        "official", "audio", "video", "remix", "feat", "ft", "prod", "by", "slowed", "reverb",
        "version", "original", "mix", "edit", "radio", "music", "track", "live", "cover",
        "the", "and", "for", "with", "you", "are", "from", "this", "that"
    )

    fun getProfiles(): List<UserProfile> {
        val raw = prefs.getString("profiles_json", null)
        val list = if (raw != null) {
            try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    UserProfile(
                        id = o.getString("id"),
                        displayName = o.getString("displayName"),
                        soundCloudUrl = o.optString("soundCloudUrl").takeIf { it.isNotBlank() },
                        avatarUrl = o.optString("avatarUrl").takeIf { it.isNotBlank() }
                    )
                }
            } catch (_: Throwable) {
                // Повреждённый JSON не выбрасываем молча: сохраняем копию,
                // чтобы данные можно было восстановить вручную
                prefs.edit().putString("profiles_json_corrupted_backup", raw).apply()
                emptyList()
            }
        } else {
            emptyList()
        }

        if (list.isEmpty()) {
            val defaultProfile = UserProfile(id = "default_user", displayName = "Гость")
            saveProfiles(listOf(defaultProfile))
            setActiveProfileId(defaultProfile.id)
            migrateLegacyFavoritesIfNeeded(defaultProfile.id)
            return listOf(defaultProfile)
        }
        return list
    }

    private fun migrateLegacyFavoritesIfNeeded(profileId: String) {
        if (prefs.getBoolean("legacy_migrated", false)) return
        val oldFav = legacyPrefs.getString("favorites_json", null)
        if (!oldFav.isNullOrBlank()) {
            prefs.edit().putString("favorites_$profileId", oldFav).apply()
        }
        prefs.edit().putBoolean("legacy_migrated", true).apply()
    }

    private fun saveProfiles(profiles: List<UserProfile>) {
        synchronized(writeLock) {
            val arr = JSONArray()
            profiles.forEach { p ->
                arr.put(
                    JSONObject()
                        .put("id", p.id)
                        .put("displayName", p.displayName)
                        .put("soundCloudUrl", p.soundCloudUrl ?: "")
                        .put("avatarUrl", p.avatarUrl ?: "")
                )
            }
            prefs.edit().putString("profiles_json", arr.toString()).apply()
        }
    }

    fun getActiveProfile(): UserProfile {
        val profiles = getProfiles()
        val activeId = prefs.getString("active_profile_id", null)
        return profiles.firstOrNull { it.id == activeId } ?: profiles.first()
    }

    fun setActiveProfileId(id: String) {
        prefs.edit().putString("active_profile_id", id).apply()
    }

    fun createOrLoginProfile(displayName: String, soundCloudUrl: String? = null, avatarUrl: String? = null): UserProfile {
        synchronized(writeLock) {
            val cleanName = displayName.trim().ifBlank { "Слушатель" }
            val profiles = getProfiles().toMutableList()
            val existing = profiles.indexOfFirst { it.displayName.equals(cleanName, ignoreCase = true) }
            val profile = if (existing >= 0) {
                val updated = profiles[existing].copy(
                    displayName = cleanName,
                    soundCloudUrl = soundCloudUrl?.takeIf { it.isNotBlank() } ?: profiles[existing].soundCloudUrl,
                    avatarUrl = avatarUrl?.takeIf { it.isNotBlank() } ?: profiles[existing].avatarUrl
                )
                profiles[existing] = updated
                updated
            } else {
                val created = UserProfile(
                    id = "u_${UUID.randomUUID().toString().take(8)}",
                    displayName = cleanName,
                    soundCloudUrl = soundCloudUrl?.takeIf { it.isNotBlank() },
                    avatarUrl = avatarUrl?.takeIf { it.isNotBlank() }
                )
                profiles.add(created)
                created
            }
            saveProfiles(profiles)
            setActiveProfileId(profile.id)
            return profile
        }
    }

    fun logoutToGuest(): UserProfile {
        synchronized(writeLock) {
            val profiles = getProfiles()
            val guest = profiles.firstOrNull { it.id == "default_user" }
                ?: UserProfile("default_user", "Гость").also {
                    saveProfiles(listOf(it) + profiles)
                }
            setActiveProfileId(guest.id)
            return guest
        }
    }

    fun getFavorites(profileId: String = getActiveProfile().id): List<Track> {
        val raw = prefs.getString("favorites_$profileId", null) ?: return emptyList()
        return parseTracksJson(raw)
    }

    fun saveFavorites(tracks: List<Track>, profileId: String = getActiveProfile().id) {
        synchronized(writeLock) {
            prefs.edit().putString("favorites_$profileId", encodeTracksJson(tracks).toString()).apply()
        }
    }

    fun getPlaylists(profileId: String = getActiveProfile().id): List<UserPlaylist> {
        val raw = prefs.getString("playlists_$profileId", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            // Per-item разбор: один битый плейлист не опустошает весь список
            (0 until arr.length()).mapNotNull { i ->
                try {
                    val o = arr.getJSONObject(i)
                    UserPlaylist(
                        id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null,
                        name = o.optString("name", "Без названия"),
                        tracks = parseTracksJson(o.optJSONArray("tracks")?.toString() ?: "[]"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                } catch (_: Throwable) {
                    null
                }
            }
        } catch (_: Throwable) {
            // Сохраняем копию повреждённого JSON для возможного восстановления
            prefs.edit().putString("playlists_${profileId}_corrupted_backup", raw).apply()
            emptyList()
        }
    }

    private fun savePlaylists(playlists: List<UserPlaylist>, profileId: String = getActiveProfile().id) {
        val arr = JSONArray()
        playlists.forEach { pl ->
            arr.put(
                JSONObject()
                    .put("id", pl.id)
                    .put("name", pl.name)
                    .put("createdAt", pl.createdAt)
                    .put("tracks", encodeTracksJson(pl.tracks))
            )
        }
        synchronized(writeLock) {
            prefs.edit().putString("playlists_$profileId", arr.toString()).apply()
        }
    }

    fun createPlaylist(name: String, initialTracks: List<Track> = emptyList()): UserPlaylist {
        synchronized(writeLock) {
            val clean = name.trim().ifBlank { "Мой плейлист" }
            val list = getPlaylists().toMutableList()
            // Дедупликация по имени: не плодим клонов «Phonk»/«Phonk» —
            // сливаем треки в уже существующий плейлист с тем же именем
            val existing = list.firstOrNull { it.name.equals(clean, ignoreCase = true) }
            if (existing != null) {
                val existingIds = existing.tracks.mapTo(HashSet()) { it.id }
                val mergedTracks = existing.tracks + initialTracks.filter { it.id !in existingIds }
                val merged = list.map { if (it.id == existing.id) it.copy(tracks = mergedTracks) else it }
                savePlaylists(merged)
                initialTracks.take(15).forEach { recordSignal(it, 2.5) }
                return merged.first { it.id == existing.id }
            }
            val created = UserPlaylist(
                id = "pl_${UUID.randomUUID().toString().take(8)}",
                name = clean,
                tracks = initialTracks.distinctBy { it.id }
            )
            list.add(0, created)
            savePlaylists(list)
            initialTracks.take(15).forEach { recordSignal(it, 2.5) }
            return created
        }
    }

    fun updatePlaylistTracks(playlistId: String, tracks: List<Track>): List<UserPlaylist> {
        synchronized(writeLock) {
            val updated = getPlaylists().map { if (it.id == playlistId) it.copy(tracks = tracks) else it }
            savePlaylists(updated)
            return updated
        }
    }

    fun renamePlaylist(playlistId: String, newName: String): List<UserPlaylist> {
        synchronized(writeLock) {
            val clean = newName.trim()
            if (clean.isEmpty()) return getPlaylists()
            // Если плейлист с таким именем уже есть (и это не тот же плейлист) — не создаём клон, оставляем как есть
            val duplicate = getPlaylists().firstOrNull { it.id != playlistId && it.name.equals(clean, ignoreCase = true) }
            if (duplicate != null) return getPlaylists()
            val updated = getPlaylists().map { if (it.id == playlistId) it.copy(name = clean) else it }
            savePlaylists(updated)
            return updated
        }
    }

    fun deletePlaylist(playlistId: String): List<UserPlaylist> {
        synchronized(writeLock) {
            val updated = getPlaylists().filterNot { it.id == playlistId }
            savePlaylists(updated)
            return updated
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: Track): List<UserPlaylist> {
        synchronized(writeLock) {
            val updated = getPlaylists().map { pl ->
                if (pl.id == playlistId && pl.tracks.none { it.id == track.id }) {
                    pl.copy(tracks = listOf(track) + pl.tracks)
                } else {
                    pl
                }
            }
            savePlaylists(updated)
            recordSignal(track, 3.0)
            return updated
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String): List<UserPlaylist> {
        synchronized(writeLock) {
            val updated = getPlaylists().map { pl ->
                if (pl.id == playlistId) pl.copy(tracks = pl.tracks.filterNot { it.id == trackId }) else pl
            }
            savePlaylists(updated)
            return updated
        }
    }

    fun consumeWidgetPromptOnLaunch(): Boolean {
        val seenCount = prefs.getInt("widget_prompt_seen_count", 0)
        if (seenCount >= 2) return false
        prefs.edit().putInt("widget_prompt_seen_count", seenCount + 1).apply()
        return true
    }

    fun suppressFutureWidgetPrompts() {
        prefs.edit().putInt("widget_prompt_seen_count", 2).apply()
    }

    fun isGlassThemeEnabled(): Boolean = prefs.getBoolean("glass_theme_enabled", true)

    fun setGlassThemeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("glass_theme_enabled", enabled).apply()
    }

    fun getGlassTransparency(): Float =
        prefs.getFloat("glass_transparency", 0.45f).coerceIn(0.05f, 0.90f)

    fun setGlassTransparency(value: Float) {
        prefs.edit().putFloat("glass_transparency", value.coerceIn(0.05f, 0.90f)).apply()
    }

    fun getGlassBlurDp(): Float =
        prefs.getFloat("glass_blur_dp", 36f).coerceIn(0f, 72f)

    fun setGlassBlurDp(value: Float) {
        prefs.edit().putFloat("glass_blur_dp", value.coerceIn(0f, 72f)).apply()
    }

    fun isCanvasClipsEnabled(): Boolean = prefs.getBoolean("canvas_clips_enabled", true)

    fun setCanvasClipsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("canvas_clips_enabled", enabled).apply()
    }

    fun getAppThemeId(): String = prefs.getString("app_color_theme", "violet") ?: "violet"

    fun setAppThemeId(themeId: String) {
        prefs.edit().putString("app_color_theme", themeId).apply()
    }

    fun getAudioQuality(): AudioQuality =
        AudioQuality.fromId(prefs.getString("audio_quality", null))

    fun setAudioQuality(quality: AudioQuality) {
        prefs.edit().putString("audio_quality", quality.id).apply()
    }

    fun getDownloadedTracks(): List<Track> {
        val raw = prefs.getString("downloaded_tracks_json", null) ?: return emptyList()
        return parseTracksJson(raw).filter { !it.downloadedUri.isNullOrBlank() }
    }

    fun saveDownloadedTrack(track: Track): List<Track> {
        synchronized(writeLock) {
            val cur = getDownloadedTracks().toMutableList()
            cur.removeAll { it.id == track.id }
            cur.add(0, track)
            prefs.edit().putString("downloaded_tracks_json", encodeTracksJson(cur).toString()).apply()
            updateTrackDownloadAndArt(track)
            return cur
        }
    }

    fun removeDownloadedTrack(trackId: String): List<Track> {
        synchronized(writeLock) {
            val cur = getDownloadedTracks().filterNot { it.id == trackId }
            prefs.edit().putString("downloaded_tracks_json", encodeTracksJson(cur).toString()).apply()
            return cur
        }
    }

    fun updateTrackDownloadAndArt(track: Track) {
        synchronized(writeLock) {
            val favs = getFavorites().map { if (it.id == track.id) mergeTrack(it, track) else it }
            saveFavorites(favs)
            val pls = getPlaylists().map { pl ->
                pl.copy(tracks = pl.tracks.map { if (it.id == track.id) mergeTrack(it, track) else it })
            }
            savePlaylists(pls)
        }
    }

    private fun mergeTrack(old: Track, fresh: Track): Track = old.copy(
        artworkUrl = fresh.artworkUrl ?: old.artworkUrl,
        durationMs = if (fresh.durationMs > 0) fresh.durationMs else old.durationMs,
        downloadedUri = fresh.downloadedUri ?: old.downloadedUri,
        formatInfo = if (fresh.downloadedUri != null) fresh.formatInfo else old.formatInfo
    )

    private fun loadTasteJson(profileId: String = getActiveProfile().id): JSONObject {
        val raw = prefs.getString("taste_$profileId", null)
        return if (raw != null) {
            try { JSONObject(raw) } catch (_: Throwable) { JSONObject() }
        } else {
            JSONObject()
        }
    }

    private fun saveTasteJson(obj: JSONObject, profileId: String = getActiveProfile().id) {
        prefs.edit().putString("taste_$profileId", obj.toString()).apply()
    }

    fun recordSignal(track: Track, weight: Double, isSkip: Boolean = false) {
        synchronized(writeLock) {
            recordSignalLocked(track, weight, isSkip)
        }
    }

    private fun recordSignalLocked(track: Track, weight: Double, isSkip: Boolean) {
        val root = loadTasteJson()
        val artists = root.optJSONObject("artists") ?: JSONObject()
        val genres = root.optJSONObject("genres") ?: JSONObject()
        val tokens = root.optJSONObject("tokens") ?: JSONObject()
        val history = root.optJSONArray("history") ?: JSONArray()
        val skipped = root.optJSONArray("skipped") ?: JSONArray()
        val seeds = root.optJSONArray("seeds") ?: JSONArray()

        val artistKey = track.artist.trim().lowercase()
        if (artistKey.isNotBlank() && artistKey != "soundcloud" && artistKey != "spotify" && artistKey != "трек") {
            val prev = artists.optDouble(artistKey, 0.0)
            artists.put(artistKey, (prev + weight).coerceIn(-10.0, 100.0))
        }

        val genreKey = track.genre.trim().lowercase()
        if (genreKey.isNotBlank()) {
            val prev = genres.optDouble(genreKey, 0.0)
            genres.put(genreKey, (prev + weight).coerceIn(-10.0, 100.0))
        }

        extractKeywords(track.title).forEach { tok ->
            val prev = tokens.optDouble(tok, 0.0)
            tokens.put(tok, (prev + weight * 0.6).coerceIn(-8.0, 80.0))
        }

        if (isSkip) {
            appendUniqueBounded(skipped, track.id, 80)
        } else {
            appendUniqueBounded(history, track.id, 120)
            if (weight >= 1.5 && !track.isLocal) {
                val seedObj = JSONObject()
                    .put("id", track.id)
                    .put("title", track.title)
                    .put("artist", track.artist)
                    .put("durationMs", track.durationMs)
                    .put("sourceUrl", track.sourceUrl ?: "")
                    .put("score", weight)
                val updatedSeeds = JSONArray()
                updatedSeeds.put(seedObj)
                for (i in 0 until seeds.length()) {
                    val s = seeds.optJSONObject(i) ?: continue
                    if (s.optString("id") != track.id && updatedSeeds.length() < 25) {
                        updatedSeeds.put(s)
                    }
                }
                root.put("seeds", updatedSeeds)
            }
        }

        root.put("artists", pruneWeights(artists, 300))
        root.put("genres", pruneWeights(genres, 150))
        root.put("tokens", pruneWeights(tokens, 400))
        root.put("history", history)
        root.put("skipped", skipped)
        saveTasteJson(root)
    }

    /** Обрезка весов до top-N по абсолютному весу: taste-JSON не растёт бесконечно. */
    private fun pruneWeights(obj: JSONObject, maxEntries: Int): JSONObject {
        if (obj.length() <= maxEntries) return obj
        val entries = obj.keys().asSequence()
            .map { it to obj.optDouble(it, 0.0) }
            .sortedByDescending { kotlin.math.abs(it.second) }
            .take(maxEntries)
        val pruned = JSONObject()
        entries.forEach { (k, v) -> pruned.put(k, v) }
        return pruned
    }

    fun getArtistWeights(): Map<String, Double> = jsonToDoubleMap(loadTasteJson().optJSONObject("artists"))
    fun getGenreWeights(): Map<String, Double> = jsonToDoubleMap(loadTasteJson().optJSONObject("genres"))
    fun getTokenWeights(): Map<String, Double> = jsonToDoubleMap(loadTasteJson().optJSONObject("tokens"))

    fun getHeardIds(): Set<String> {
        val arr = loadTasteJson().optJSONArray("history") ?: return emptySet()
        return (0 until arr.length()).map { arr.optString(it) }.toSet()
    }

    fun getSkippedIds(): Set<String> {
        val arr = loadTasteJson().optJSONArray("skipped") ?: return emptySet()
        return (0 until arr.length()).map { arr.optString(it) }.toSet()
    }

    fun getTopSeedTracks(): List<Track> {
        val list = mutableListOf<Track>()
        val favs = getFavorites().filter { !it.isLocal }
        val plTracks = getPlaylists().flatMap { it.tracks }.filter { !it.isLocal }
        val seedArr = loadTasteJson().optJSONArray("seeds")
        if (seedArr != null) {
            for (i in 0 until seedArr.length()) {
                val o = seedArr.optJSONObject(i) ?: continue
                list.add(
                    Track(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        artworkUrl = null,
                        durationMs = o.optLong("durationMs", 0L),
                        sourceUrl = o.optString("sourceUrl").takeIf { it.isNotBlank() }
                    )
                )
            }
        }
        return (favs + plTracks + list)
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
            .take(8)
    }

    fun extractKeywords(title: String): List<String> {
        return title.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.length >= 3 && it !in stopWords }
            .distinct()
            .take(5)
    }

    private fun jsonToDoubleMap(obj: JSONObject?): Map<String, Double> {
        if (obj == null) return emptyMap()
        val map = mutableMapOf<String, Double>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = obj.optDouble(k, 0.0)
        }
        return map
    }

    private fun appendUniqueBounded(arr: JSONArray, value: String, maxSize: Int) {
        val items = mutableListOf(value)
        for (i in 0 until arr.length()) {
            val v = arr.optString(i)
            if (v != value && items.size < maxSize) items.add(v)
        }
        while (arr.length() > 0) arr.remove(0)
        items.forEach { arr.put(it) }
    }

    private fun encodeTracksJson(tracks: List<Track>): JSONArray {
        val arr = JSONArray()
        tracks.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("artworkUrl", t.artworkUrl ?: "")
                    .put("durationMs", t.durationMs)
                    .put("streamUrl", if (t.isLocal) (t.streamUrl ?: "") else "")
                    .put("sourceUrl", t.sourceUrl ?: "")
                    .put("isLocal", t.isLocal)
                    .put("formatInfo", t.formatInfo)
                    .put("genre", t.genre)
                    .put("spotifyTrackId", t.spotifyTrackId ?: "")
                    .put("downloadedUri", t.downloadedUri ?: "")
            )
        }
        return arr
    }

    fun getLibraryTabOrder(): List<String> {
        val defaults = listOf("PLAYLISTS", "DOWNLOADED", "FAVORITES", "LOCAL")
        val raw = prefs.getString("library_tab_order", null) ?: return defaults
        val parsed = raw.split(',').map { it.trim() }.filter { it in defaults }.distinct()
        return parsed + defaults.filter { it !in parsed }
    }

    fun saveLibraryTabOrder(order: List<String>) {
        val defaults = listOf("PLAYLISTS", "DOWNLOADED", "FAVORITES", "LOCAL")
        val clean = (order.filter { it in defaults } + defaults).distinct()
        prefs.edit().putString("library_tab_order", clean.joinToString(",")).apply()
    }

    private fun parseTracksJson(raw: String): List<Track> {
        return try {
            val arr = JSONArray(raw)
            // Per-item разбор: один битый/неполный трек НЕ должен опустошать
            // весь список (раньше весь catch превращал результат в emptyList(),
            // а следующий save() стирал данные навсегда)
            (0 until arr.length()).mapNotNull { i ->
                try {
                    val o = arr.getJSONObject(i)
                    Track(
                        id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null,
                        title = o.optString("title", "Без названия"),
                        artist = o.optString("artist", "Неизвестный исполнитель"),
                        artworkUrl = o.optString("artworkUrl").takeIf { it.isNotBlank() },
                        durationMs = o.optLong("durationMs", 0L),
                        streamUrl = if (o.optBoolean("isLocal", false)) o.optString("streamUrl").takeIf { it.isNotBlank() } else null,
                        sourceUrl = o.optString("sourceUrl").takeIf { it.isNotBlank() },
                        isLocal = o.optBoolean("isLocal", false),
                        formatInfo = o.optString("formatInfo", ""),
                        genre = o.optString("genre", ""),
                        spotifyTrackId = o.optString("spotifyTrackId").takeIf { it.isNotBlank() },
                        downloadedUri = o.optString("downloadedUri").takeIf { it.isNotBlank() }
                    )
                } catch (_: Throwable) {
                    null
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
