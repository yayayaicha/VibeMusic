package com.violetmusic.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

enum class AppColorTheme(val id: String, val label: String) {
    VIOLET("violet", "Чёрно-фиолетовая"),
    BLACK_BLUE("blue", "Чёрно-синяя"),
    ZULU("zulu", "Зулу (чёрная)");

    companion object {
        fun fromId(id: String?): AppColorTheme =
            entries.firstOrNull { it.id == id } ?: VIOLET
    }
}

@Immutable
data class VibePalette(
    val textPrimary: Color,
    val textSubdued: Color,
    val bgMain: Color,
    val bgElevated: Color,
    val bgSidebar: Color,
    val bgPlayer: Color,
    val bgCard: Color,
    val highlight: Color,
    val highlightElevated: Color,
    val accentPrimary: Color,
    val accentActive: Color,
    val accentProgress: Color,
    val accentSoft: Color,
    val progressTrack: Color,
    val errorColor: Color,
    val glassBase: Color,
    val glassBaseAlt: Color,
    val bannerBg: Color,
    val deepCardStart: Color,
    val deepCardEnd: Color,
    val dockBase: Color,
    val shimmerA: Color,
    val shimmerB: Color,
    val shimmerC: Color,
    val shimmerD: Color,
    val ambient1: Color,
    val ambient2: Color,
    val ambient3: Color
)

val VioletObsidianPalette = VibePalette(
    textPrimary = Color(0xFFF5F3FF),
    textSubdued = Color(0xFFA8A0B8),
    bgMain = Color(0xFF0B0B10),
    bgElevated = Color(0xFF14131D),
    bgSidebar = Color(0xFF07070B),
    bgPlayer = Color(0xFF06060A),
    bgCard = Color(0xFF111018),
    highlight = Color(0xFF221C30),
    highlightElevated = Color(0xFF2A223B),
    accentPrimary = Color(0xFF9D4EDD),
    accentActive = Color(0xFFB774F0),
    accentProgress = Color(0xFFA855F7),
    accentSoft = Color(0xFFC084FC),
    progressTrack = Color(0xFF262033),
    errorColor = Color(0xFFE05263),
    glassBase = Color(0xFF1A122C),
    glassBaseAlt = Color(0xFF161026),
    bannerBg = Color(0xF21B1130),
    deepCardStart = Color(0xFF2B1350),
    deepCardEnd = Color(0xFF151024),
    dockBase = Color(0xFF100C1C),
    shimmerA = Color(0xFF7C3AED),
    shimmerB = Color(0xFF9D4EDD),
    shimmerC = Color(0xFFC084FC),
    shimmerD = Color(0xFFE879F9),
    ambient1 = Color(0xFF7E22CE),
    ambient2 = Color(0xFF0E7490),
    ambient3 = Color(0xFF9333EA)
)

val BlueObsidianPalette = VibePalette(
    textPrimary = Color(0xFFF0F6FF),
    textSubdued = Color(0xFF94A3B8),
    bgMain = Color(0xFF050810),
    bgElevated = Color(0xFF0C1322),
    bgSidebar = Color(0xFF04060C),
    bgPlayer = Color(0xFF04060C),
    bgCard = Color(0xFF090F1B),
    highlight = Color(0xFF14213D),
    highlightElevated = Color(0xFF1A2A4D),
    accentPrimary = Color(0xFF2563EB),
    accentActive = Color(0xFF3B82F6),
    accentProgress = Color(0xFF0EA5E9),
    accentSoft = Color(0xFF60A5FA),
    progressTrack = Color(0xFF162033),
    errorColor = Color(0xFFE05263),
    glassBase = Color(0xFF0D172B),
    glassBaseAlt = Color(0xFF0A1222),
    bannerBg = Color(0xF20D1930),
    deepCardStart = Color(0xFF102A5C),
    deepCardEnd = Color(0xFF081020),
    dockBase = Color(0xFF070D19),
    shimmerA = Color(0xFF1D4ED8),
    shimmerB = Color(0xFF2563EB),
    shimmerC = Color(0xFF60A5FA),
    shimmerD = Color(0xFF38BDF8),
    ambient1 = Color(0xFF1D4ED8),
    ambient2 = Color(0xFF0284C7),
    ambient3 = Color(0xFF2563EB)
)

val LocalAppPalette = compositionLocalOf { VioletObsidianPalette }

// Зулу: зелёно-чёрная тема в духе Spotify — чистый чёрный фон, фирменный зелёный акцент.
val ZuluPalette = VibePalette(
    textPrimary = Color(0xFFF2FFF5),
    textSubdued = Color(0xFF93A39A),
    bgMain = Color(0xFF000000),
    bgElevated = Color(0xFF0E1510),
    bgSidebar = Color(0xFF000000),
    bgPlayer = Color(0xFF000000),
    bgCard = Color(0xFF091009),
    highlight = Color(0xFF14231A),
    highlightElevated = Color(0xFF1C3226),
    accentPrimary = Color(0xFF1DB954),
    accentActive = Color(0xFF1ED760),
    accentProgress = Color(0xFF1DB954),
    accentSoft = Color(0xFF4ADE80),
    progressTrack = Color(0xFF18251C),
    errorColor = Color(0xFFE05263),
    glassBase = Color(0xFF0E1510),
    glassBaseAlt = Color(0xFF0A120C),
    bannerBg = Color(0xF20E2416),
    deepCardStart = Color(0xFF123B22),
    deepCardEnd = Color(0xFF071008),
    dockBase = Color(0xFF050A06),
    shimmerA = Color(0xFF12833F),
    shimmerB = Color(0xFF1DB954),
    shimmerC = Color(0xFF1ED760),
    shimmerD = Color(0xFF57E389),
    ambient1 = Color(0xFF15803D),
    ambient2 = Color(0xFF065F46),
    ambient3 = Color(0xFF16A34A)
)

data class GlassThemeSettings(
    val enabled: Boolean = true,
    val transparency: Float = 0.45f,
    val blurDp: Float = 36f,
    val themeId: String = AppColorTheme.VIOLET.id
) {
    private val isBlue: Boolean get() = themeId == AppColorTheme.BLACK_BLUE.id
    private val isZulu: Boolean get() = themeId == AppColorTheme.ZULU.id

    fun cardColor(
        base: Color = if (isZulu) ZuluPalette.glassBaseAlt
        else if (isBlue) BlueObsidianPalette.glassBaseAlt
        else VioletObsidianPalette.glassBaseAlt,
        minAlpha: Float = 0.24f
    ): Color {
        if (!enabled) return base
        val alpha = (1f - transparency * 0.72f).coerceIn(minAlpha, 0.94f)
        return base.copy(alpha = alpha)
    }

    fun dockColor(): Color {
        val base = if (isZulu) ZuluPalette.dockBase
        else if (isBlue) BlueObsidianPalette.dockBase
        else VioletObsidianPalette.dockBase
        if (!enabled) return base.copy(alpha = 0.95f)
        val alpha = (1f - transparency * 0.65f).coerceIn(0.32f, 0.95f)
        return base.copy(alpha = alpha)
    }

    fun backdropArtworkAlpha(karaoke: Boolean = false): Float {
        if (!enabled && !karaoke) return 0f
        return if (karaoke) {
            (0.30f + transparency * 0.56f).coerceIn(0.28f, 0.88f)
        } else {
            (0.20f + transparency * 0.42f).coerceIn(0.16f, 0.65f)
        }
    }

    fun scrimDarkness(karaoke: Boolean = false): Float {
        if (!enabled && !karaoke) return 0.96f
        return if (karaoke) {
            (0.74f - transparency * 0.42f).coerceIn(0.26f, 0.82f)
        } else {
            (0.86f - transparency * 0.44f).coerceIn(0.34f, 0.92f)
        }
    }
}

val LocalGlassTheme = compositionLocalOf { GlassThemeSettings() }

object VioletBlackPalette {
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.textPrimary
    val TextSubdued: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.textSubdued
    val BgMain: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bgMain
    val BgElevated: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bgElevated
    val BgSidebar: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bgSidebar
    val BgPlayer: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bgPlayer
    val BgCard: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bgCard
    val Highlight: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.highlight
    val HighlightElevated: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.highlightElevated
    val AccentPurple: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.accentPrimary
    val AccentPurpleActive: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.accentActive
    val AccentProgress: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.accentProgress
    val AccentSoft: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.accentSoft
    val ProgressTrack: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.progressTrack
    val ErrorColor: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.errorColor
    val GlassBase: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.glassBase
    val BannerBg: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.bannerBg
    val DeepCardStart: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.deepCardStart
    val DeepCardEnd: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.deepCardEnd
    val ShimmerA: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.shimmerA
    val ShimmerB: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.shimmerB
    val ShimmerC: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.shimmerC
    val ShimmerD: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.shimmerD
    val Ambient1: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.ambient1
    val Ambient2: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.ambient2
    val Ambient3: Color @Composable @ReadOnlyComposable get() = LocalAppPalette.current.ambient3
}

@Composable
fun VioletMusicTheme(
    glassSettings: GlassThemeSettings = GlassThemeSettings(),
    content: @Composable () -> Unit
) {
    val palette = when (glassSettings.themeId) {
        AppColorTheme.BLACK_BLUE.id -> BlueObsidianPalette
        AppColorTheme.ZULU.id -> ZuluPalette
        else -> VioletObsidianPalette
    }
    val scheme = darkColorScheme(
        primary = palette.accentPrimary,
        onPrimary = Color.White,
        secondary = palette.accentSoft,
        onSecondary = Color.Black,
        background = palette.bgMain,
        onBackground = palette.textPrimary,
        surface = palette.bgCard,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.bgElevated,
        onSurfaceVariant = palette.textSubdued,
        error = palette.errorColor
    )
    CompositionLocalProvider(
        LocalGlassTheme provides glassSettings,
        LocalAppPalette provides palette
    ) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}
