package com.violetmusic.app.data

import android.content.Context
import android.text.Html
import com.violetmusic.app.model.LyricLine
import com.violetmusic.app.model.LyricWord
import com.violetmusic.app.model.LyricsLoadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    private val prefs = context.getSharedPreferences("violet_lyrics_cache_v10", Context.MODE_PRIVATE)
    private val syncPrefs = context.getSharedPreferences("violet_lyrics_sync_v2", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,4}))?]""")
    private val wordTagRegex = Regex("""<(\d{1,3}):(\d{2})(?:[.:](\d{1,4}))?>([^<]+)""")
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
    private val featParenRegex = Regex(
        """(?i)[(\[]\s*(?:feat\.?|ft\.?|featuring|with|при\s+уч\.?)\s+([^)\]]+)[)\]]"""
    )
    private val featTrailingRegex = Regex(
        """(?i)\s+(?:feat\.?|ft\.?|featuring|при\s+уч\.?)\s+([^(\[|]+)$"""
    )
    private val parenNoiseRegex = Regex(
        """(?i)[(\[][^)\]]*(?:official|audio|video|lyric|clip|remix|slowed|sped\s*-?\s*up|speed\s*-?\s*up|spedup|speedup|nightcore|daycore|reverb|bass|boosted|tiktok|pitched|ver\.|version|edit|prod\.?|spin|explicit|clean|remaster|deluxe|bonus|acoustic|live|radio|vip|спидап|ускорен|замедлен|feat\.?|ft\.?|featuring|with|при\s+уч\.?|\d(?:[.,]\d{1,2})?\s*x|x\s*\d(?:[.,]\d{1,2})?)[^)\]]*[)\]]"""
    )
    private val trailingNoiseRegex = Regex(
        """(?i)(?:\s*[-–—|/+]\s*|\s+)(?:(?:sped\s*-?\s*up|speed\s*-?\s*up|spedup|speedup|slowed|slow\s*down|reverb|nightcore|daycore|bass\s*boosted|tiktok\s*(?:ver|version|edit)?|pitched(?:\s*up)?|official\s*(?:audio|video)|lyric\s*video|explicit|clean|remastered?|spin|спидап\w*|ускорен\w*|замедлен\w*|x\s*\d(?:[.,]\d+)?|\d(?:[.,]\d+)?\s*x)(?:\s*[+|/,&]\s*|\s+|$))+$"""
    )
    private val leadingPrefixNoiseRegex = Regex(
        """(?i)^(?:nightcore|daycore|sped\s*-?\s*up|speed\s*-?\s*up|slowed(?:\s*\+\s*reverb)?)\s*[-–—:|]\s*"""
    )
    private val junkUploaderRegex = Regex(
        """(?i)(?:sped\s*-?\s*up|speed\s*-?\s*up|spedup|speedup|nightcore|slowed|reverb|songs?\s*hub|daily\s*music|lyrics?\s*channel|archive|reupload|phonk\s*house|tiktok\s*sound|user\d{4,}|unknown|^music$|^soundcloud$|^spotify$|^трек$|локальный)"""
    )
    private val creditLineRegex = Regex(
        """(?i)^(?:作词|作曲|编曲|混音|母带|制作人|lyrics\s*by|written\s*by|composed\s*by|produced\s*by|arranged\s*by)\s*[:：]"""
    )
    private val voiceTagPrefixRegex = Regex(
        """(?i)^(?:\[(v\d+|p\d+)\]|<(v\d+|p\d+)>|\((v\d+|p\d+)\)|(v\d+|p\d+)\s*[:：\-])\s*(.+)$"""
    )
    private val geniusSectionHeaderRegex = Regex(
        """(?i)^\[(купле?т|припев|предприпев|бридж|интро|аутро|постприпев|переход|партия|вступление|концовка|сэмпл|интерлюдия|verse|chorus|pre-?chorus|post-?chorus|bridge|intro|outro|hook|refrain|part|interlude|skit|solo|sampled)[^:\]]*(?:[:—–-]\s*([^\]]+))?\]$"""
    )
    private val bareBracketSectionRegex = Regex("""^\[[^\]]{2,64}\]$""")
    private val featInlineRegex = Regex("""(?i)\b(?:feat\.?|ft\.?|featuring|vs\.?|with|при\s+уч\.?)\b""")
    private val artistCollabSepRegex = Regex("""\s*(?:,|&|;|×|\s+x\s+|\s+и\s+)\s*""", RegexOption.IGNORE_CASE)

    private fun looksLikeCollabArtist(artistStr: String): Boolean {
        if (artistStr.isBlank()) return false
        val cleaned = artistStr.replace(parenNoiseRegex, " ").trim()
        if (featInlineRegex.containsMatchIn(cleaned)) return true
        val parts = cleaned.split(artistCollabSepRegex)
            .map { it.trim() }
            .filter { it.length >= 2 && !junkUploaderRegex.containsMatchIn(it) }
        return parts.distinct().size >= 2
    }

    data class ParsedTrackQuery(
        val cleanArtist: String,
        val allArtists: List<String>,
        val cleanTitle: String,
        val tempoMode: Int, // 1 = sped up, -1 = slowed, 0 = normal
        val explicitSpeed: Float?
    )

    data class CanonicalMeta(
        val artist: String,
        val title: String,
        val durationMs: Long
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

        val extractedFeats = mutableListOf<String>()
        featParenRegex.findAll(rawTitle).forEach { extractedFeats.add(it.groupValues[1]) }
        featTrailingRegex.find(rawTitle)?.let { extractedFeats.add(it.groupValues[1]) }

        var title = rawTitle
            .replace(Regex("""#\S+"""), " ")
            .replace(parenNoiseRegex, " ")
            .replace(Regex("""\[[^]]*]"""), " ")
            .replace(Regex("""【[^】]*】"""), " ")
            .replace(leadingPrefixNoiseRegex, "")
            .replace(Regex("""\s+(?:feat\.?|ft\.?|featuring|при\s+уч\.?|prod\.?\s*by)\s+.+$""", RegexOption.IGNORE_CASE), "")
            .replace(trailingNoiseRegex, "")
            .replace(Regex("""[|•~★☆♥♡⚡✨🔥💀🎧🎵🎶]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        var rawArtistClean = rawArtist
            .replace(parenNoiseRegex, " ")
            .replace(Regex("""\[[^]]*]"""), " ")
            .replace(Regex("""\s+(?:feat\.?|ft\.?|featuring|при\s+уч\.?)\s+""", RegexOption.IGNORE_CASE), ", ")
            .trim()

        // Осторожное разбиение по тире: только если первая часть похожа на исполнителя
        val splitDash = title.split(Regex("""\s*[–—]\s*|\s+-\s+"""), limit = 2)
        if (splitDash.size == 2 && splitDash[0].length in 2..48 && splitDash[1].length >= 2) {
            val candidateArtist = splitDash[0].trim()
            val normCandidate = normalizeMatch(candidateArtist)
            val normOriginal = normalizeMatch(rawArtistClean)
            // Валидация: первая часть должна совпадать с началом оригинального исполнителя
            // или оригинальный исполнитель должен содержать кандидата
            if (normOriginal.startsWith(normCandidate) || normOriginal.contains(normCandidate) ||
                normCandidate.startsWith(normOriginal)
            ) {
                rawArtistClean = candidateArtist
                title = splitDash[1].replace(trailingNoiseRegex, "").trim()
            }
        }

        val combinedArtistsRaw = (listOf(rawArtistClean) + extractedFeats).joinToString(", ")
        val allArtists = combinedArtistsRaw
            .split(Regex("""\s*(?:,|&|;|/|\+|×|feat\.?|ft\.?|при\s+уч\.?|\s+x\s+)\s*""", RegexOption.IGNORE_CASE))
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
            // Only infer unlabelled speed-up when timestamps would clearly overshoot the entire audio by >9 seconds
            ratio in 1.18..1.55 && actualDurationMs > 20000L && lastLyricTimeMs > actualDurationMs + 9000L -> {
                ratio.toFloat()
            }
            // Симметрично ловим и замедленные треки без пометки в названии:
            // исходник короче аудио, а текст в нём покрывает почти всю длину
            ratio in 0.62..0.86 &&
                originalDurationMs > 20000L &&
                lastLyricTimeMs >= originalDurationMs * 0.8 &&
                lastLyricTimeMs < actualDurationMs * 0.82 -> ratio.toFloat()
            else -> 1.0f
        }
        var speed = raw.coerceIn(0.55f, 1.80f)
        // «Ювелирная» поправка: последняя строка текста не должна уезжать за конец
        // трека (частая история у спидап-версий с обрезанным аутро и у неточных
        // длительностей в метаданных). Если расчётная скорость слишком мала,
        // поднимаем её ровно настолько, чтобы последняя строка успела прозвучать.
        if (lastLyricTimeMs > 0L && actualDurationMs > 20_000L) {
            val floor = lastLyricTimeMs.toDouble() /
                (actualDurationMs - 800L).coerceAtLeast(1L).toDouble()
            if (floor > speed && floor <= 1.80) speed = floor.toFloat()
        }
        // Для авто-скорости держим тысячную точность: округление до сотых
        // давало до ~секунды дрейфа к концу длинного трека
        return (speed * 1000f).roundToInt() / 1000f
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
                        val durSec = (durationMs + 500L) / 1000L // округление вверх, а не truncation
                        val getReq = Request.Builder()
                            .url("https://lrclib.net/api/get?artist_name=$encA&track_name=$encT&duration=$durSec")
                            .header("User-Agent", "VibeMusic/4.8")
                            .build()
                        var fastPlainHint = ""
                        var fastArtistHint = ""
                        val fastHit = client.newCall(getReq).execute().use { resp ->
                            if (!resp.isSuccessful) null
                            else {
                                val obj = JSONObject(resp.body?.string() ?: "{}")
                                val synced = obj.optString("syncedLyrics", "")
                                fastPlainHint = obj.optString("plainLyrics", "")
                                fastArtistHint = obj.optString("artistName", "")
                                if (synced.isNotBlank()) {
                                    val candDurMs = (obj.optDouble("duration", -1.0) * 1000.0).toLong().coerceAtLeast(0L)
                                    val parsed = parseLrcWithWordTiming(synced, if (candDurMs > 0) candDurMs else durationMs)
                                    if (isValidSyncedLrc(parsed, candDurMs)) {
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
                            val isDuetFast = parsedQuery.allArtists.size >= 2 ||
                                featInlineRegex.containsMatchIn(title) ||
                                looksLikeCollabArtist(artist) ||
                                looksLikeCollabArtist(fastArtistHint)
                            var finalFast = fastHit
                            if (isDuetFast && fastHit.lines.none { it.speakerSide == 1 }) {
                                val attributed = enrichDuetSidesFromGenius(fastHit.lines, parsedQuery, null)
                                if (attributed != null) finalFast = fastHit.copy(lines = attributed)
                            }
                            saveCachedResult(cacheKey, finalFast)
                            return@withContext finalFast
                        }
                    } catch (_: Throwable) {
                    }
                }
            }

            fun scoreCandidate(
                candArtist: String,
                candName: String,
                candDurMs: Long,
                overrideArtists: List<String> = parsedQuery.allArtists,
                overrideTitle: String = cleanTitle
            ): Int {
                val cleanCandTitleRaw = candName.split(Regex("""\s+[–—-]\s+"""), limit = 2).let {
                    if (it.size == 2 && it[1].length >= 2) it[1] else candName
                }
                val candNameNorm = normalizeMatch(cleanCandTitleRaw)
                val fullCandNorm = normalizeMatch(candName)
                val queryTitleNorm = normalizeMatch(overrideTitle)
                val queryTokens = tokenizeMatch(overrideTitle)
                val candTitleTokens = tokenizeMatch(cleanCandTitleRaw)
                val titleOverlap = if (queryTokens.isEmpty()) 1.0 else {
                    queryTokens.count { t -> candTitleTokens.any { it == t || it.contains(t) || t.contains(it) } }.toDouble() / queryTokens.size
                }
                val candArtNorm = normalizeMatch(candArtist)
                val candArtTokens = tokenizeMatch(candArtist)
                val overrideArtTokens = overrideArtists.flatMap { tokenizeMatch(it) }.toSet()
                val artistMatchesAny = overrideArtists.any { a ->
                    val na = normalizeMatch(a)
                    na.length >= 2 && (candArtNorm.contains(na) || na.contains(candArtNorm) || fullCandNorm.contains(na))
                } || (overrideArtTokens.isNotEmpty() && overrideArtTokens.any { at -> candArtTokens.any { it == at || it.contains(at) } })

                if (overrideArtists.isNotEmpty() && candArtNorm.isNotBlank() && !artistMatchesAny) {
                    return -999
                }

                if (titleOverlap < 0.55 && !candNameNorm.contains(queryTitleNorm) && !queryTitleNorm.contains(candNameNorm)) {
                    if (!artistMatchesAny || titleOverlap < 0.30) return -999
                }
                if (overrideArtists.isEmpty() && queryTokens.size >= 2 && titleOverlap < 0.65) {
                    return -999
                }

                var score = 0
                if (queryTitleNorm.isNotBlank() && candNameNorm == queryTitleNorm) score += 75
                else if (queryTitleNorm.isNotBlank() && (candNameNorm.contains(queryTitleNorm) || queryTitleNorm.contains(candNameNorm))) score += 45
                score += (titleOverlap * 45).toInt()

                if (artistMatchesAny) score += 80
                else if (overrideArtists.isNotEmpty()) return -999

                if (candArtNorm.isNotBlank() && junkUploaderRegex.containsMatchIn(candArtist)) score -= 35

                if (durationMs > 15000L && candDurMs > 15000L) {
                    val ratio = candDurMs.toDouble() / durationMs.toDouble()
                    val diffSec = abs(candDurMs - durationMs) / 1000.0
                    score += when (parsedQuery.tempoMode) {
                        1 -> when {
                            ratio in 1.07..1.65 -> {
                                val exp = parsedQuery.explicitSpeed?.toDouble()
                                if (exp != null && abs(ratio - exp) <= 0.08) 170 else 140
                            }
                            ratio in 0.96..1.07 -> 25
                            else -> -70
                        }
                        -1 -> when {
                            ratio in 0.60..0.94 -> 150
                            ratio in 0.94..1.05 -> 25
                            else -> -70
                        }
                        else -> when {
                            diffSec <= 2.5 -> 210
                            diffSec <= 5.0 -> 150
                            diffSec <= 12.0 -> 60
                            diffSec <= 20.0 -> 5
                            else -> -120
                        }
                    }
                }
                return score
            }

            var bestResult: LyricsLoadResult? = null
            var bestScore = Int.MIN_VALUE
            var bestPlainHint = ""
            var bestCandArtistHint = ""
            var bestPlainLines: List<LyricLine>? = null
            var bestPlainScore = Int.MIN_VALUE

            fun queryLrclibUrls(urls: List<String>, overrideArtists: List<String>, overrideTitle: String) {
                for (url in urls.distinct()) {
                    try {
                        val req = Request.Builder().url(url).header("User-Agent", "VibeMusic/4.8").build()
                        client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@use
                            val arr = JSONArray(resp.body?.string() ?: "[]")
                            for (i in 0 until arr.length()) {
                                val obj = arr.optJSONObject(i) ?: continue
                                val candArtist = obj.optString("artistName", "")
                                val candName = obj.optString("trackName", "")
                                val candDurSec = obj.optDouble("duration", -1.0)
                                val candDurMs = if (candDurSec > 10.0) (candDurSec * 1000.0).toLong() else 0L
                                val baseScore = scoreCandidate(candArtist, candName, candDurMs, overrideArtists, overrideTitle)
                                if (baseScore <= -500) continue

                                val synced = obj.optString("syncedLyrics", "")
                                val plain = obj.optString("plainLyrics", "")
                                if (synced.isNotBlank()) {
                                    val parsed = parseLrcWithWordTiming(synced, if (candDurMs > 0) candDurMs else durationMs)
                                    if (isValidSyncedLrc(parsed, candDurMs)) {
                                        val score = baseScore + parsed.size.coerceAtMost(45)
                                        if (score > bestScore) {
                                            bestScore = score
                                            bestPlainHint = plain
                                            bestCandArtistHint = candArtist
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
                                    if (plain.isNotBlank() && baseScore > bestPlainScore) {
                                        val lines = parsePlainLinesWithSpeakers(plain.lines(), parsedQuery.allArtists)
                                            .map { (txt, side) -> LyricLine(-1L, txt, speakerSide = side) }
                                        if (lines.size >= 3) {
                                            bestPlainScore = baseScore
                                            bestPlainHint = plain
                                            bestCandArtistHint = candArtist
                                            bestPlainLines = lines
                                        }
                                    }
                                }
                            }
                        }
                        if (bestResult != null && bestScore >= 260) break
                    } catch (_: Throwable) {
                    }
                }
            }

            fun buildLrcUrls(artistsList: List<String>, titleStr: String): List<String> = buildList {
                val mainArt = artistsList.firstOrNull().orEmpty()
                if (mainArt.isNotBlank() && titleStr.isNotBlank()) {
                    add("https://lrclib.net/api/search?track_name=${URLEncoder.encode(titleStr, "UTF-8")}&artist_name=${URLEncoder.encode(mainArt, "UTF-8")}")
                    add("https://lrclib.net/api/search?q=${URLEncoder.encode("$mainArt $titleStr", "UTF-8")}")
                }
                for (secArtist in artistsList.drop(1).take(1)) {
                    add("https://lrclib.net/api/search?q=${URLEncoder.encode("$secArtist $titleStr", "UTF-8")}")
                }
                val noYoCombined = normalizeYo("$mainArt $titleStr").trim()
                if (noYoCombined != "$mainArt $titleStr".trim() && noYoCombined.isNotBlank()) {
                    add("https://lrclib.net/api/search?q=${URLEncoder.encode(noYoCombined, "UTF-8")}")
                }
                if (titleStr.isNotBlank()) {
                    add("https://lrclib.net/api/search?track_name=${URLEncoder.encode(titleStr, "UTF-8")}")
                    add("https://lrclib.net/api/search?q=${URLEncoder.encode(titleStr, "UTF-8")}")
                    val noYoTitle = normalizeYo(titleStr)
                    if (noYoTitle != titleStr) {
                        add("https://lrclib.net/api/search?q=${URLEncoder.encode(noYoTitle, "UTF-8")}")
                    }
                    val ultraShort = titleStr.substringBefore("(").substringBefore("-").substringBefore("/").trim()
                    if (ultraShort.length >= 2 && ultraShort != titleStr) {
                        add("https://lrclib.net/api/search?q=${URLEncoder.encode(ultraShort, "UTF-8")}")
                    }
                }
            }

            // 2. Direct LRCLIB search
            queryLrclibUrls(buildLrcUrls(parsedQuery.allArtists, cleanTitle), parsedQuery.allArtists, cleanTitle)

            // 3. Canonical studio metadata enrichment via Deezer / iTunes if miss or weak match
            var canonicalMeta: CanonicalMeta? = null
            if (bestResult == null || bestScore < 130) {
                canonicalMeta = resolveCanonicalViaCatalog(cleanArtist, cleanTitle, durationMs)
                if (canonicalMeta != null) {
                    val canonParsed = parseTrackQuery(canonicalMeta.title, canonicalMeta.artist)
                    val canonArtists = (canonParsed.allArtists + parsedQuery.allArtists).distinct()
                    val canonTitle = canonParsed.cleanTitle.ifBlank { canonicalMeta.title }
                    if (canonTitle.lowercase() != cleanTitle.lowercase() || canonArtists != parsedQuery.allArtists) {
                        queryLrclibUrls(buildLrcUrls(canonArtists, canonTitle), canonArtists, canonTitle)
                    }
                }
            }

            // 4. Plain-text fallback: Genius (полные оригинальные тексты) и Lyrics.ovh
            //    опрашиваются параллельно — берётся самый полный вариант. Повторяем,
            //    если plain-текст от LRCLIB явно обрезан для такой длительности трека.
            val expectedPlainLines = when {
                durationMs > 300000L -> 24
                durationMs > 180000L -> 14
                durationMs > 120000L -> 10
                else -> 6
            }
            val existingPlain = bestPlainLines
            val plainLooksTruncated = existingPlain != null &&
                durationMs > 120000L &&
                existingPlain.size * 2 < expectedPlainLines
            if (bestResult == null && (bestPlainLines == null || plainLooksTruncated)) {
                val artCand = canonicalMeta?.artist?.takeIf { it.isNotBlank() } ?: cleanArtist
                val titleCand = canonicalMeta?.title?.takeIf { it.isNotBlank() } ?: cleanTitle
                val (geniusLines, ovhLines) = coroutineScope {
                    val geniusDeferred = async {
                        if (artCand.isNotBlank() || titleCand.isNotBlank()) {
                            fetchFromGenius(parsedQuery, canonicalMeta)
                        } else null
                    }
                    val ovhDeferred = async {
                        var r: List<LyricLine>? = null
                        if (artCand.isNotBlank()) {
                            r = fetchFromLyricsOvh(artCand, titleCand)
                        }
                        if (r == null && parsedQuery.allArtists.isNotEmpty() && parsedQuery.allArtists[0] != artCand) {
                            r = fetchFromLyricsOvh(parsedQuery.allArtists[0], cleanTitle)
                        }
                        r
                    }
                    geniusDeferred.await() to ovhDeferred.await()
                }
                val plainCandidates = listOfNotNull(bestPlainLines, geniusLines, ovhLines)
                bestPlainLines = plainCandidates.maxByOrNull { it.size }
            }

            // 6. Short-timeout NetEase fallback for synced .lrc (с ретраем)
            if (bestResult == null) {
                var netEaseRes = fetchFromNetEase(
                    parsedQuery = parsedQuery,
                    actualDurationMs = durationMs,
                    scoreFn = { ca, ct, cd -> scoreCandidate(ca, ct, cd) }
                )
                // Ретрай с +2s если первый раз не удался
                if (netEaseRes == null) {
                    netEaseRes = withTimeoutOrNull(6000L) {
                        fetchFromNetEase(
                            parsedQuery = parsedQuery,
                            actualDurationMs = durationMs,
                            scoreFn = { ca, ct, cd -> scoreCandidate(ca, ct, cd) }
                        )
                    }
                }
                if (netEaseRes != null) {
                    val hasSynced = netEaseRes.lines.firstOrNull()?.timeMs?.let { it >= 0L } == true
                    if (hasSynced) {
                        bestResult = netEaseRes
                    } else if (bestPlainLines == null) {
                        bestPlainLines = netEaseRes.lines
                    }
                }
            }

            val fallbackDur = canonicalMeta?.durationMs ?: 0L
            var chosen = bestResult ?: LyricsLoadResult(
                lines = bestPlainLines ?: emptyList(),
                detectedSpeed = if (bestPlainLines != null && fallbackDur > 15000L && durationMs > 15000L) {
                    estimateSpeedForDuration(durationMs, fallbackDur, parsedQuery.tempoMode, parsedQuery.explicitSpeed)
                } else if (parsedQuery.tempoMode > 0) (parsedQuery.explicitSpeed ?: 1.25f)
                else if (parsedQuery.tempoMode < 0) (parsedQuery.explicitSpeed ?: 0.85f)
                else 1.0f,
                originalDurationMs = fallbackDur,
                tempoMode = parsedQuery.tempoMode,
                explicitSpeed = parsedQuery.explicitSpeed
            )
            // Для дуэтов / фитов размечаем партии первого (слева) и второго (справа)
            val isDuetTrack = parsedQuery.allArtists.size >= 2 ||
                featInlineRegex.containsMatchIn(title) ||
                looksLikeCollabArtist(artist) ||
                looksLikeCollabArtist(bestCandArtistHint) ||
                (canonicalMeta != null && looksLikeCollabArtist(canonicalMeta.artist))
            if (isDuetTrack && chosen.lines.size >= 4 && chosen.lines.none { it.speakerSide == 1 }) {
                val attributed = enrichDuetSidesFromGenius(chosen.lines, parsedQuery, canonicalMeta)
                if (attributed != null) {
                    chosen = chosen.copy(lines = attributed)
                }
            }
            if (chosen.lines.isNotEmpty()) saveCachedResult(cacheKey, chosen)
            chosen
        }

    private suspend fun resolveCanonicalViaCatalog(artist: String, title: String, durationMs: Long): CanonicalMeta? =
        withTimeoutOrNull(2600L) {
            val queries = listOfNotNull(
                "$artist $title".trim().takeIf { it.isNotBlank() },
                title.takeIf { it.isNotBlank() }
            ).distinct()
            val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"

            for (q in queries) {
                try {
                    val enc = URLEncoder.encode(q, "UTF-8")
                    val dReq = Request.Builder().url("https://api.deezer.com/search?q=$enc&limit=5").header("User-Agent", ua).build()
                    client.newCall(dReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val data = JSONObject(resp.body?.string() ?: "{}").optJSONArray("data")
                            if (data != null && data.length() > 0) {
                                val targetTokens = tokenizeMatch(title)
                                var best: CanonicalMeta? = null
                                var bestSc = -999
                                for (i in 0 until data.length()) {
                                    val item = data.optJSONObject(i) ?: continue
                                    val dt = item.optString("title_short").ifBlank { item.optString("title", "") }
                                    val da = item.optJSONObject("artist")?.optString("name", "").orEmpty()
                                    val dDur = item.optLong("duration", 0L) * 1000L
                                    if (dt.isBlank() || da.isBlank()) continue
                                    val cTok = tokenizeMatch(dt)
                                    val ov = if (targetTokens.isEmpty()) 1.0 else targetTokens.count { t -> cTok.any { it.contains(t) || t.contains(it) } }.toDouble() / targetTokens.size
                                    val artMatch = artist.isBlank() || normalizeMatch(da).contains(normalizeMatch(artist)) || normalizeMatch(artist).contains(normalizeMatch(da))
                                    if (artist.isNotBlank() && !artMatch) continue
                                    if (ov < 0.50) continue
                                    var sc = (ov * 80).toInt()
                                    if (artMatch && artist.isNotBlank()) sc += 50
                                    if (durationMs > 15000L && dDur > 15000L && abs(dDur - durationMs) <= 5000L) sc += 60
                                    if (sc > bestSc) {
                                        bestSc = sc
                                        best = CanonicalMeta(da, dt, dDur)
                                    }
                                }
                                if (best != null && bestSc >= 55) return@withTimeoutOrNull best
                            }
                        }
                    }
                } catch (_: Throwable) {
                }

                try {
                    val enc = URLEncoder.encode(q, "UTF-8")
                    val iReq = Request.Builder().url("https://itunes.apple.com/search?term=$enc&entity=song&limit=4").header("User-Agent", ua).build()
                    client.newCall(iReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val resArr = JSONObject(resp.body?.string() ?: "{}").optJSONArray("results")
                            if (resArr != null) {
                                val targetTokens = tokenizeMatch(title)
                                for (i in 0 until resArr.length()) {
                                    val item = resArr.optJSONObject(i) ?: continue
                                    val itTitle = item.optString("trackName", "").orEmpty()
                                    val itArtist = item.optString("artistName", "").orEmpty()
                                    val itDur = item.optLong("trackTimeMillis", 0L)
                                    if (itTitle.isBlank() || itArtist.isBlank()) continue
                                    val artMatch = artist.isBlank() || normalizeMatch(itArtist).contains(normalizeMatch(artist)) || normalizeMatch(artist).contains(normalizeMatch(itArtist))
                                    if (!artMatch) continue
                                    val cTok = tokenizeMatch(itTitle)
                                    val ov = if (targetTokens.isEmpty()) 1.0 else targetTokens.count { t -> cTok.any { it.contains(t) || t.contains(it) } }.toDouble() / targetTokens.size
                                    if (ov >= 0.50) return@withTimeoutOrNull CanonicalMeta(itArtist, itTitle, itDur)
                                }
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            null
        }

    private fun isValidSyncedLrc(lines: List<LyricLine>, refDurMs: Long): Boolean {
        if (lines.size < 3) return false
        val zeroCount = lines.count { it.timeMs <= 0L }
        if (zeroCount > lines.size * 0.65) return false
        val distinctTimes = lines.map { it.timeMs / 100L }.distinct().size
        if (distinctTimes < 3) return false
        val lastT = lines.last().timeMs
        if (refDurMs > 30000L && lastT > refDurMs + 45000L) return false
        return true
    }

    private suspend fun fetchFromNetEase(
        parsedQuery: ParsedTrackQuery,
        actualDurationMs: Long,
        scoreFn: (String, String, Long) -> Int
    ): LyricsLoadResult? = withTimeoutOrNull(4000L) {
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
                    if (isValidSyncedLrc(parsed, durMs)) {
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
                        .filter { it.isNotBlank() && !it.startsWith("[") && !creditLineRegex.containsMatchIn(it) }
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

    private suspend fun fetchGeniusRawLines(parsedQuery: ParsedTrackQuery, canonical: CanonicalMeta?): List<String>? = withTimeoutOrNull(3200L) {
        try {
            val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            val qArt = canonical?.artist ?: parsedQuery.cleanArtist
            val qTitle = canonical?.title ?: parsedQuery.cleanTitle
            val queries = listOfNotNull(
                "$qArt $qTitle".trim().takeIf { it.isNotBlank() },
                qTitle.takeIf { it.isNotBlank() }
            ).distinct()
            val normTargetTitle = normalizeMatch(qTitle)
            val targetTitleTokens = tokenizeMatch(qTitle)

            var bestSongUrl: String? = null
            var bestScore = 0
            for (queryStr in queries) {
                val enc = URLEncoder.encode(queryStr, "UTF-8")
                val searchReq = Request.Builder()
                    .url("https://genius.com/api/search/multi?q=$enc")
                    .header("User-Agent", ua)
                    .build()
                val body = client.newCall(searchReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    resp.body?.string()
                } ?: continue
                val sections = JSONObject(body).optJSONObject("response")?.optJSONArray("sections") ?: continue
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
                        if (parsedQuery.allArtists.any { a -> normalizeMatch(artistNames).contains(normalizeMatch(a)) } ||
                            (qArt.isNotBlank() && normalizeMatch(artistNames).contains(normalizeMatch(qArt)))) sc += 60
                        if (sc > bestScore) {
                            bestScore = sc
                            bestSongUrl = songUrl
                        }
                    }
                }
                if (bestSongUrl != null) break
            }
            val targetUrl = bestSongUrl ?: return@withTimeoutOrNull null
            val html = client.newCall(
                Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", ua)
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
                    .build()
            ).execute().use { resp ->
                if (!resp.isSuccessful) return@withTimeoutOrNull null
                resp.body?.string() ?: return@withTimeoutOrNull null
            }
            val chunks = extractBalancedGeniusContainers(html)
            chunks.joinToString("\n")
                .lines()
                .map { it.trim() }
                .filter { it.isNotBlank() && !isGeniusFooterLine(it) }
                .takeIf { it.size >= 3 }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Отсекает только технические строки футера Genius («See ... on Genius»,
     * «Embed», «Contributors»), не трогая настоящие строки текста — раньше
     * фильтру `startsWith("See ")` попадала любая реальная строка, начинающаяся
     * с «See» (например, «See you later»), и текст терялся.
     */
    private fun isGeniusFooterLine(line: String): Boolean {
        if (line.length > 90) return false
        if (line.startsWith("See ") && line.contains("Genius", ignoreCase = true)) return true
        if (line.equals("Embed", ignoreCase = true)) return true
        if (line.contains("Contributors", ignoreCase = true)) return true
        return false
    }

    private suspend fun fetchFromGenius(parsedQuery: ParsedTrackQuery, canonical: CanonicalMeta?): List<LyricLine>? {
        val rawLines = fetchGeniusRawLines(parsedQuery, canonical) ?: return null
        val attributed = parsePlainLinesWithSpeakers(rawLines, parsedQuery.allArtists)
        return attributed.map { (txt, side) -> LyricLine(-1L, txt, speakerSide = side) }
            .takeIf { it.size >= 3 }
    }

    private fun extractBalancedGeniusContainers(html: String): List<String> {
        val result = mutableListOf<String>()
        val openPattern = Regex("""<div[^>]*data-lyrics-container="true"[^>]*>""")
        val divTagPattern = Regex("""<(/?)div\b[^>]*>""", RegexOption.IGNORE_CASE)
        var searchFrom = 0
        while (searchFrom < html.length) {
            val match = openPattern.find(html, searchFrom) ?: break
            var depth = 1
            var pos = match.range.last + 1
            var endPos = -1
            for (tag in divTagPattern.findAll(html, pos)) {
                if (tag.groupValues[1] == "/") {
                    depth--
                    if (depth == 0) {
                        endPos = tag.range.first
                        pos = tag.range.last + 1
                        break
                    }
                } else {
                    depth++
                }
            }
            if (endPos > match.range.last) {
                val inner = html.substring(match.range.last + 1, endPos)
                    .replace(Regex("""(?i)<br\s*/?>"""), "\n")
                    .replace(Regex("""<[^>]+>"""), "")
                result.add(Html.fromHtml(inner, Html.FROM_HTML_MODE_LEGACY).toString())
                searchFrom = pos
            } else {
                searchFrom = match.range.last + 1
            }
        }
        return result
    }

    private suspend fun fetchFromLyricsOvh(artist: String, title: String): List<LyricLine>? = withTimeoutOrNull(3200L) {
        try {
            val a = URLEncoder.encode(artist, "UTF-8").replace("+", "%20")
            val t = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
            val req = Request.Builder()
                .url("https://api.lyrics.ovh/v1/$a/$t")
                .header("User-Agent", "VibeMusic/4.8")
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

    private fun extractVoicePrefix(rawLine: String): Pair<String?, String> {
        val m = voiceTagPrefixRegex.find(rawLine) ?: return null to rawLine
        val tag = (1..4).firstNotNullOfOrNull { idx -> m.groupValues[idx].takeIf { it.isNotEmpty() } }?.lowercase()
        val rest = m.groupValues[5].trim()
        return tag to rest.ifBlank { rawLine }
    }

    private fun assignSpeakerSides(speakers: List<String?>): List<Int> {
        val validUnique = speakers.filterNotNull().map { normalizeMatch(it) }.filter { it.isNotBlank() }.distinct()
        if (validUnique.size < 2) return List(speakers.size) { 0 }

        val soloMap = mutableMapOf<String, Int>()
        var prevSide = 0
        var lastAssignedSpeaker: String? = null
        return speakers.map { rawSpeaker ->
            if (rawSpeaker.isNullOrBlank()) {
                prevSide = 0
                0
            } else {
                val isGroupChorus = rawSpeaker.contains('&') || rawSpeaker.contains('+') ||
                    rawSpeaker.contains(',') || rawSpeaker.contains('/') ||
                    rawSpeaker.equals("all", ignoreCase = true) ||
                    rawSpeaker.equals("both", ignoreCase = true) ||
                    rawSpeaker.equals("все", ignoreCase = true) ||
                    rawSpeaker.equals("хор", ignoreCase = true)
                if (isGroupChorus) {
                    prevSide = 0
                    0
                } else {
                    val norm = normalizeMatch(rawSpeaker)
                    val side = when {
                        soloMap.containsKey(norm) -> soloMap[norm]!!
                        soloMap.isEmpty() -> 0.also { soloMap[norm] = it }
                        soloMap.size == 1 -> 1.also { soloMap[norm] = it }
                        lastAssignedSpeaker != null && lastAssignedSpeaker != norm -> (1 - prevSide).also { soloMap[norm] = it }
                        else -> 0.also { soloMap[norm] = it }
                    }
                    prevSide = side
                    lastAssignedSpeaker = norm
                    side
                }
            }
        }
    }

    private fun parsePlainLinesWithSpeakers(
        rawLines: List<String>,
        knownArtists: List<String> = emptyList()
    ): List<Pair<String, Int>> {
        val sectionMemory = mutableMapOf<String, String>()
        var currentSpeaker: String? = null
        val collected = mutableListOf<Pair<String, String?>>()
        val inlinePrefixRegex = Regex("""^([A-Za-zА-Яа-яЁё0-9._\-\s]{2,26}):\s+(.{3,})$""")

        // Detect repeated inline Speaker: prefixes across the lyrics (or matches against track artists)
        val inlineCounts = mutableMapOf<String, Int>()
        rawLines.forEach { line ->
            val m = inlinePrefixRegex.find(line.trim())
            if (m != null) {
                val cand = normalizeMatch(m.groupValues[1])
                if (cand.length >= 2) inlineCounts[cand] = (inlineCounts[cand] ?: 0) + 1
            }
        }
        val normArtists = knownArtists.map { normalizeMatch(it) }.filter { it.length >= 2 }

        for (raw in rawLines) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) continue
            val secMatch = geniusSectionHeaderRegex.find(trimmed)
            if (secMatch != null) {
                val secBase = secMatch.groupValues[1].lowercase().replace(Regex("""\s*\d+$"""), "")
                val explicitSpeaker = secMatch.groupValues[2].trim()
                if (explicitSpeaker.isNotBlank()) {
                    currentSpeaker = explicitSpeaker
                    sectionMemory[secBase] = explicitSpeaker
                } else if (sectionMemory.containsKey(secBase)) {
                    currentSpeaker = sectionMemory[secBase]
                }
                continue
            }
            if (bareBracketSectionRegex.matches(trimmed)) continue

            val (vTag, afterVoice) = extractVoicePrefix(trimmed)
            if (vTag != null) {
                collected.add(afterVoice to vTag)
                continue
            }

            val inlineM = inlinePrefixRegex.find(trimmed)
            if (inlineM != null) {
                val prefixRaw = inlineM.groupValues[1].trim()
                val prefixNorm = normalizeMatch(prefixRaw)
                val isKnown = normArtists.any { it == prefixNorm || prefixNorm.contains(it) || it.contains(prefixNorm) }
                val repeats = (inlineCounts[prefixNorm] ?: 0) >= 2 && inlineCounts.size >= 2
                if (isKnown || repeats) {
                    collected.add(inlineM.groupValues[2].trim() to prefixRaw)
                    continue
                }
            }
            collected.add(trimmed to currentSpeaker)
        }

        val sides = assignSpeakerSides(collected.map { it.second })
        return collected.mapIndexed { idx, (txt, _) -> txt to sides[idx] }
    }

    private suspend fun enrichDuetSidesFromGenius(
        lines: List<LyricLine>,
        parsedQuery: ParsedTrackQuery,
        canonical: CanonicalMeta?
    ): List<LyricLine>? {
        val rawGenius = fetchGeniusRawLines(parsedQuery, canonical) ?: return null
        val genAttributed = parsePlainLinesWithSpeakers(rawGenius, parsedQuery.allArtists)
        if (genAttributed.none { it.second == 1 }) return null

        val genEntries = genAttributed.mapNotNull { (txt, side) ->
            val norm = normalizeMatch(txt)
            if (norm.length < 3) null else Triple(norm, tokenizeMatch(txt), side)
        }
        if (genEntries.isEmpty()) return null

        var cursor = 0
        val assigned = lines.map { line ->
            val lNorm = normalizeMatch(line.text)
            if (lNorm.length < 3) return@map line.speakerSide
            val lTok = tokenizeMatch(line.text)

            fun findBest(from: Int, to: Int): Pair<Int, Int>? {
                var bestIdx = -1
                var bestSc = 0
                for (gi in from until to.coerceAtMost(genEntries.size)) {
                    val (gNorm, gTok, _) = genEntries[gi]
                    val sc = when {
                        lNorm == gNorm -> 100
                        lNorm.length >= 7 && gNorm.length >= 7 && (lNorm.contains(gNorm) || gNorm.contains(lNorm)) -> 84
                        lTok.isNotEmpty() && gTok.isNotEmpty() -> {
                            val ov = lTok.count { t -> gTok.any { it == t || (t.length >= 4 && it.contains(t)) } }.toDouble() / lTok.size
                            if (ov >= 0.65) (ov * 75).toInt() else 0
                        }
                        else -> 0
                    }
                    if (sc > bestSc) {
                        bestSc = sc
                        bestIdx = gi
                        if (sc == 100) break
                    }
                }
                return if (bestIdx >= 0) bestIdx to genEntries[bestIdx].third else null
            }

            val localHit = findBest(cursor, cursor + 8)
            if (localHit != null) {
                cursor = localHit.first + 1
                localHit.second
            } else {
                -1 // unresolved -> propagate smoothly below
            }
        }.toMutableList()

        // Smooth unresolved lines and isolated 1-2 line flickers so one singer never jumps back and forth
        var carry = 0
        for (i in assigned.indices) {
            if (assigned[i] >= 0) carry = assigned[i]
            else assigned[i] = carry
        }
        if (assigned.size >= 5) {
            for (i in 1 until assigned.size - 1) {
                if (assigned[i] != assigned[i - 1] && assigned[i] != assigned[i + 1] && assigned[i - 1] == assigned[i + 1]) {
                    assigned[i] = assigned[i - 1]
                }
            }
            for (i in 1 until assigned.size - 2) {
                if (assigned[i] == assigned[i + 1] && assigned[i] != assigned[i - 1] && assigned[i - 1] == assigned[i + 2]) {
                    assigned[i] = assigned[i - 1]
                    assigned[i + 1] = assigned[i - 1]
                }
            }
        }
        if (assigned.none { it == 1 }) return null
        return lines.mapIndexed { idx, line -> line.copy(speakerSide = assigned[idx]) }
    }

    private fun parseFracMs(rawFrac: String): Long {
        if (rawFrac.isEmpty()) return 0L
        val norm = rawFrac.take(3).padEnd(3, '0')
        return norm.toLongOrNull() ?: 0L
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
            if (cleanText.isEmpty() || creditLineRegex.containsMatchIn(cleanText) || bareBracketSectionRegex.matches(cleanText)) continue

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

        // Дедупликация: несколько тегов с одинаковым временем ломают «следующий тайминг»
        val deduped = sorted.distinctBy { it.first }
        val finalEntries = if (deduped.isEmpty()) sorted else deduped

        // Extract inline voice tags (v1:, v2:, <v1>, etc.) across LRC lines
        val entryCleanAndTag = finalEntries.map { (startMs, rawText) ->
            val strippedForTag = rawText.replace(wordTagRegex, "$4").replace(Regex("\\s+"), " ").trim()
            val (tag, cleanedNoTag) = extractVoicePrefix(strippedForTag)
            Triple(startMs, if (tag != null) rawText.replaceFirst(voiceTagPrefixRegex, "$5").trim() else rawText, tag to cleanedNoTag)
        }
        val inlineSides = assignSpeakerSides(entryCleanAndTag.map { it.third.first })

        return entryCleanAndTag.mapIndexed { idx, (startMs, rawText, tagAndText) ->
            val side = inlineSides[idx]
            val nextStart = entryCleanAndTag.getOrNull(idx + 1)?.first?.takeIf { it > startMs }
                ?: if (refDurationMs > startMs) refDurationMs else (startMs + 3400L)
            val gapMs = (nextStart - startMs).coerceAtLeast(450L)

            val enhancedMatches = wordTagRegex.findAll(rawText).toList()
            val cleanText = tagAndText.second.replace(Regex("\\s+"), " ").trim()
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
                    return@mapIndexed LyricLine(startMs, cleanText, words, estEnd, speakerSide = side)
                }
            }

            val tokens = cleanText.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) {
                LyricLine(startMs, cleanText, emptyList(), startMs + gapMs.coerceAtMost(3000L), speakerSide = side)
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
                LyricLine(startMs, cleanText, words, startMs + singWindowMs, speakerSide = side)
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

    companion object {
        private const val CACHE_TTL_MS = 7 * 24 * 60 * 60 * 1000L // 7 дней
    }

    private fun loadCachedResult(key: String): LyricsLoadResult? {
        val raw = prefs.getString(key, null) ?: return null
        return try {
            val root = JSONObject(raw)
            // TTL: если кэш старше 7 дней — считаем промахом
            val savedAt = root.optLong("savedAt", 0L)
            if (savedAt > 0L && System.currentTimeMillis() - savedAt > CACHE_TTL_MS) {
                prefs.edit().remove(key).apply() // чистим просрочку
                return null
            }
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
                    endMs = o.optLong("e", -1L),
                    speakerSide = o.optInt("sp", 0)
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
                    .put("sp", l.speakerSide)
                    .put("w", wArr)
            )
        }
        val root = JSONObject()
            .put("speed", result.detectedSpeed.toDouble())
            .put("origDurMs", result.originalDurationMs)
            .put("tempoMode", result.tempoMode)
            .put("savedAt", System.currentTimeMillis())
            .put("lines", arr)

        // Ограничиваем число кэшированных текстов: SharedPreferences держит весь XML
        // в памяти, а без лимита кэш рос бесконечно на длинных сессиях
        val edit = prefs.edit().putString(key, root.toString())
        val index = try {
            JSONArray(prefs.getString("lyr_cache_index", null) ?: "[]")
        } catch (_: Throwable) {
            JSONArray()
        }
        val keys = (0 until index.length())
            .mapNotNull { index.optString(it).takeIf { k -> k.isNotBlank() } }
            .toMutableList()
        if (key !in keys) keys.add(key)
        else keys.remove(key) // move to end: не вытесняем только что записанный
        while (keys.size > 350) {
            edit.remove(keys.removeAt(0))
        }
        val newIndex = JSONArray()
        keys.forEach { newIndex.put(it) }
        edit.putString("lyr_cache_index", newIndex.toString())
        edit.apply()
    }
}
