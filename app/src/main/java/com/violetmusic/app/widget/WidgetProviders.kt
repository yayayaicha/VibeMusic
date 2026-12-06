package com.violetmusic.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Size
import android.widget.RemoteViews
import com.violetmusic.app.MainActivity
import com.violetmusic.app.R
import com.violetmusic.app.VioletMusicApp
import com.violetmusic.app.model.LyricLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

object WidgetActions {
    const val ACTION_TOGGLE_PLAY = "com.violetmusic.app.widget.TOGGLE_PLAY"
    const val ACTION_NEXT = "com.violetmusic.app.widget.NEXT"
    const val ACTION_PREV = "com.violetmusic.app.widget.PREV"
    const val ACTION_PLAY_WAVE = "com.violetmusic.app.widget.PLAY_WAVE"
    const val ACTION_TOGGLE_EQ = "com.violetmusic.app.widget.TOGGLE_EQ"
    const val ACTION_WIDGET_PINNED = "com.violetmusic.app.widget.PINNED"

    val commandFlow = MutableSharedFlow<String>(extraBufferCapacity = 16)

    /**
     * Обработчик от живого PlayerViewModel (полная логика очереди/офлайна).
     * Если UI мёртв — null, и команды исполняет headless-fallback MusicService.
     */
    @Volatile
    var uiHandler: ((String) -> Unit)? = null

    /**
     * Снимок очереди с резолвнутыми streamUrl для headless next/prev,
     * когда ViewModel мертва (кнопки уведомления без открытого приложения).
     */
    @Volatile
    var queueSnapshot: List<androidx.media3.common.MediaItem> = emptyList()
}

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == WidgetActions.ACTION_WIDGET_PINNED) {
            WidgetUpdater.pushAllWidgets(context)
            WidgetActions.commandFlow.tryEmit(action)
            return
        }
        if (action == WidgetActions.ACTION_TOGGLE_EQ) {
            val app = context.applicationContext as? VioletMusicApp
            app?.audioEngine?.let { engine ->
                engine.setEnabled(!engine.eqEnabled)
                WidgetUpdater.setEqEnabled(context, engine.eqEnabled)
            }
        }
        if (action == WidgetActions.ACTION_PLAY_WAVE) {
            val launch = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("widget_cmd", WidgetActions.ACTION_PLAY_WAVE)
            }
            context.startActivity(launch)
            return
        }
        // PLAY_WAVE не эмитим: запуск Activity обрабатывает команду в обоих случаях
        // (живой VM и убитый процесс) — раньше команда исполнялась ДВАЖДЫ
        WidgetActions.commandFlow.tryEmit(action)
    }
}

data class WidgetLyricStage(
    val prev3Line: String = "",
    val prev2Line: String = "",
    val prevLine: String = "",
    val activeLine: LyricLine? = null,
    val activeLineEndMs: Long = 0L,
    val nextLine: String = "",
    val next2Line: String = "",
    val next3Line: String = "",
    val effectivePosMs: Long = 0L,
    val lineChangedAtMs: Long = 0L
)

object WidgetUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val renderExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val renderPending = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile
    private var latestPendingStage: WidgetLyricStage? = null
    private val artLock = Any()

    @Volatile
    private var loadedArtUrl: String? = null
    @Volatile
    private var loadingArtUrl: String? = null
    // Метка «обложка по этому URL не загрузилась»: без неё каждый пуш виджета
    // заново качал тот же битый URL (шторм повторных запросов)
    @Volatile
    private var failedArtKey: String? = null
    @Volatile
    private var failedArtAtMs: Long = 0L
    private var artFetchJob: Job? = null

    @Volatile
    private var cachedRawBitmap: Bitmap? = null
    @Volatile
    private var cachedArtBitmap: Bitmap? = null
    @Volatile
    private var cachedBlurredBgBitmap: Bitmap? = null

    @Volatile
    private var liveStage = WidgetLyricStage()
    @Volatile
    private var stageVersion: Long = 0L

    fun updatePlaybackState(
        context: Context,
        title: String,
        artist: String,
        formatInfo: String,
        artworkUrl: String?,
        isPlaying: Boolean,
        lyricLine: String,
        eqEnabled: Boolean,
        prevLyricLine: String = "",
        nextLyricLine: String = "",
        sungCharCount: Int = -1,
        activeLyricObj: LyricLine? = null,
        activeLineEndMs: Long = 0L,
        next2LyricLine: String = "",
        effectivePosMs: Long = 0L,
        localAudioUri: String? = null,
        prev2LyricLine: String = "",
        prev3LyricLine: String = "",
        next3LyricLine: String = ""
    ) {
        val prevStage = liveStage
        val sameLine = prevStage.activeLine?.text == (activeLyricObj?.text ?: lyricLine) &&
            prevStage.prevLine == prevLyricLine
        val changedAt = if (sameLine) prevStage.lineChangedAtMs else SystemClock.elapsedRealtime()
        liveStage = WidgetLyricStage(
            prev3Line = prev3LyricLine,
            prev2Line = prev2LyricLine,
            prevLine = prevLyricLine,
            activeLine = activeLyricObj ?: if (lyricLine.isNotBlank()) LyricLine(-1L, lyricLine) else null,
            activeLineEndMs = activeLineEndMs,
            nextLine = nextLyricLine,
            next2Line = next2LyricLine,
            next3Line = next3LyricLine,
            effectivePosMs = effectivePosMs,
            lineChangedAtMs = changedAt
        )

        val prefs = context.getSharedPreferences("violet_widget_state", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("title", title)
            .putString("artist", artist)
            .putString("format", formatInfo)
            .putString("art", artworkUrl ?: "")
            .putString("local_audio_uri", localAudioUri ?: "")
            .putBoolean("playing", isPlaying)
            .putString("lyric", lyricLine)
            .putString("prev_lyric", prevLyricLine)
            .putString("next_lyric", nextLyricLine)
            .putString("next2_lyric", next2LyricLine)
            .putInt("sung_chars", sungCharCount)
            .putBoolean("eq", eqEnabled)
            .apply()

        val cleanArt = artworkUrl?.takeIf { it.isNotBlank() }
        val artRetryAllowed = { key: String ->
            !(key == failedArtKey && System.currentTimeMillis() - failedArtAtMs < 5 * 60_000L)
        }
        if (cleanArt != null) {
            if (cleanArt != loadedArtUrl && cleanArt != loadingArtUrl && artRetryAllowed(cleanArt)) {
                startArtworkFetch(context, cleanArt, localAudioUri, resetOldArt = true)
            }
        } else if (!localAudioUri.isNullOrBlank()) {
            val localKey = "local_embed:$localAudioUri"
            if (localKey != loadedArtUrl && localKey != loadingArtUrl && artRetryAllowed(localKey)) {
                startArtworkFetch(context, localKey, localAudioUri, resetOldArt = true)
            }
        } else {
            synchronized(artLock) {
                artFetchJob?.cancel()
                loadedArtUrl = null
                loadingArtUrl = null
                cachedRawBitmap = null
                cachedArtBitmap = null
                cachedBlurredBgBitmap = null
            }
        }

        pushAllWidgets(context)
    }

    fun updateSmoothLyricFrame(
        context: Context,
        effectivePosMs: Long,
        activeLine: LyricLine?,
        activeLineEndMs: Long,
        prev3Line: String,
        prev2Line: String,
        prevLine: String,
        nextLine: String,
        next2Line: String,
        next3Line: String,
        sungCharCount: Int = -1
    ) {
        val appCtx = context.applicationContext
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isInteractive) return

        val prevStage = liveStage
        val sameLine = prevStage.activeLine?.text == activeLine?.text && prevStage.prevLine == prevLine
        val changedAt = if (sameLine) prevStage.lineChangedAtMs else SystemClock.elapsedRealtime()
        val stage = WidgetLyricStage(
            prev3Line = prev3Line,
            prev2Line = prev2Line,
            prevLine = prevLine,
            activeLine = activeLine,
            activeLineEndMs = activeLineEndMs,
            nextLine = nextLine,
            next2Line = next2Line,
            next3Line = next3Line,
            effectivePosMs = effectivePosMs,
            lineChangedAtMs = changedAt
        )
        liveStage = stage
        latestPendingStage = stage
        stageVersion++

        // Coalesce rapid ticks onto a dedicated single background worker so Launcher Binder never clogs or freezes
        if (renderPending.compareAndSet(false, true)) {
            renderExecutor.execute {
                // Кадр мог прийти, пока предыдущий ещё рисовался: раньше такой
                // кадр терялся до следующего тика (а на паузе — навсегда).
                // Дорисовываем, пока версия сцены меняется.
                while (true) {
                    val toDraw = latestPendingStage ?: stage
                    val version = stageVersion
                    try {
                        val mgr = AppWidgetManager.getInstance(appCtx)
                        val glassIds = mgr.getAppWidgetIds(ComponentName(appCtx, VioletLyricsGlassWidgetProvider::class.java))
                        val largeIds = mgr.getAppWidgetIds(ComponentName(appCtx, VioletLyricsLargeWidgetProvider::class.java))
                        val cardIds = mgr.getAppWidgetIds(ComponentName(appCtx, VioletCardWidgetProvider::class.java))

                        if (cardIds.isNotEmpty()) {
                            val txt = toDraw.activeLine?.text?.takeIf { it.isNotBlank() } ?: "♪"
                            val sc = sungCharCount
                            val styled: CharSequence = if (sc in 0 until txt.length) {
                                SpannableString(txt).apply {
                                    if (sc > 0) setSpan(ForegroundColorSpan(0xFFFFFFFF.toInt()), 0, sc, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                    setSpan(ForegroundColorSpan(0x68FFFFFF), sc, txt.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                }
                            } else txt
                            val partialCard = RemoteViews(appCtx.packageName, R.layout.widget_card).apply {
                                setTextViewText(R.id.widget_card_lyric, styled)
                            }
                            mgr.partiallyUpdateAppWidget(cardIds, partialCard)
                        }

                        if (glassIds.isNotEmpty()) {
                            val bmp = renderLyricsStageBitmap(toDraw, isLarge = false)
                            val partial = RemoteViews(appCtx.packageName, R.layout.widget_lyrics_glass).apply {
                                setImageViewBitmap(R.id.widget_lyrics_stage_iv, bmp)
                            }
                            mgr.partiallyUpdateAppWidget(glassIds, partial)
                        }
                        if (largeIds.isNotEmpty()) {
                            val bmp = renderLyricsStageBitmap(toDraw, isLarge = true)
                            val partial = RemoteViews(appCtx.packageName, R.layout.widget_lyrics_large).apply {
                                setImageViewBitmap(R.id.widget_lyrics_large_stage_iv, bmp)
                            }
                            mgr.partiallyUpdateAppWidget(largeIds, partial)
                        }
                    } catch (_: Throwable) {
                    } finally {
                        renderPending.set(false)
                    }
                    if (stageVersion == version) break
                    // Новый кадр пришёл за время рендера: занимаем слот снова.
                    // Если слот уже занят — тик сам запланировал следующий проход.
                    if (!renderPending.compareAndSet(false, true)) break
                }
            }
        }
    }

    private fun startArtworkFetch(
        context: Context,
        artKey: String,
        localAudioUri: String?,
        resetOldArt: Boolean
    ) {
        synchronized(artLock) {
            artFetchJob?.cancel()
            loadingArtUrl = artKey
            if (resetOldArt) {
                loadedArtUrl = null
                cachedRawBitmap = null
                cachedArtBitmap = null
                cachedBlurredBgBitmap = null
            }
            val appCtx = context.applicationContext
            artFetchJob = scope.launch {
                val raw = fetchRawBitmap(appCtx, artKey, localAudioUri)
                var fetchedOk = false
                synchronized(artLock) {
                    if (loadingArtUrl == artKey) {
                        if (raw != null) {
                            val square = centerCropSquare(raw)
                            cachedRawBitmap = square
                            cachedArtBitmap = roundCorners(Bitmap.createScaledBitmap(square, 160, 160, true), 28f)
                            rebuildGlassBg(appCtx, square)
                            loadedArtUrl = artKey
                            fetchedOk = true
                            failedArtKey = null
                        } else {
                            // Неудача: не ретраим этот ключ минимум 5 минут (анти-шторм)
                            failedArtKey = artKey
                            failedArtAtMs = System.currentTimeMillis()
                        }
                        loadingArtUrl = null
                    }
                }
                if (fetchedOk) {
                    pushAllWidgets(appCtx)
                }
            }
        }
    }

    fun refreshGlassAppearance(context: Context) {
        val raw = cachedRawBitmap
        if (raw != null) {
            scope.launch {
                rebuildGlassBg(context, raw)
                pushAllWidgets(context)
            }
        } else {
            pushAllWidgets(context)
        }
    }

    private fun rebuildGlassBg(context: Context, raw: Bitmap) {
        val themePrefs = context.getSharedPreferences("violet_music_store_v2", Context.MODE_PRIVATE)
        val glassEnabled = themePrefs.getBoolean("glass_theme_enabled", true)
        val transparency = themePrefs.getFloat("glass_transparency", 0.45f).coerceIn(0.05f, 0.90f)
        val blurDp = themePrefs.getFloat("glass_blur_dp", 36f).coerceIn(0f, 72f)
        if (!glassEnabled) {
            cachedBlurredBgBitmap = null
            return
        }
        val radius = ((blurDp / 72f) * 14f).roundToInt().coerceIn(1, 14)
        val alpha = (90 + transparency * 155f).roundToInt().coerceIn(70, 245)
        cachedBlurredBgBitmap = buildBlurredGlassBitmap(raw, radius, alpha)
    }

    fun setEqEnabled(context: Context, eqEnabled: Boolean) {
        context.getSharedPreferences("violet_widget_state", Context.MODE_PRIVATE)
            .edit().putBoolean("eq", eqEnabled).apply()
        pushAllWidgets(context)
    }

    fun requestPin(context: Context, providerClass: Class<*>): Boolean {
        return try {
            val mgr = AppWidgetManager.getInstance(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mgr.isRequestPinAppWidgetSupported) {
                val callback = PendingIntent.getBroadcast(
                    context,
                    providerClass.name.hashCode(),
                    Intent(context, WidgetActionReceiver::class.java).apply {
                        action = WidgetActions.ACTION_WIDGET_PINNED
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                mgr.requestPinAppWidget(ComponentName(context, providerClass), null, callback)
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun pushAllWidgets(context: Context) {
        val prefs = context.getSharedPreferences("violet_widget_state", Context.MODE_PRIVATE)
        val themePrefs = context.getSharedPreferences("violet_music_store_v2", Context.MODE_PRIVATE)
        val isBlueTheme = themePrefs.getString("app_color_theme", "violet") == "blue"
        val isZuluTheme = themePrefs.getString("app_color_theme", "violet") == "zulu"
        val bgRes = if (isZuluTheme) R.drawable.widget_bg_violet
        else if (isBlueTheme) R.drawable.widget_bg_blue
        else R.drawable.widget_bg_violet
        val btnRes = if (isZuluTheme) R.drawable.widget_btn_purple
        else if (isBlueTheme) R.drawable.widget_btn_blue
        else R.drawable.widget_btn_purple
        val pillRes = if (isZuluTheme) R.drawable.widget_pill_purple
        else if (isBlueTheme) R.drawable.widget_pill_blue
        else R.drawable.widget_pill_purple
        val accentTextColor = when {
            isZuluTheme -> 0xFF1DB954.toInt()
            isBlueTheme -> 0xFF60A5FA.toInt()
            else -> 0xFFC084FC.toInt()
        }
        val softAccentTextColor = when {
            isZuluTheme -> 0xFF4ADE80.toInt()
            isBlueTheme -> 0xFF93C5FD.toInt()
            else -> 0xFFD8B4FE.toInt()
        }

        val savedArt = prefs.getString("art", "") ?: ""
        val savedLocalUri = prefs.getString("local_audio_uri", "") ?: ""
        if (cachedArtBitmap == null && loadingArtUrl == null) {
            if (savedArt.isNotBlank()) {
                startArtworkFetch(context, savedArt, savedLocalUri.takeIf { it.isNotBlank() }, resetOldArt = false)
            } else if (savedLocalUri.isNotBlank()) {
                startArtworkFetch(context, "local_embed:$savedLocalUri", savedLocalUri, resetOldArt = false)
            }
        }

        val title = prefs.getString("title", "VibeMusic") ?: "VibeMusic"
        val artist = prefs.getString("artist", "Нажми для запуска") ?: "Нажми для запуска"
        val format = prefs.getString("format", "VibeMusic Hi-Fi") ?: "VibeMusic Hi-Fi"
        val isPlaying = prefs.getBoolean("playing", false)
        val rawLyric = prefs.getString("lyric", "") ?: ""
        val lyric = rawLyric.takeIf { it.isNotBlank() }
            ?: "♪ Живая строчка текста появится во время воспроизведения"
        val prevLyric = prefs.getString("prev_lyric", "") ?: ""
        val nextLyric = prefs.getString("next_lyric", "") ?: ""
        val next2Lyric = prefs.getString("next2_lyric", "") ?: ""
        val sungChars = prefs.getInt("sung_chars", -1)
        val hasRealLyric = rawLyric.isNotBlank()
        val styledActiveLyric: CharSequence = if (hasRealLyric && sungChars in 0 until lyric.length) {
            SpannableString(lyric).apply {
                if (sungChars > 0) {
                    setSpan(ForegroundColorSpan(0xFFFFFFFF.toInt()), 0, sungChars, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                setSpan(ForegroundColorSpan(0x68FFFFFF), sungChars, lyric.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        } else {
            lyric
        }
        val eqEnabled = prefs.getBoolean("eq", true)

        val stageForBitmap = if (liveStage.activeLine == null && rawLyric.isNotBlank()) {
            WidgetLyricStage(
                prevLine = prevLyric,
                activeLine = LyricLine(-1L, rawLyric),
                nextLine = nextLyric,
                next2Line = next2Lyric
            )
        } else {
            liveStage
        }

        val mgr = AppWidgetManager.getInstance(context)
        val playIcon = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play

        val openAppIntent = PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 1. Mini Widget (4x1)
        val miniIds = mgr.getAppWidgetIds(ComponentName(context, VioletMiniWidgetProvider::class.java))
        if (miniIds.isNotEmpty()) {
            val views = RemoteViews(context.packageName, R.layout.widget_mini).apply {
                setInt(R.id.widget_mini_root, "setBackgroundResource", bgRes)
                setInt(R.id.widget_mini_play, "setBackgroundResource", btnRes)
                setTextViewText(R.id.widget_mini_title, title)
                setTextViewText(R.id.widget_mini_artist, artist)
                setImageViewResource(R.id.widget_mini_play, playIcon)
                cachedArtBitmap?.let { setImageViewBitmap(R.id.widget_mini_art, it) }
                    ?: setImageViewResource(R.id.widget_mini_art, R.drawable.ic_widget_logo)
                setOnClickPendingIntent(R.id.widget_mini_root, openAppIntent)
                setOnClickPendingIntent(R.id.widget_mini_prev, actionPendingIntent(context, WidgetActions.ACTION_PREV, 1))
                setOnClickPendingIntent(R.id.widget_mini_play, actionPendingIntent(context, WidgetActions.ACTION_TOGGLE_PLAY, 2))
                setOnClickPendingIntent(R.id.widget_mini_next, actionPendingIntent(context, WidgetActions.ACTION_NEXT, 3))
            }
            mgr.updateAppWidget(miniIds, views)
        }

        // 2. Card Widget (4x2 Now Playing + Lyrics)
        val cardIds = mgr.getAppWidgetIds(ComponentName(context, VioletCardWidgetProvider::class.java))
        if (cardIds.isNotEmpty()) {
            val views = RemoteViews(context.packageName, R.layout.widget_card).apply {
                setInt(R.id.widget_card_root, "setBackgroundResource", bgRes)
                setInt(R.id.widget_card_wave_btn, "setBackgroundResource", pillRes)
                setInt(R.id.widget_card_play, "setBackgroundResource", btnRes)
                setTextColor(R.id.widget_card_badge, accentTextColor)
                setTextViewText(R.id.widget_card_badge, format.ifBlank { "VibeMusic Hi-Fi" })
                setTextViewText(R.id.widget_card_title, title)
                setTextViewText(R.id.widget_card_artist, artist)
                setTextViewText(R.id.widget_card_lyric, styledActiveLyric)
                setImageViewResource(R.id.widget_card_play, playIcon)
                cachedArtBitmap?.let { setImageViewBitmap(R.id.widget_card_art, it) }
                    ?: setImageViewResource(R.id.widget_card_art, R.drawable.ic_widget_logo)
                setOnClickPendingIntent(R.id.widget_card_root, openAppIntent)
                setOnClickPendingIntent(R.id.widget_card_wave_btn, actionPendingIntent(context, WidgetActions.ACTION_PLAY_WAVE, 4))
                setOnClickPendingIntent(R.id.widget_card_prev, actionPendingIntent(context, WidgetActions.ACTION_PREV, 5))
                setOnClickPendingIntent(R.id.widget_card_play, actionPendingIntent(context, WidgetActions.ACTION_TOGGLE_PLAY, 6))
                setOnClickPendingIntent(R.id.widget_card_next, actionPendingIntent(context, WidgetActions.ACTION_NEXT, 7))
            }
            mgr.updateAppWidget(cardIds, views)
        }

        // 3. Wave & EQ Widget (2x2)
        val waveIds = mgr.getAppWidgetIds(ComponentName(context, VioletWaveWidgetProvider::class.java))
        if (waveIds.isNotEmpty()) {
            val views = RemoteViews(context.packageName, R.layout.widget_wave).apply {
                setInt(R.id.widget_wave_root, "setBackgroundResource", bgRes)
                setInt(R.id.widget_wave_play_btn, "setBackgroundResource", pillRes)
                setTextColor(R.id.widget_wave_brand, accentTextColor)
                setTextViewText(R.id.widget_wave_track, if (title == "VibeMusic" || title == "VioletMusic") "Умная волна" else title)
                setTextViewText(R.id.widget_wave_eq_btn, if (eqEnabled) "EQ: Чистый (ВКЛ)" else "EQ: ВЫКЛ")
                setOnClickPendingIntent(R.id.widget_wave_root, openAppIntent)
                setOnClickPendingIntent(R.id.widget_wave_play_btn, actionPendingIntent(context, WidgetActions.ACTION_PLAY_WAVE, 8))
                setOnClickPendingIntent(R.id.widget_wave_eq_btn, actionPendingIntent(context, WidgetActions.ACTION_TOGGLE_EQ, 9))
            }
            mgr.updateAppWidget(waveIds, views)
        }

        // 4. Frosted Glass Lyrics Widget (4x2)
        val lyricsIds = mgr.getAppWidgetIds(ComponentName(context, VioletLyricsGlassWidgetProvider::class.java))
        if (lyricsIds.isNotEmpty()) {
            val stageBmp = renderLyricsStageBitmap(stageForBitmap, isLarge = false)
            val views = RemoteViews(context.packageName, R.layout.widget_lyrics_glass).apply {
                setInt(R.id.widget_lyrics_play, "setBackgroundResource", btnRes)
                setTextColor(R.id.widget_lyrics_artist, softAccentTextColor)
                setTextViewText(R.id.widget_lyrics_title, title)
                setTextViewText(R.id.widget_lyrics_artist, artist)
                setImageViewBitmap(R.id.widget_lyrics_stage_iv, stageBmp)
                setImageViewResource(R.id.widget_lyrics_play, playIcon)
                cachedArtBitmap?.let { setImageViewBitmap(R.id.widget_lyrics_art, it) }
                    ?: setImageViewResource(R.id.widget_lyrics_art, R.drawable.ic_widget_logo)
                cachedBlurredBgBitmap?.let { setImageViewBitmap(R.id.widget_lyrics_bg_art, it) }
                    ?: setImageViewBitmap(R.id.widget_lyrics_bg_art, null)
                setOnClickPendingIntent(R.id.widget_lyrics_root, openAppIntent)
                setOnClickPendingIntent(R.id.widget_lyrics_prev, actionPendingIntent(context, WidgetActions.ACTION_PREV, 10))
                setOnClickPendingIntent(R.id.widget_lyrics_play, actionPendingIntent(context, WidgetActions.ACTION_TOGGLE_PLAY, 11))
                setOnClickPendingIntent(R.id.widget_lyrics_next, actionPendingIntent(context, WidgetActions.ACTION_NEXT, 12))
            }
            mgr.updateAppWidget(lyricsIds, views)
        }

        // 5. Large Frosted Glass Lyrics Widget (4x3)
        val largeIds = mgr.getAppWidgetIds(ComponentName(context, VioletLyricsLargeWidgetProvider::class.java))
        if (largeIds.isNotEmpty()) {
            val stageBmp = renderLyricsStageBitmap(stageForBitmap, isLarge = true)
            val views = RemoteViews(context.packageName, R.layout.widget_lyrics_large).apply {
                setInt(R.id.widget_lyrics_large_play, "setBackgroundResource", btnRes)
                setTextColor(R.id.widget_lyrics_large_artist, softAccentTextColor)
                setTextViewText(R.id.widget_lyrics_large_title, title)
                setTextViewText(R.id.widget_lyrics_large_artist, artist)
                setImageViewBitmap(R.id.widget_lyrics_large_stage_iv, stageBmp)
                setImageViewResource(R.id.widget_lyrics_large_play, playIcon)
                cachedArtBitmap?.let { setImageViewBitmap(R.id.widget_lyrics_large_art, it) }
                    ?: setImageViewResource(R.id.widget_lyrics_large_art, R.drawable.ic_widget_logo)
                cachedBlurredBgBitmap?.let { setImageViewBitmap(R.id.widget_lyrics_large_bg_art, it) }
                    ?: setImageViewBitmap(R.id.widget_lyrics_large_bg_art, null)
                setOnClickPendingIntent(R.id.widget_lyrics_large_root, openAppIntent)
                setOnClickPendingIntent(R.id.widget_lyrics_large_prev, actionPendingIntent(context, WidgetActions.ACTION_PREV, 13))
                setOnClickPendingIntent(R.id.widget_lyrics_large_play, actionPendingIntent(context, WidgetActions.ACTION_TOGGLE_PLAY, 14))
                setOnClickPendingIntent(R.id.widget_lyrics_large_next, actionPendingIntent(context, WidgetActions.ACTION_NEXT, 15))
            }
            mgr.updateAppWidget(largeIds, views)
        }
    }

    private fun renderLyricsStageBitmap(stage: WidgetLyricStage, isLarge: Boolean): Bitmap {
        val w = 440
        val h = if (isLarge) 276 else 188
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val activeLine = stage.activeLine
        if (activeLine == null || activeLine.text.isBlank()) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x99FFFFFF.toInt()
                textSize = if (isLarge) 19f else 17f
                // Та же типографика, что в приложении и караоке-лирике (ExtraBold)
                typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
                textAlign = Paint.Align.CENTER
            }
            val msg = "♪ Живой текст появится при воспроизведении"
            val fm = p.fontMetrics
            val cy = h * 0.5f - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(msg, w * 0.5f, cy, p)
            return bmp
        }

        // Smooth fast vertical snap transition when active line changes (160ms feels snappy and lag-free)
        val elapsedSinceChange = if (stage.lineChangedAtMs > 0L) {
            (SystemClock.elapsedRealtime() - stage.lineChangedAtMs).coerceIn(0L, 160L)
        } else 160L
        val rawFrac = (elapsedSinceChange / 160f).coerceIn(0f, 1f)
        val inv = 1f - rawFrac
        val easeOut = 1f - inv * inv * inv
        val slideOffsetY = (1f - easeOut) * (if (isLarge) 16f else 12f)

        val maxContentWidth = w - 24f
        val sideCount = if (isLarge) 3 else 2 // 4x3 = 6 small + 1 main = 7 lines; 4x2 = 4 small + 1 main = 5 lines
        val sideTextSize = if (isLarge) 15f else 14f
        val sideRowH = if (isLarge) 29f else 26f
        val mainRowH = if (isLarge) 44f else 38f

        var activeTextSize = if (isLarge) 23f else 21f
        val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = activeTextSize
            // ExtraBold, как активная строка караоке в приложении
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            color = 0xFFFFFFFF.toInt()
            isSubpixelText = true
        }

        // Auto-fit active line onto strictly 1 crisp main row before ellipsizing
        var mainText = activeLine.text.trim()
        while (activeTextSize > 15.5f && activePaint.measureText(mainText) > maxContentWidth) {
            activeTextSize -= 1f
            activePaint.textSize = activeTextSize
        }
        val useSingleLineWords = activePaint.measureText(mainText) <= maxContentWidth
        if (!useSingleLineWords) {
            mainText = ellipsizeText(mainText, activePaint, maxContentWidth)
        }

        val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sideTextSize
            // В приложении соседние строки лирики тоже ExtraBold (отличаются альфой/блюром)
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            isSubpixelText = true
        }

        data class DrawWord(val text: String, val width: Float, val startMs: Long, val endMs: Long)
        val rawParts = mainText.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val timedWords: List<DrawWord> = if (useSingleLineWords && activeLine.words.isNotEmpty()) {
            activeLine.words.mapIndexed { idx, lw ->
                val nxt = activeLine.words.getOrNull(idx + 1)?.startMs
                    ?: activeLine.endMs.takeIf { it > lw.startMs }
                    ?: stage.activeLineEndMs.takeIf { it > lw.startMs }
                    ?: (lw.startMs + 420L)
                val endMs = maxOf(nxt, lw.startMs + 140L)
                DrawWord(lw.text, activePaint.measureText(lw.text), lw.startMs, endMs)
            }
        } else {
            val lineStart = activeLine.timeMs
            val lineEnd = if (lineStart >= 0L && stage.activeLineEndMs > lineStart) {
                stage.activeLineEndMs
            } else -1L
            if (lineStart >= 0L && lineEnd > lineStart && rawParts.isNotEmpty()) {
                val span = (lineEnd - lineStart).toFloat()
                rawParts.mapIndexed { idx, txt ->
                    val s = lineStart + (span * idx / rawParts.size).toLong()
                    val e = lineStart + (span * (idx + 1) / rawParts.size).toLong()
                    DrawWord(txt, activePaint.measureText(txt), s, maxOf(e, s + 130L))
                }
            } else {
                rawParts.map { DrawWord(it, activePaint.measureText(it), -1L, -1L) }
            }
        }

        val topLines = if (isLarge) {
            listOf(
                stage.prev3Line to 0x3AFFFFFF,
                stage.prev2Line to 0x52FFFFFF,
                stage.prevLine to 0x72FFFFFF
            )
        } else {
            listOf(
                stage.prev2Line to 0x48FFFFFF,
                stage.prevLine to 0x70FFFFFF
            )
        }
        val bottomLines = if (isLarge) {
            listOf(
                stage.nextLine to 0x80FFFFFF.toInt(),
                stage.next2Line to 0x56FFFFFF,
                stage.next3Line to 0x38FFFFFF
            )
        } else {
            listOf(
                stage.nextLine to 0x7EFFFFFF,
                stage.next2Line to 0x4CFFFFFF
            )
        }

        val totalBlockH = (sideCount * 2) * sideRowH + mainRowH
        var cursorY = ((h - totalBlockH) * 0.5f).coerceAtLeast(4f) + slideOffsetY

        // Top small lines (3 on 4x3, 2 on 4x2)
        val fmSide = sidePaint.fontMetrics
        for ((txt, col) in topLines) {
            if (txt.isNotBlank()) {
                sidePaint.color = col
                val clipped = ellipsizeText(txt, sidePaint, maxContentWidth)
                val base = cursorY + sideRowH * 0.5f - (fmSide.ascent + fmSide.descent) * 0.5f
                canvas.drawText(clipped, w * 0.5f, base, sidePaint)
            }
            cursorY += sideRowH
        }

        // Center 1 MAIN active line with crisp karaoke left-to-right gradient sweep
        val spaceW = activePaint.measureText(" ") * 1.1f
        val rowTotalW = timedWords.sumOf { it.width.toDouble() }.toFloat() + spaceW * (timedWords.size - 1).coerceAtLeast(0)
        var wordX = ((w - rowTotalW) * 0.5f).coerceAtLeast(10f)
        val fmActive = activePaint.fontMetrics
        val mainBaseY = cursorY + mainRowH * 0.5f - (fmActive.ascent + fmActive.descent) * 0.5f
        val pos = stage.effectivePosMs

        for (dw in timedWords) {
            val hasTiming = dw.startMs >= 0L && dw.endMs > dw.startMs
            when {
                !hasTiming -> {
                    activePaint.shader = null
                    activePaint.color = 0xFFFFFFFF.toInt()
                    canvas.drawText(dw.text, wordX, mainBaseY, activePaint)
                }
                pos < dw.startMs -> {
                    activePaint.shader = null
                    activePaint.color = 0x62FFFFFF
                    canvas.drawText(dw.text, wordX, mainBaseY, activePaint)
                }
                pos < dw.endMs -> {
                    val sweep = ((pos - dw.startMs).toFloat() / (dw.endMs - dw.startMs).coerceAtLeast(120L).toFloat()).coerceIn(0f, 1f)
                    val hopY = -2.4f * sin(sweep * PI).toFloat()
                    val s1 = (sweep - 0.04f).coerceIn(0.001f, 0.994f)
                    val s2 = (sweep + 0.08f).coerceIn(s1 + 0.002f, 0.999f)
                    activePaint.shader = LinearGradient(
                        wordX,
                        0f,
                        wordX + dw.width.coerceAtLeast(1f),
                        0f,
                        intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0x62FFFFFF, 0x62FFFFFF),
                        floatArrayOf(0f, s1, s2, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawText(dw.text, wordX, mainBaseY + hopY, activePaint)
                    activePaint.shader = null
                }
                else -> {
                    activePaint.shader = null
                    activePaint.color = 0xFFFFFFFF.toInt()
                    canvas.drawText(dw.text, wordX, mainBaseY, activePaint)
                }
            }
            wordX += dw.width + spaceW
        }
        cursorY += mainRowH

        // Bottom small lines (3 on 4x3, 2 on 4x2)
        for ((txt, col) in bottomLines) {
            if (txt.isNotBlank()) {
                sidePaint.color = col
                val clipped = ellipsizeText(txt, sidePaint, maxContentWidth)
                val base = cursorY + sideRowH * 0.5f - (fmSide.ascent + fmSide.descent) * 0.5f
                canvas.drawText(clipped, w * 0.5f, base, sidePaint)
            }
            cursorY += sideRowH
        }

        return bmp
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end.coerceAtLeast(1)) + "…"
    }

    private fun actionPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun fetchRawBitmap(context: Context, artKey: String, localAudioUri: String?): Bitmap? {
        try {
            val app = context.applicationContext as VioletMusicApp
            if (artKey.startsWith("local_embed:")) {
                val target = artKey.removePrefix("local_embed:")
                return extractEmbeddedAlbumArt(context, target)
            }
            if (artKey.startsWith("content://")) {
                val uri = Uri.parse(artKey)
                val streamBmp = try {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                } catch (_: Throwable) {
                    null
                }
                if (streamBmp != null) return streamBmp

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val thumbBmp = try {
                        context.contentResolver.loadThumbnail(uri, Size(256, 256), null)
                    } catch (_: Throwable) {
                        null
                    }
                    if (thumbBmp != null) return thumbBmp
                }
                if (!localAudioUri.isNullOrBlank()) {
                    return extractEmbeddedAlbumArt(context, localAudioUri)
                }
                return null
            }

            val httpsUrl = if (artKey.startsWith("http://", ignoreCase = true)) {
                "https://" + artKey.removePrefix("http://").removePrefix("HTTP://")
            } else artKey

            val candidates = listOf(httpsUrl, httpsUrl.replace("-t500x500.", "-large.")).distinct()
            for (u in candidates) {
                val req = Request.Builder()
                    .url(u)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .build()
                val decoded = try {
                    app.musicRepository.sharedHttp.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) null
                        else resp.body?.byteStream()?.use { BitmapFactory.decodeStream(it) }
                    }
                } catch (_: Throwable) {
                    null
                }
                if (decoded != null) return decoded
            }
            return null
        } catch (_: Throwable) {
            return null
        }
    }

    private fun extractEmbeddedAlbumArt(context: Context, audioUriStr: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, Uri.parse(audioUriStr))
            val pic = retriever.embeddedPicture
            if (pic != null && pic.isNotEmpty()) {
                BitmapFactory.decodeByteArray(pic, 0, pic.size)
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            try { retriever.release() } catch (_: Throwable) {}
        }
    }

    private fun centerCropSquare(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w == h) return src
        val size = minOf(w, h)
        val x = (w - size) / 2
        val y = (h - size) / 2
        return Bitmap.createBitmap(src, x, y, size, size)
    }

    private fun buildBlurredGlassBitmap(raw: Bitmap, radius: Int, alpha: Int): Bitmap {
        val w = 160
        val h = 92
        val small = Bitmap.createScaledBitmap(raw, w, h, true)
        val blurred = fastBoxBlur(small, radius)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, w, h)
        canvas.drawRoundRect(RectF(rect), 18f, 18f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        paint.alpha = alpha
        canvas.drawBitmap(blurred, rect, rect, paint)
        return out
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        if (radius <= 0) return src
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        val div = radius * 2 + 1

        repeat(2) {
            for (y in 0 until h) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val x = (i).coerceIn(0, w - 1)
                    val c = pix[y * w + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (x in 0 until w) {
                    tmp[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val remX = (x - radius).coerceIn(0, w - 1)
                    val addX = (x + radius + 1).coerceIn(0, w - 1)
                    val cRem = pix[y * w + remX]
                    val cAdd = pix[y * w + addX]
                    rSum += ((cAdd shr 16) and 0xFF) - ((cRem shr 16) and 0xFF)
                    gSum += ((cAdd shr 8) and 0xFF) - ((cRem shr 8) and 0xFF)
                    bSum += (cAdd and 0xFF) - (cRem and 0xFF)
                }
            }
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -radius..radius) {
                    val y = i.coerceIn(0, h - 1)
                    val c = tmp[y * w + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (y in 0 until h) {
                    pix[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val remY = (y - radius).coerceIn(0, h - 1)
                    val addY = (y + radius + 1).coerceIn(0, h - 1)
                    val cRem = tmp[remY * w + x]
                    val cAdd = tmp[addY * w + x]
                    rSum += ((cAdd shr 16) and 0xFF) - ((cRem shr 16) and 0xFF)
                    gSum += ((cAdd shr 8) and 0xFF) - ((cRem shr 8) and 0xFF)
                    bSum += (cAdd and 0xFF) - (cRem and 0xFF)
                }
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun roundCorners(src: Bitmap, radius: Float): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, src.width, src.height)
        canvas.drawRoundRect(RectF(rect), radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(src, rect, rect, paint)
        return out
    }
}

class VioletMiniWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdater.pushAllWidgets(context)
    }
}

class VioletCardWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdater.pushAllWidgets(context)
    }
}

class VioletWaveWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdater.pushAllWidgets(context)
    }
}

class VioletLyricsGlassWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdater.pushAllWidgets(context)
    }
}

class VioletLyricsLargeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetUpdater.pushAllWidgets(context)
    }
}
