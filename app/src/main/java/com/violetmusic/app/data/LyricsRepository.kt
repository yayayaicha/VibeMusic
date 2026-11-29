package com.violetmusic.app.data

import android.content.Context
import android.text.Html
import com.violetmusic.app.model.LyricLine
import com.violetmusic.app.model.LyricWord
import com.violetmusic.app.model.LyricsLoadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

class LyricsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("violet_lyrics_cache_v4", Context.MODE_PRIVATE)
    private val syncPrefs = context.getSharedPreferences("violet_lyrics_sync_v2", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val wordTagRegex = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>([^<]+)""")
    private val offsetRegex = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val vowels = setOf('а', 'е', 'ё', 'и', 'о', 'у', 'ы', 'э', 'ю', 'я', 'a', 'e', 'i', 'o', 'u', 'y')

    private val explicitSpeedRegex = Regex(
        """(?i)(?:^|[\s(\[|])(?:x\s*(\d(?:[.,]\d{1,2})?)|(\d(?:[.,]\d{1,2})?)\s*x)(?=$|[\s)\]|+])"""
    )
    private val spedUpHintRegex = Regex(
        """(?i)(?:\bsped\s*-?\s*up\b|\bspeed\s*-?\s*up\b|\bspedup\b|\bspeedup\b|\bnightcore\b|\bpitched\s*up\b|\btiktok\s*(?:ver|version|edit|sped)\b|\bfast\s*ver(?:sion)?\b|спидап\w*|ускорен\w*)"""
    )
    private val slowedHintRegex = Regex(
        """(?i)(?:\bslowed\b|\bslow\s*down\b|\bdaycore\b|замедлен\w*)"""
    )
    private val parenNoiseRegex = Regex(
        """(?i)[(\[][^)\]]*(?:official|audio|video|lyric|clip|remix|slowed|sped\s*-?\s*up|speed\s*-?\s*up|spedup|speedup|nightcore|daycore|reverb|bass|boosted|tiktok|pitched|ver\.|version|edit|prod\.?|spin|explicit|clean|remaster|спидап|ускорен|замедлен|\d(?:[.,]\d{1,2})?\s*x|x\s*\d(?:[.,]\d{1,2})?)[^)\]]*[)\]]"""
    )
    private val trailingNoiseRegex = Regex(
        """(?i)(?:\s*[-–—|/+]\s*|\s+)(?:(?:sped\s*-?\s*up|speed\s*-?\s*up|spedup|speedup|slowed|slow\s*down|reverb|nightcore|daycore|bass\s*boosted|tiktok\s*(?:ver|version|edit)?|pitched(?:\s*up)?|official\s*(?:audio|video)|lyric\s*video|spin|спидап\w*|ускорен\w*|замедлен\w*|x\s*\d(?:[.,]\d+)?|\d(?:[.,]\d+)?\s*x)(?:\s*[+|/,&]\s*|\s+|$))+$"""
    )
    private val leadingPrefixNoiseRegex = Regex(
        """(?i)^(?:nightcore|daycore|sped\s*-?\s*up|speed\s*-?\s*up|slowed(?:\s*\+\s*reverb)?)\s*[-–—:|]\s*"""
    )
    private val junkUploaderRegex = Regex(
        """(?i)(?:sped\s*-?\s*up|speed\s*-?\s*up|spedup|speedup|nightcore|slowed|reverb|songs?\s*hub|daily\s*music|lyrics?\s*channel|unknown|^music$|^soundcloud$|^spotify$|^трек$|локальный)""")

    data class ParsedTrackQuery(
        val cleanArtist: String,
        val allArtists: List<String>,
        val cleanTitle: String,
        val tempoMode: Int, // 1 = sped up, -1 = slowed, 0 = normal
        val explicitSpeed: Float?
    )

    private fun normalizeYo(s: String): String =
        s.replace('ё', 'е').replace('Ё', 'Е')

    private fun normalizeMatch(s: String): String =
        normalizeYo(s)
            .lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun tokenizeMatch(s: String): Set<String> =
        normalizeMatch(s).split(" ").filter { it.length >= 2 }.toSet()

    fun parseTrackQuery(rawTitle: String, rawArtist: String): ParsedTrackQuery {
        val combined = "$rawArtist $rawTitle"

        var explicitSpeed: Float? = null
        explicitSpeedRegex.findAll(combined).forEach { m ->
            val numStr = (m.groupValues[1].ifEmpty { m.groupValues[2] }).replace(',', '.')
            val parsed = numStr.toFloatOrNull()
            if (parsed != null && parsed in 0.55f..1.85f && abs(parsed - 1.0f) >= 0.04f) {
                explicitSpeed = parsed
            }
        }

        val tempoMode = when {
            explicitSpeed != null && explicitSpeed!! > 1.04f -> 1
            explicitSpeed != null && explicitSpeed!! < 0.96f -> -1
            spedUpHintRegex.containsMatchIn(combined) -> 1
            slowedHintRegex.containsMatchIn(combined) -> -1
            else -> 0
        }

        var title = rawTitle
            .replace(parenNoiseRegex, " ")
            .replace(Regex("""\[[^]]*]"""), " ")
            .replace(leadingPrefixNoiseRegex, "")
            .replace(Regex("""\s+(?:feat\.?|ft\.?|prod\.?\s*by)\s+.+$""", RegexOption.IGNORE_CASE), "")
            .replace(trailingNoiseRegex, "")
            .replace(Regex("""[|•~★☆♥♡⚡✨🔥💀]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        var rawArtistClean = rawArtist
            .replace(parenNoiseRegex, " ")
            .replace(Regex("""\s+(?:feat\.?|ft\.?)\s+""", RegexOption.IGNORE_CASE), ", ")
            .trim()

        val splitDash = title.split(Regex("""\s+[–—-]\s+"""), limit = 2)
        if (splitDash.size == 2 && splitDash[0].length in 2..48 && splitDash[1].length >= 2) {
            rawArtistClean = splitDash[0].trim()
            title = splitDash[1].replace(trailingNoiseRegex, "").trim()
        }

        val allArtists = rawArtistClean
            .split(Regex("""\s*(?:,|&|/|\+|feat\.?|ft\.?|\s+x\s+)\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.length >= 2 && !junkUploaderRegex.containsMatchIn(it) }
            .distinct()

        val primaryArtist = allArtists.firstOrNull().orEmpty()

        return ParsedTrackQuery(
            cleanArtist = primaryArtist,
            allArtists = allArtists,
            cleanTitle = title.ifBlank { rawTitle.trim() },
            tempoMode = tempoMode,
            explicitSpeed = explicitSpeed
        )
    }

    private fun makeSyncKey(title: String, artist: String): String {
        val p = parseTrackQuery(title, artist)
        val exp = p.explicitSpeed?.let { ((it * 100f).roundToInt()) } ?: 0
        return "${p.tempoMode}|$exp|${normalizeMatch(p.cleanArtist)}|${normalizeMatch(p.cleanTitle)}"
    }

    fun getTrackOffsetMs(title: String, artist: String): Long =
        syncPrefs.getLong("off_${makeSyncKey(title, artist)}", 0L)

    fun setTrackOffsetMs(title: String, artist: String, offsetMs: Long) {
        syncPrefs.edit().putLong("off_${makeSyncKey(title, artist)}", offsetMs.coerceIn(-15000L, 15000L)).apply()
    }

    fun getTrackCustomSpeed(title: String, artist: String): Float? {
        val raw = syncPrefs.getFloat("spd_${makeSyncKey(title, artist)}", -1f)
        return if (raw in 0.55f..1.85f) raw else null
    }

    fun setTrackCustomSpeed(title: String, artist: String, speed: Float) {
        syncPrefs.edit().putFloat("spd_${makeSyncKey(title, artist)}", speed.coerceIn(0.55f, 1.85f)).apply()
    }

    fun clearTrackCustomSpeed(title: String, artist: String) {
        syncPrefs.edit().remove("spd_${makeSyncKey(title, artist)}").apply()
    }

    fun estimateSpeedForDuration(
        actualDurationMs: Long,
        originalDurationMs: Long,
        tempoMode: Int,
        explicitSpeed: Float?,
        lastLyricTimeMs: Long = 0L
    ): Float {
        val ratio = if (actualDurationMs > 15000L && originalDurationMs > 15000L) {
            originalDurationMs.toDouble() / actualDurationMs.toDouble()
        } else 1.0

        val raw = when {
            tempoMode > 0 -> {
                when {
                    ratio in 1.05..1.78 -> ratio.toFloat()
                    explicitSpeed != null -> explicitSpeed
                    else -> 1.25f
                }
            }
            tempoMode < 0 -> {
                when {
                    ratio in 0.55..0.95 -> ratio.toFloat()
                    explicitSpeed != null -> explicitSpeed
                    else -> 0.85f
                }
            }
            explicitSpeed != null -> explicitSpeed
            ratio in 1.08..1.72 && (actualDurationMs > 15000L && (lastLyricTimeMs > actualDurationMs + 3500L || ratio >= 1.12)) -> {
                ratio.toFloat()
            }
            ratio in 0.60..0.92 && actualDurationMs > 15000L && originalDurationMs > 15000L -> {
                ratio.toFloat()
            }
            else -> 1.0f
        }
        return ((raw.coerceIn(0.55f, 1.80f) * 100f).roundToInt() / 100f)
    }

    suspend fun fetchLyrics(title: String, artist: String, durationMs: Long = 0L): List<LyricLine> =
        fetchLyricsWithTempo(title, artist, durationMs).lines

    suspend fun fetchLyricsWithTempo(title: String, artist: String, durationMs: Long = 0L): LyricsLoadResult =
        withContext(Dispatchers.IO) {
            val parsedQuery = parseTrackQuery(title, artist)
            val cleanArtist = parsedQuery.cleanArtist
            val cleanTitle = parsedQuery.cleanTitle
            val cacheKey = "${parsedQuery.tempoMode}|${normalizeMatch(cleanArtist)}|${normalizeMatch(cleanTitle)}|${durationMs / 4000L}"

            loadCachedResult(cacheKey)?.let { cached ->
                val recomputedSpeed = if (durationMs > 15000L && cached.originalDurationMs > 15000L) {
                    val lastT = cached.lines.lastOrNull()?.timeMs ?: 0L
                    estimateSpeedForDuration(durationMs, cached.originalDurationMs, parsedQuery.tempoMode, parsedQuery.explicitSpeed, lastT)
                } else cached.detectedSpeed
                return@withContext cached.copy(
                    detectedSpeed = recomputedSpeed,
                    tempoMode = parsedQuery.tempoMode,
                    explicitSpeed = parsedQuery.explicitSpeed
                )
            }

            // 1. Exact /api/get fast path for normal-tempo tracks
            if (parsedQuery.tempoMode == 0 && parsedQuery.explicitSpeed == null && durationMs > 15000L && cleanArtist.isNotBlank() && cleanTitle.isNotBlank()) {
                for (aCand in parsedQuery.allArtists.take(2)) {
                    try {
                        val encA = URLEncoder.encode(aCand, "UTF-8")
                        val encT = URLEncoder.encode(cleanTitle, "UTF-8")
                        val durSec = durationMs / 1000L
                        val getReq = Request.Builder()
                            .url("https://lrclib.net/api/get?artist_name=$encA&track_name=$encT&duration=$durSec")
                            .header("User-Agent", "VibeMusic/4.7")
                            .build()
                        val fastHit = client.newCall(getReq).execute().use { resp ->
                            if (!resp.isSuccessful) null
                            else {
                                val obj = JSONObject(resp.body?.string() ?: "{}")
                                val synced = obj.optString("syncedLyrics", "")
                                if (synced.isNotBlank()) {
                                    val candDurMs = (obj.optDouble("duration", -1.0) * 1000.0).toLong().coerceAtLeast(0L)
                                    val parsed = parseLrcWithWordTiming(synced, if (candDurMs > 0) candDurMs else durationMs)
                                    if (parsed.isNotEmpty()) {
                                        LyricsLoadResult(
                                            lines = parsed,
                                            detectedSpeed = 1.0f,
                                            originalDurationMs = if (candDurMs > 0) candDurMs else durationMs,
                                            tempoMode = 0,
                                            explicitSpeed = null
                                        )
                                    } else null
                                } else null
                            }
                        }
                        if (fastHit != null) {
                            saveCachedResult(cacheKey, fastHit)
                            return@withContext fastHit
                        }
                    } catch (_: Throwable) {
                    }
                }
            }

            // 2. Multi-query LRCLIB search (handles multi-artist, ё->е, structured track_name/artist_name, title-only)
            val normTitleTokens = tokenizeMatch(cleanTitle)
            val normArtistTokens = parsedQuery.allArtists.flatMap { tokenizeMatch(it) }.toSet()

            val lrcUrls = buildList {
                if (cleanArtist.isNotBlank() && cleanTitle.isNotBlank()) {
                    add("https://lrclib.net/api/search?track_name=${URLEncoder.encode(cleanTitle, "UTF-8")}&artist_name=${URLEncoder.encode(cleanArtist, "UTF-8")}")
                    add("https://lrclib.net/api/search?q=${URLEncoder.encode("$cleanArtist $cleanTitle", "UTF-8")}")
                }
                for (secArtist in parsedQuery.allArtists.drop(1).take(1)) {
                    add("https://lrclib.net/api/search?q=${URLEncoder.encode("$secArtist $cleanTitle", "UTF-8")}")
                }
                val noYoCombined = normalizeYo("$cleanArtist $cleanTitle").trim()
                if (noYoCombined != "$cleanArtist $cleanTitle".trim() && noYoCombined.isNotBlank()) {
                    add("https://lrclib.net/api/search?q=${URLEncoder.encode(noYoCombined, "UTF-8")}")
                }
                if (cleanTitle.isNotBlank()) {
                    add("https://lrclib.net/api/search?track_name=${URLEncoder.encode(cleanTitle, "UTF-8")}")
                    add("https://lrclib.net/api/search?q=${URLEncoder.encode(cleanTitle, "UTF-8")}")
                    val noYoTitle = normalizeYo(cleanTitle)
                    if (noYoTitle != cleanTitle) {
                        add("https://lrclib.net/api/search?q=${URLEncoder.encode(noYoTitle, "UTF-8")}")
                    }
                    val ultraShort = cleanTitle.substringBefore("(").substringBefore("-").substringBefore("/").trim()
                    if (ultraShort.length >= 2 && ultraShort != cleanTitle) {
                        add("https://lrclib.net/api/search?q=${URLEncoder.encode(ultraShort, "UTF-8")}")
                    }
                }
            }.distinct()

            var bestResult: LyricsLoadResult? = null
            var bestScore = Int.MIN_VALUE
            var bestPlainLines: List<LyricLine>? = null
            var bestPlainScore = Int.MIN_VALUE

            fun scoreCandidate(candArtist: String, candName: String, candDurMs: Long): Int {
                val candNameNorm = normalizeMatch(candName)
                val queryTitleNorm = normalizeMatch(cleanTitle)
                val candTitleTokens = tokenizeMatch(candName)
                val titleOverlap = if (normTitleTokens.isEmpty()) 1.0 else {
                    normTitleTokens.count { t -> candTitleTokens.any { it == t || it.contains(t) || t.contains(it) } }.toDouble() / normTitleTokens.size
                }
                val candArtNorm = normalizeMatch(candArtist)
                val candArtTokens = tokenizeMatch(candArtist)
                val artistMatchesAny = parsedQuery.allArtists.any { a ->
                    val na = normalizeMatch(a)
                    na.length >= 2 && (candArtNorm.contains(na) || na.contains(candArtNorm))
                } || (normArtistTokens.isNotEmpty() && normArtistTokens.any { at -> candArtTokens.any { it == at || it.contains(at) } })

                // Reject unrelated tracks if neither title tokens nor artist match well
                if (titleOverlap < 0.4 && !candNameNorm.contains(queryTitleNorm) && !artistMatchesAny) {
                    return -999
                }

                var score = 0
                if (queryTitleNorm.isNotBlank() && candNameNorm == queryTitleNorm) score += 65
                else if (queryTitleNorm.isNotBlank() && (candNameNorm.contains(queryTitleNorm) || queryTitleNorm.contains(candNameNorm))) score += 38
                score += (titleOverlap * 40).toInt()

                if (artistMatchesAny) score += 65
                else if (parsedQuery.allArtists.isNotEmpty()) score -= 18

                if (durationMs > 15000L && candDurMs > 15000L) {
                    val ratio = candDurMs.toDouble() / durationMs.toDouble()
                    val diffSec = abs(candDurMs - durationMs) / 1000.0
                    score += when (parsedQuery.tempoMode) {
                        1 -> when {
                            ratio in 1.07..1.65 -> {
                                val exp = parsedQuery.explicitSpeed?.toDouble()
                                if (exp != null && abs(ratio - exp) <= 0.08) 150 else 125
                            }
                            ratio in 0.96..1.07 -> 25
                            else -> -50
                        }
                        -1 -> when {
                            ratio in 0.60..0.94 -> 130
                            ratio in 0.94..1.05 -> 25
                            else -> -50
                        }
                        else -> when {
                            diffSec <= 2.5 -> 150
                            diffSec <= 6.0 -> 105
                            diffSec <= 15.0 -> 50
                            ratio in 1.08..1.65 -> 30
                            ratio in 0.62..0.92 -> 20
                            else -> -45
                        }
                    }
                }
                return score
            }

            for (url in lrcUrls) {
                try {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "VibeMusic/4.7")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val arr = JSONArray(resp.body?.string() ?: "[]")
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val candArtist = obj.optString("artistName", "")
                            val candName = obj.optString("trackName", "")
                            val candDurSec = obj.optDouble("duration", -1.0)
                            val candDurMs = if (candDurSec > 10.0) (candDurSec * 1000.0).toLong() else 0L
                            val baseScore = scoreCandidate(candArtist, candName, candDurMs)
                            if (baseScore <= -500) continue

                            val synced = obj.optString("syncedLyrics", "")
                            if (synced.isNotBlank()) {
                                val parsed = parseLrcWithWordTiming(synced, if (candDurMs > 0) candDurMs else durationMs)
                                if (parsed.isNotEmpty()) {
                                    val score = baseScore + parsed.size.coerceAtMost(50)
                                    if (score > bestScore) {
                                        bestScore = score
                                        val lastT = parsed.lastOrNull()?.timeMs ?: 0L
                                        val speed = estimateSpeedForDuration(
                                            actualDurationMs = durationMs,
                                            originalDurationMs = candDurMs,
                                            tempoMode = parsedQuery.tempoMode,
                                            explicitSpeed = parsedQuery.explicitSpeed,
                                            lastLyricTimeMs = lastT
                                        )
                                        bestResult = LyricsLoadResult(
                                            lines = parsed,
                                            detectedSpeed = speed,
                                            originalDurationMs = candDurMs,
                                            tempoMode = parsedQuery.tempoMode,
                                            explicitSpeed = parsedQuery.explicitSpeed
                                        )
                                    }
                                }
                            } else {
                                val plain = obj.optString("plainLyrics", "")
                                if (plain.isNotBlank() && baseScore > bestPlainScore) {
                                    val lines = plain.lines().filter { it.isNotBlank() }.map { LyricLine(-1L, it.trim()) }
                                    if (lines.isNotEmpty()) {
                                        bestPlainScore = baseScore
                                        bestPlainLines = lines
                                    }
                                }
                            }
                        }
                    }
                    if (bestResult != null && bestScore >= 210) break
                } catch (_: Throwable) {
                }
            }

            // 3. Secondary synced lyrics fallback: NetEase Cloud Music (.lrc catalog)
            if (bestResult == null || bestScore < 130) {
                val netEaseRes = fetchFromNetEase(
                    parsedQuery = parsedQuery,
                    actualDurationMs = durationMs,
                    scoreFn = ::scoreCandidate
                )
                if (netEaseRes != null) {
                    val hasSynced = netEaseRes.lines.firstOrNull()?.timeMs?.let { it >= 0L } == true
                    if (hasSynced && bestResult == null) {
                        bestResult = netEaseRes
                    } else if (!hasSynced && bestPlainLines == null) {
                        bestPlainLines = netEaseRes.lines
                    }
                }
            }

            // 4. Plain text fallbacks (Genius + Lyrics.ovh) when no synced LRC was found
            if (bestResult == null && bestPlainLines == null) {
                bestPlainLines = fetchFromGenius(parsedQuery)
            }
            if (bestResult == null && bestPlainLines == null && cleanArtist.isNotBlank()) {
                bestPlainLines = fetchFromLyricsOvh(cleanArtist, cleanTitle)
            }

            val chosen = bestResult ?: LyricsLoadResult(
                lines = bestPlainLines ?: emptyList(),
                detectedSpeed = if (parsedQuery.tempoMode > 0) (parsedQuery.explicitSpeed ?: 1.25f)
                else if (parsedQuery.tempoMode < 0) (parsedQuery.explicitSpeed ?: 0.85f)
                else 1.0f,
                originalDurationMs = 0L,
                tempoMode = parsedQuery.tempoMode,
                explicitSpeed = parsedQuery.explicitSpeed
            )
            if (chosen.lines.isNotEmpty()) saveCachedResult(cacheKey, chosen)
            chosen
        }

    private suspend fun fetchFromNetEase(
        parsedQuery: ParsedTrackQuery,
        actualDurationMs: Long,
        scoreFn: (String, String, Long) -> Int
    ): LyricsLoadResult? = withTimeoutOrNull(4500L) {
        try {
            val queries = listOfNotNull(
                "${parsedQuery.cleanArtist} ${parsedQuery.cleanTitle}".trim().takeIf { it.isNotBlank() },
                parsedQuery.cleanTitle.takeIf { it.isNotBlank() }
            ).distinct()
            val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

            for (q in queries) {
                val enc = URLEncoder.encode(q, "UTF-8")
                val searchReq = Request.Builder()
                    .url("https://music.163.com/api/search/get/web?s=$enc&type=1&offset=0&limit=5")
                    .header("User-Agent", ua)
                    .header("Referer", "https://music.163.com/")
                    .build()
                val songsArr = client.newCall(searchReq).execute().use { resp ->
                    if (!resp.isSuccessful) null
                    else JSONObject(resp.body?.string() ?: "{}").optJSONObject("result")?.optJSONArray("songs")
                } ?: continue

                val ranked = (0 until songsArr.length()).mapNotNull { i ->
                    val s = songsArr.optJSONObject(i) ?: return@mapNotNull null
                    val id = s.optLong("id", 0L)
                    if (id <= 0L) return@mapNotNull null
                    val name = s.optString("name", "")
                    val artistsArr = s.optJSONArray("artists")
                    val artStr = if (artistsArr != null) {
                        (0 until artistsArr.length()).mapNotNull { j -> artistsArr.optJSONObject(j)?.optString("name") }.joinToString(", ")
                    } else ""
                    val durMs = s.optLong("duration", 0L)
                    val sc = scoreFn(artStr, name, durMs)
                    if (sc < 45) null else Triple(id, durMs, sc)
                }.sortedByDescending { it.third }

                for ((songId, durMs, _) in ranked.take(2)) {
                    val lrcReq = Request.Builder()
                        .url("https://music.163.com/api/song/lyric?id=$songId&lv=1&tv=-1")
                        .header("User-Agent", ua)
                        .header("Referer", "https://music.163.com/")
                        .build()
                    val rawLrc = client.newCall(lrcReq).execute().use { resp ->
                        if (!resp.isSuccessful) ""
                        else JSONObject(resp.body?.string() ?: "{}").optJSONObject("lrc")?.optString("lyric", "").orEmpty()
                    }
                    if (rawLrc.isBlank()) continue
                    val parsed = parseLrcWithWordTiming(rawLrc, if (durMs > 0) durMs else actualDurationMs)
                    if (parsed.isNotEmpty()) {
                        val lastT = parsed.lastOrNull()?.timeMs ?: 0L
                        val speed = estimateSpeedForDuration(
                            actualDurationMs = actualDurationMs,
                            originalDurationMs = durMs,
                            tempoMode = parsedQuery.tempoMode,
                            explicitSpeed = parsedQuery.explicitSpeed,
                            lastLyricTimeMs = lastT
                        )
                        return@withTimeoutOrNull LyricsLoadResult(
                            lines = parsed,
                            detectedSpeed = speed,
                            originalDurationMs = durMs,
                            tempoMode = parsedQuery.tempoMode,
                            explicitSpeed = parsedQuery.explicitSpeed
                        )
                    }
                    val plainLines = rawLrc.lines()
                        .map { it.replace(timeTagRegex, "").trim() }
                        .filter { it.isNotBlank() && !it.startsWith("[") }
                        .map { LyricLine(-1L, it) }
                    if (plainLines.size >= 4) {
                        return@withTimeoutOrNull LyricsLoadResult(lines = plainLines)
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun fetchFromGenius(parsedQuery: ParsedTrackQuery): List<LyricLine>? = withTimeoutOrNull(4800L) {
        try {
            val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            val queryStr = "${parsedQuery.cleanArtist} ${parsedQuery.cleanTitle}".trim()
            if (queryStr.isBlank()) return@withTimeoutOrNull null
            val enc = URLEncoder.encode(queryStr, "UTF-8")
            val searchReq = Request.Builder()
                .url("https://genius.com/api/search/multi?q=$enc")
                .header("User-Agent", ua)
                .build()
            val body = client.newCall(searchReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withTimeoutOrNull null
                resp.body?.string() ?: return@withTimeoutOrNull null
            }
            val sections = JSONObject(body).optJSONObject("response")?.optJSONArray("sections") ?: return@withTimeoutOrNull null
            val normTargetTitle = normalizeMatch(parsedQuery.cleanTitle)
            val targetTitleTokens = tokenizeMatch(parsedQuery.cleanTitle)

            var bestSongUrl: String? = null
            var bestScore = 0
            for (sIdx in 0 until sections.length()) {
                val sec = sections.optJSONObject(sIdx) ?: continue
                if (sec.optString("type") != "song") continue
                val hits = sec.optJSONArray("hits") ?: continue
                for (hIdx in 0 until hits.length()) {
                    val res = hits.optJSONObject(hIdx)?.optJSONObject("result") ?: continue
                    val songUrl = res.optString("url", "")
                    if (!songUrl.startsWith("https://genius.com/")) continue
                    val songTitle = res.optString("title", "")
                    val artistNames = res.optString("artist_names", "")
                    val normCandTitle = normalizeMatch(songTitle)
                    val candTokens = tokenizeMatch(songTitle)
                    val overlap = if (targetTitleTokens.isEmpty()) 0.0 else {
                        targetTitleTokens.count { t -> candTokens.any { it == t || it.contains(t) } }.toDouble() / targetTitleTokens.size
                    }
                    if (overlap < 0.45 && !normCandTitle.contains(normTargetTitle)) continue
                    var sc = (overlap * 60).toInt()
                    if (normCandTitle == normTargetTitle) sc += 50
                    if (parsedQuery.allArtists.any { a -> normalizeMatch(artistNames).contains(normalizeMatch(a)) }) sc += 60
                    if (sc > bestScore) {
                        bestScore = sc
                        bestSongUrl = songUrl
                    }
                }
            }
            val targetUrl = bestSongUrl ?: return@withTimeoutOrNull null
            val html = client.newCall(Request.Builder().url(targetUrl).header("User-Agent", ua).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@withTimeoutOrNull null
                resp.body?.string() ?: return@withTimeoutOrNull null
            }
            val containerRegex = Regex("""<div[^>]*data-lyrics-container="true"[^>]*>([\s\S]*?)</div>""")
            val chunks = containerRegex.findAll(html).map { m ->
                val withBreaks = m.groupValues[1]
                    .replace(Regex("""(?i)<br\s*/?>"""), "\n")
                    .replace(Regex("""<[^>]+>"""), "")
                Html.fromHtml(withBreaks, Html.FROM_HTML_MODE_LEGACY).toString()
            }.toList()
            val lines = chunks.joinToString("\n")
                .lines()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("See ") && !it.contains("Embed", ignoreCase = true) }
                .map { LyricLine(-1L, it) }
            lines.takeIf { it.size >= 3 }
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun fetchFromLyricsOvh(artist: String, title: String): List<LyricLine>? = withTimeoutOrNull(3500L) {
        try {
            val a = URLEncoder.encode(artist, "UTF-8").replace("+", "%20")
            val t = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
            val req = Request.Builder()
                .url("https://api.lyrics.ovh/v1/$a/$t")
                .header("User-Agent", "VibeMusic/4.7")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withTimeoutOrNull null
                val raw = JSONObject(resp.body?.string() ?: "{}").optString("lyrics", "")
                val lines = raw.lines().map { it.trim() }.filter { it.isNotBlank() }.map { LyricLine(-1L, it) }
                lines.takeIf { it.size >= 3 }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseFracMs(rawFrac: String): Long {
        if (rawFrac.isEmpty()) return 0L
        val v = rawFrac.toLongOrNull() ?: return 0L
        return when (rawFrac.length) {
            1 -> v * 100L
            2 -> v * 10L
            else -> v
        }
    }

    private fun parseLrcWithWordTiming(lrc: String, refDurationMs: Long): List<LyricLine> {
        var globalOffsetMs = 0L
        val rawEntries = mutableListOf<Pair<Long, String>>()

        for (rawLine in lrc.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            offsetRegex.find(trimmed)?.let { off ->
                globalOffsetMs = off.groupValues[1].toLongOrNull() ?: 0L
                return@let
            }
            val tags = timeTagRegex.findAll(trimmed).toList()
            if (tags.isEmpty()) continue
            val contentStart = tags.last().range.last + 1
            val rawText = trimmed.substring(contentStart).trim()
            val cleanText = rawText.replace(wordTagRegex, "$4").replace(Regex("\\s+"), " ").trim()
            if (cleanText.isEmpty()) continue

            for (t in tags) {
                val min = t.groupValues[1].toLongOrNull() ?: 0L
                val sec = t.groupValues[2].toLongOrNull() ?: 0L
                val ms = parseFracMs(t.groupValues[3])
                val timeMs = ((min * 60L + sec) * 1000L + ms - globalOffsetMs).coerceAtLeast(0L)
                rawEntries.add(timeMs to rawText)
            }
        }

        val sorted = rawEntries.sortedBy { it.first }
        if (sorted.isEmpty()) return emptyList()

        return sorted.mapIndexed { idx, (startMs, rawText) ->
            val nextStart = sorted.getOrNull(idx + 1)?.first?.takeIf { it > startMs }
                ?: if (refDurationMs > startMs) refDurationMs else (startMs + 3400L)
            val gapMs = (nextStart - startMs).coerceAtLeast(450L)

            val enhancedMatches = wordTagRegex.findAll(rawText).toList()
            val cleanText = rawText.replace(wordTagRegex, "$4").replace(Regex("\\s+"), " ").trim()
            if (enhancedMatches.isNotEmpty()) {
                val words = enhancedMatches.mapNotNull { wm ->
                    val wText = wm.groupValues[4].trim()
                    if (wText.isEmpty()) return@mapNotNull null
                    val wMin = wm.groupValues[1].toLongOrNull() ?: 0L
                    val wSec = wm.groupValues[2].toLongOrNull() ?: 0L
                    val wMs = parseFracMs(wm.groupValues[3])
                    val absMs = ((wMin * 60L + wSec) * 1000L + wMs - globalOffsetMs).coerceAtLeast(startMs)
                    LyricWord(absMs, wText)
                }
                if (words.isNotEmpty()) {
                    val estEnd = (words.last().startMs + 420L).coerceAtMost(nextStart)
                    return@mapIndexed LyricLine(startMs, cleanText, words, estEnd)
                }
            }

            val tokens = cleanText.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) {
                LyricLine(startMs, cleanText, emptyList(), startMs + gapMs.coerceAtMost(3000L))
            } else {
                val weights = tokens.map { wordSpeechWeight(it) }
                val totalSyllables = tokens.sumOf { countSyllables(it) }.coerceAtLeast(tokens.size)
                val maxNaturalSingMs = (totalSyllables * 290L + tokens.size * 70L + 220L).coerceAtLeast(650L)
                val singWindowMs = minOf(gapMs, maxNaturalSingMs)
                val totalWeight = weights.sum().coerceAtLeast(1f)
                var accWeight = 0f
                val words = tokens.mapIndexed { wIdx, token ->
                    val wStart = startMs + ((accWeight / totalWeight) * singWindowMs).toLong()
                    accWeight += weights[wIdx]
                    LyricWord(wStart, token)
                }
                LyricLine(startMs, cleanText, words, startMs + singWindowMs)
            }
        }
    }

    private fun countSyllables(word: String): Int {
        var count = 0
        for (ch in word.lowercase()) {
            if (ch in vowels) count++
        }
        return count.coerceAtLeast(1)
    }

    private fun wordSpeechWeight(word: String): Float {
        val syl = countSyllables(word)
        val alphaLen = word.count { it.isLetterOrDigit() }.coerceAtLeast(1)
        val punctPause = when {
            word.endsWith(".") || word.endsWith("!") || word.endsWith("?") -> 0.9f
            word.endsWith(",") || word.endsWith(";") || word == "-" || word == "—" -> 0.55f
            else -> 0f
        }
        return syl * 1.15f + alphaLen * 0.14f + 0.35f + punctPause
    }

    private fun loadCachedResult(key: String): LyricsLoadResult? {
        val raw = prefs.getString(key, null) ?: return null
        return try {
            val root = JSONObject(raw)
            val arr = root.getJSONArray("lines")
            val lines = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val wArr = o.optJSONArray("w")
                val words = if (wArr != null) {
                    (0 until wArr.length()).map { j ->
                        val wo = wArr.getJSONObject(j)
                        LyricWord(wo.getLong("t"), wo.getString("s"))
                    }
                } else emptyList()
                LyricLine(
                    timeMs = o.getLong("t"),
                    text = o.getString("s"),
                    words = words,
                    endMs = o.optLong("e", -1L)
                )
            }
            if (lines.isEmpty()) return null
            LyricsLoadResult(
                lines = lines,
                detectedSpeed = root.optDouble("speed", 1.0).toFloat(),
                originalDurationMs = root.optLong("origDurMs", 0L),
                tempoMode = root.optInt("tempoMode", 0)
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun saveCachedResult(key: String, result: LyricsLoadResult) {
        val arr = JSONArray()
        result.lines.forEach { l ->
            val wArr = JSONArray()
            l.words.forEach { w -> wArr.put(JSONObject().put("t", w.startMs).put("s", w.text)) }
            arr.put(
                JSONObject()
                    .put("t", l.timeMs)
                    .put("s", l.text)
                    .put("e", l.endMs)
                    .put("w", wArr)
            )
        }
        val root = JSONObject()
            .put("speed", result.detectedSpeed.toDouble())
            .put("origDurMs", result.originalDurationMs)
            .put("tempoMode", result.tempoMode)
            .put("lines", arr)
        prefs.edit().putString(key, root.toString()).apply()
    }
}
