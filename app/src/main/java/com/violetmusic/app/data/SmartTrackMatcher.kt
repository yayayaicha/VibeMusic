package com.violetmusic.app.data

import com.violetmusic.app.model.Track
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

object SmartTrackMatcher {
    private val badMarkers = listOf(
        "slowed", "reverb", "sped up", "speed up", "nightcore", "8d",
        "karaoke", "instrumental", "cover", "mashup", "remake", "bootleg",
        "bass boosted", "live", "snippet", "teaser", "acapella", "ringtone"
    )

    private val noiseRegex = Regex(
        """(\([^)]*(feat\.?|ft\.?|remaster(?:ed)?|official|audio|video|explicit|clean|deluxe|version|mono|stereo)[^)]*\)|\[[^]]*])""",
        RegexOption.IGNORE_CASE
    )

    fun cleanQuery(artist: String, title: String): String {
        val cleanTitle = title.replace(noiseRegex, " ").replace(Regex("""\s+"""), " ").trim()
        val cleanArtist = artist
            .split(",", "&", "feat.", "ft.")
            .firstOrNull()
            ?.trim()
            .orEmpty()
        return if (cleanArtist.isBlank() || cleanArtist.equals("Spotify", true) || cleanArtist.equals("Трек", true)) {
            cleanTitle
        } else {
            "$cleanArtist $cleanTitle".trim()
        }
    }

    fun rankCandidates(
        targetTitle: String,
        targetArtist: String,
        targetDurationMs: Long,
        candidates: List<Track>
    ): List<Track> {
        if (candidates.isEmpty()) return emptyList()
        val normTargetTitle = normalize(targetTitle.replace(noiseRegex, " "))
        val normTargetArtist = normalize(targetArtist)
        val targetTokens = tokenize("$normTargetTitle $normTargetArtist")
        val targetLower = "$targetTitle $targetArtist".lowercase()

        return candidates.sortedByDescending { cand ->
            val normCandTitle = normalize(cand.title)
            val normCandArtist = normalize(cand.artist)
            val candFull = "$normCandTitle $normCandArtist"
            val candTokens = tokenize(candFull)

            // 1. Token Jaccard + Recall on target tokens
            val overlap = if (targetTokens.isEmpty()) 0.0 else {
                targetTokens.count { t -> candTokens.any { it == t || it.contains(t) || t.contains(it) } }.toDouble() / targetTokens.size
            }

            // 2. Title string similarity
            val titleSim = similarity(normTargetTitle, normCandTitle)

            // 3. Artist match
            val artistMatch = if (normTargetArtist.isNotBlank() && normTargetArtist != "spotify" && normTargetArtist != "трек") {
                val firstArtist = normTargetArtist.split(" ").firstOrNull().orEmpty()
                when {
                    candFull.contains(normTargetArtist) -> 0.35
                    firstArtist.length >= 3 && candFull.contains(firstArtist) -> 0.22
                    else -> -0.15
                }
            } else 0.0

            // 4. Duration similarity
            val durScore = if (targetDurationMs > 20000L && cand.durationMs > 15000L) {
                val diffSec = abs(targetDurationMs - cand.durationMs) / 1000.0
                when {
                    diffSec <= 4.0 -> 0.35
                    diffSec <= 12.0 -> 0.18
                    diffSec <= 25.0 -> 0.0
                    diffSec > 60.0 -> -0.45
                    else -> -0.20
                }
            } else 0.0

            // 5. Penalize unwanted remixes/slowed/covers unless user asked for them
            var penalty = 0.0
            val candLower = "${cand.title} ${cand.artist}".lowercase()
            for (marker in badMarkers) {
                if (candLower.contains(marker) && !targetLower.contains(marker)) {
                    penalty += 0.40
                }
            }
            if (candLower.contains("remix") && !targetLower.contains("remix")) {
                penalty += 0.30
            }

            // 6. Popularity boost
            val popBoost = if (cand.popularityScore > 0) ln(cand.popularityScore.toDouble() + 1.0) * 0.02 else 0.0

            (overlap * 0.85) + (titleSim * 0.70) + artistMatch + durScore + popBoost - penalty
        }
    }

    private fun normalize(s: String): String = s.lowercase()
        .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    private fun tokenize(s: String): Set<String> =
        s.split(" ").filter { it.length >= 2 }.toSet()

    private fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (b.contains(a) || a.contains(b)) return 0.85
        val maxLen = max(a.length, b.length)
        val dist = levenshtein(a.take(64), b.take(64))
        return (1.0 - dist.toDouble() / maxLen).coerceIn(0.0, 1.0)
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = i - 1
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                dp[j] = if (a[i - 1] == b[j - 1]) prev else 1 + min(prev, min(dp[j], dp[j - 1]))
                prev = temp
            }
        }
        return dp[b.length]
    }
}
