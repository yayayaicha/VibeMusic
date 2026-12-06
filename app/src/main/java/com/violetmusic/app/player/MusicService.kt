package com.violetmusic.app.player

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.collect.ImmutableList
import com.violetmusic.app.R
import com.violetmusic.app.VioletMusicApp
import com.violetmusic.app.widget.WidgetActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet

object MusicNotificationBridge {
    @Volatile
    private var activeService: MusicService? = null

    fun attach(service: MusicService) {
        activeService = service
    }

    fun detach(service: MusicService) {
        if (activeService === service) {
            activeService = null
        }
    }

    fun updateArtworkBytes(trackId: String, artBytes: ByteArray?) {
        activeService?.applyArtworkBytes(trackId, artBytes)
    }

    fun refreshTheme() {
        activeService?.refreshNotificationTheme()
    }
}

@UnstableApi
private class ThemedMediaNotificationProvider(
    private val context: Context
) : MediaNotification.Provider {
    private val delegate = DefaultMediaNotificationProvider(context).apply {
        setSmallIcon(R.drawable.ic_notif_vibe)
    }

    private fun styleNotification(notification: Notification) {
        val prefs = context.getSharedPreferences("violet_music_store_v2", Context.MODE_PRIVATE)
        val isBlue = prefs.getString("app_color_theme", "violet") == "blue"
        val isZulu = prefs.getString("app_color_theme", "violet") == "zulu"
        val themeColor = when {
            isZulu -> 0xFF1DB954.toInt()
            isBlue -> 0xFF1D4ED8.toInt()
            else -> 0xFF7C3AED.toInt()
        }
        notification.color = themeColor
        if (notification.extras == null) {
            notification.extras = Bundle()
        }
        notification.extras.putBoolean(Notification.EXTRA_COLORIZED, true)
    }

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback
    ): MediaNotification {
        val wrappedCallback = MediaNotification.Provider.Callback { updated ->
            styleNotification(updated.notification)
            onNotificationChangedCallback.onNotificationChanged(updated)
        }
        val created = delegate.createNotification(mediaSession, customLayout, actionFactory, wrappedCallback)
        styleNotification(created.notification)
        return created
    }

    override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle): Boolean =
        delegate.handleCustomCommand(session, action, extras)
}

class MusicService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var forwardingPlayer: VibeForwardingPlayer
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isDestroyed = false

    /** Потребитель команд виджета/уведомления: живёт вместе с сервисом, а не с UI. */
    private val cmdScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pendingAttachRunnable: Runnable? = null

    private inner class VibeForwardingPlayer(base: Player) : ForwardingPlayer(base) {
        private val listeners = CopyOnWriteArraySet<Player.Listener>()

        @Volatile
        var overrideMediaId: String? = null
        @Volatile
        var overrideArtworkBytes: ByteArray? = null

        override fun addListener(listener: Player.Listener) {
            listeners.add(listener)
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners.remove(listener)
            super.removeListener(listener)
        }

        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands().buildUpon()
                .add(COMMAND_SEEK_TO_PREVIOUS)
                .add(COMMAND_SEEK_TO_NEXT)
                .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            return when (command) {
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> true
                else -> super.isCommandAvailable(command)
            }
        }

        override fun hasPreviousMediaItem(): Boolean =
            WidgetActions.queueSnapshot.isNotEmpty()

        override fun hasNextMediaItem(): Boolean =
            WidgetActions.queueSnapshot.size > 1

        override fun seekToPrevious() {
            if (currentPosition > 3500L) {
                seekTo(0L)
            } else {
                WidgetActions.commandFlow.tryEmit(WidgetActions.ACTION_PREV)
            }
        }

        override fun seekToPreviousMediaItem() {
            seekToPrevious()
        }

        override fun seekToNext() {
            WidgetActions.commandFlow.tryEmit(WidgetActions.ACTION_NEXT)
        }

        override fun seekToNextMediaItem() {
            WidgetActions.commandFlow.tryEmit(WidgetActions.ACTION_NEXT)
        }

        override fun getMediaMetadata(): MediaMetadata {
            val baseMeta = super.getMediaMetadata()
            val curId = super.getCurrentMediaItem()?.mediaId
            val art = if (curId != null && curId == overrideMediaId) overrideArtworkBytes else null
            return if (art != null) {
                baseMeta.buildUpon()
                    .setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .build()
            } else {
                baseMeta
            }
        }

        override fun getCurrentMediaItem(): MediaItem? {
            val item = super.getCurrentMediaItem() ?: return null
            val art = if (item.mediaId == overrideMediaId) overrideArtworkBytes else null
            return if (art != null) {
                val updatedMeta = item.mediaMetadata.buildUpon()
                    .setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .build()
                item.buildUpon().setMediaMetadata(updatedMeta).build()
            } else {
                item
            }
        }

        fun notifyMetadataUpdated() {
            val meta = mediaMetadata
            listeners.forEach { it.onMediaMetadataChanged(meta) }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as VioletMusicApp
        MusicNotificationBridge.attach(this)
        setMediaNotificationProvider(ThemedMediaNotificationProvider(this))

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // Dedicated streamHttp (without 15s callTimeout) + CBR bitrate seek map for instant MP3/HLS seeking
        val okHttpDataSource = OkHttpDataSource.Factory(app.musicRepository.streamHttp)
        val dataSourceFactory = DefaultDataSource.Factory(this, okHttpDataSource)
        val extractorsFactory = DefaultExtractorsFactory()
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING_ALWAYS)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(8_000, 45_000, 500, 1_500)
            .setBackBuffer(60_000, true)
            .build()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        fun scheduleAudioAttach(delayMs: Long = 160L, nudgeVolume: Boolean = true) {
            pendingAttachRunnable?.let { mainHandler.removeCallbacks(it) }
            if (nudgeVolume) {
                // Force DefaultAudioSink -> AudioTrack.setVolume call after active playback resumes
                player.volume = 0.99f
            }
            val runnable = Runnable {
                if (isDestroyed) return@Runnable
                if (player.isPlaying && player.playbackState == Player.STATE_READY) {
                    player.volume = 1.0f
                    val sessionId = player.audioSessionId
                    if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId != 0) {
                        app.audioEngine.forceAttachToSession(sessionId)
                    }
                }
            }
            pendingAttachRunnable = runnable
            mainHandler.postDelayed(runnable, delayMs)
        }

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (player.isPlaying) scheduleAudioAttach(160L)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    scheduleAudioAttach(150L)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && player.playWhenReady) {
                    scheduleAudioAttach(150L)
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK && player.playWhenReady) {
                    app.audioEngine.release()
                    scheduleAudioAttach(160L)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Detach Equalizer cleanly across AudioTrack swaps so HAL does not mute the recycled session
                app.audioEngine.release()
                if (::forwardingPlayer.isInitialized && forwardingPlayer.overrideMediaId != mediaItem?.mediaId) {
                    forwardingPlayer.overrideArtworkBytes = null
                }
                scheduleAudioAttach(180L)
            }
        })

        forwardingPlayer = VibeForwardingPlayer(player)
        mediaSession = MediaSession.Builder(this, forwardingPlayer).build()

        // Единственный постоянный потребитель команд виджета/уведомления.
        // Если жива ViewModel (UI открыт) — команду исполняет она; иначе headless-fallback ниже.
        // Раньше подписчик был только в viewModelScope: с уходом Activity кнопки
        // ▶/⏸/⏭/⏮ на виджетах и в шторке молчали.
        cmdScope.launch {
            WidgetActions.commandFlow.collect { action ->
                val handler = WidgetActions.uiHandler
                if (handler != null) {
                    handler(action)
                } else {
                    handleHeadlessCommand(action)
                }
            }
        }
    }

    private fun handleHeadlessCommand(action: String) {
        val session = mediaSession ?: return
        val p = session.player
        when (action) {
            WidgetActions.ACTION_TOGGLE_PLAY -> {
                if (p.isPlaying) p.pause() else p.play()
            }
            WidgetActions.ACTION_NEXT, WidgetActions.ACTION_PREV -> {
                val q = WidgetActions.queueSnapshot
                val curId = p.currentMediaItem?.mediaId
                if (q.isEmpty() || curId == null) {
                    // Нет снимка очереди — хотя бы переключаем play/pause
                    if (p.isPlaying) p.pause() else p.play()
                    return
                }
                val idx = q.indexOfFirst { it.mediaId == curId }.takeIf { it >= 0 } ?: 0
                val next = if (action == WidgetActions.ACTION_NEXT) {
                    (idx + 1) % q.size
                } else {
                    (idx - 1 + q.size) % q.size
                }
                p.setMediaItem(q[next])
                p.prepare()
                p.play()
            }
        }
    }

    fun applyArtworkBytes(trackId: String, artBytes: ByteArray?) {
        mainHandler.post {
            if (isDestroyed || !::forwardingPlayer.isInitialized) return@post
            val currentId = player.currentMediaItem?.mediaId
            if (currentId != null && currentId != trackId) return@post
            forwardingPlayer.overrideMediaId = trackId
            forwardingPlayer.overrideArtworkBytes = artBytes
            forwardingPlayer.notifyMetadataUpdated()
            mediaSession?.let { onUpdateNotification(it, player.playWhenReady) }
        }
    }

    fun refreshNotificationTheme() {
        mainHandler.post {
            if (isDestroyed) return@post
            mediaSession?.let { onUpdateNotification(it, player.playWhenReady) }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        isDestroyed = true
        MusicNotificationBridge.detach(this)
        cmdScope.cancel()
        pendingAttachRunnable?.let { mainHandler.removeCallbacks(it) }
        (application as? VioletMusicApp)?.audioEngine?.release()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
