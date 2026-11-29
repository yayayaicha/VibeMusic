package com.violetmusic.app.model

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val durationMs: Long,
    val streamUrl: String? = null,
    val sourceUrl: String? = null,
    val isLocal: Boolean = false,
    val formatInfo: String = "",
    val genre: String = "",
    val popularityScore: Long = 0L,
    val spotifyTrackId: String? = null,
    val downloadedUri: String? = null
)

data class LyricWord(
    val startMs: Long,
    val text: String
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val endMs: Long = -1L,
    val speakerSide: Int = 0 // 0 = первый исполнитель (слева), 1 = второй исполнитель (справа)
)

data class LyricsLoadResult(
    val lines: List<LyricLine>,
    val detectedSpeed: Float = 1.0f,
    val originalDurationMs: Long = 0L,
    val tempoMode: Int = 0,
    val explicitSpeed: Float? = null
)

data class EqBandState(
    val freqHz: Int,
    val label: String,
    val gainDb: Float
)

data class EqPreset(
    val id: String,
    val name: String,
    val gainsDb: List<Float>
)

data class UserProfile(
    val id: String,
    val displayName: String,
    val soundCloudUrl: String? = null,
    val avatarUrl: String? = null
)

data class UserPlaylist(
    val id: String,
    val name: String,
    val tracks: List<Track>,
    val createdAt: Long = System.currentTimeMillis()
)

data class RecommendationFeed(
    val tracks: List<Track>,
    val reasonText: String
)

data class CanvasClip(
    val videoUrl: String,
    val clipStartMs: Long = 0L,
    val clipEndMs: Long = -1L,
    val sourceLabel: String = "Клип"
)
