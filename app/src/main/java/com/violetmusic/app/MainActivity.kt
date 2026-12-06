package com.violetmusic.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.violetmusic.app.model.AudioQuality
import com.violetmusic.app.model.CanvasClip
import com.violetmusic.app.model.LyricLine
import com.violetmusic.app.model.Track
import com.violetmusic.app.model.UserPlaylist
import com.violetmusic.app.ui.PlayerViewModel
import com.violetmusic.app.ui.theme.AppColorTheme
import com.violetmusic.app.ui.theme.BlueObsidianPalette
import com.violetmusic.app.ui.theme.ZuluPalette
import com.violetmusic.app.ui.theme.LocalGlassTheme
import com.violetmusic.app.ui.theme.VioletBlackPalette
import com.violetmusic.app.ui.theme.VioletMusicTheme
import com.violetmusic.app.ui.theme.VioletObsidianPalette
import com.violetmusic.app.widget.VioletCardWidgetProvider
import com.violetmusic.app.widget.VioletLyricsGlassWidgetProvider
import com.violetmusic.app.widget.VioletLyricsLargeWidgetProvider
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C as MediaC
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player as ExoPlayer
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer as ExoPlayerInstance
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.violetmusic.app.widget.VioletMiniWidgetProvider
import com.violetmusic.app.widget.VioletWaveWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    private val viewModel: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        requestHighRefreshRate()
        handleIncomingIntent(intent)
        setContent {
            val glassSettings by viewModel.glassSettings.collectAsState()
            VioletMusicTheme(glassSettings = glassSettings) {
                VioletMusicRoot(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        requestHighRefreshRate()
    }

    private fun requestHighRefreshRate() {
        try {
            val disp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return
            val activeMode = disp.mode
            val bestMode = disp.supportedModes
                .filter { it.physicalWidth == activeMode.physicalWidth && it.physicalHeight == activeMode.physicalHeight }
                .maxByOrNull { it.refreshRate }
                ?: disp.supportedModes.maxByOrNull { it.refreshRate }
            if (bestMode != null && bestMode.refreshRate >= 90f) {
                val lp = window.attributes
                lp.preferredDisplayModeId = bestMode.modeId
                lp.preferredRefreshRate = bestMode.refreshRate
                window.attributes = lp
            }
        } catch (_: Throwable) {
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        viewModel.handleWidgetLaunchIntent(intent.getStringExtra("widget_cmd"))
        if (intent.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                viewModel.playExternalAudioUri(uri)
            }
        }
    }
}

/**
 * Пары (interactionSource, modifier) для «press-scale» фидбека:
 * кнопка мягко сжимается при нажатии. Источник нужно передать в clickable,
 * а modifier — приложить к тому же элементу.
 */
@Composable
private fun rememberPressScale(): Pair<MutableInteractionSource, Modifier> {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "pressScale"
    )
    return source to Modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

private enum class AppTab {
    HOME, LIBRARY, AUDIO
}

// ── Глобальный трекер «движения» (Stage 3): live-анимации интерфейса работают
//    только во время активного жеста пользователя (свайп/скролл/драг). В покое
//    все непрерывные анимации полностью замирают — остаётся статичная
//    подсветка-блик по верхней кромке панелей (статичные градиентные бордеры). ──
private object AppMotion {
    val active = mutableStateOf(false)
    private val seq = java.util.concurrent.atomic.AtomicInteger(0)

    fun onGestureStart(): Int {
        active.value = true
        return seq.incrementAndGet()
    }

    /** Сбрасывает активность через grace-период, если не было нового жеста */
    fun scheduleIdleReset(mySeq: Int, scope: kotlinx.coroutines.CoroutineScope) {
        scope.launch {
            delay(600)
            if (seq.get() == mySeq) active.value = false
        }
    }
}

/**
 * Фаза для «живых» анимаций: крутится только пока пользователь взаимодействует
 * с интерфейсом; в покое плавно замирает на текущем значении (без рывка).
 */
@Composable
private fun rememberMotionPhase(periodMillis: Int, label: String): Float {
    val motionOn = AppMotion.active.value
    val phase = remember { Animatable(0f) }
    LaunchedEffect(motionOn, label) {
        if (motionOn) {
            phase.animateTo(
                targetValue = 6.2831855f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = periodMillis, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                )
            )
        } else {
            phase.stop()
        }
    }
    return phase.value
}

@Composable
private fun rememberIridescentPurpleBrush(phaseShift: Float = 0f): Brush {
    // Шиммер течёт только во время свайпа/жеста; в покое — статичный блик
    val flow = rememberMotionPhase(2800, "iridescentPurple")
    val t = flow + phaseShift
    val cA = VioletBlackPalette.ShimmerA
    val cB = VioletBlackPalette.ShimmerB
    val cC = VioletBlackPalette.ShimmerC
    val cD = VioletBlackPalette.ShimmerD
    val sx = 180f + 170f * cos(t)
    val sy = 40f + 60f * sin(t)
    return Brush.linearGradient(
        colors = listOf(cA, cB, cD, cC, cB, cA),
        start = Offset(sx - 260f, sy - 60f),
        end = Offset(sx + 260f, sy + 140f)
    )
}

@Composable
private fun AnimatedTrackEqBars(
    isPlaying: Boolean,
    color: Color = VioletBlackPalette.AccentSoft,
    modifier: Modifier = Modifier
) {
    // Анимация баров идёт только при активном взаимодействии; в покое — статичные бары
    val phase = rememberMotionPhase(1200, "trackEqBars")
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = modifier.height(16.dp)
    ) {
        listOf(0f, 2.1f, 4.2f).forEach { offset ->
            val frac = if (isPlaying) 0.34f + 0.66f * ((sin(phase + offset) + 1f) * 0.5f) else 0.35f
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(frac)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}

@Composable
private fun AnimatedFavoriteButton(
    trackKey: String,
    isFav: Boolean,
    onToggle: () -> Unit,
    buttonSize: Dp = 32.dp,
    iconSize: Dp = 18.dp,
    inactiveTint: Color = VioletBlackPalette.TextSubdued.copy(alpha = 0.65f)
) {
    val glass = LocalGlassTheme.current
    val isBlueTheme = glass.themeId == AppColorTheme.BLACK_BLUE.id
    val isZuluTheme = glass.themeId == AppColorTheme.ZULU.id

    var prevFav by remember(trackKey) { mutableStateOf(isFav) }
    val burstProgress = remember(trackKey) { Animatable(0f) }
    val heartScale = remember(trackKey) { Animatable(1f) }
    val heartTilt = remember(trackKey) { Animatable(0f) }

    LaunchedEffect(isFav, trackKey) {
        if (isFav && !prevFav) {
            // Newly favorited: run signature theme animation!
            prevFav = true
            burstProgress.snapTo(0f)
            heartScale.snapTo(if (isZuluTheme) 0.66f else if (isBlueTheme) 0.62f else 0.70f)
            launch {
                burstProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = if (isBlueTheme) 620 else 680, easing = FastOutSlowInEasing)
                )
            }
            launch {
                if (!isBlueTheme) {
                    // Violet: playful star-tilt wiggle
                    heartTilt.snapTo(-18f)
                    heartTilt.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.36f, stiffness = Spring.StiffnessMedium)
                    )
                } else {
                    // Blue: crisp vertical pulse without tilt
                    heartTilt.snapTo(0f)
                }
            }
            heartScale.animateTo(
                targetValue = if (isBlueTheme) 1.44f else 1.50f,
                animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
            )
            heartScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessMedium)
            )
        } else if (!isFav && prevFav) {
            // Removed from favorites: gentle clean shrink-pop
            prevFav = false
            burstProgress.snapTo(0f)
            heartScale.snapTo(0.80f)
            heartScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium)
            )
        } else {
            prevFav = isFav
        }
    }

    val targetTint = if (isFav) {
        if (isZuluTheme) Color(0xFF1ED760) else if (isBlueTheme) Color(0xFF60A5FA) else Color(0xFFE879F9)
    } else {
        inactiveTint
    }
    val heartColor by animateColorAsState(
        targetValue = targetTint,
        animationSpec = tween(220),
        label = "favHeartColor"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(buttonSize)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onToggle
            ),
        contentAlignment = Alignment.Center
    ) {
        val t = burstProgress.value
        if (t > 0.005f && t < 0.995f) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val baseR = size.minDimension * 0.48f
                val fade = (1f - t).coerceIn(0f, 1f)

                if (isZuluTheme) {
                    // ZULU THEME: Green Sonic Pulse + Leaf Shards + Echo Rings
                    // 1) Expanding lime-green sonar ring
                    drawCircle(
                        color = Color(0xFF1ED760).copy(alpha = 0.80f * fade * fade),
                        radius = baseR * (0.45f + t * 2.05f),
                        center = Offset(cx, cy),
                        style = Stroke(width = (3.0f * (1f - t * 0.7f)).dp.toPx())
                    )
                    if (t > 0.12f) {
                        val t2 = ((t - 0.12f) / 0.88f).coerceIn(0f, 1f)
                        drawCircle(
                            color = Color(0xFF1DB954).copy(alpha = 0.66f * (1f - t2)),
                            radius = baseR * (0.38f + t2 * 1.85f),
                            center = Offset(cx, cy),
                            style = Stroke(width = (2.0f * (1f - t2 * 0.6f)).dp.toPx())
                        )
                    }

                    // 2) 8 sharp emerald shards + staggered micro-dots
                    val shardCount = 8
                    for (i in 0 until shardCount) {
                        val angle = (i * (2.0 * PI / shardCount)).toFloat()
                        val dist = baseR * (0.55f + t * 1.90f)
                        val px = cx + cos(angle) * dist
                        val py = cy + sin(angle) * dist
                        val shardLen = (5.0f * fade + 1.2f).dp.toPx()
                        val shardW = (2.1f * fade + 0.6f).dp.toPx()
                        val dx = cos(angle)
                        val dy = sin(angle)
                        val nx = -dy
                        val ny = dx

                        val path = Path().apply {
                            moveTo(px + dx * shardLen, py + dy * shardLen)
                            lineTo(px + nx * shardW, py + ny * shardW)
                            lineTo(px - dx * shardLen * 0.65f, py - dy * shardLen * 0.65f)
                            lineTo(px - nx * shardW, py - ny * shardW)
                            close()
                        }
                        val col = when (i % 3) {
                            0 -> Color(0xFF1ED760)
                            1 -> Color(0xFF4ADE80)
                            else -> Color(0xFFBBF7D0)
                        }
                        drawPath(path = path, color = col.copy(alpha = 0.92f * fade))

                        val midAngle = angle + (PI / shardCount).toFloat()
                        val dotDist = baseR * (0.35f + t * 1.50f)
                        drawCircle(
                            color = Color(0xFF86EFAC).copy(alpha = 0.85f * fade),
                            radius = (1.8f * fade).dp.toPx(),
                            center = Offset(cx + cos(midAngle) * dotDist, cy + sin(midAngle) * dotDist)
                        )
                    }
                } else if (isBlueTheme) {
                    // BLACK-BLUE THEME: Ice Crystal Cyber Shockwave + Diamond Shards + Cross Flare
                    // 1) Dual staggered cyan/royal sonar rings
                    val ring1R = baseR * (0.45f + t * 2.15f)
                    drawCircle(
                        color = Color(0xFF38BDF8).copy(alpha = 0.80f * fade * fade),
                        radius = ring1R,
                        center = Offset(cx, cy),
                        style = Stroke(width = (3.2f * (1f - t * 0.7f)).dp.toPx())
                    )
                    if (t > 0.14f) {
                        val t2 = ((t - 0.14f) / 0.86f).coerceIn(0f, 1f)
                        drawCircle(
                            color = Color(0xFF2563EB).copy(alpha = 0.72f * (1f - t2)),
                            radius = baseR * (0.40f + t2 * 1.95f),
                            center = Offset(cx, cy),
                            style = Stroke(width = (2.2f * (1f - t2 * 0.6f)).dp.toPx())
                        )
                    }

                    // 2) Crisp 4-point ice cross-flare during flash peak
                    if (t < 0.48f) {
                        val flareT = sin((t / 0.48f) * PI).toFloat()
                        val arm = baseR * (0.6f + 0.9f * flareT)
                        val flareColor = Color(0xFFE0F2FE).copy(alpha = 0.78f * flareT)
                        drawLine(flareColor, Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = 1.8.dp.toPx())
                        drawLine(flareColor, Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = 1.8.dp.toPx())
                    }

                    // 3) 8 sharp ice-diamond crystal shards + 8 staggered micro-droplets
                    val shardCount = 8
                    for (i in 0 until shardCount) {
                        val angle = (i * (2.0 * PI / shardCount)).toFloat()
                        val dist = baseR * (0.55f + t * 1.95f)
                        val px = cx + cos(angle) * dist
                        val py = cy + sin(angle) * dist
                        val shardLen = (5.2f * fade + 1.2f).dp.toPx()
                        val shardW = (2.2f * fade + 0.6f).dp.toPx()
                        val dx = cos(angle)
                        val dy = sin(angle)
                        val nx = -dy
                        val ny = dx

                        val path = Path().apply {
                            moveTo(px + dx * shardLen, py + dy * shardLen)
                            lineTo(px + nx * shardW, py + ny * shardW)
                            lineTo(px - dx * shardLen * 0.65f, py - dy * shardLen * 0.65f)
                            lineTo(px - nx * shardW, py - ny * shardW)
                            close()
                        }
                        val col = when (i % 3) {
                            0 -> Color(0xFF38BDF8)
                            1 -> Color(0xFF60A5FA)
                            else -> Color(0xFFE0F2FE)
                        }
                        drawPath(path = path, color = col.copy(alpha = 0.92f * fade))

                        // Offset electric micro-dots between crystals
                        val midAngle = angle + (PI / shardCount).toFloat()
                        val dotDist = baseR * (0.35f + t * 1.55f)
                        drawCircle(
                            color = Color(0xFF93C5FD).copy(alpha = 0.85f * fade),
                            radius = (1.9f * fade).dp.toPx(),
                            center = Offset(cx + cos(midAngle) * dotDist, cy + sin(midAngle) * dotDist)
                        )
                    }
                } else {
                    // BLACK-VIOLET THEME: Cosmic Neon Nova + Spiral Star-Sparks + Orbit Glow
                    // 1) Expanding radiant magenta-violet halo & ring
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFE879F9).copy(alpha = 0.42f * fade),
                                Color(0xFF9D4EDD).copy(alpha = 0.20f * fade),
                                Color.Transparent
                            ),
                            center = Offset(cx, cy),
                            radius = baseR * (1.2f + t * 1.5f)
                        ),
                        radius = baseR * (1.2f + t * 1.5f),
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = Color(0xFFE879F9).copy(alpha = 0.72f * fade * fade),
                        radius = baseR * (0.45f + t * 1.95f),
                        center = Offset(cx, cy),
                        style = Stroke(width = (2.6f * (1f - t * 0.65f)).dp.toPx())
                    )

                    // 2) 10 spiral cosmic star-sparks & glowing purple-pink trails
                    val sparkCount = 10
                    for (i in 0 until sparkCount) {
                        val baseAngle = (i * (2.0 * PI / sparkCount)).toFloat()
                        val spiralAngle = baseAngle + t * 0.65f
                        val dist = baseR * (0.42f + t * (1.55f + (i % 2) * 0.55f))
                        val sx = cx + cos(spiralAngle) * dist
                        val sy = cy + sin(spiralAngle) * dist
                        val tailDist = (dist - 5.dp.toPx()).coerceAtLeast(0f)
                        val tx = cx + cos(spiralAngle - 0.12f) * tailDist
                        val ty = cy + sin(spiralAngle - 0.12f) * tailDist
                        val sparkCol = when (i % 4) {
                            0 -> Color(0xFFE879F9)
                            1 -> Color(0xFFC084FC)
                            2 -> Color(0xFFF5D0FE)
                            else -> Color(0xFF9D4EDD)
                        }
                        drawLine(
                            color = sparkCol.copy(alpha = 0.65f * fade),
                            start = Offset(tx, ty),
                            end = Offset(sx, sy),
                            strokeWidth = (2.0f * fade).dp.toPx()
                        )
                        drawCircle(
                            color = sparkCol.copy(alpha = 0.95f * fade),
                            radius = (2.7f * fade + 0.5f).dp.toPx(),
                            center = Offset(sx, sy)
                        )
                    }

                    // 3) Two orbiting lavender fairy-sparks around the heart
                    val orbitDist = baseR * (0.95f + 0.25f * sin(t * PI).toFloat())
                    for (k in 0..1) {
                        val oa = (t * 2.4f * PI + k * PI).toFloat()
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f * sin(t * PI).toFloat()),
                            radius = 1.8.dp.toPx(),
                            center = Offset(cx + cos(oa) * orbitDist, cy + sin(oa) * orbitDist)
                        )
                    }
                }
            }
        }

        Icon(
            imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = if (isFav) "Убрать из избранного" else "В избранное",
            tint = heartColor,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = heartScale.value
                    scaleY = heartScale.value
                    rotationZ = heartTilt.value
                }
        )
    }
}

/**
 * Полноэкранный экран приветствия/регистрации в стиле Spotify.
 * Пока пользователь не вошёл — музыка недоступна.
 */
@Composable
private fun WelcomeAuthScreen(vm: PlayerViewModel, isAuthBusy: Boolean) {
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var isRegisterMode by remember { mutableStateOf(true) }
    var regStep by remember { mutableIntStateOf(0) } // 0=email, 1=code, 2=password
    var loginWithCode by remember { mutableStateOf(false) }
    val errorMsg by vm.errorMsg.collectAsState()
    val authUser by vm.authUser.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VioletBlackPalette.BgMain)
            .statusBarsPadding()
            .navigationBarsPadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(72.dp))

            // Branding: иконка VibeMusic
            Icon(
                painter = painterResource(R.drawable.ic_launcher_violet),
                contentDescription = "VibeMusic",
                tint = Color.Unspecified,
                modifier = Modifier.size(80.dp)
            )

            Spacer(Modifier.height(20.dp))

            Text(
                text = "VibeMusic",
                color = VioletBlackPalette.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp
            )
            Text(
                text = "Тысячи треков в твоём кармане",
                color = VioletBlackPalette.TextSubdued,
                fontSize = 14.sp
            )

            Spacer(Modifier.height(36.dp))

            if (isRegisterMode) {
                // ─── РЕГИСТРАЦИЯ: 3 шага ───
                when (regStep) {
                    0 -> {
                        // Шаг 1: ввод почты → отправить код
                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text("Email") },
                            placeholder = { Text("example@mail.com") },
                            singleLine = true,
                            enabled = !isAuthBusy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                            colors = violetFieldColors(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Мы отправим код подтверждения на этот email",
                            color = VioletBlackPalette.TextSubdued,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = { vm.sendRegistrationCode(emailInput) { ok -> if (ok) regStep = 1 } },
                            enabled = !isAuthBusy && emailInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VioletBlackPalette.AccentPurple,
                                disabledContainerColor = VioletBlackPalette.BgCard
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            if (isAuthBusy) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Отправить код", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    1 -> {
                        // Шаг 2: ввод кода → подтвердить
                        Text(
                            "Код отправлен на $emailInput",
                            color = VioletBlackPalette.TextSubdued,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        TextButton(onClick = { vm.sendRegistrationCode(emailInput) { ok -> if (!ok) regStep = 0 } }) {
                            Text("Отправить ещё раз", color = VioletBlackPalette.AccentSoft, fontSize = 12.sp)
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { if (it.length <= 6) codeInput = it },
                            label = { Text("Код из письма") },
                            placeholder = { Text("000000") },
                            singleLine = true,
                            enabled = !isAuthBusy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                            colors = violetFieldColors(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = { vm.verifyRegistrationCode(emailInput, codeInput) { ok -> if (ok) regStep = 2 } },
                            enabled = !isAuthBusy && codeInput.length == 6,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VioletBlackPalette.AccentPurple,
                                disabledContainerColor = VioletBlackPalette.BgCard
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            if (isAuthBusy) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Подтвердить", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    2 -> {
                        // Шаг 3: придумать пароль
                        Text(
                            "Email подтверждён ✓",
                            color = Color(0xFF4ADE80),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text("Пароль") },
                            placeholder = { Text("Минимум 8 символов") },
                            singleLine = true,
                            enabled = !isAuthBusy,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            colors = violetFieldColors(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (passwordInput.length < 8) "Минимум 8 символов" else "Надёжный пароль ✓",
                            color = if (passwordInput.length < 8) VioletBlackPalette.TextSubdued else Color(0xFF4ADE80),
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = { vm.completeRegistration(emailInput, passwordInput) { /* authUser изменится */ } },
                            enabled = !isAuthBusy && passwordInput.length >= 8,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VioletBlackPalette.AccentPurple,
                                disabledContainerColor = VioletBlackPalette.BgCard
                            ),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            if (isAuthBusy) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Создать аккаунт", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(
                            onClick = { regStep = 0; codeInput = ""; passwordInput = "" },
                            enabled = !isAuthBusy
                        ) {
                            Text("Начать заново", color = VioletBlackPalette.TextSubdued, fontSize = 12.sp)
                        }
                    }
                }
            } else {
                // ─── ВХОД: email/телефон + пароль ИЛИ код ───
                OutlinedTextField(
                    value = emailInput,
                    onValueChange = { emailInput = it },
                    label = { Text("Email или номер телефона") },
                    placeholder = { Text("example@mail.com или +79991234567") },
                    singleLine = true,
                    enabled = !isAuthBusy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = if (loginWithCode) ImeAction.Done else ImeAction.Next),
                    colors = violetFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))

                if (loginWithCode) {
                    // Вход по коду
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { if (it.length <= 6) codeInput = it },
                        label = { Text("Код из письма") },
                        placeholder = { Text("000000") },
                        singleLine = true,
                        enabled = !isAuthBusy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        colors = violetFieldColors(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = { vm.sendLoginCode(emailInput) { ok -> if (!ok) codeInput = "" } },
                        enabled = !isAuthBusy && emailInput.isNotBlank()
                    ) {
                        Text("Отправить код", color = VioletBlackPalette.AccentSoft, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { vm.loginWithCode(emailInput, codeInput) { /* authUser изменится */ } },
                        enabled = !isAuthBusy && emailInput.isNotBlank() && codeInput.length == 6,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VioletBlackPalette.AccentPurple,
                            disabledContainerColor = VioletBlackPalette.BgCard
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        if (isAuthBusy) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Войти по коду", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { loginWithCode = false; codeInput = "" }) {
                        Text("Войти с паролем", color = VioletBlackPalette.AccentSoft, fontSize = 12.sp)
                    }
                } else {
                    // Вход по паролю
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Пароль") },
                        singleLine = true,
                        enabled = !isAuthBusy,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        colors = violetFieldColors(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = { vm.loginAccount(emailInput, passwordInput) { /* authUser изменится */ } },
                        enabled = !isAuthBusy && emailInput.isNotBlank() && passwordInput.length >= 8,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VioletBlackPalette.AccentPurple,
                            disabledContainerColor = VioletBlackPalette.BgCard
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        if (isAuthBusy) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Войти", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { loginWithCode = true; passwordInput = "" }) {
                        Text("Войти по коду", color = VioletBlackPalette.AccentSoft, fontSize = 12.sp)
                    }
                }
            }

            // Ошибка
            if (errorMsg != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    errorMsg ?: "",
                    color = VioletBlackPalette.ErrorColor,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(24.dp))

            // Переключение между регистрацией и входом
            if (regStep == 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text(
                        if (isRegisterMode) "Уже есть аккаунт?" else "Нет аккаунта?",
                        color = VioletBlackPalette.TextSubdued,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = {
                            isRegisterMode = !isRegisterMode
                            regStep = 0; codeInput = ""; passwordInput = ""; loginWithCode = false
                        },
                        enabled = !isAuthBusy
                    ) {
                        Text(
                            if (isRegisterMode) "Войти" else "Зарегистрироваться",
                            color = VioletBlackPalette.AccentSoft,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(24.dp))
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun VioletMusicRoot(vm: PlayerViewModel) {
    val authUser by vm.authUser.collectAsState()
    val isAuthBusy by vm.isAuthBusy.collectAsState()

    if (authUser == null) {
        // Блокировка: без регистрации — только экран входа (как в Spotify)
        WelcomeAuthScreen(vm = vm, isAuthBusy = isAuthBusy)
        return
    }

    val context = LocalContext.current
    val mainPagerState = rememberPagerState(initialPage = 0, pageCount = { AppTab.entries.size })
    val mainScope = rememberCoroutineScope()
    var showFullPlayer by rememberSaveable { mutableStateOf(false) }
    var playerSwipeDismissed by remember { mutableStateOf(false) }
    var playerBackdropDimAlpha by remember { mutableFloatStateOf(1f) }
    var showProfileDialog by rememberSaveable { mutableStateOf(false) }
    var trackForPlaylistAdd by remember { mutableStateOf<Track?>(null) }

    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasAudioPerm = granted
        if (granted) vm.refreshLocalTracks()
    }

    val currentTrack by vm.currentTrack.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val posMs by vm.positionMs.collectAsState()
    val durMs by vm.durationMs.collectAsState()
    val isLoadingTrack by vm.isLoadingTrack.collectAsState()
    val errorMsg by vm.errorMsg.collectAsState()
    val infoBanner by vm.infoBanner.collectAsState()
    val showWidgetPicker by vm.showWidgetPicker.collectAsState()
    val glass = LocalGlassTheme.current

    // «Хвост» текста для exit-анимации баннеров: обновление через LaunchedEffect,
    // а не записью в state прямо во время композиции (антипаттерн Compose)
    var lastErrorText by remember { mutableStateOf("") }
    LaunchedEffect(errorMsg) { if (errorMsg != null) lastErrorText = errorMsg ?: "" }
    var lastInfoText by remember { mutableStateOf("") }
    LaunchedEffect(infoBanner) { if (infoBanner != null) lastInfoText = infoBanner ?: "" }

    LaunchedEffect(showFullPlayer) {
        if (showFullPlayer) {
            playerSwipeDismissed = false
            playerBackdropDimAlpha = 1f
        }
    }

    BackHandler(enabled = showFullPlayer) {
        playerSwipeDismissed = false
        showFullPlayer = false
    }

    // Сцена для отложенного сброса «покоя» motion-трекера
    val motionResetScope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Глобальный детектор движения: любой жест (свайп, скролл, драг)
                // «оживляет» motion-анимации; 600 мс после последнего касания — покой
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    val mySeq = AppMotion.onGestureStart()
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.none { it.pressed }) break
                    } while (true)
                    AppMotion.scheduleIdleReset(mySeq, motionResetScope)
                }
            }
            .background(VioletBlackPalette.BgMain)
    ) {
        GlassAmbientBackdrop(
            artworkUrl = currentTrack?.artworkUrl,
            karaoke = false,
            isPlaying = isPlaying
        )

        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    AnimatedVisibility(
                        visible = currentTrack != null,
                        enter = fadeIn(tween(240)) + slideInVertically(
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                        ) { it / 2 },
                        exit = fadeOut(tween(180)) + slideOutVertically { it / 2 }
                    ) {
                        currentTrack?.let { tr ->
                            FloatingMiniPlayer(
                                track = tr,
                                isPlaying = isPlaying,
                                isLoading = isLoadingTrack,
                                posMs = posMs,
                                durMs = durMs,
                                onTogglePlay = { vm.togglePlayPause() },
                                onNext = { vm.skipNext() },
                                onOpenFull = {
                                    playerSwipeDismissed = false
                                    showFullPlayer = true
                                }
                            )
                        }
                    }

                    // Rounded floating bottom nav dock with sliding iridescent purple indicator
                    val dockShimmerBrush = rememberIridescentPurpleBrush()
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .padding(bottom = 8.dp)
                            .shadow(18.dp, RoundedCornerShape(26.dp))
                            .clip(RoundedCornerShape(26.dp))
                            .background(glass.dockColor())
                            .border(
                                1.dp,
                                Brush.verticalGradient(
                                    listOf(
                                        if (glass.enabled) Color(0x55FFFFFF) else VioletBlackPalette.AccentSoft.copy(alpha = 0.16f),
                                        VioletBlackPalette.AccentSoft.copy(alpha = 0.18f)
                                    )
                                ),
                                RoundedCornerShape(26.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        val slotCount = AppTab.entries.size
                        val slotWidth = maxWidth / slotCount
                        val rawPage = (mainPagerState.currentPage + mainPagerState.currentPageOffsetFraction)
                            .coerceIn(0f, (slotCount - 1).toFloat())

                        // Sliding shimmering indicator pill
                        Box(
                            modifier = Modifier
                                .offset(x = slotWidth * rawPage)
                                .width(slotWidth)
                                .height(50.dp)
                                .padding(horizontal = 3.dp)
                                .shadow(
                                    elevation = 10.dp,
                                    shape = RoundedCornerShape(20.dp),
                                    ambientColor = VioletBlackPalette.AccentProgress,
                                    spotColor = VioletBlackPalette.AccentSoft
                                )
                                .clip(RoundedCornerShape(20.dp))
                                .background(dockShimmerBrush)
                                .border(
                                    1.dp,
                                    Brush.verticalGradient(
                                        listOf(Color(0x70FFFFFF), VioletBlackPalette.ShimmerD.copy(alpha = 0.20f))
                                    ),
                                    RoundedCornerShape(20.dp)
                                )
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                Triple(AppTab.HOME, Icons.Rounded.Home, "Главная"),
                                Triple(AppTab.LIBRARY, Icons.Rounded.LibraryMusic, "Медиатека"),
                                Triple(AppTab.AUDIO, Icons.Rounded.Tune, "Настройки")
                            ).forEachIndexed { idx, (tab, icon, label) ->
                                val focus = (1f - kotlin.math.abs(rawPage - idx)).coerceIn(0f, 1f)
                                BottomNavItem(
                                    focusFraction = focus,
                                    icon = icon,
                                    label = label,
                                    onClick = {
                                        mainScope.launch {
                                            mainPagerState.animateScrollToPage(
                                                page = tab.ordinal,
                                                animationSpec = spring(
                                                    dampingRatio = 0.84f,
                                                    stiffness = Spring.StiffnessMediumLow
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            HorizontalPager(
                state = mainPagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) { page ->
                when (AppTab.entries[page]) {
                    AppTab.HOME -> HomeDiscoverScreen(
                        vm = vm,
                        onOpenProfile = { showProfileDialog = true },
                        onOpenWidgets = { vm.openWidgetPicker() },
                        onOpenSettings = {
                            mainScope.launch {
                                mainPagerState.animateScrollToPage(
                                    page = AppTab.AUDIO.ordinal,
                                    animationSpec = spring(
                                        dampingRatio = 0.84f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        },
                        onAddToPlaylist = { trackForPlaylistAdd = it }
                    )
                    AppTab.LIBRARY -> LibraryScreen(
                        vm = vm,
                        hasPerm = hasAudioPerm,
                        onRequestPerm = { permLauncher.launch(permission) },
                        onAddToPlaylist = { trackForPlaylistAdd = it }
                    )
                    AppTab.AUDIO -> AudioSettingsScreen(vm)
                }
            }
        }

        AnimatedVisibility(
            visible = showFullPlayer && currentTrack != null,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (0.58f * playerBackdropDimAlpha).coerceIn(0f, 0.72f)))
            )
        }

        AnimatedVisibility(
            visible = showFullPlayer && currentTrack != null,
            enter = slideInVertically(
                animationSpec = tween(340, easing = FastOutSlowInEasing),
                initialOffsetY = { it }
            ) + fadeIn(tween(220)),
            exit = if (playerSwipeDismissed) {
                fadeOut(tween(70))
            } else {
                slideOutVertically(
                    animationSpec = tween(290, easing = FastOutSlowInEasing),
                    targetOffsetY = { it }
                ) + fadeOut(tween(220))
            }
        ) {
            currentTrack?.let { tr ->
                FullAppPlayerScreen(
                    vm = vm,
                    track = tr,
                    onAddToPlaylist = { trackForPlaylistAdd = tr },
                    onDragProgress = { dimAlpha -> playerBackdropDimAlpha = dimAlpha },
                    onSwipeClosed = {
                        playerSwipeDismissed = true
                        showFullPlayer = false
                    },
                    onClose = {
                        playerSwipeDismissed = false
                        showFullPlayer = false
                    }
                )
            }
        }

        AnimatedVisibility(
            visible = errorMsg != null,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { -it }
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                animationSpec = tween(260, easing = FastOutSlowInEasing),
                targetOffsetY = { -it }
            ) + fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        ) {
            SwipeUpDismissBanner(
                message = lastErrorText,
                isError = true,
                onDismiss = { vm.clearError() }
            )
        }

        AnimatedVisibility(
            visible = infoBanner != null,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { -it }
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(
                animationSpec = tween(260, easing = FastOutSlowInEasing),
                targetOffsetY = { -it }
            ) + fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                // Если висит баннер ошибки — инфо-баннер уводим под него,
                // чтобы два баннера не наезжали друг на друга
                .padding(top = if (errorMsg != null) 76.dp else 0.dp)
        ) {
            SwipeUpDismissBanner(
                message = lastInfoText,
                isError = false,
                onDismiss = { vm.clearInfoBanner() }
            )
        }
    }

    if (showProfileDialog) {
        ProfileLoginDialog(
            vm = vm,
            onDismiss = { showProfileDialog = false }
        )
    }

    trackForPlaylistAdd?.let { tr ->
        AddToPlaylistDialog(
            vm = vm,
            track = tr,
            onDismiss = { trackForPlaylistAdd = null }
        )
    }

    if (showWidgetPicker) {
        WidgetPickerDialog(
            onSelectWidget = { providerClass, title ->
                vm.requestPinWidget(providerClass, title)
            },
            onDismiss = { vm.dismissWidgetPicker(suppressFuture = false) },
            onSuppressFuture = { vm.dismissWidgetPicker(suppressFuture = true) }
        )
    }
}

@Composable
private fun SwipeUpDismissBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Stage 4: чистая жест-физика — offset идёт 1:1 за пальцем (snapTo, без лага),
    // на отпускании spring-возврат либо плавный вылет с учётом fling-скорости.
    // Состояние привязано к типу (isError), а не к тексту: смена сообщения
    // во время жеста не сбрасывает offset и не отменяет жест.
    val offsetY = remember(isError) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var dismissing by remember(isError) { mutableStateOf(false) }
    var flingVelocity by remember(isError) { mutableFloatStateOf(0f) }
    var lastDragAtNs by remember(isError) { mutableLongStateOf(0L) }

    suspend fun settleOrDismiss() {
        // Скорость устаревает: если палец замер до отпускания — fling не считаем
        val dragStaleNs = System.nanoTime() - lastDragAtNs
        val effectiveVelocity = if (lastDragAtNs == 0L || dragStaleNs > 130_000_000L) 0f else flingVelocity
        val shouldDismiss = !dismissing && (offsetY.value < -34f || effectiveVelocity < -650f)
        if (shouldDismiss) {
            dismissing = true
            offsetY.animateTo(
                targetValue = -190f,
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)
            )
            onDismiss()
        } else {
            flingVelocity = 0f
            offsetY.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
            )
        }
    }

    // Естественная деградация: по мере увода вверх — лёгкое затухание и минискайл
    val dragProgress = (-offsetY.value / 130f).coerceIn(0f, 1f)
    val alphaFactor = (1f - dragProgress * 0.82f).coerceAtLeast(0.18f)
    val dragScale = 1f - dragProgress * 0.035f

    Box(
        modifier = modifier
            .padding(14.dp)
            .graphicsLayer {
                translationY = offsetY.value
                alpha = alphaFactor
                scaleX = dragScale
                scaleY = dragScale
            }
            .shadow(16.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(if (isError) Color(0xF22A121C) else VioletBlackPalette.BannerBg)
            .border(
                1.dp,
                if (isError) VioletBlackPalette.ErrorColor.copy(alpha = 0.55f)
                else VioletBlackPalette.AccentSoft.copy(alpha = 0.6f),
                RoundedCornerShape(18.dp)
            )
            .pointerInput(isError) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        if (!dismissing) {
                            // Сглаженная оценка скорости жеста (px/с) для инерционного закрытия
                            val now = System.nanoTime()
                            val dtSec = if (lastDragAtNs == 0L) {
                                0.016f
                            } else {
                                ((now - lastDragAtNs) / 1_000_000_000f).coerceAtLeast(0.004f)
                            }
                            lastDragAtNs = now
                            flingVelocity = flingVelocity * 0.55f + (dragAmount / dtSec) * 0.45f
                            scope.launch { offsetY.snapTo((offsetY.value + dragAmount).coerceAtMost(18f)) }
                        }
                    },
                    onDragEnd = {
                        scope.launch { settleOrDismiss() }
                    },
                    onDragCancel = {
                        flingVelocity = 0f
                        scope.launch {
                            offsetY.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
                            )
                        }
                    }
                )
            }
            .clickable(enabled = !dismissing, onClick = onDismiss)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            text = message,
            color = if (isError) Color(0xFFFFD6DC) else VioletBlackPalette.TextPrimary,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun BottomNavItem(
    focusFraction: Float,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconScale by animateFloatAsState(
        targetValue = 0.94f + 0.16f * focusFraction,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "navIconScale"
    )
    val contentColor = if (focusFraction > 0.5f) {
        Color.White
    } else {
        VioletBlackPalette.TextSubdued.copy(alpha = 0.75f + 0.25f * focusFraction)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier
                .size(21.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 10.5.sp,
            fontWeight = if (focusFraction > 0.5f) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

private suspend fun extractSpicyCoverPalette(
    context: android.content.Context,
    artworkUrl: String?,
    defaultColors: Triple<Color, Color, Color> = Triple(Color(0xFF7E22CE), Color(0xFF0E7490), Color(0xFF9333EA))
): Triple<Color, Color, Color> {
    if (artworkUrl.isNullOrBlank()) return defaultColors
    return withContext(Dispatchers.IO) {
        try {
            val app = context.applicationContext as VioletMusicApp
            val raw: Bitmap? = if (artworkUrl.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(artworkUrl))?.use {
                    BitmapFactory.decodeStream(it)
                }
            } else {
                app.musicRepository.sharedHttp.newCall(Request.Builder().url(artworkUrl).build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    resp.body?.byteStream()?.use { BitmapFactory.decodeStream(it) }
                }
            }
            val bmp = raw ?: return@withContext defaultColors
            val small = Bitmap.createScaledBitmap(bmp, 24, 24, true)
            val buckets = Array(12) { FloatArray(4) } // rSum, gSum, bSum, weightSum
            val hsv = FloatArray(3)
            for (y in 0 until 24) {
                for (x in 0 until 24) {
                    val px = small.getPixel(x, y)
                    android.graphics.Color.colorToHSV(px, hsv)
                    val s = hsv[1]
                    val v = hsv[2]
                    if (v < 0.14f || (v > 0.95f && s < 0.12f)) continue
                    val w = 0.35f + s * 2.2f + (if (v in 0.25f..0.82f) 0.5f else 0.1f)
                    val b = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                    buckets[b][0] += android.graphics.Color.red(px) * w
                    buckets[b][1] += android.graphics.Color.green(px) * w
                    buckets[b][2] += android.graphics.Color.blue(px) * w
                    buckets[b][3] += w
                }
            }
            val ranked = buckets.indices
                .filter { buckets[it][3] > 0f }
                .sortedByDescending { buckets[it][3] }
            if (ranked.isEmpty()) return@withContext defaultColors

            fun bucketToVibrantColor(idx: Int): Color {
                val arr = buckets[idx]
                val w = arr[3].coerceAtLeast(1f)
                val r = (arr[0] / w).roundToInt().coerceIn(0, 255)
                val g = (arr[1] / w).roundToInt().coerceIn(0, 255)
                val b = (arr[2] / w).roundToInt().coerceIn(0, 255)
                val outHsv = FloatArray(3)
                android.graphics.Color.RGBToHSV(r, g, b, outHsv)
                outHsv[1] = outHsv[1].coerceIn(0.42f, 0.88f)
                outHsv[2] = outHsv[2].coerceIn(0.36f, 0.80f)
                return Color(android.graphics.Color.HSVToColor(outHsv))
            }

            val b1 = ranked[0]
            val b2 = ranked.firstOrNull { kotlin.math.abs(it - b1) in 2..10 } ?: ranked.getOrElse(1) { b1 }
            val b3 = ranked.firstOrNull { it != b1 && it != b2 } ?: b1
            Triple(bucketToVibrantColor(b1), bucketToVibrantColor(b2), bucketToVibrantColor(b3))
        } catch (_: Throwable) {
            defaultColors
        }
    }
}

@Composable
private fun GlassAmbientBackdrop(
    artworkUrl: String?,
    karaoke: Boolean,
    isPlaying: Boolean
) {
    val context = LocalContext.current
    val glass = LocalGlassTheme.current
    val defaultTriad = Triple(VioletBlackPalette.Ambient1, VioletBlackPalette.Ambient2, VioletBlackPalette.Ambient3)
    var extractedPalette by remember(glass.themeId) {
        mutableStateOf(defaultTriad)
    }

    LaunchedEffect(artworkUrl, glass.themeId) {
        extractedPalette = extractSpicyCoverPalette(context, artworkUrl, defaultTriad)
    }

    val c1 by animateColorAsState(extractedPalette.first, tween(1300), label = "orbColor1")
    val c2 by animateColorAsState(extractedPalette.second, tween(1300), label = "orbColor2")
    val c3 by animateColorAsState(extractedPalette.third, tween(1300), label = "orbColor3")

    // Smooth continuous drifting phase (matches Spicy Lyrics live cover mesh flow).
    // Stage 3: дрейф орбов идёт только во время активного взаимодействия; в покое — статика.
    var flowPhase by remember { mutableFloatStateOf(0.8f) }
    val motionOn = AppMotion.active.value
    LaunchedEffect(isPlaying, karaoke, glass.enabled, motionOn) {
        if (!karaoke && !glass.enabled) return@LaunchedEffect
        if (!motionOn) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dtSec = ((frameNs - lastNs).coerceAtMost(50_000_000L)) / 1_000_000_000f
                    val speed = when {
                        karaoke && isPlaying -> 0.42f
                        karaoke -> 0.14f
                        isPlaying -> 0.18f
                        else -> 0.06f
                    }
                    flowPhase = (flowPhase + dtSec * speed) % 6.2831855f
                }
                lastNs = frameNs
            }
        }
    }

    val activeEffect = glass.enabled || karaoke
    val orbIntensity = when {
        karaoke -> (0.38f + glass.transparency * 0.56f).coerceIn(0.32f, 0.92f)
        glass.enabled -> (0.20f + glass.transparency * 0.46f).coerceIn(0.16f, 0.68f)
        else -> 0.14f
    }
    val softBlur = if (activeEffect) (glass.blurDp * 0.65f).coerceIn(8f, 52f).dp else 0.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050408))
            .then(if (softBlur > 0.dp) Modifier.blur(softBlur) else Modifier) // blur НАД Canvas, а не на нём — пересчитывается только при изменении blurDp
    ) {
        Canvas(
            modifier = Modifier.fillMaxSize() // без blur здесь — он на родителе
        ) {
            val w = size.width
            val h = size.height
            val maxDim = maxOf(w, h)

            // Orb 1: Primary cover color drifting softly across upper/mid frame
            val x1 = w * (0.34f + 0.36f * sin(flowPhase))
            val y1 = h * (0.26f + 0.24f * cos(flowPhase))
            val r1 = maxDim * (0.68f + 0.10f * sin(2f * flowPhase))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        c1.copy(alpha = orbIntensity),
                        c1.copy(alpha = orbIntensity * 0.42f),
                        Color.Transparent
                    ),
                    center = Offset(x1, y1),
                    radius = r1
                ),
                radius = r1,
                center = Offset(x1, y1)
            )

            // Orb 2: Contrasting cover color counter-drifting across lower/opposite quadrant
            val x2 = w * (0.68f - 0.38f * cos(flowPhase))
            val y2 = h * (0.68f - 0.28f * sin(flowPhase))
            val r2 = maxDim * (0.74f + 0.10f * cos(2f * flowPhase))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        c2.copy(alpha = orbIntensity * 0.92f),
                        c2.copy(alpha = orbIntensity * 0.36f),
                        Color.Transparent
                    ),
                    center = Offset(x2, y2),
                    radius = r2
                ),
                radius = r2,
                center = Offset(x2, y2)
            )

            // Orb 3: Accent bloom weaving gently through middle
            val x3 = w * (0.50f + 0.34f * sin(2f * flowPhase + 1.4f))
            val y3 = h * (0.48f + 0.26f * cos(flowPhase + 2.1f))
            val r3 = maxDim * 0.58f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        c3.copy(alpha = orbIntensity * 0.72f),
                        c3.copy(alpha = orbIntensity * 0.25f),
                        Color.Transparent
                    ),
                    center = Offset(x3, y3),
                    radius = r3
                ),
                radius = r3,
                center = Offset(x3, y3)
            )
        }

        // Subtle dark depth vignette so white glowing lyrics pop cleanly like Spicy Lyrics
        val scrim = glass.scrimDarkness(karaoke)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF060509).copy(alpha = (scrim * 0.32f).coerceIn(0.08f, 0.55f)),
                            Color(0xFF060509).copy(alpha = (scrim * 0.22f).coerceIn(0.05f, 0.45f)),
                            Color(0xFF050408).copy(alpha = (scrim * 0.62f).coerceIn(0.24f, 0.85f))
                        )
                    )
                )
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CanvasVideoPlayer(
    canvasClip: CanvasClip,
    isPlaying: Boolean,
    visibility: Float,
    onVideoReadyChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    blurFraction: Float = 0f
) {
    if (visibility <= 0.01f) return

    val context = LocalContext.current
    var firstFrameReady by remember(canvasClip.videoUrl) { mutableStateOf(false) }

    val exoPlayer = remember(canvasClip.videoUrl) {
        val app = context.applicationContext as VioletMusicApp
        val okHttpFactory = OkHttpDataSource.Factory(app.musicRepository.streamHttp)
        val dataSourceFactory = DefaultDataSource.Factory(context, okHttpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        ExoPlayerInstance.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                volume = 0f
                repeatMode = ExoPlayer.REPEAT_MODE_ALL
                videoScalingMode = MediaC.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                trackSelectionParameters = TrackSelectionParameters.Builder(context)
                    .setTrackTypeDisabled(MediaC.TRACK_TYPE_AUDIO, true)
                    .build()
                val item = ExoMediaItem.Builder()
                    .setUri(canvasClip.videoUrl)
                    .apply {
                        if (canvasClip.clipStartMs > 0L || canvasClip.clipEndMs > 0L) {
                            setClippingConfiguration(
                                ExoMediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(canvasClip.clipStartMs.coerceAtLeast(0L))
                                    .apply {
                                        if (canvasClip.clipEndMs > 0L) setEndPositionMs(canvasClip.clipEndMs)
                                    }
                                    .build()
                            )
                        }
                    }
                    .build()
                setMediaItem(item)
                prepare()
                playWhenReady = isPlaying
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : ExoPlayer.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameReady = true
                onVideoReadyChanged(true)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                firstFrameReady = false
                onVideoReadyChanged(false)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            onVideoReadyChanged(false)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(isPlaying, exoPlayer) {
        exoPlayer.playWhenReady = isPlaying
    }

    val videoAlpha by animateFloatAsState(
        targetValue = if (firstFrameReady) visibility else 0f,
        animationSpec = tween(420),
        label = "canvasFadeIn"
    )
    val clampedBlurFraction = blurFraction.coerceIn(0f, 1f)
    val videoBlurDp = (clampedBlurFraction * 36f).dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(videoAlpha)
    ) {
        AndroidView(
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_canvas_player, null, false) as PlayerView).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .then(if (videoBlurDp > 0.5.dp) Modifier.blur(videoBlurDp) else Modifier)
        )

        // Top & bottom gradient scrims + extra soft darken when blurred behind lyrics
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color(0xCC06040C),
                        0.18f to Color(0x3806040C),
                        0.50f to Color(0x1606040C),
                        0.76f to Color(0xBD050408),
                        1.00f to Color(0xF5050408)
                    )
                )
        )
        if (clampedBlurFraction > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF06040C).copy(alpha = 0.44f * clampedBlurFraction))
            )
        }
    }
}

@Composable
private fun StaticCoverImage(
    artworkUrl: String?,
    modifier: Modifier = Modifier
) {
    AsyncImage(
        model = artworkUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .shadow(28.dp, RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp))
            .background(VioletBlackPalette.BgElevated)
    )
}

@Composable
private fun HomeDiscoverScreen(
    vm: PlayerViewModel,
    onOpenProfile: () -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddToPlaylist: (Track) -> Unit
) {
    val glass = LocalGlassTheme.current
    val activeProfile by vm.activeProfile.collectAsState()
    val recs by vm.recommendations.collectAsState()
    val isLoadingRecs by vm.isLoadingRecs.collectAsState()
    val query by vm.searchQuery.collectAsState()
    val rawResults by vm.searchResults.collectAsState()
    val isSearching by vm.isSearching.collectAsState()
    val currentTrack by vm.currentTrack.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val downloadingIds by vm.downloadingIds.collectAsState()
    val isOffline by vm.isOffline.collectAsState()
    // Подписка на избранное: без неё сердце на главном экране НЕ обновлялось
    // после тапа (чтение StateFlow.value вне подписки не вызывает рекомпозицию)
    val favorites by vm.favorites.collectAsState()
    val favIds = remember(favorites) { favorites.mapTo(HashSet()) { it.id } }
    // Дедупликация: дубль в выдаче крашит LazyColumn (Key was already used)
    val results = remember(rawResults) { rawResults.distinctBy { it.id } }
    val recTracks = remember(recs) { recs.tracks.distinctBy { it.id } }
    // Stage 3: версия берётся из реального packageInfo приложения, а не хардкод
    val context = LocalContext.current
    val appVersionLabel = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "4.9.2"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header with Settings + Widgets + Profile buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "VibeMusic",
                    color = VioletBlackPalette.TextPrimary,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = if (isOffline) "v$appVersionLabel • Офлайн-режим" else "v$appVersionLabel",
                    color = if (isOffline) Color(0xFFFBBF24) else VioletBlackPalette.AccentSoft.copy(alpha = 0.88f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.30f))
                        .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.25f), CircleShape)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Тема и настройки",
                        tint = VioletBlackPalette.AccentSoft,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.30f))
                        .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.25f), CircleShape)
                        .clickable(onClick = onOpenWidgets),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Widgets,
                        contentDescription = "Виджеты",
                        tint = VioletBlackPalette.AccentSoft,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.30f))
                        .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.25f), RoundedCornerShape(50))
                        .clickable(onClick = onOpenProfile)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!activeProfile.avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = activeProfile.avatarUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(VioletBlackPalette.AccentPurple),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = activeProfile.displayName.take(1).uppercase(),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = activeProfile.displayName,
                        color = VioletBlackPalette.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Sleek Glass Pill Search Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .height(46.dp)
                .clip(RoundedCornerShape(23.dp))
                .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.24f))
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(Color(0x45FFFFFF), VioletBlackPalette.AccentSoft.copy(alpha = 0.16f))
                    ),
                    RoundedCornerShape(23.dp)
                )
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = VioletBlackPalette.AccentSoft,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        "Искать в SoundCloud...",
                        color = VioletBlackPalette.TextSubdued,
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { vm.updateQuery(it) },
                    singleLine = true,
                    textStyle = TextStyle(color = VioletBlackPalette.TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(VioletBlackPalette.AccentSoft),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.search() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = {
                        vm.updateQuery("")
                        vm.search("Phonk")
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Очистить",
                        tint = VioletBlackPalette.TextSubdued,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = { vm.search() }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = VioletBlackPalette.AccentSoft,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Genre Pills
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Phonk", "Synthwave", "Miyagi", "Lo-Fi", "Electronic", "Hip-Hop", "Rock").forEach { tag ->
                val active = query.equals(tag, ignoreCase = true)
                val pillBg by animateColorAsState(
                    targetValue = if (active) VioletBlackPalette.AccentPurple else Color(0x14FFFFFF),
                    animationSpec = tween(220),
                    label = "genreBg"
                )
                val pillScale by animateFloatAsState(
                    targetValue = if (active) 1.04f else 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                    label = "genreScale"
                )
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = pillScale
                            scaleY = pillScale
                        }
                        .clip(RoundedCornerShape(50))
                        .background(pillBg)
                        .clickable {
                            vm.updateQuery(tag)
                            vm.search(tag)
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = tag,
                        color = if (active) Color.White else VioletBlackPalette.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Smart Personalized Recommendations Section
            item {
                SmartWaveBanner(
                    reason = recs.reasonText.ifBlank { "Анализируем вкус..." },
                    trackCount = recTracks.size,
                    hasTracks = recTracks.isNotEmpty(),
                    isLoading = isLoadingRecs,
                    onPlayWave = { if (recTracks.isNotEmpty()) vm.playFromList(recTracks, 0) },
                    onRefresh = { vm.refreshRecommendations() }
                )

                if (recTracks.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(recTracks, key = { _, t -> "rec_${t.id}" }) { idx, track ->
                            FeaturedTrackCard(
                                track = track,
                                isActive = currentTrack?.id == track.id,
                                isPlaying = isPlaying,
                                onClick = { vm.playFromList(recTracks, idx) }
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            // Search results section
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            isOffline -> "Офлайн-треки (скачанные и файлы)"
                            query.isBlank() -> "Треки SoundCloud"
                            else -> "Результаты: $query"
                        },
                        color = VioletBlackPalette.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (isOffline) {
                        Text(
                            text = "Обновить сеть",
                            color = Color(0xFFFBBF24),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0x22FBBF24))
                                .clickable { vm.refreshOfflineAndOnlineState() }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    if (results.isNotEmpty()) {
                        Text(
                            text = "Shuffle+",
                            color = VioletBlackPalette.AccentSoft,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(VioletBlackPalette.AccentPurple.copy(alpha = 0.14f))
                                .clickable { vm.shufflePlusPlay(results) }
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            when {
                isSearching -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = VioletBlackPalette.AccentSoft, strokeWidth = 3.dp)
                        }
                    }
                }
                results.isEmpty() -> {
                    item {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp)
                        ) {
                            Text("Ничего не загрузилось", color = VioletBlackPalette.TextSubdued)
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = { vm.search() },
                                colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                                shape = RoundedCornerShape(50)
                            ) {
                                Text("Повторить")
                            }
                        }
                    }
                }
                else -> {
                    itemsIndexed(results, key = { _, t -> t.id }) { idx, track ->
                        ModernTrackRow(
                            track = track,
                            isActive = currentTrack?.id == track.id,
                            isPlaying = isPlaying,
                            isFav = track.id in favIds,
                            isDownloading = track.id in downloadingIds,
                            onClick = { vm.playFromList(results, idx) },
                            onToggleFav = { vm.toggleFavorite(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                            onDownload = { vm.downloadTrack(track) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartWaveBanner(
    reason: String,
    trackCount: Int,
    hasTracks: Boolean,
    isLoading: Boolean,
    onPlayWave: () -> Unit,
    onRefresh: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        VioletBlackPalette.AccentPurple.copy(alpha = 0.24f),
                        VioletBlackPalette.DeepCardStart,
                        VioletBlackPalette.DeepCardEnd
                    )
                )
            )
            .border(1.2.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.34f), RoundedCornerShape(24.dp))
            .clickable(enabled = hasTracks, onClick = onPlayWave)
            .padding(18.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(VioletBlackPalette.AccentPurple.copy(alpha = 0.28f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = VioletBlackPalette.AccentSoft,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Для тебя • Волна",
                                color = VioletBlackPalette.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            if (trackCount > 0) {
                                Text(
                                    text = "$trackCount треков",
                                    color = VioletBlackPalette.AccentSoft,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(VioletBlackPalette.AccentPurple.copy(alpha = 0.24f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = reason,
                            color = VioletBlackPalette.TextSubdued,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val wavePress = rememberPressScale()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .then(wavePress.second)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(VioletBlackPalette.AccentPurple, VioletBlackPalette.AccentSoft)
                            )
                        )
                        .clickable(
                            interactionSource = wavePress.first,
                            indication = null,
                            enabled = hasTracks,
                            onClick = onPlayWave
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Text(
                            text = if (hasTracks) "Слушать волну" else "Подбираем треки...",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x1CFFFFFF))
                        .clickable(onClick = onRefresh),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(color = VioletBlackPalette.AccentSoft, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = VioletBlackPalette.TextPrimary, modifier = Modifier.size(21.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturedTrackCard(
    track: Track,
    isActive: Boolean,
    isPlaying: Boolean = false,
    onClick: () -> Unit
) {
    val cardScale by animateFloatAsState(
        targetValue = if (isActive) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMediumLow),
        label = "featuredScale"
    )
    val borderCol by animateColorAsState(
        targetValue = if (isActive) VioletBlackPalette.AccentSoft else Color.Transparent,
        animationSpec = tween(250),
        label = "featuredBorder"
    )
    Column(
        modifier = Modifier
            .width(164.dp)
            .graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
            }
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(164.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(VioletBlackPalette.BgElevated)
                .border(2.dp, borderCol, RoundedCornerShape(20.dp))
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x8807070B))
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(VioletBlackPalette.AccentPurple),
                contentAlignment = Alignment.Center
            ) {
                if (isActive) {
                    AnimatedTrackEqBars(isPlaying = isPlaying, color = Color.White)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = track.title,
            color = if (isActive) VioletBlackPalette.AccentSoft else VioletBlackPalette.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            color = VioletBlackPalette.TextSubdued,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ModernTrackRow(
    track: Track,
    isActive: Boolean,
    isPlaying: Boolean = true,
    isFav: Boolean,
    isDownloading: Boolean = false,
    onClick: () -> Unit,
    onToggleFav: () -> Unit,
    onAddToPlaylist: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null
) {
    val rowBg by animateColorAsState(
        targetValue = if (isActive) VioletBlackPalette.AccentPurple.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(250),
        label = "rowBg"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(VioletBlackPalette.BgElevated)
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (isActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x88000000)),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedTrackEqBars(isPlaying = isPlaying)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isActive) VioletBlackPalette.AccentSoft else VioletBlackPalette.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            val dlTag = if (!track.downloadedUri.isNullOrBlank()) " • Скачано" else ""
            val subtitle = if (track.durationMs > 0L) {
                "${track.artist} • ${formatTime(track.durationMs)}$dlTag"
            } else {
                "${track.artist}$dlTag"
            }
            Text(
                text = subtitle,
                color = VioletBlackPalette.TextSubdued,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onDownload != null && !track.isLocal) {
            IconButton(onClick = onDownload, modifier = Modifier.size(32.dp)) {
                when {
                    isDownloading -> CircularProgressIndicator(color = VioletBlackPalette.AccentSoft, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    !track.downloadedUri.isNullOrBlank() -> Icon(Icons.Rounded.DownloadDone, contentDescription = null, tint = VioletBlackPalette.AccentSoft, modifier = Modifier.size(18.dp))
                    else -> Icon(Icons.Rounded.Download, contentDescription = null, tint = VioletBlackPalette.TextSubdued.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
                }
            }
        }
        if (onAddToPlaylist != null) {
            IconButton(onClick = onAddToPlaylist, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = null,
                    tint = VioletBlackPalette.TextSubdued.copy(alpha = 0.8f),
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        if (onRemoveFromPlaylist != null) {
            IconButton(onClick = onRemoveFromPlaylist, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = VioletBlackPalette.TextSubdued.copy(alpha = 0.7f),
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        AnimatedFavoriteButton(
            trackKey = track.id,
            isFav = isFav,
            onToggle = onToggleFav,
            buttonSize = 32.dp,
            iconSize = 18.dp,
            inactiveTint = VioletBlackPalette.TextSubdued.copy(alpha = 0.65f)
        )
    }
}

private enum class LibraryTab {
    PLAYLISTS, DOWNLOADED, FAVORITES, LOCAL
}

@Composable
private fun LibraryScreen(
    vm: PlayerViewModel,
    hasPerm: Boolean,
    onRequestPerm: () -> Unit,
    onAddToPlaylist: (Track) -> Unit
) {
    val playlists by vm.playlists.collectAsState()
    val rawDownloaded by vm.downloadedTracks.collectAsState()
    val rawFavorites by vm.favorites.collectAsState()
    val rawLocal by vm.localTracks.collectAsState()
    // Дедупликация по id: дубль в выдаче/источнике иначе крашит LazyColumn
    // (IllegalArgumentException: Key was already used)
    val downloadedTracks = remember(rawDownloaded) { rawDownloaded.distinctBy { it.id } }
    val favorites = remember(rawFavorites) { rawFavorites.distinctBy { it.id } }
    val localTracks = remember(rawLocal) { rawLocal.distinctBy { it.id } }
    val currentTrack by vm.currentTrack.collectAsState()
    val isPlaying by vm.isPlaying.collectAsState()
    val isImporting by vm.isImporting.collectAsState()
    val downloadingIds by vm.downloadingIds.collectAsState()
    val libraryTabOrder by vm.libraryTabOrder.collectAsState()
    val glass = LocalGlassTheme.current
    val haptic = LocalHapticFeedback.current

    val orderedTabs = remember(libraryTabOrder) {
        val mapped = libraryTabOrder.mapNotNull { key ->
            LibraryTab.entries.firstOrNull { it.name == key }
        }
        (mapped + LibraryTab.entries).distinct()
    }

    val libPagerState = rememberPagerState(initialPage = 0, pageCount = { orderedTabs.size })
    val libScope = rememberCoroutineScope()
    val tabScrollState = rememberScrollState()
    val tabBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val density = LocalDensity.current

    var openedPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var showTabOrderDialog by rememberSaveable { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }
    var deletingPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }
    var draggingTabKey by remember { mutableStateOf<String?>(null) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }

    val openedPlaylist = playlists.firstOrNull { it.id == openedPlaylistId }
    BackHandler(enabled = openedPlaylist != null) {
        openedPlaylistId = null
    }

    LaunchedEffect(openedPlaylist?.id) {
        openedPlaylist?.let { vm.hydratePlaylistIfNeeded(it) }
    }

    // Обновление локальных треков — только при входе на вкладку «На телефоне»,
    // а не на каждую микро-перестановку вкладок (drag-reorder меняет orderedTabs)
    LaunchedEffect(libPagerState.currentPage) {
        if (orderedTabs.getOrNull(libPagerState.currentPage) == LibraryTab.LOCAL && hasPerm) {
            vm.refreshLocalTracks()
        }
    }
    LaunchedEffect(orderedTabs) {
        tabBounds[libPagerState.currentPage]?.let { (left, _) ->
            val targetScroll = (left - with(density) { 48.dp.toPx() }).roundToInt().coerceAtLeast(0)
            tabScrollState.animateScrollTo(targetScroll)
        }
    }

    AnimatedContent(
        // Ключ перехода — только id: иначе любое изменение содержимого
        // (удаление трека, догрузка обложек) запускало полноэкранную анимацию
        targetState = openedPlaylist?.id,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(200)))
                    .togetherWith(slideOutHorizontally(tween(220)) { -it / 4 } + fadeOut(tween(160)))
            } else {
                (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 3 } + fadeIn(tween(200)))
                    .togetherWith(slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(160)))
            }
        },
        label = "libraryPlaylistTransition"
    ) { activeId ->
        val activePl = remember(activeId, playlists) {
            activeId?.let { id -> playlists.firstOrNull { it.id == id } }
        }
        if (activePl != null) {
            PlaylistDetailView(
                playlist = activePl,
                currentTrack = currentTrack,
                downloadingIds = downloadingIds,
                isFavorite = { vm.isFavorite(it) },
                onBack = { openedPlaylistId = null },
                onShufflePlay = { vm.shufflePlusPlay(activePl.tracks) },
                onDownloadAll = { vm.downloadPlaylist(activePl) },
                onRename = { renamingPlaylist = activePl },
                onDelete = { deletingPlaylist = activePl },
                onPlayIndex = { idx -> vm.playFromList(activePl.tracks, idx) },
                onToggleFav = { vm.toggleFavorite(it) },
                onRemoveTrack = { trackId -> vm.removeTrackFromPlaylist(activePl.id, trackId) },
                onDownloadTrack = { tr -> vm.downloadTrack(tr) }
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Медиатека",
                        color = VioletBlackPalette.TextPrimary,
                        fontSize = 25.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0x1EFFFFFF))
                                .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.20f), RoundedCornerShape(50))
                                .clickable { showCreatePlaylistDialog = true }
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = VioletBlackPalette.AccentSoft, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Плейлист", color = VioletBlackPalette.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(VioletBlackPalette.AccentPurple)
                                .clickable { showImportDialog = true }
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("SC / Spotify", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Sliding shimmering indicator behind reorderable Mediateka sub-tabs
                val tabLabels = orderedTabs.map { tab ->
                    val label = when (tab) {
                        LibraryTab.PLAYLISTS -> "Плейлисты (${playlists.size})"
                        LibraryTab.DOWNLOADED -> "Скачано (${downloadedTracks.size})"
                        LibraryTab.FAVORITES -> "Избранное (${favorites.size})"
                        LibraryTab.LOCAL -> "На телефоне (${localTracks.size})"
                    }
                    tab to label
                }
                val subTabShimmerBrush = rememberIridescentPurpleBrush(phaseShift = 1.2f)
                val rawLibPage = (libPagerState.currentPage + libPagerState.currentPageOffsetFraction)
                    .coerceIn(0f, (tabLabels.size - 1).toFloat())

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(tabScrollState)
                            .padding(start = 18.dp, end = 6.dp)
                    ) {
                        val idx0 = kotlin.math.floor(rawLibPage).toInt().coerceIn(0, tabLabels.lastIndex)
                        val idx1 = kotlin.math.ceil(rawLibPage).toInt().coerceIn(0, tabLabels.lastIndex)
                        val frac = rawLibPage - idx0
                        val b0 = tabBounds[idx0]
                        val b1 = tabBounds[idx1]
                        if (b0 != null && b1 != null) {
                            val pillX = b0.first + (b1.first - b0.first) * frac
                            val pillW = b0.second + (b1.second - b0.second) * frac
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(pillX.roundToInt(), 0) }
                                    .width(with(density) { pillW.toDp() })
                                    .height(34.dp)
                                    .shadow(
                                        elevation = 8.dp,
                                        shape = RoundedCornerShape(50),
                                        ambientColor = VioletBlackPalette.AccentProgress,
                                        spotColor = VioletBlackPalette.AccentSoft
                                    )
                                    .clip(RoundedCornerShape(50))
                                    .background(subTabShimmerBrush)
                                    .border(
                                        1.dp,
                                        Brush.verticalGradient(listOf(Color(0x70FFFFFF), VioletBlackPalette.ShimmerD.copy(alpha = 0.20f))),
                                        RoundedCornerShape(50)
                                    )
                            )
                        }

                        val currentOrderState by rememberUpdatedState(orderedTabs)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            tabLabels.forEachIndexed { idx, (tab, title) ->
                                val focus = (1f - kotlin.math.abs(rawLibPage - idx)).coerceIn(0f, 1f)
                                val isBeingDragged = draggingTabKey == tab.name
                                val pillScale by animateFloatAsState(
                                    targetValue = if (isBeingDragged) 1.08f else 1f,
                                    label = "tabDragScale"
                                )
                                Box(
                                    modifier = Modifier
                                        .height(34.dp)
                                        .graphicsLayer {
                                            scaleX = pillScale
                                            scaleY = pillScale
                                        }
                                        .onGloballyPositioned { coords ->
                                            tabBounds[idx] = coords.positionInParent().x to coords.size.width.toFloat()
                                        }
                                        .pointerInput(tab.name) {
                                            val swapStepPx = with(density) { 64.dp.toPx() }
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    draggingTabKey = tab.name
                                                    dragAccumX = 0f
                                                },
                                                onDragEnd = {
                                                    draggingTabKey = null
                                                    dragAccumX = 0f
                                                },
                                                onDragCancel = {
                                                    draggingTabKey = null
                                                    dragAccumX = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragAccumX += dragAmount.x
                                                    val curList = currentOrderState
                                                    val curIdx = curList.indexOf(tab)
                                                    val activeTabBefore = curList.getOrNull(libPagerState.currentPage)
                                                    if (curIdx >= 0) {
                                                        if (dragAccumX > swapStepPx && curIdx < curList.lastIndex) {
                                                            vm.swapLibraryTabs(curIdx, curIdx + 1)
                                                            dragAccumX -= swapStepPx
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            if (activeTabBefore == tab) {
                                                                libScope.launch { libPagerState.scrollToPage(curIdx + 1) }
                                                            } else if (libPagerState.currentPage == curIdx + 1) {
                                                                libScope.launch { libPagerState.scrollToPage(curIdx) }
                                                            }
                                                        } else if (dragAccumX < -swapStepPx && curIdx > 0) {
                                                            vm.swapLibraryTabs(curIdx, curIdx - 1)
                                                            dragAccumX += swapStepPx
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            if (activeTabBefore == tab) {
                                                                libScope.launch { libPagerState.scrollToPage(curIdx - 1) }
                                                            } else if (libPagerState.currentPage == curIdx - 1) {
                                                                libScope.launch { libPagerState.scrollToPage(curIdx) }
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0x14FFFFFF).copy(alpha = 0.08f * (1f - focus)))
                                        .clickable {
                                            libScope.launch {
                                                libPagerState.animateScrollToPage(
                                                    page = idx,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.84f,
                                                        stiffness = Spring.StiffnessMediumLow
                                                    )
                                                )
                                            }
                                            if (tab == LibraryTab.LOCAL && !hasPerm) onRequestPerm()
                                        }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = title,
                                        color = if (focus > 0.5f || isBeingDragged) Color.White else VioletBlackPalette.TextSubdued,
                                        fontSize = 12.sp,
                                        fontWeight = if (focus > 0.5f || isBeingDragged) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    // Order editor button beside sub-tabs
                    Box(
                        modifier = Modifier
                            .padding(end = 14.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x1EFFFFFF))
                            .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.25f), CircleShape)
                            .clickable { showTabOrderDialog = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Порядок вкладок",
                            tint = VioletBlackPalette.AccentSoft,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                HorizontalPager(
                    state = libPagerState,
                    beyondViewportPageCount = 1,
                    key = { orderedTabs[it].name },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    when (orderedTabs[page]) {
                        LibraryTab.PLAYLISTS -> {
                            if (playlists.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                                        Text(
                                            "Создай свой плейлист с любым названием или импортируй из SoundCloud / Spotify",
                                            color = VioletBlackPalette.TextSubdued,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(Modifier.height(14.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Button(
                                                onClick = { showCreatePlaylistDialog = true },
                                                colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                                                shape = RoundedCornerShape(50)
                                            ) {
                                                Text("+ Новый плейлист")
                                            }
                                            OutlinedButton(
                                                onClick = { showImportDialog = true },
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = VioletBlackPalette.AccentSoft),
                                                border = BorderStroke(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.45f)),
                                                shape = RoundedCornerShape(50),
                                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.CloudDownload,
                                                    contentDescription = null,
                                                    tint = VioletBlackPalette.AccentSoft,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text("SC / Spotify", fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(playlists, key = { it.id }) { pl ->
                                        val cover = pl.tracks.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(VioletBlackPalette.BgCard)
                                                .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                                                .clickable { openedPlaylistId = pl.id }
                                                .padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(56.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(VioletBlackPalette.Highlight),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (cover != null) {
                                                    AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                } else {
                                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = VioletBlackPalette.AccentSoft, modifier = Modifier.size(28.dp))
                                                }
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(pl.name, color = VioletBlackPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${pl.tracks.size} трек(ов)", color = VioletBlackPalette.TextSubdued, fontSize = 12.sp)
                                            }
                                            IconButton(onClick = { renamingPlaylist = pl }) {
                                                Icon(Icons.Rounded.Edit, contentDescription = null, tint = VioletBlackPalette.TextSubdued, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        LibraryTab.DOWNLOADED -> {
                            if (downloadedTracks.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        "Скачанных треков пока нет — нажми ↓ рядом с любой песней, чтобы слушать без интернета",
                                        color = VioletBlackPalette.TextSubdued,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(24.dp)
                                    )
                                }
                            } else {
                                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                                    itemsIndexed(downloadedTracks, key = { _, t -> "dl_${t.id}" }) { idx, track ->
                                        ModernTrackRow(
                                            track = track,
                                            isActive = currentTrack?.id == track.id,
                                            isPlaying = isPlaying,
                                            isFav = vm.isFavorite(track.id),
                                            isDownloading = track.id in downloadingIds,
                                            onClick = { vm.playFromList(downloadedTracks, idx) },
                                            onToggleFav = { vm.toggleFavorite(track) },
                                            onAddToPlaylist = { onAddToPlaylist(track) },
                                            onDownload = { vm.downloadTrack(track) }
                                        )
                                    }
                                }
                            }
                        }

                        LibraryTab.FAVORITES -> {
                            if (favorites.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Пока пусто — нажми ❤️ на любом треке", color = VioletBlackPalette.TextSubdued)
                                }
                            } else {
                                val favBtnBrush = rememberIridescentPurpleBrush(phaseShift = 0.4f)
                                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                                    item(key = "fav_actions_header") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 18.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Big Play All button
                                            Row(
                                                modifier = Modifier
                                                    .weight(1.15f)
                                                    .height(52.dp)
                                                    .shadow(
                                                        elevation = 10.dp,
                                                        shape = RoundedCornerShape(18.dp),
                                                        ambientColor = VioletBlackPalette.AccentProgress,
                                                        spotColor = VioletBlackPalette.AccentSoft
                                                    )
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(favBtnBrush)
                                                    .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(18.dp))
                                                    .clickable { vm.playFromList(favorites, 0) }
                                                    .padding(horizontal = 14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(26.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Column {
                                                    Text(
                                                        text = "Слушать всё",
                                                        color = Color.White,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                    Text(
                                                        text = "${favorites.size} трек(ов)",
                                                        color = Color(0xD8FFFFFF),
                                                        fontSize = 10.5.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }

                                            // Smart Random Mix button
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(52.dp)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.34f))
                                                    .border(
                                                        1.2.dp,
                                                        Brush.verticalGradient(
                                                            listOf(
                                                                VioletBlackPalette.AccentSoft.copy(alpha = 0.55f),
                                                                VioletBlackPalette.AccentPurple.copy(alpha = 0.30f)
                                                            )
                                                        ),
                                                        RoundedCornerShape(18.dp)
                                                    )
                                                    .clickable { vm.smartShufflePlay(favorites) }
                                                    .padding(horizontal = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = VioletBlackPalette.AccentSoft,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Умный микс",
                                                    color = VioletBlackPalette.TextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                    }

                                    itemsIndexed(favorites, key = { _, t -> t.id }) { idx, track ->
                                        ModernTrackRow(
                                            track = track,
                                            isActive = currentTrack?.id == track.id,
                                            isPlaying = isPlaying,
                                            isFav = true,
                                            isDownloading = track.id in downloadingIds,
                                            onClick = { vm.playFromList(favorites, idx) },
                                            onToggleFav = { vm.toggleFavorite(track) },
                                            onAddToPlaylist = { onAddToPlaylist(track) },
                                            onDownload = { vm.downloadTrack(track) }
                                        )
                                    }
                                }
                            }
                        }

                        LibraryTab.LOCAL -> {
                            if (!hasPerm) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 18.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(VioletBlackPalette.BgElevated)
                                            .padding(18.dp)
                                    ) {
                                        Column {
                                            Text(
                                                "Разреши доступ к аудиофайлам, чтобы слушать локальную музыку (FLAC / MP3 / WAV) с телефона",
                                                color = VioletBlackPalette.TextPrimary,
                                                fontSize = 14.sp
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            Button(
                                                onClick = onRequestPerm,
                                                colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                                                shape = RoundedCornerShape(50)
                                            ) {
                                                Text("Разрешить доступ")
                                            }
                                        }
                                    }
                                }
                            } else if (localTracks.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Аудиофайлы в памяти не найдены", color = VioletBlackPalette.TextSubdued)
                                }
                            } else {
                                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
                                    itemsIndexed(localTracks, key = { _, t -> t.id }) { idx, track ->
                                        ModernTrackRow(
                                            track = track,
                                            isActive = currentTrack?.id == track.id,
                                            isPlaying = isPlaying,
                                            isFav = vm.isFavorite(track.id),
                                            onClick = { vm.playFromList(localTracks, idx) },
                                            onToggleFav = { vm.toggleFavorite(track) },
                                            onAddToPlaylist = { onAddToPlaylist(track) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        CreateOrRenamePlaylistDialog(
            title = "Новый плейлист",
            initialName = "",
            confirmLabel = "Создать",
            onDismiss = { showCreatePlaylistDialog = false },
            onConfirm = { name ->
                val pl = vm.createPlaylist(name)
                showCreatePlaylistDialog = false
                val plIdx = orderedTabs.indexOf(LibraryTab.PLAYLISTS).coerceAtLeast(0)
                libScope.launch { libPagerState.scrollToPage(plIdx) }
                openedPlaylistId = pl.id
            }
        )
    }

    renamingPlaylist?.let { pl ->
        CreateOrRenamePlaylistDialog(
            title = "Переименовать плейлист",
            initialName = pl.name,
            confirmLabel = "Сохранить",
            onDismiss = { renamingPlaylist = null },
            onConfirm = { newName ->
                vm.renamePlaylist(pl.id, newName)
                renamingPlaylist = null
            }
        )
    }

    if (showImportDialog) {
        SpotifyImportDialog(
            isImporting = isImporting,
            onDismiss = { if (!isImporting) showImportDialog = false },
            onImport = { text, customName ->
                vm.importFromSpotify(text, customName) {
                    val plIdx = orderedTabs.indexOf(LibraryTab.PLAYLISTS).coerceAtLeast(0)
                    libScope.launch { libPagerState.scrollToPage(plIdx) }
                    showImportDialog = false
                }
            }
        )
    }

    deletingPlaylist?.let { pl ->
        AlertDialog(
            onDismissRequest = { deletingPlaylist = null },
            containerColor = VioletBlackPalette.BgElevated,
            title = {
                Text("Удалить плейлист?", color = VioletBlackPalette.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    "«${pl.name}» будет удалён вместе с ${pl.tracks.size} трек(ами). Это действие нельзя отменить.",
                    color = VioletBlackPalette.TextSubdued
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePlaylist(pl.id)
                    openedPlaylistId = null
                    deletingPlaylist = null
                }) {
                    Text("Удалить", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPlaylist = null }) {
                    Text("Отмена", color = VioletBlackPalette.AccentSoft)
                }
            }
        )
    }

    if (showTabOrderDialog) {
        AlertDialog(
            onDismissRequest = { showTabOrderDialog = false },
            containerColor = VioletBlackPalette.BgElevated,
            title = {
                Text("Порядок разделов", color = VioletBlackPalette.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Перемещайте вкладки кнопками ↑ ↓ (или зажмите плашку в Медиатеке и перетащите влево/вправо):",
                        color = VioletBlackPalette.TextSubdued,
                        fontSize = 12.sp
                    )
                    orderedTabs.forEachIndexed { idx, tab ->
                        val title = when (tab) {
                            LibraryTab.PLAYLISTS -> "Плейлисты"
                            LibraryTab.DOWNLOADED -> "Скачано"
                            LibraryTab.FAVORITES -> "Избранное"
                            LibraryTab.LOCAL -> "На телефоне"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x16FFFFFF))
                                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${idx + 1}. $title", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Row {
                                IconButton(
                                    onClick = {
                                        val activeTabBefore = orderedTabs.getOrNull(libPagerState.currentPage)
                                        vm.swapLibraryTabs(idx, idx - 1)
                                        if (activeTabBefore != null) {
                                            val target = if (activeTabBefore == tab) idx - 1 else if (libPagerState.currentPage == idx - 1) idx else libPagerState.currentPage
                                            libScope.launch { libPagerState.scrollToPage(target.coerceIn(0, orderedTabs.lastIndex)) }
                                        }
                                    },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "Выше",
                                        tint = if (idx > 0) VioletBlackPalette.AccentSoft else Color(0x33FFFFFF)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val activeTabBefore = orderedTabs.getOrNull(libPagerState.currentPage)
                                        vm.swapLibraryTabs(idx, idx + 1)
                                        if (activeTabBefore != null) {
                                            val target = if (activeTabBefore == tab) idx + 1 else if (libPagerState.currentPage == idx + 1) idx else libPagerState.currentPage
                                            libScope.launch { libPagerState.scrollToPage(target.coerceIn(0, orderedTabs.lastIndex)) }
                                        }
                                    },
                                    enabled = idx < orderedTabs.lastIndex,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Ниже",
                                        tint = if (idx < orderedTabs.lastIndex) VioletBlackPalette.AccentSoft else Color(0x33FFFFFF)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTabOrderDialog = false }) {
                    Text("Готово", color = VioletBlackPalette.AccentSoft, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.resetLibraryTabOrder() }) {
                    Text("Сбросить", color = VioletBlackPalette.TextSubdued)
                }
            }
        )
    }
}

@Composable
private fun PlaylistDetailView(
    playlist: UserPlaylist,
    currentTrack: Track?,
    downloadingIds: Set<String>,
    isFavorite: (String) -> Boolean,
    onBack: () -> Unit,
    onShufflePlay: () -> Unit,
    onDownloadAll: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onToggleFav: (Track) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onDownloadTrack: (Track) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = VioletBlackPalette.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    playlist.name,
                    color = VioletBlackPalette.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("${playlist.tracks.size} трек(ов)", color = VioletBlackPalette.TextSubdued, fontSize = 12.sp)
            }
            if (playlist.tracks.isNotEmpty()) {
                IconButton(onClick = onDownloadAll) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = VioletBlackPalette.AccentSoft)
                }
            }
            IconButton(onClick = onRename) {
                Icon(Icons.Rounded.Edit, contentDescription = null, tint = VioletBlackPalette.TextSubdued)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = VioletBlackPalette.ErrorColor)
            }
        }

        if (playlist.tracks.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onPlayIndex(0) },
                    colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Слушать")
                }
                FilledTonalButton(
                    onClick = onShufflePlay,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0x1EFFFFFF),
                        contentColor = VioletBlackPalette.AccentSoft
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Shuffle+")
                }
            }
        }

        if (playlist.tracks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Плейлист пуст — добавь треки кнопкой + рядом с песней", color = VioletBlackPalette.TextSubdued, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(playlist.tracks, key = { _, t -> "${playlist.id}_${t.id}" }) { idx, track ->
                    ModernTrackRow(
                        track = track,
                        isActive = currentTrack?.id == track.id,
                        isFav = isFavorite(track.id),
                        isDownloading = track.id in downloadingIds,
                        onClick = { onPlayIndex(idx) },
                        onToggleFav = { onToggleFav(track) },
                        onRemoveFromPlaylist = { onRemoveTrack(track.id) },
                        onDownload = { onDownloadTrack(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileLoginDialog(
    vm: PlayerViewModel,
    onDismiss: () -> Unit
) {
    val authUser by vm.authUser.collectAsState()
    val isAuthBusy by vm.isAuthBusy.collectAsState()
    var showPhoneField by remember { mutableStateOf(false) }
    var phoneInput by remember { mutableStateOf("") }
    var showUsernameField by remember { mutableStateOf(false) }
    var usernameInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VioletBlackPalette.BgElevated,
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = VioletBlackPalette.AccentSoft,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Профиль", color = VioletBlackPalette.TextPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column {
                if (authUser != null) {
                    // Email
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Mail, null, tint = VioletBlackPalette.AccentSoft, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(authUser?.email ?: "", color = VioletBlackPalette.TextPrimary, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(8.dp))

                    // Username (отображается как "Вас зовут" с возможностью смены)
                    if (showUsernameField) {
                        OutlinedTextField(
                            value = usernameInput,
                            onValueChange = { usernameInput = it },
                            label = { Text("Имя пользователя") },
                            singleLine = true,
                            enabled = !isAuthBusy,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            colors = violetFieldColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { vm.updateUsername(usernameInput) { ok -> if (ok) showUsernameField = false } },
                                enabled = !isAuthBusy && usernameInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Сохранить", fontSize = 12.sp)
                            }
                            TextButton(onClick = { showUsernameField = false }) {
                                Text("Отмена", color = VioletBlackPalette.TextSubdued, fontSize = 12.sp)
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Person, null, tint = VioletBlackPalette.AccentSoft, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(authUser?.username ?: "", color = VioletBlackPalette.TextSubdued, fontSize = 13.sp)
                            Spacer(Modifier.width(6.dp))
                            TextButton(onClick = { usernameInput = authUser?.username ?: ""; showUsernameField = true }, enabled = !isAuthBusy) {
                                Text("Изменить", color = VioletBlackPalette.AccentSoft, fontSize = 11.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))

                    // Phone — управление
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Phone, null, tint = VioletBlackPalette.AccentSoft, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        val currentPhone = authUser?.phone?.takeIf { it.isNotBlank() }
                        if (currentPhone != null) {
                            Text(currentPhone, color = VioletBlackPalette.TextPrimary, fontSize = 13.sp)
                        } else {
                            TextButton(onClick = { showPhoneField = !showPhoneField }, enabled = !isAuthBusy) {
                                Text("+ Добавить телефон", color = VioletBlackPalette.AccentSoft, fontSize = 12.sp)
                            }
                        }
                        if (currentPhone != null && !showPhoneField) {
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { phoneInput = currentPhone; showPhoneField = true }, enabled = !isAuthBusy) {
                                Text("Изменить", color = VioletBlackPalette.AccentSoft, fontSize = 11.sp)
                            }
                        }
                    }
                    if (showPhoneField) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it },
                            label = { Text("Номер телефона") },
                            placeholder = { Text("+79991234567") },
                            singleLine = true,
                            enabled = !isAuthBusy,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            colors = violetFieldColors(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { vm.updatePhone(phoneInput) { ok -> if (ok) showPhoneField = false } },
                                enabled = !isAuthBusy && phoneInput.length >= 5,
                                colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Сохранить", fontSize = 12.sp)
                            }
                            TextButton(onClick = { showPhoneField = false }) {
                                Text("Отмена", color = VioletBlackPalette.TextSubdued, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))

                    Text(
                        "Аккаунт создан: ${authUser?.createdAt?.take(10) ?: "—"}",
                        color = VioletBlackPalette.TextSubdued,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Сессия восстанавливается автоматически",
                        color = VioletBlackPalette.TextSubdued,
                        fontSize = 10.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                shape = RoundedCornerShape(50)
            ) {
                Text("Закрыть")
            }
        },
        dismissButton = {
            TextButton(
                onClick = { vm.logoutAccount() },
                enabled = !isAuthBusy
            ) {
                Text("Выйти из аккаунта", color = VioletBlackPalette.ErrorColor)
            }
        }
    )
}

@Composable
private fun WidgetPickerDialog(
    onSelectWidget: (Class<*>, String) -> Unit,
    onDismiss: () -> Unit,
    onSuppressFuture: () -> Unit
) {
    // Плавное появление контента диалога (fadeIn + мягкий подъём + scale)
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val enterAlpha by animateFloatAsState(if (entered) 1f else 0f, tween(240), label = "wpAlpha")
    val enterY by animateFloatAsState(if (entered) 0f else 40f, tween(300, easing = FastOutSlowInEasing), label = "wpY")
    val enterScale by animateFloatAsState(if (entered) 1f else 0.94f, tween(300, easing = FastOutSlowInEasing), label = "wpScale")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .graphicsLayer {
                    alpha = enterAlpha
                    translationY = enterY
                    scaleX = enterScale
                    scaleY = enterScale
                }
                .shadow(24.dp, RoundedCornerShape(30.dp))
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(VioletBlackPalette.GlassBase, VioletBlackPalette.BgMain)
                    )
                )
                .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.28f), RoundedCornerShape(30.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(VioletBlackPalette.AccentProgress.copy(alpha = 0.16f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Widgets,
                    contentDescription = null,
                    tint = VioletBlackPalette.AccentSoft,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Виджеты рабочего стола",
                    color = VioletBlackPalette.AccentSoft,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = "Добавь виджет VibeMusic",
                color = VioletBlackPalette.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Выбери один из 5 стилей — управление музыкой, волной и прозрачным текстом прямо с главного экрана",
                color = VioletBlackPalette.TextSubdued,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )

            Spacer(Modifier.height(14.dp))

            // Rounded menu housing the 5 widgets
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0x14FFFFFF))
                    .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.15f), RoundedCornerShape(24.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WidgetMenuOptionCard(
                    title = "Прозрачный текст",
                    sizeLabel = "4×2",
                    description = "Живой плавно бегущий текст на размытой и прозрачной обложке трека",
                    previewType = 3,
                    onAdd = { onSelectWidget(VioletLyricsGlassWidgetProvider::class.java, "Прозрачный текст (4×2)") }
                )
                WidgetMenuOptionCard(
                    title = "Прозрачный текст (большой)",
                    sizeLabel = "4×3",
                    description = "Увеличенный виджет 4×3 с размытой обложкой и большим пространством под живой текст",
                    previewType = 3,
                    onAdd = { onSelectWidget(VioletLyricsLargeWidgetProvider::class.java, "Прозрачный текст (4×3)") }
                )
                WidgetMenuOptionCard(
                    title = "Мини-плеер",
                    sizeLabel = "4×1",
                    description = "Компактная полоска с обложкой, названием и быстрыми кнопками паузы и переключения",
                    previewType = 0,
                    onAdd = { onSelectWidget(VioletMiniWidgetProvider::class.java, "Мини-плеер (4×1)") }
                )
                WidgetMenuOptionCard(
                    title = "Карточка + Текст",
                    sizeLabel = "4×2",
                    description = "Большой виджет с живой строчкой текста песни и кнопкой запуска умной волны",
                    previewType = 1,
                    onAdd = { onSelectWidget(VioletCardWidgetProvider::class.java, "Карточка + Текст (4×2)") }
                )
                WidgetMenuOptionCard(
                    title = "Волна и EQ",
                    sizeLabel = "2×2",
                    description = "Запуск персональной волны в один тап и мгновенное переключение чистого звука",
                    previewType = 2,
                    onAdd = { onSelectWidget(VioletWaveWidgetProvider::class.java, "Волна и EQ (2×2)") }
                )
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onSuppressFuture) {
                    Text(
                        text = "Не показывать",
                        color = VioletBlackPalette.TextSubdued,
                        fontSize = 12.sp
                    )
                }
                FilledTonalButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0x22FFFFFF),
                        contentColor = VioletBlackPalette.TextPrimary
                    )
                ) {
                    Text("Позже", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun WidgetMenuOptionCard(
    title: String,
    sizeLabel: String,
    description: String,
    previewType: Int,
    onAdd: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(VioletBlackPalette.BgElevated)
            .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.20f), RoundedCornerShape(20.dp))
            .clickable(onClick = onAdd)
            .padding(12.dp)
    ) {
        // Mini visual preview of the widget
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(VioletBlackPalette.DeepCardStart, VioletBlackPalette.DeepCardEnd)
                    )
                )
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            when (previewType) {
                0 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(VioletBlackPalette.AccentPurple),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth(0.65f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xCCFFFFFF)))
                            Spacer(Modifier.height(4.dp))
                            Box(Modifier.fillMaxWidth(0.4f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(VioletBlackPalette.AccentSoft.copy(alpha = 0.42f)))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Box(
                                modifier = Modifier.size(22.dp).clip(CircleShape).background(VioletBlackPalette.AccentPurple),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                            Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                1 -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(VioletBlackPalette.AccentPurple),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Сейчас играет", color = VioletBlackPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Text("♪ Живая строчка текста песни...", color = VioletBlackPalette.AccentSoft, fontSize = 10.sp)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(VioletBlackPalette.AccentPurple)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text("Волна", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                3 -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("прошлая строчка", color = Color(0x59FFFFFF), fontSize = 9.sp)
                        Text(
                            "♪ Живая строчка текста...",
                            style = TextStyle(
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                shadow = Shadow(color = Color(0xCCFFFFFF), offset = Offset(0f, 0f), blurRadius = 14f)
                            )
                        )
                        Text("следующая строчка", color = Color(0x73FFFFFF), fontSize = 9.sp)
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(VioletBlackPalette.AccentPurple),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("Умная волна", color = VioletBlackPalette.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(VioletBlackPalette.AccentSoft.copy(alpha = 0.16f))
                                .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.34f), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text("EQ: Чистый", color = VioletBlackPalette.AccentSoft, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        color = VioletBlackPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(VioletBlackPalette.AccentSoft.copy(alpha = 0.15f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = sizeLabel,
                            color = VioletBlackPalette.AccentSoft,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    color = VioletBlackPalette.TextSubdued,
                    fontSize = 11.sp,
                    lineHeight = 14.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = onAdd,
                colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text("Добавить", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun CreateOrRenamePlaylistDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VioletBlackPalette.BgElevated,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title, color = VioletBlackPalette.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("Любое название...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                shape = RoundedCornerShape(50)
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена", color = VioletBlackPalette.TextSubdued)
            }
        }
    )
}

@Composable
private fun AddToPlaylistDialog(
    vm: PlayerViewModel,
    track: Track,
    onDismiss: () -> Unit
) {
    val playlists by vm.playlists.collectAsState()
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VioletBlackPalette.BgElevated,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Добавить в плейлист", color = VioletBlackPalette.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "${track.title} — ${track.artist}",
                    color = VioletBlackPalette.AccentSoft,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(10.dp))
                playlists.forEach { pl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(VioletBlackPalette.BgCard)
                            .clickable {
                                vm.addTrackToPlaylist(pl.id, track)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(pl.name, color = VioletBlackPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("${pl.tracks.size}", color = VioletBlackPalette.TextSubdued, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Или создай новый плейлист...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            if (newName.isNotBlank()) {
                Button(
                    onClick = {
                        vm.createPlaylist(newName, track)
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VioletBlackPalette.AccentPurple),
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Создать и добавить")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть", color = VioletBlackPalette.TextSubdued)
            }
        }
    )
}

/// Единая палитра полей ввода для всех вторичных экранов (импорт, аккаунт):
/// фокус — акцентный цвет темы, фон — полупрозрачная карточка, рамка — мягкий акцент.
@Composable
private fun violetFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = VioletBlackPalette.AccentPurple,
    unfocusedBorderColor = VioletBlackPalette.AccentSoft.copy(alpha = 0.28f),
    focusedLabelColor = VioletBlackPalette.AccentSoft,
    unfocusedLabelColor = VioletBlackPalette.TextSubdued,
    focusedTextColor = VioletBlackPalette.TextPrimary,
    unfocusedTextColor = VioletBlackPalette.TextPrimary,
    cursorColor = VioletBlackPalette.AccentSoft,
    focusedContainerColor = VioletBlackPalette.BgCard.copy(alpha = 0.40f),
    unfocusedContainerColor = VioletBlackPalette.BgCard.copy(alpha = 0.25f),
    disabledBorderColor = VioletBlackPalette.TextSubdued.copy(alpha = 0.20f),
    disabledLabelColor = VioletBlackPalette.TextSubdued.copy(alpha = 0.55f),
    disabledTextColor = VioletBlackPalette.TextSubdued,
    disabledContainerColor = VioletBlackPalette.BgCard.copy(alpha = 0.15f)
)

/// Чип-бейдж сервиса (SoundCloud / Spotify) в диалогах импорта
@Composable
private fun ServiceBadgeChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            label,
            color = VioletBlackPalette.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SpotifyImportDialog(
    isImporting: Boolean,
    onDismiss: () -> Unit,
    onImport: (String, String) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var playlistName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VioletBlackPalette.BgElevated,
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(VioletBlackPalette.ShimmerA, VioletBlackPalette.ShimmerD)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "Импорт треков",
                    color = VioletBlackPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }
        },
        text = {
            Column {
                Text(
                    "Вставь ссылку на плейлист, профиль, лайки или трек из SoundCloud или Spotify — либо список песен (Исполнитель - Название).",
                    color = VioletBlackPalette.TextSubdued,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ServiceBadgeChip(
                        label = "SoundCloud",
                        icon = Icons.Rounded.Cloud,
                        accent = Color(0xFFFF5500)
                    )
                    ServiceBadgeChip(
                        label = "Spotify",
                        icon = Icons.Rounded.LibraryMusic,
                        accent = Color(0xFF1DB954)
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    label = { Text("Название плейлиста (необязательно)") },
                    singleLine = true,
                    enabled = !isImporting,
                    colors = violetFieldColors(),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = VioletBlackPalette.AccentSoft,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            "https://soundcloud.com/username/likes\nhttps://open.spotify.com/playlist/...\nили Miyagi - Captain",
                            color = VioletBlackPalette.TextSubdued.copy(alpha = 0.6f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    },
                    minLines = 3,
                    maxLines = 5,
                    enabled = !isImporting,
                    colors = violetFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(inputText, playlistName) },
                enabled = !isImporting && inputText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VioletBlackPalette.AccentPurple,
                    disabledContainerColor = VioletBlackPalette.BgCard,
                    disabledContentColor = VioletBlackPalette.TextSubdued
                ),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
            ) {
                if (isImporting) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Загрузка...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Импортировать")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isImporting) {
                Text("Отмена", color = VioletBlackPalette.TextSubdued)
            }
        }
    )
}

@Composable
private fun AudioSettingsScreen(vm: PlayerViewModel) {
    val eqEnabled by vm.eqEnabled.collectAsState()
    val bands by vm.eqBands.collectAsState()
    val activePresetId by vm.activePresetId.collectAsState()
    val currentTrack by vm.currentTrack.collectAsState()
    val glass by vm.glassSettings.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Тема и Звук",
            color = VioletBlackPalette.TextPrimary,
            fontSize = 25.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(Modifier.height(14.dp))

        // Color Theme Selector Card (Чёрно-фиолетовая / Чёрно-синяя)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.24f))
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(Color(0x50FFFFFF), VioletBlackPalette.AccentSoft.copy(alpha = 0.22f))
                    ),
                    RoundedCornerShape(22.dp)
                )
                .padding(16.dp)
        ) {
            Column {
                Text(
                    "Цветовая тема",
                    color = VioletBlackPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "Оформление приложения, переливов и виджетов",
                    color = VioletBlackPalette.TextSubdued,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(
                        Triple(AppColorTheme.VIOLET, VioletObsidianPalette.bgMain, listOf(VioletObsidianPalette.shimmerA, VioletObsidianPalette.shimmerD)),
                        Triple(AppColorTheme.BLACK_BLUE, BlueObsidianPalette.bgMain, listOf(BlueObsidianPalette.shimmerA, BlueObsidianPalette.shimmerD)),
                        Triple(AppColorTheme.ZULU, ZuluPalette.bgMain, listOf(ZuluPalette.shimmerB, ZuluPalette.shimmerD))
                    ).forEach { (themeObj, bgCol, gradColors) ->
                        val active = glass.themeId == themeObj.id
                        val cardScale by animateFloatAsState(
                            targetValue = if (active) 1.02f else 1f,
                            animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMediumLow),
                            label = "themeCardScale"
                        )
                        val borderCol by animateColorAsState(
                            targetValue = if (active) VioletBlackPalette.AccentSoft else Color(0x28FFFFFF),
                            animationSpec = tween(250),
                            label = "themeBorder"
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    scaleX = cardScale
                                    scaleY = cardScale
                                }
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) VioletBlackPalette.Highlight else Color(0x14FFFFFF))
                                .border(if (active) 1.5.dp else 1.dp, borderCol, RoundedCornerShape(16.dp))
                                .clickable { vm.setAppTheme(themeObj.id) }
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(bgCol)
                                    .border(
                                        3.dp,
                                        Brush.linearGradient(gradColors),
                                        CircleShape
                                    )
                            )
                            Spacer(Modifier.width(9.dp))
                            Text(
                                text = themeObj.label,
                                color = if (active) Color.White else VioletBlackPalette.TextSubdued,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 2,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Frosted Glass Theme Settings Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.24f))
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(Color(0x50FFFFFF), VioletBlackPalette.AccentSoft.copy(alpha = 0.22f))
                    ),
                    RoundedCornerShape(22.dp)
                )
                .padding(16.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Прозрачно-размытая тема",
                            color = VioletBlackPalette.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            "Стеклянный эффект по всему приложению и в тексте",
                            color = VioletBlackPalette.TextSubdued,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = glass.enabled,
                        onCheckedChange = { vm.setGlassEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VioletBlackPalette.AccentPurple
                        )
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Quick Glass Presets
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Triple("Стекло", 0.45f, 36f),
                        Triple("Воздушный блюр", 0.65f, 56f),
                        Triple("Лёгкий неон", 0.72f, 18f),
                        Triple("Чёткий", 0.55f, 8f)
                    ).forEach { (name, tr, bl) ->
                        val isMatch = glass.enabled &&
                            kotlin.math.abs(glass.transparency - tr) < 0.04f &&
                            kotlin.math.abs(glass.blurDp - bl) < 3f
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (isMatch) VioletBlackPalette.AccentPurple
                                    else Color(0x1CFFFFFF)
                                )
                                .clickable { vm.applyGlassPreset(true, tr, bl) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                name,
                                color = if (isMatch) Color.White else VioletBlackPalette.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Transparency Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Прозрачность", color = VioletBlackPalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("${(glass.transparency * 100f).roundToInt()}%", color = VioletBlackPalette.AccentSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                var dragTransparency by remember { mutableStateOf(glass.transparency) }
                Slider(
                    value = dragTransparency,
                    onValueChange = { dragTransparency = it; vm.setGlassTransparency(it) },
                    onValueChangeFinished = { vm.commitGlassTransparency() },
                    valueRange = 0.05f..0.90f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = VioletBlackPalette.AccentSoft,
                        inactiveTrackColor = VioletBlackPalette.ProgressTrack
                    )
                )

                // Blur Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Размытость", color = VioletBlackPalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("${glass.blurDp.roundToInt()} dp", color = VioletBlackPalette.AccentSoft, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                var dragBlurDp by remember { mutableStateOf(glass.blurDp) }
                Slider(
                    value = dragBlurDp,
                    onValueChange = { dragBlurDp = it; vm.setGlassBlurDp(it) },
                    onValueChangeFinished = { vm.commitGlassBlurDp() },
                    valueRange = 0f..72f,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = VioletBlackPalette.AccentPurple,
                        inactiveTrackColor = VioletBlackPalette.ProgressTrack
                    )
                )

                // Live Preview inside settings
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(VioletBlackPalette.BgMain),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (glass.blurDp > 0f && glass.enabled) Modifier.blur((glass.blurDp * 0.45f).dp) else Modifier)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(VioletBlackPalette.AccentPurple, VioletBlackPalette.DeepCardStart, VioletBlackPalette.AccentSoft)
                                )
                            )
                            .alpha(if (glass.enabled) (0.25f + glass.transparency * 0.65f).coerceIn(0.2f, 0.95f) else 0.15f)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(glass.cardColor(VioletBlackPalette.BgElevated, minAlpha = 0.18f))
                            .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (glass.enabled) "Живой предпросмотр стекла • ${glass.blurDp.roundToInt()} dp" else "Стекло отключено (тёмная тема)",
                            color = VioletBlackPalette.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Видеообложки (клипы) toggle
        val canvasClipsOn by vm.canvasClipsEnabled.collectAsState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.28f))
                .border(1.dp, Color(0x2AFFFFFF), RoundedCornerShape(20.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Видеообложки (клипы)",
                    color = VioletBlackPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "Показывать клипы на обложке, если доступны",
                    color = VioletBlackPalette.TextSubdued,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = canvasClipsOn,
                onCheckedChange = { vm.setCanvasClipsEnabled(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = VioletBlackPalette.AccentPurple,
                    uncheckedThumbColor = VioletBlackPalette.TextSubdued,
                    uncheckedTrackColor = VioletBlackPalette.ProgressTrack
                )
            )
        }

        Spacer(Modifier.height(14.dp))

        // Выбор качества аудио (Низкое / Среднее / Высокое / Максимальное)
        val audioQuality by vm.audioQuality.collectAsState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.28f))
                .border(1.dp, Color(0x2AFFFFFF), RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Text(
                "Качество аудио",
                color = VioletBlackPalette.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(
                audioQuality.hint,
                color = VioletBlackPalette.TextSubdued,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioQuality.entries.forEach { q ->
                    val selected = q == audioQuality
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) VioletBlackPalette.AccentPurple else VioletBlackPalette.BgCard)
                            .clickable { vm.setAudioQuality(q) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            q.label,
                            color = if (selected) Color.White else VioletBlackPalette.TextSubdued,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Default Music Player Card
        val settingsCtx = LocalContext.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.24f))
                .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
                .clickable {
                    try {
                        settingsCtx.startActivity(
                            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Throwable) {
                        settingsCtx.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${settingsCtx.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Музыка по умолчанию",
                    color = VioletBlackPalette.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Назначить VibeMusic основным плеером и открывать любые аудиофайлы",
                    color = VioletBlackPalette.TextSubdued,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(VioletBlackPalette.AccentPurple)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text("Выбрать", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.26f))
                .border(1.dp, VioletBlackPalette.AccentSoft.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Чистый звук без клиппинга",
                            color = VioletBlackPalette.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            "Нормализация отключена • Лимитер -0.3 дБ",
                            color = VioletBlackPalette.TextSubdued,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = eqEnabled,
                        onCheckedChange = { vm.setEqEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VioletBlackPalette.AccentPurple
                        )
                    )
                }

                currentTrack?.let { tr ->
                    if (tr.formatInfo.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(VioletBlackPalette.AccentProgress.copy(alpha = 0.16f))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(tr.formatInfo, color = VioletBlackPalette.AccentSoft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            vm.audioEngine.presets.forEach { preset ->
                val selected = activePresetId == preset.id
                val presetBg by animateColorAsState(
                    targetValue = if (selected) VioletBlackPalette.AccentPurple else Color(0x14FFFFFF),
                    animationSpec = tween(220),
                    label = "eqPresetBg"
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(presetBg)
                        .clickable { vm.applyEqPreset(preset) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(preset.name, color = if (selected) Color.White else VioletBlackPalette.TextPrimary, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0x10FFFFFF))
                .padding(16.dp)
        ) {
            Column {
                bands.forEachIndexed { idx, band ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = band.label,
                            color = VioletBlackPalette.TextPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier.width(62.dp)
                        )
                        Slider(
                            value = band.gainDb,
                            onValueChange = { vm.setBandGain(idx, (it * 2f).roundToInt() / 2f) },
                            valueRange = -12f..6f,
                            enabled = eqEnabled,
                            colors = SliderDefaults.colors(
                                thumbColor = VioletBlackPalette.AccentSoft,
                                activeTrackColor = VioletBlackPalette.AccentPurple,
                                inactiveTrackColor = VioletBlackPalette.ProgressTrack
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${if (band.gainDb > 0) "+" else ""}${"%.1f".format(band.gainDb)}",
                            color = VioletBlackPalette.AccentSoft,
                            fontSize = 12.sp,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(42.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun FloatingMiniPlayer(
    track: Track,
    isPlaying: Boolean,
    isLoading: Boolean,
    posMs: Long,
    durMs: Long,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenFull: () -> Unit
) {
    val glass = LocalGlassTheme.current
    val targetProgress = if (durMs > 0) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(120, easing = LinearEasing),
        label = "miniPlayerProgress"
    )
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .shadow(16.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.28f))
            .border(
                1.dp,
                Brush.verticalGradient(
                    listOf(Color(0x48FFFFFF), VioletBlackPalette.AccentSoft.copy(alpha = 0.19f))
                ),
                RoundedCornerShape(18.dp)
            )
            .pointerInput(track.id) {
                detectVerticalDragGestures(
                    onDragStart = { dragAccumY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        dragAccumY += dragAmount
                        if (dragAccumY < -36f) {
                            dragAccumY = 0f
                            onOpenFull()
                        }
                    },
                    onDragEnd = { dragAccumY = 0f },
                    onDragCancel = { dragAccumY = 0f }
                )
            }
            .clickable(onClick = onOpenFull)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VioletBlackPalette.BgElevated)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = VioletBlackPalette.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    color = VioletBlackPalette.TextSubdued,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isLoading) {
                CircularProgressIndicator(
                    color = VioletBlackPalette.AccentSoft,
                    strokeWidth = 2.dp,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(22.dp)
                )
            } else {
                val miniPlayPress = rememberPressScale()
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .then(miniPlayPress.second)
                        .clip(CircleShape)
                        .background(VioletBlackPalette.AccentPurple)
                        .clickable(
                            interactionSource = miniPlayPress.first,
                            indication = null,
                            onClick = onTogglePlay
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = {
                            (scaleIn(tween(150), initialScale = 0.7f) + fadeIn(tween(150)))
                                .togetherWith(scaleOut(tween(120), targetScale = 0.7f) + fadeOut(tween(120)))
                        },
                        label = "miniPlayIcon"
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Пауза" else "Играть",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            IconButton(onClick = onNext, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = VioletBlackPalette.TextPrimary)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(VioletBlackPalette.ProgressTrack)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .fillMaxHeight()
                    .background(
                        Brush.horizontalGradient(
                            listOf(VioletBlackPalette.AccentPurple, VioletBlackPalette.AccentSoft)
                        )
                    )
            )
        }
    }
}

private enum class PlayerVisualMode(val label: String) {
    COVER("Обложка"),
    LYRICS("Текст")
}

@Composable
private fun FullAppPlayerScreen(
    vm: PlayerViewModel,
    track: Track,
    onAddToPlaylist: () -> Unit,
    onDragProgress: (Float) -> Unit,
    onSwipeClosed: () -> Unit,
    onClose: () -> Unit
) {
    val isPlaying by vm.isPlaying.collectAsState()
    val posMs by vm.positionMs.collectAsState()
    val durMs by vm.durationMs.collectAsState()
    val lyrics by vm.lyrics.collectAsState()
    val isLoadingLyrics by vm.isLoadingLyrics.collectAsState()
    val lyricOffsetMs by vm.lyricOffsetMs.collectAsState()
    val lyricSpeed by vm.lyricSpeed.collectAsState()
    val lyricSpeedIsAuto by vm.lyricSpeedIsAuto.collectAsState()
    val activeCanvasClip by vm.canvasClip.collectAsState()
    val repeatOne by vm.repeatOne.collectAsState()
    val playbackSpeed by vm.playbackSpeed.collectAsState()
    val playbackPitchShift by vm.playbackPitchShift.collectAsState()
    var showSpeedControls by rememberSaveable { mutableStateOf(false) }
    val loopA by vm.loopA.collectAsState()
    val loopB by vm.loopB.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val downloadingIds by vm.downloadingIds.collectAsState()
    val isFav = favorites.any { it.id == track.id }
    val isDownloading = track.id in downloadingIds
    val glass = LocalGlassTheme.current

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { PlayerVisualMode.entries.size })
    val coroutineScope = rememberCoroutineScope()
    var isSeeking by remember(track.id) { mutableStateOf(false) }
    var dragPos by remember(track.id) { mutableFloatStateOf(0f) }

    var videoFrameReady by remember(activeCanvasClip?.videoUrl, track.id) { mutableStateOf(false) }
    val dismissY = remember { Animatable(0f) }
    var containerHeightPx by remember { mutableFloatStateOf(1600f) }

    LaunchedEffect(dismissY.value, containerHeightPx) {
        val alpha = (1f - dismissY.value / (containerHeightPx * 0.65f).coerceAtLeast(1f)).coerceIn(0f, 1f)
        onDragProgress(alpha)
    }

    suspend fun settleOrDismiss(velocityY: Float) {
        if (dismissY.value > 210f || velocityY > 850f) {
            onDragProgress(0f)
            dismissY.animateTo(
                targetValue = containerHeightPx,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
            )
            onSwipeClosed()
        } else {
            dismissY.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
            )
            onDragProgress(1f)
        }
    }

    val dismissNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (dismissY.value > 0f && available.y < 0f) {
                    val consumedY = maxOf(available.y, -dismissY.value)
                    coroutineScope.launch {
                        dismissY.snapTo((dismissY.value + consumedY).coerceAtLeast(0f))
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    coroutineScope.launch {
                        dismissY.snapTo((dismissY.value + available.y).coerceAtLeast(0f))
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dismissY.value > 0f) {
                    settleOrDismiss(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val displayDurMs = (if (durMs > 1000L) durMs else track.durationMs).coerceAtLeast(1L)
    val maxSliderMs = displayDurMs.toFloat()
    val sliderValue = (if (isSeeking) dragPos else posMs.toFloat()).coerceIn(0f, maxSliderMs)
    val isLyricsMode by remember {
        derivedStateOf { pagerState.currentPage == PlayerVisualMode.LYRICS.ordinal }
    }
    val pagerProgress by remember {
        derivedStateOf { (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f) }
    }
    val showVideoStage = activeCanvasClip != null && videoFrameReady
    val dragFraction = (dismissY.value / (containerHeightPx * 0.65f).coerceAtLeast(1f)).coerceIn(0f, 1f)
    val scaleFactor = 1f - dragFraction * 0.06f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerHeightPx = it.height.toFloat().coerceAtLeast(1200f) }
            .graphicsLayer {
                translationY = dismissY.value
                scaleX = scaleFactor
                scaleY = scaleFactor
                shape = RoundedCornerShape((dragFraction * 32f).dp)
                clip = dragFraction > 0.01f
            }
            .nestedScroll(dismissNestedScroll)
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    coroutineScope.launch {
                        dismissY.snapTo((dismissY.value + delta).coerceAtLeast(0f))
                    }
                },
                onDragStopped = { velocity ->
                    coroutineScope.launch { settleOrDismiss(velocity) }
                }
            )
            .background(VioletBlackPalette.BgMain)
    ) {
        GlassAmbientBackdrop(
            artworkUrl = track.artworkUrl,
            karaoke = isLyricsMode,
            isPlaying = isPlaying
        )
        activeCanvasClip?.let { clip ->
            CanvasVideoPlayer(
                canvasClip = clip,
                isPlaying = isPlaying,
                visibility = 1f,
                blurFraction = pagerProgress,
                onVideoReadyChanged = { ready -> videoFrameReady = ready }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Subtle top swipe-down handle pill
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x55FFFFFF))
            )
            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = VioletBlackPalette.TextPrimary, modifier = Modifier.size(28.dp))
                }

                // Sliding iridescent purple toggle between Обложка and Текст
                val playerModeBrush = rememberIridescentPurpleBrush(phaseShift = 0.6f)
                BoxWithConstraints(
                    modifier = Modifier
                        .width(184.dp)
                        .clip(RoundedCornerShape(50))
                        .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.30f))
                        .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(50))
                        .padding(3.dp)
                ) {
                    val slotW = maxWidth / 2f
                    Box(
                        modifier = Modifier
                            .offset(x = slotW * pagerProgress)
                            .width(slotW)
                            .height(26.dp)
                            .clip(RoundedCornerShape(50))
                            .background(playerModeBrush)
                            .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(50))
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerVisualMode.entries.forEach { mode ->
                            val focus = (1f - kotlin.math.abs(pagerProgress - mode.ordinal)).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(
                                                page = mode.ordinal,
                                                animationSpec = spring(
                                                    dampingRatio = 0.84f,
                                                    stiffness = Spring.StiffnessMediumLow
                                                )
                                            )
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    mode.label,
                                    color = if (focus > 0.5f) Color.White else VioletBlackPalette.TextSubdued,
                                    fontSize = 11.sp,
                                    fontWeight = if (focus > 0.5f) FontWeight.Bold else FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Row {
                    if (!track.isLocal) {
                        IconButton(onClick = { vm.downloadTrack(track) }, modifier = Modifier.size(36.dp)) {
                            when {
                                isDownloading -> CircularProgressIndicator(color = VioletBlackPalette.AccentSoft, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                !track.downloadedUri.isNullOrBlank() -> Icon(Icons.Rounded.DownloadDone, contentDescription = "Трек скачан", tint = VioletBlackPalette.AccentSoft, modifier = Modifier.size(20.dp))
                                else -> Icon(Icons.Rounded.Download, contentDescription = "Скачать трек", tint = VioletBlackPalette.TextPrimary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                    IconButton(onClick = onAddToPlaylist, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Добавить в плейлист", tint = VioletBlackPalette.TextPrimary, modifier = Modifier.size(20.dp))
                    }
                    AnimatedFavoriteButton(
                        trackKey = "full_${track.id}",
                        isFav = isFav,
                        onToggle = { vm.toggleFavorite(track) },
                        buttonSize = 36.dp,
                        iconSize = 20.dp,
                        inactiveTint = VioletBlackPalette.TextSubdued
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                when (PlayerVisualMode.entries[page]) {
                    PlayerVisualMode.COVER -> {
                        val coverAlpha by animateFloatAsState(
                            targetValue = if (showVideoStage) 0f else 1f,
                            animationSpec = tween(420),
                            label = "staticCoverCrossfade"
                        )
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (coverAlpha > 0.01f) {
                                StaticCoverImage(
                                    artworkUrl = track.artworkUrl,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .fillMaxWidth(0.86f)
                                        .aspectRatio(1f)
                                        .alpha(coverAlpha)
                                )
                            }

                            // Source badge pill when real clip is active
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showVideoStage && activeCanvasClip != null,
                                enter = fadeIn(tween(300)) + scaleIn(tween(300), initialScale = 0.85f),
                                exit = fadeOut(tween(200)),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(bottom = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.34f))
                                        .border(1.dp, Color(0x36FFFFFF), RoundedCornerShape(50))
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Videocam,
                                        contentDescription = null,
                                        tint = VioletBlackPalette.AccentSoft,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = activeCanvasClip?.sourceLabel ?: "Клип",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                    PlayerVisualMode.LYRICS -> {
                        KaraokeLyricsView(
                            track = track,
                            lyrics = lyrics,
                            isLoading = isLoadingLyrics,
                            isPlaying = isPlaying,
                            positionMs = posMs,
                            lyricOffsetMs = lyricOffsetMs,
                            lyricSpeed = lyricSpeed,
                            lyricSpeedIsAuto = lyricSpeedIsAuto,
                            playbackSpeed = playbackSpeed,
                            onSeek = { rawLineTimeMs ->
                                val leadMs = (120f * lyricSpeed.coerceAtLeast(0.1f) * playbackSpeed.coerceAtLeast(0.1f)).toLong()
                                val targetMs = ((rawLineTimeMs - lyricOffsetMs - leadMs) / lyricSpeed.coerceAtLeast(0.5f))
                                    .toLong()
                                    .coerceAtLeast(0L)
                                vm.seekTo(targetMs)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = showVideoStage && !isLyricsMode,
                    enter = fadeIn(tween(280)) + scaleIn(tween(280), initialScale = 0.8f),
                    exit = fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.8f)
                ) {
                    AsyncImage(
                        model = track.artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, Color(0x45FFFFFF), RoundedCornerShape(12.dp))
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = VioletBlackPalette.TextPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = track.artist,
                            color = VioletBlackPalette.TextSubdued,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (track.formatInfo.isNotBlank()) {
                            Text(
                                text = track.formatInfo,
                                color = VioletBlackPalette.AccentSoft,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                        Text(
                            text = "${"%.2f".format(java.util.Locale.US, playbackSpeed)}×",
                            color = if (playbackSpeed != 1.0f || showSpeedControls) Color.White else VioletBlackPalette.AccentSoft,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (playbackSpeed != 1.0f || showSpeedControls)
                                        VioletBlackPalette.AccentPurple.copy(alpha = 0.65f)
                                    else Color(0x1CFFFFFF)
                                )
                                .clickable { showSpeedControls = !showSpeedControls }
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showSpeedControls) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val speedOptions = listOf(0.75f, 0.85f, 1.0f, 1.15f, 1.25f, 1.50f, 1.75f, 2.0f)
                    speedOptions.forEach { spd ->
                        val selected = kotlin.math.abs(playbackSpeed - spd) < 0.02f
                        Text(
                            text = "${"%.2f".format(java.util.Locale.US, spd).trimEnd('0').trimEnd('.')}×",
                            color = if (selected) Color.White else VioletBlackPalette.TextSubdued,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) VioletBlackPalette.AccentPurple
                                    else Color(0x18FFFFFF)
                                )
                                .clickable { vm.setPlaybackSpeed(spd) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Text(
                        text = if (playbackPitchShift) "Тон: Вкл" else "Тон",
                        color = if (playbackPitchShift) Color.White else VioletBlackPalette.TextSubdued,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .border(
                                1.dp,
                                if (playbackPitchShift) VioletBlackPalette.AccentSoft else Color(0x28FFFFFF),
                                RoundedCornerShape(50)
                            )
                            .background(
                                if (playbackPitchShift) VioletBlackPalette.AccentPurple.copy(alpha = 0.45f)
                                else Color.Transparent
                            )
                            .clickable { vm.togglePlaybackPitchShift() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Slider(
                value = sliderValue,
                onValueChange = {
                    isSeeking = true
                    dragPos = it.coerceIn(0f, maxSliderMs)
                },
                onValueChangeFinished = {
                    vm.seekTo(dragPos.toLong())
                    isSeeking = false
                },
                valueRange = 0f..maxSliderMs,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = VioletBlackPalette.AccentSoft,
                    inactiveTrackColor = Color(0x33FFFFFF)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatTime(if (isSeeking) dragPos.toLong() else posMs), color = VioletBlackPalette.TextSubdued, fontSize = 12.sp)
                Text(formatTime(displayDurMs), color = VioletBlackPalette.TextSubdued, fontSize = 12.sp)
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val loopText = when {
                    loopA != null && loopB != null -> "A-B"
                    loopA != null -> "A.."
                    else -> "A-B"
                }
                TextButton(onClick = { vm.toggleAbLoopStep() }) {
                    Text(
                        loopText,
                        color = if (loopA != null) VioletBlackPalette.AccentSoft else VioletBlackPalette.TextSubdued,
                        fontWeight = FontWeight.Bold
                    )
                }

                IconButton(onClick = { vm.skipPrevious() }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Предыдущий трек", tint = VioletBlackPalette.TextPrimary, modifier = Modifier.size(38.dp))
                }

                val mainPlayPress = rememberPressScale()
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .then(mainPlayPress.second)
                        .shadow(18.dp, CircleShape)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(VioletBlackPalette.AccentSoft, VioletBlackPalette.AccentPurple)
                            )
                        )
                        .clickable(
                            interactionSource = mainPlayPress.first,
                            indication = null,
                            onClick = { vm.togglePlayPause() }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = {
                            (scaleIn(tween(170), initialScale = 0.7f) + fadeIn(tween(170)))
                                .togetherWith(scaleOut(tween(130), targetScale = 0.7f) + fadeOut(tween(130)))
                        },
                        label = "fullPlayIcon"
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Пауза" else "Играть",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                IconButton(onClick = { vm.skipNext() }, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Следующий трек", tint = VioletBlackPalette.TextPrimary, modifier = Modifier.size(38.dp))
                }

                IconButton(onClick = { vm.toggleRepeatOne() }) {
                    Icon(
                        imageVector = Icons.Rounded.RepeatOne,
                        contentDescription = if (repeatOne) "Повтор трека включён" else "Повтор трека выключен",
                        tint = if (repeatOne) VioletBlackPalette.AccentSoft else VioletBlackPalette.TextSubdued
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KaraokeLyricsView(
    track: Track,
    lyrics: List<LyricLine>,
    isLoading: Boolean,
    isPlaying: Boolean,
    positionMs: Long,
    lyricOffsetMs: Long,
    lyricSpeed: Float,
    lyricSpeedIsAuto: Boolean,
    playbackSpeed: Float,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTheme.current
    val context = LocalContext.current
    val uiPrefs = remember { context.getSharedPreferences("violet_music_prefs", android.content.Context.MODE_PRIVATE) }
    var useSideSweep by remember { mutableStateOf(uiPrefs.getBoolean("lyrics_sweep_side", false)) }
    val listState = rememberLazyListState()
    val hasSynced = remember(lyrics) { lyrics.any { it.timeMs >= 0 } }
    // Компенсация задержки вывода звука: она измеряется в реальном времени,
    // а позиция/тайминги текста — во времени контента, поэтому умножаем на скорость
    val latencyLeadMs = (120f * lyricSpeed.coerceAtLeast(0.1f) * playbackSpeed.coerceAtLeast(0.1f)).toLong()

    // Display-vsync (120+ FPS on 120Hz screens) interpolated clock + tempo scaling + latency compensation
    val latestPositionMs by rememberUpdatedState(positionMs)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    // ExoPlayer отдаёт позицию в «времени контента», а на 1.5x/2x она растёт
    // быстрее реального времени. Без учёта скорости интерполяция отставала
    // и строка подсвечивалась с запозданием (а на slowdown — убегала вперёд)
    val latestPlaybackSpeed by rememberUpdatedState(playbackSpeed.coerceIn(0.25f, 4f))
    var smoothPosMs by remember(track.id) { mutableLongStateOf(positionMs) }

    LaunchedEffect(track.id) {
        var lastTickPosition = latestPositionMs
        var anchorPosition = latestPositionMs
        var anchorNanos = System.nanoTime()
        smoothPosMs = anchorPosition
        while (true) {
            withFrameNanos { frameNanos ->
                val reported = latestPositionMs
                if (reported != lastTickPosition) {
                    lastTickPosition = reported
                    anchorPosition = reported
                    anchorNanos = frameNanos
                }
                smoothPosMs = if (latestIsPlaying) {
                    val rate = latestPlaybackSpeed
                    val elapsedMs = (((frameNanos - anchorNanos) / 1_000_000f) * rate)
                        .toLong()
                        .coerceIn(0L, (140f * rate).toLong())
                    anchorPosition + elapsedMs
                } else {
                    anchorPosition = reported
                    anchorNanos = frameNanos
                    reported
                }
            }
        }
    }

    // Бинарный поиск вместо indexOfLast — O(log n) вместо O(n) на 120fps
    val activeIdx by remember(lyrics, hasSynced, lyricOffsetMs, lyricSpeed, latencyLeadMs) {
        var result = -1
        derivedStateOf {
            if (!hasSynced) -1
            else {
                val t = ((smoothPosMs * lyricSpeed).toLong() + lyricOffsetMs + latencyLeadMs).coerceAtLeast(0L)
                // Бинарный поиск последней строки с timeMs <= t
                if (lyrics.isEmpty()) -1 else {
                    val sortedLyrics = if (result in lyrics.indices && lyrics[result].timeMs <= t) {
                        // Оптимизация: начинаем с предыдущего индекса — позиция растёт монотонно
                        var i = result
                        while (i < lyrics.size && lyrics[i].timeMs <= t) i++
                        while (i > 0 && lyrics[i - 1].timeMs > t) i--
                        i - 1
                    } else {
                        var lo = 0
                        var hi = lyrics.size - 1
                        var idx = -1
                        while (lo <= hi) {
                            val mid = (lo + hi) ushr 1
                            if (lyrics[mid].timeMs <= t) {
                                idx = mid
                                lo = mid + 1
                            } else {
                                hi = mid - 1
                            }
                        }
                        idx
                    }
                    result = sortedLyrics
                    sortedLyrics
                }
            }
        }
    }

    var viewportHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeIdx, viewportHeightPx) {
        if (activeIdx >= 0) {
            val offsetPx = if (viewportHeightPx > 0) -(viewportHeightPx * 0.26f).toInt() else 0
            listState.animateScrollToItem(index = activeIdx, scrollOffset = offsetPx)
        }
    }

    // Stage 3: «живой» groove мини-баров — только во время взаимодействия, в покое замирает
    val eqPhase = rememberMotionPhase(1400, "karaokeGroove")

    Column(modifier = modifier) {
        // Frosted cover header showing sharp thumbnail, sync nudge controls & dancing mini-bars
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(glass.cardColor(VioletBlackPalette.GlassBase, minAlpha = 0.22f))
                .border(1.dp, Color(0x36FFFFFF), RoundedCornerShape(18.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = track.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(VioletBlackPalette.BgElevated)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                val speedText = remember(lyricSpeed) {
                    String.format(java.util.Locale.US, "%.3f", lyricSpeed)
                        .trimEnd('0')
                        .trimEnd('.') + "x"
                }
                Text(
                    text = when {
                        kotlin.math.abs(lyricSpeed - 1.0f) < 0.0025f -> "Текст песни"
                        lyricSpeedIsAuto -> "Текст песни • авто $speedText"
                        else -> "Текст песни • $speedText"
                    },
                    color = VioletBlackPalette.AccentSoft,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${track.title} — ${track.artist}",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (useSideSweep) "→ Сбоку" else "↓ Сверху",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x2EFFFFFF))
                        .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(50))
                        .clickable {
                            useSideSweep = !useSideSweep
                            uiPrefs.edit().putBoolean("lyrics_sweep_side", useSideSweep).apply()
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .height(18.dp)
                        .padding(horizontal = 4.dp)
                ) {
                    listOf(0f, 1.4f, 2.8f).forEach { phase ->
                        val frac = if (isPlaying) (0.4f + 0.55f * ((sin(eqPhase + phase) + 1f) * 0.5f)) else 0.35f
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight(frac)
                                .clip(RoundedCornerShape(50))
                                .background(VioletBlackPalette.AccentSoft)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { viewportHeightPx = it.height }
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.08f to Color.Black,
                            0.84f to Color.Black,
                            1.0f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading -> CircularProgressIndicator(color = VioletBlackPalette.AccentSoft)
                lyrics.isEmpty() -> Text("Текст песни не найден", color = VioletBlackPalette.TextSubdued)
                else -> {
                    val hasDuetSides = remember(lyrics) { lyrics.any { it.speakerSide == 1 } }

                    // ── Индикатор пре-интро: три точки заполняются по очереди с лёгким
                    //    подскоком вверх и уступают место тексту в момент первой строки.
                    //    Управляется чисто позицией воспроизведения: при перемотке назад
                    //    показывается снова, при паузе до старта — ждёт запуска. ──
                    val firstLineMs = remember(lyrics) { lyrics.firstOrNull { it.timeMs >= 0 }?.timeMs ?: -1L }
                    val needsIntro = hasSynced && firstLineMs > 300L
                    val inIntroWindow by remember(lyrics, hasSynced, lyricOffsetMs, lyricSpeed, latencyLeadMs) {
                        derivedStateOf {
                            if (!needsIntro) false
                            else {
                                // Та же формула эффективного времени, что и у activeIdx — рассинхрона нет
                                val eff = ((smoothPosMs * lyricSpeed).toLong() + lyricOffsetMs + latencyLeadMs).coerceAtLeast(0L)
                                eff < firstLineMs
                            }
                        }
                    }
                    val showIntro = needsIntro && inIntroWindow
                    val introFill = remember { Animatable(0f) }
                    // Заполнение идёт, пока идёт интро; при повторном входе (перемотка назад) — заново
                    LaunchedEffect(showIntro, track.id) {
                        if (showIntro) {
                            introFill.snapTo(0f)
                            introFill.animateTo(1f, animationSpec = tween(1700, easing = LinearEasing))
                        }
                    }
                    // Плавный crossfade «точки → текст» без AnimatedVisibility (альфа-анимация надёжнее резолвится)
                    val listAlpha by animateFloatAsState(
                        targetValue = if (showIntro) 0f else 1f,
                        animationSpec = tween(durationMillis = if (showIntro) 220 else 550),
                        label = "lyricsListFade"
                    )
                    val dotsAlpha by animateFloatAsState(
                        targetValue = if (showIntro) 1f else 0f,
                        animationSpec = tween(durationMillis = if (showIntro) 260 else 380),
                        label = "introDotsFade"
                    )

                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            contentPadding = PaddingValues(top = 48.dp, bottom = 140.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(listAlpha)
                        ) {
                                itemsIndexed(lyrics, key = { _, line -> "${line.timeMs}_${line.text}" }) { idx, line ->
                                    val isActive = idx == activeIdx
                                    val isRightSinger = hasDuetSides && line.speakerSide == 1
                                    val nextLineTimeMs = lyrics.getOrNull(idx + 1)?.timeMs?.takeIf { it > line.timeMs }
                                        ?: (line.timeMs + 3400L)

                                    Box(
                                        contentAlignment = if (isRightSinger) Alignment.CenterEnd else Alignment.CenterStart,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            // Во время интро-точек список скрыт (alpha=0) —
                                            // невидимые строки не должны ловить тапы/seek
                                            .clickable(enabled = line.timeMs >= 0 && !showIntro) {
                                                if (line.timeMs >= 0) onSeek(line.timeMs)
                                            }
                                            .padding(
                                                start = if (isRightSinger) 40.dp else 2.dp,
                                                end = if (hasDuetSides && !isRightSinger) 40.dp else 2.dp,
                                                top = 4.dp,
                                                bottom = 4.dp
                                            )
                                    ) {
                                        KaraokeLineContent(
                                            line = line,
                                            idx = idx,
                                            activeIdx = activeIdx,
                                            hasSynced = hasSynced,
                                            isActive = isActive,
                                            isRightSinger = isRightSinger,
                                            useSideSweep = useSideSweep,
                                            nextLineTimeMs = nextLineTimeMs,
                                            lyricOffsetMs = lyricOffsetMs,
                                            lyricSpeed = lyricSpeed,
                                            lyricLatencyMs = latencyLeadMs,
                                            getSmoothPosMs = { smoothPosMs }
                                        )
                                    }
                                }
                            }

                        // Три точки интро: заполняются по очереди с мягким подскоком вверх,
                        // затем плавно гаснут, уступая место тексту (кроссфейд по альфе)
                        if (dotsAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(dotsAlpha),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    (0..2).forEach { i ->
                                        // Доля заполнения i-й точки: 0 → 1 в своей трети общей анимации
                                        val fill = ((introFill.value * 3f) - i).coerceIn(0f, 1f)
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(30.dp)
                                                // Мягкий подскок вверх по мере заполнения (синусоида: вверх и обратно)
                                                .offset(y = -(kotlin.math.sin(PI * fill) * 9f).dp)
                                        ) {
                                            // Кольцо-контур точки
                                            Box(
                                                modifier = Modifier
                                                    .size(13.dp)
                                                    .clip(CircleShape)
                                                    .border(1.6.dp, Color(0x59FFFFFF), CircleShape)
                                            )
                                            // Внутренняя фиолетовая «шайба», растущая при заполнении
                                            Box(
                                                modifier = Modifier
                                                    .size(13.dp * fill)
                                                    .clip(CircleShape)
                                                    .background(
                                                        Brush.radialGradient(
                                                            listOf(
                                                                VioletBlackPalette.AccentSoft,
                                                                VioletBlackPalette.AccentPurple
                                                            )
                                                        )
                                                    )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KaraokeLineContent(
    line: LyricLine,
    idx: Int,
    activeIdx: Int,
    hasSynced: Boolean,
    isActive: Boolean,
    isRightSinger: Boolean,
    useSideSweep: Boolean,
    nextLineTimeMs: Long,
    lyricOffsetMs: Long,
    lyricSpeed: Float,
    lyricLatencyMs: Long,
    getSmoothPosMs: () -> Long
) {
    val textAlign = if (isRightSinger) TextAlign.End else TextAlign.Start
    val isPastLine = hasSynced && activeIdx >= 0 && idx < activeIdx
    val dist = kotlin.math.abs(idx - activeIdx)
    val upcomingDist = if (activeIdx < 0) idx + 1 else (idx - activeIdx).coerceAtLeast(1)

    val pastAlpha by animateFloatAsState(
        targetValue = when {
            !hasSynced -> 0.88f
            dist == 1 -> 0.40f
            dist == 2 -> 0.27f
            else -> 0.17f
        },
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "pastLineAlpha"
    )
    val upcomingAlpha by animateFloatAsState(
        targetValue = when (upcomingDist) {
            1 -> 0.42f
            2 -> 0.28f
            else -> 0.17f
        },
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "upcomingLineAlpha"
    )
    val upcomingBlur by animateDpAsState(
        targetValue = when (upcomingDist) {
            1 -> 1.8.dp
            2 -> 2.4.dp
            else -> 3.0.dp
        },
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "upcomingLineBlur"
    )

    if (!isActive || !hasSynced || line.timeMs < 0L) {
        if (!hasSynced || isPastLine) {
            // Прошедшие или несинхронизированные строки — полностью чёткие (blur = 0), плавно приглушённые
            Text(
                text = line.text,
                color = Color.White.copy(alpha = pastAlpha),
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 30.sp,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            // Будущие строки ("спереди"): мягкое нарастающее размытие
            Text(
                text = line.text,
                color = Color.White.copy(alpha = upcomingAlpha),
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 30.sp,
                textAlign = textAlign,
                modifier = Modifier
                    .fillMaxWidth()
                    .blur(upcomingBlur, edgeTreatment = BlurredEdgeTreatment.Unbounded)
            )
        }
        return
    }

    // Вариант 2 («Сбоку»): слева направо по словам с сохранением текущего размытия спереди и чёткости сзади
    if (useSideSweep && line.words.isNotEmpty()) {
        val words = line.words
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(
                space = 6.dp,
                alignment = if (isRightSinger) Alignment.End else Alignment.Start
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            words.forEachIndexed { wIdx, word ->
                val nextWordStart = words.getOrNull(wIdx + 1)?.startMs
                    ?: line.endMs.takeIf { it > word.startMs }
                    ?: (word.startMs + 480L)
                val wordEndMs = maxOf(nextWordStart, word.startMs + 180L)
                KaraokeHorizontalWord(
                    text = word.text,
                    wordStartMs = word.startMs,
                    wordEndMs = wordEndMs,
                    lyricOffsetMs = lyricOffsetMs,
                    lyricSpeed = lyricSpeed,
                    lyricLatencyMs = lyricLatencyMs,
                    getSmoothPosMs = getSmoothPosMs
                )
            }
        }
        return
    }

    // Активная строка («Сверху» или без слов): проявление чёткости и белого свечения
    val leadMs = lyricLatencyMs
    val tNow by remember(lyricOffsetMs, lyricSpeed, leadMs) {
        derivedStateOf {
            ((getSmoothPosMs() * lyricSpeed).toLong() + lyricOffsetMs + leadMs).coerceAtLeast(0L)
        }
    }
    val effectiveEndMs = line.endMs
        .takeIf { it > line.timeMs + 280L }
        ?.coerceAtMost(nextLineTimeMs)
        ?: nextLineTimeMs
    val lineDurMs = (effectiveEndMs - line.timeMs).coerceAtLeast(450L)
    val linearProgress = ((tNow - line.timeMs).toFloat() / lineDurMs.toFloat()).coerceIn(0f, 1f)

    if (linearProgress >= 0.998f) {
        Text(
            text = line.text,
            color = Color.White,
            fontSize = 23.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 30.sp,
            textAlign = textAlign,
            style = TextStyle(
                shadow = Shadow(
                    color = Color.White.copy(alpha = 0.28f),
                    offset = Offset.Zero,
                    blurRadius = 16f
                )
            ),
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        val feather = 0.34f
        val center = linearProgress * (1f + feather) - feather * 0.5f
        val s1 = (center - feather * 0.5f).coerceIn(0.001f, 0.995f)
        val s2 = (center + feather * 0.5f).coerceIn(s1 + 0.003f, 0.999f)
        val unblurMaskBrush = if (useSideSweep) {
            Brush.horizontalGradient(0.0f to Color.Transparent, s1 to Color.Transparent, s2 to Color.Black, 1.0f to Color.Black)
        } else {
            Brush.verticalGradient(0.0f to Color.Transparent, s1 to Color.Transparent, s2 to Color.Black, 1.0f to Color.Black)
        }
        val sharpMaskBrush = if (useSideSweep) {
            Brush.horizontalGradient(0.0f to Color.Black, s1 to Color.Black, s2 to Color.Transparent, 1.0f to Color.Transparent)
        } else {
            Brush.verticalGradient(0.0f to Color.Black, s1 to Color.Black, s2 to Color.Transparent, 1.0f to Color.Transparent)
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            // Нижний слой — замазанная ещё не спетая часть строки
            Text(
                text = line.text,
                color = Color.White.copy(alpha = 0.38f),
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 30.sp,
                textAlign = textAlign,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(brush = unblurMaskBrush, blendMode = BlendMode.DstIn)
                    }
                    .blur(2.0.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
            )
            // Верхний слой — чёткий сияющий белый текст
            Text(
                text = line.text,
                color = Color.White,
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 30.sp,
                textAlign = textAlign,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.White.copy(alpha = 0.28f * linearProgress + 0.08f),
                        offset = Offset.Zero,
                        blurRadius = 16f
                    )
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(brush = sharpMaskBrush, blendMode = BlendMode.DstIn)
                    }
            )
        }
    }
}

@Composable
private fun KaraokeHorizontalWord(
    text: String,
    wordStartMs: Long,
    wordEndMs: Long,
    lyricOffsetMs: Long,
    lyricSpeed: Float,
    lyricLatencyMs: Long,
    getSmoothPosMs: () -> Long
) {
    val leadMs = lyricLatencyMs
    val tNow by remember(lyricOffsetMs, lyricSpeed, leadMs) {
        derivedStateOf {
            ((getSmoothPosMs() * lyricSpeed).toLong() + lyricOffsetMs + leadMs).coerceAtLeast(0L)
        }
    }
    val phaseState = when {
        tNow < wordStartMs -> -1
        tNow < wordEndMs -> 0
        else -> 1
    }

    when (phaseState) {
        -1 -> {
            Text(
                text = text,
                color = Color.White.copy(alpha = 0.38f),
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 30.sp,
                modifier = Modifier.blur(2.0.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
            )
        }
        0 -> {
            val sweep = ((tNow - wordStartMs).toFloat() / (wordEndMs - wordStartMs).coerceAtLeast(180L).toFloat()).coerceIn(0f, 1f)
            val feather = 0.28f
            val center = sweep * (1f + feather) - feather * 0.5f
            val s1 = (center - feather * 0.5f).coerceIn(0.001f, 0.995f)
            val s2 = (center + feather * 0.5f).coerceIn(s1 + 0.003f, 0.999f)

            Box {
                Text(
                    text = text,
                    color = Color.White.copy(alpha = 0.38f),
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 30.sp,
                    modifier = Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0.0f to Color.Transparent,
                                    s1 to Color.Transparent,
                                    s2 to Color.Black,
                                    1.0f to Color.Black
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                        .blur(2.0.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                )
                Text(
                    text = text,
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 30.sp,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.White.copy(alpha = 0.28f * sweep + 0.08f),
                            offset = Offset.Zero,
                            blurRadius = 16f
                        )
                    ),
                    modifier = Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0.0f to Color.Black,
                                    s1 to Color.Black,
                                    s2 to Color.Transparent,
                                    1.0f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                )
            }
        }
        else -> {
            Text(
                text = text,
                color = Color.White,
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 30.sp,
                style = TextStyle(
                    shadow = Shadow(
                        color = Color.White.copy(alpha = 0.28f),
                        offset = Offset.Zero,
                        blurRadius = 16f
                    )
                )
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
