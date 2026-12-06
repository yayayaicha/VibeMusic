package com.violetmusic.app.data

import android.content.Context
import com.violetmusic.app.model.Track
import com.violetmusic.app.model.UserPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Синхронизация данных (избранное, плейлисты, настройки) между устройствами
 * через auth-сервер. Вызывается после логина/регистрации.
 *
 * Стратегия: last-write-wins. Клиент при входе:
 * 1. Выгружает локальные данные на сервер (push)
 * 2. Загружает серверные данные (pull)
 * 3. Сливает: серверные данные перезаписывают локальные, если они новее
 */
class SyncManager(
    private val context: Context,
    private val store: ProfileAndPlaylistStore,
    private val baseUrl: String
) {
    companion object {
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_PLAYLISTS = "playlists"
        private const val KEY_SETTINGS = "settings"
        private const val KEY_SYNC_META = "sync_meta"
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val prefs = context.getSharedPreferences("violet_music_sync", Context.MODE_PRIVATE)

    /** Последняя метка времени синхронизации для каждого ключа (local → server). */
    private val localSyncTimestamps: MutableMap<String, Long>
        get() {
            val raw = prefs.getString("local_ts", "{}") ?: "{}"
            val map = mutableMapOf<String, Long>()
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return map
            for (k in obj.keys()) map[k] = obj.optLong(k, 0L)
            return map
        }

    private fun saveLocalTimestamps(map: Map<String, Long>) {
        prefs.edit().putString("local_ts", JSONObject(map as Map<String, *>).toString()).apply()
    }

    /**
     * Полная синхронизация: push → pull → merge.
     * Вызывать после успешного логина/регистрации.
     */
    suspend fun syncAll(token: String) {
        withContext(Dispatchers.IO) {
            pushLocal(token)
            pullAndMerge(token)
        }
    }

    /** Выгрузить локальные данные на сервер. */
    private fun pushLocal(token: String) {
        val items = mutableListOf<JSONObject>()
        val timestamps = localSyncTimestamps.toMutableMap()
        val now = System.currentTimeMillis()

        favoritesItem()?.let { items.add(it); timestamps[KEY_FAVORITES] = now }
        playlistsItem()?.let { items.add(it); timestamps[KEY_PLAYLISTS] = now }
        settingsItem()?.let { items.add(it); timestamps[KEY_SETTINGS] = now }

        if (items.isEmpty()) return

        val body = JSONObject().put("items", JSONArray(items.map { it.put("key", it.remove("_key")) })).toString()
        val req = Request.Builder()
            .url("$baseUrl/api/sync/push")
            .header("Authorization", "Bearer $token")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        runCatching {
            http.newCall(req).execute().use { resp -> /* игнорируем ответ */ }
        }
        saveLocalTimestamps(timestamps)
    }

    /** Загрузить серверные данные и применить их поверх локальных. */
    private fun pullAndMerge(token: String) {
        val req = Request.Builder()
            .url("$baseUrl/api/sync/pull")
            .header("Authorization", "Bearer $token")
            .build()
        val body = runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return
                resp.body?.string() ?: return
            }
        }.getOrNull() ?: return

        val items = runCatching {
            JSONObject(body).optJSONObject("items") ?: return
        }.getOrNull() ?: return

        // Применяем каждый ключ, если серверная версия новее локальной
        for (key in items.keys()) {
            val item = items.optJSONObject(key) ?: continue
            val serverValue = item.optString("value", "{}")
            val serverUpdatedAt = item.optLong("updatedAt", 0L)
            val localTs = localSyncTimestamps[key] ?: 0L
            if (serverUpdatedAt > localTs || localTs == 0L) {
                applySyncedItem(key, serverValue)
            }
        }
    }

    private fun favoritesItem(): JSONObject? {
        val favs = store.getFavorites()
        if (favs.isEmpty()) return null
        return JSONObject().apply {
            put("_key", KEY_FAVORITES)
            put("value", JSONArray(favs.map { trackToJson(it) }).toString())
        }
    }

    private fun playlistsItem(): JSONObject? {
        val pls = store.getPlaylists()
        if (pls.isEmpty()) return null
        return JSONObject().apply {
            put("_key", KEY_PLAYLISTS)
            put("value", JSONArray(pls.map { playlistToJson(it) }).toString())
        }
    }

    private fun settingsItem(): JSONObject? {
        val settingsPrefs = context.getSharedPreferences("violet_music_store_v2", Context.MODE_PRIVATE)
        val eqPrefs = context.getSharedPreferences("violet_music_eq", Context.MODE_PRIVATE)
        val mainPrefs = context.getSharedPreferences("violet_music_prefs", Context.MODE_PRIVATE)
        val obj = JSONObject()
        putIf(settingsPrefs, obj, "glass_theme_enabled")
        putIf(settingsPrefs, obj, "glass_transparency")
        putIf(settingsPrefs, obj, "glass_blur_dp")
        putIf(settingsPrefs, obj, "app_color_theme")
        putIf(eqPrefs, obj, "eq_enabled")
        putIf(eqPrefs, obj, "eq_preset")
        putIf(settingsPrefs, obj, "audio_quality")
        return JSONObject().apply {
            put("_key", KEY_SETTINGS)
            put("value", obj.toString())
        }
    }

    private fun putIf(prefs: android.content.SharedPreferences, obj: JSONObject, key: String) {
        val all = prefs.all
        if (all.containsKey(key)) {
            val v = all[key]
            when (v) {
                is String -> obj.put(key, v)
                is Boolean -> obj.put(key, v)
                is Number -> obj.put(key, v)
                is Float -> obj.put(key, v.toDouble())
            }
        }
    }

    private fun applySyncedItem(key: String, serverValue: String) {
        when (key) {
            KEY_FAVORITES -> applyFavorites(serverValue)
            KEY_PLAYLISTS -> applyPlaylists(serverValue)
            KEY_SETTINGS -> applySettings(serverValue)
        }
    }

    private fun applyFavorites(json: String) {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return
        val synced = (0 until arr.length()).mapNotNull { trackFromJson(arr.optJSONObject(it)) }
        if (synced.isNotEmpty()) {
            val cur = store.getFavorites()
            val curIds = cur.map { it.id }.toSet()
            val merged = synced.filter { it.id !in curIds } + cur
            if (merged.isNotEmpty()) store.saveFavorites(merged.toMutableList())
        }
    }

    private fun applyPlaylists(json: String) {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return
        val synced = (0 until arr.length()).mapNotNull { playlistFromJson(arr.optJSONObject(it)) }
        if (synced.isNotEmpty()) {
            val cur = store.getPlaylists()
            val curIds = cur.map { it.id }.toSet()
            val merged = synced.filter { it.id !in curIds } + cur
            if (merged.isNotEmpty()) store.savePlaylists(merged)
        }
    }

    private fun applySettings(json: String) {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return
        val settingsPrefs = context.getSharedPreferences("violet_music_store_v2", Context.MODE_PRIVATE)
        val eqPrefs = context.getSharedPreferences("violet_music_eq", Context.MODE_PRIVATE)
        for (k in obj.keys()) {
            val v = obj.get(k)
            try {
                when {
                    v is String -> { settingsPrefs.edit().putString(k, v).apply(); eqPrefs.edit().putString(k, v).apply() }
                    v is Boolean -> { settingsPrefs.edit().putBoolean(k, v).apply(); eqPrefs.edit().putBoolean(k, v).apply() }
                    v is Number -> {
                        val f = v.toFloat()
                        settingsPrefs.edit().putFloat(k, f).apply()
                        eqPrefs.edit().putFloat(k, f).apply()
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    private fun trackToJson(t: Track): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("artist", t.artist)
        put("artworkUrl", t.artworkUrl ?: "")
        put("durationMs", t.durationMs)
        put("sourceUrl", t.sourceUrl ?: "")
        put("isLocal", t.isLocal)
        put("formatInfo", t.formatInfo)
        put("genre", t.genre)
        put("spotifyTrackId", t.spotifyTrackId ?: "")
        put("downloadedUri", t.downloadedUri ?: "")
        put("streamUrl", t.streamUrl ?: "")
    }

    private fun trackFromJson(obj: JSONObject): Track? {
        val id = obj.optString("id", "")
        if (id.isBlank()) return null
        return Track(
            id = id,
            title = obj.optString("title", ""),
            artist = obj.optString("artist", ""),
            artworkUrl = obj.optString("artworkUrl").takeIf { it.isNotBlank() },
            durationMs = obj.optLong("durationMs", 0L),
            sourceUrl = obj.optString("sourceUrl").takeIf { it.isNotBlank() },
            isLocal = obj.optBoolean("isLocal", false),
            formatInfo = obj.optString("formatInfo", ""),
            genre = obj.optString("genre", ""),
            spotifyTrackId = obj.optString("spotifyTrackId").takeIf { it.isNotBlank() },
            downloadedUri = obj.optString("downloadedUri").takeIf { it.isNotBlank() },
            streamUrl = obj.optString("streamUrl").takeIf { it.isNotBlank() }
        )
    }

    private fun playlistToJson(pl: UserPlaylist): JSONObject = JSONObject().apply {
        put("id", pl.id)
        put("name", pl.name)
        put("createdAt", pl.createdAt)
        put("tracks", JSONArray(pl.tracks.map { trackToJson(it) }))
    }

    private fun playlistFromJson(obj: JSONObject): UserPlaylist? {
        val id = obj.optString("id", "")
        if (id.isBlank()) return null
        val tracksArr = obj.optJSONArray("tracks") ?: JSONArray()
        val tracks = (0 until tracksArr.length()).mapNotNull { trackFromJson(tracksArr.optJSONObject(it)) }
        return UserPlaylist(
            id = id,
            name = obj.optString("name", "Плейлист"),
            tracks = tracks,
            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
        )
    }
}