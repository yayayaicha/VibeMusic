package com.violetmusic.app.data

import com.violetmusic.app.model.RecommendationFeed
import com.violetmusic.app.model.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.ln

class RecommendationEngine(
    private val repo: MusicRepository,
    private val store: ProfileAndPlaylistStore
) {
    suspend fun buildPersonalRecommendations(): RecommendationFeed = coroutineScope {
        if (!repo.isNetworkAvailable()) {
            val offline = (store.getDownloadedTracks() + repo.loadLocalTracks()).distinctBy { it.id }
            return@coroutineScope RecommendationFeed(
                tracks = offline,
                reasonText = if (offline.isNotEmpty()) {
                    "Офлайн-волна • ${offline.size} скачанных и локальных треков"
                } else {
                    "Нет интернета • Скачай треки для прослушивания офлайн"
                }
            )
        }

        val seeds = store.getTopSeedTracks()
        val artistWeights = store.getArtistWeights()
        val genreWeights = store.getGenreWeights()
        val tokenWeights = store.getTokenWeights()
        val heardIds = store.getHeardIds()
        val skippedIds = store.getSkippedIds()
        val favIds = store.getFavorites().map { it.id }.toSet()

        if (seeds.isEmpty() && artistWeights.isEmpty()) {
            val starterQueries = listOf("Dark Phonk", "Synthwave Electronic", "Melodic Rap", "Deep House", "Russian Rap")
            val batches = starterQueries.map { q -> async { repo.searchSoundCloudTracks(q, limit = 14) } }.awaitAll()
            val merged = batches.flatten().distinctBy { it.id }.shuffled().take(36)
            return@coroutineScope RecommendationFeed(
                tracks = merged,
                reasonText = "Стартовая волна • Лайкни или послушай пару треков для точной настройки"
            )
        }

        val numericSeedIds = mutableListOf<Long>()
        val searchSeeds = mutableListOf<Track>()

        for (s in seeds.take(7)) {
            if (s.id.startsWith("sc_")) {
                s.id.removePrefix("sc_").toLongOrNull()?.let { numericSeedIds.add(it) }
            } else {
                searchSeeds.add(s)
            }
        }

        if (numericSeedIds.size < 5 && searchSeeds.isNotEmpty()) {
            val resolvedIds = searchSeeds.take(3).map { s ->
                async {
                    val q = if (s.artist.equals("Spotify", true)) s.title else "${s.artist} ${s.title}"
                    repo.searchSoundCloudTracks(q, limit = 3).firstOrNull()?.id
                        ?.removePrefix("sc_")
                        ?.toLongOrNull()
                }
            }.awaitAll().filterNotNull()
            numericSeedIds.addAll(resolvedIds)
        }

        val relatedDeferred = numericSeedIds.distinct().take(5).map { scId ->
            async { repo.fetchRelatedTracks(scId, limit = 20) }
        }

        val topArtists = artistWeights.entries
            .filter { it.value > 0.5 }
            .sortedByDescending { it.value }
            .map { it.key }
            .take(4)
        val topGenres = genreWeights.entries
            .filter { it.value > 0.5 }
            .sortedByDescending { it.value }
            .map { it.key }
            .take(3)
        val topTokens = tokenWeights.entries
            .filter { it.value > 0.5 }
            .sortedByDescending { it.value }
            .map { it.key }
            .take(2)

        val discoveryQueries = buildList {
            topArtists.take(3).forEach { add(it) }
            topGenres.take(2).forEach { add(it) }
            if (topArtists.isNotEmpty() && topTokens.isNotEmpty()) add("${topArtists.first()} ${topTokens.first()}")
        }.distinct().take(5)

        val queryDeferred = discoveryQueries.map { q ->
            async { repo.searchSoundCloudTracks(q, limit = 15) }
        }

        val candidates = (relatedDeferred.awaitAll().flatten() + queryDeferred.awaitAll().flatten())
            .distinctBy { it.id }
            .filter { it.id !in skippedIds && it.id !in favIds }

        val scored = candidates.map { tr ->
            val artistKey = tr.artist.trim().lowercase()
            val genreKey = tr.genre.trim().lowercase()
            val titleTokens = store.extractKeywords(tr.title)

            var score = 0.0
            score += (artistWeights[artistKey] ?: 0.0) * 1.4
            if (genreKey.isNotBlank()) {
                score += (genreWeights[genreKey] ?: 0.0) * 1.1
            }
            for (tok in titleTokens) {
                score += (tokenWeights[tok] ?: 0.0) * 0.7
            }
            if (tr.popularityScore > 0) {
                score += ln(tr.popularityScore.toDouble() + 1.0) * 0.45
            }
            if (tr.id in heardIds) {
                score -= 6.5
            }
            score += Math.random() * 1.5
            tr to score
        }.sortedByDescending { it.second }

        val finalTracks = mutableListOf<Track>()
        val artistCounts = mutableMapOf<String, Int>()
        for ((tr, _) in scored) {
            val aKey = tr.artist.trim().lowercase()
            val count = artistCounts[aKey] ?: 0
            if (count < 3) {
                finalTracks.add(tr)
                artistCounts[aKey] = count + 1
            }
            if (finalTracks.size >= 40) break
        }

        if (finalTracks.isEmpty()) {
            val offline = (store.getDownloadedTracks() + repo.loadLocalTracks()).distinctBy { it.id }
            if (offline.isNotEmpty()) {
                return@coroutineScope RecommendationFeed(
                    tracks = offline,
                    reasonText = "Офлайн-волна • Доступно без интернета: ${offline.size}"
                )
            }
        }

        val reasonParts = buildList {
            if (topArtists.isNotEmpty()) addAll(topArtists.take(2).map { it.replaceFirstChar { c -> c.uppercase() } })
            if (topGenres.isNotEmpty()) add(topGenres.first().replaceFirstChar { c -> c.uppercase() })
            if (isEmpty() && seeds.isNotEmpty()) add(seeds.first().artist)
        }.distinct()

        val reason = if (reasonParts.isNotEmpty()) {
            "На основе вкуса: ${reasonParts.joinToString(", ")}"
        } else {
            "Подобрано персонально по истории прослушиваний"
        }

        RecommendationFeed(tracks = finalTracks, reasonText = reason)
    }
}
