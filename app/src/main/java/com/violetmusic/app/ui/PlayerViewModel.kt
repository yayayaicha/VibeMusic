package com.violetmusic.app.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Size
import com.violetmusic.app.player.MusicNotificationBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayOutputStream
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.violetmusic.app.VioletMusicApp
import com.violetmusic.app.data.AuthUser
import com.violetmusic.app.model.AudioQuality
import com.violetmusic.app.model.EqBandState
import com.violetmusic.app.model.EqPreset
import com.violetmusic.app.model.LyricLine
import com.violetmusic.app.model.RecommendationFeed
import com.violetmusic.app.model.CanvasClip
import com.violetmusic.app.model.Track
import com.violetmusic.app.model.UserPlaylist
import com.violetmusic.app.model.UserProfile
import com.violetmusic.app.player.MusicService
import com.violetmusic.app.ui.theme.GlassThemeSettings
import com.violetmusic.app.widget.WidgetActions
import com.violetmusic.app.widget.WidgetUpdater
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VioletMusicApp
    private val store = app.store
    private val repo = app.musicRepository
    private val lyricsRepo = app.lyricsRepository
    private val recEngine = app.recommendationEngine
    private val downloader = app.trackDownloader
    val audioEngine = app.audioEngine

    private var controller: MediaController? = null

    @Volatile
    private var viewModelCleared = false
    private var searchJob: Job? = null

    /** Счётчик запусков поиска: отменённый старый job не должен гасить индикатор нового. */
    private var searchSeqCounter = 0
    private var playJob: Job? = null

    /** Счётчик запусков playJob: защищает от гонок отменённых jobs (старый не должен гасить индикатор нового). */
    private var playSeqCounter = 0
    private var lyricsJob: Job? = null
    private var recJob: Job? = null
    private var prefetchJob: Job? = null
    private var canvasJob: Job? = null
    private var artworkJob: Job? = null

    private var currentTrackCompletedRecorded = false
    private var retryAttemptedForCurrent = false
    private var consecutivePlayErrors = 0
    private var lastWidgetLyric = ""
    private var lastPrev3WidgetLyric = ""
    private var lastPrev2WidgetLyric = ""
    private var lastPrevWidgetLyric = ""
    private var lastNextWidgetLyric = ""
    private var lastNext2WidgetLyric = ""
    private var lastNext3WidgetLyric = ""
    private var lastWidgetActiveLineObj: LyricLine? = null
    private var lastWidgetActiveLineEndMs = 0L
    private var lastWidgetEffectivePosMs = 0L
    private var lastWidgetSungChars = -1
    private var lastWidgetAnimAtMs = 0L
    private var seekTargetMs = -1L
    private var seekHoldUntilMs = 0L
    private var lockedDurationMediaId: String? = null
    private var pendingDurMediaId: String? = null
    private var pendingDurMs: Long = 0L
    private var pendingDurStreak: Int = 0
    private var unseekableBypassMediaId: String? = null
    private var pendingMediaItem: MediaItem? = null

    private val _isOffline = MutableStateFlow(!repo.isNetworkAvailable())
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    private val _showWidgetPicker = MutableStateFlow(store.consumeWidgetPromptOnLaunch())
    val showWidgetPicker: StateFlow<Boolean> = _showWidgetPicker.asStateFlow()

    // Инициализация без блокирующего дискового скана: пустой список,
    // фактическая проверка читаемости вынесена в refreshOfflineAndOnlineState (IO-поток)
    private val _downloadedTracks = MutableStateFlow<List<Track>>(emptyList())
    val downloadedTracks: StateFlow<List<Track>> = _downloadedTracks.asStateFlow()

    private val _activeProfile = MutableStateFlow(store.getActiveProfile())
    val activeProfile: StateFlow<UserProfile> = _activeProfile.asStateFlow()

    private val _profiles = MutableStateFlow(store.getProfiles())
    val profiles: StateFlow<List<UserProfile>> = _profiles.asStateFlow()

    private val _playlists = MutableStateFlow(store.getPlaylists())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    private val _recommendations = MutableStateFlow(RecommendationFeed(emptyList(), ""))
    val recommendations: StateFlow<RecommendationFeed> = _recommendations.asStateFlow()

    private val _isLoadingRecs = MutableStateFlow(false)
    val isLoadingRecs: StateFlow<Boolean> = _isLoadingRecs.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Track>>(emptyList())
    val searchResults: StateFlow<List<Track>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _localTracks = MutableStateFlow<List<Track>>(emptyList())
    val localTracks: StateFlow<List<Track>> = _localTracks.asStateFlow()

    private val _favorites = MutableStateFlow<List<Track>>(store.getFavorites())
    val favorites: StateFlow<List<Track>> = _favorites.asStateFlow()

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(-1)

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _isLoadingTrack = MutableStateFlow(false)
    val isLoadingTrack: StateFlow<Boolean> = _isLoadingTrack.asStateFlow()

    private val _downloadingIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingIds: StateFlow<Set<String>> = _downloadingIds.asStateFlow()

    private val _errorMsg = MutableStateFlow<String?>(null)
    val errorMsg: StateFlow<String?> = _errorMsg.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _isLoggingIn = MutableStateFlow(false)
    val isLoggingIn: StateFlow<Boolean> = _isLoggingIn.asStateFlow()

    private val authRepo = app.authRepository
    private val syncManager = app.syncManager

    private val _authUser = MutableStateFlow(authRepo.currentUser)
    val authUser: StateFlow<AuthUser?> = _authUser.asStateFlow()

    private val _isAuthBusy = MutableStateFlow(false)
    val isAuthBusy: StateFlow<Boolean> = _isAuthBusy.asStateFlow()

    private val _audioQuality = MutableStateFlow(store.getAudioQuality())
    val audioQuality: StateFlow<AudioQuality> = _audioQuality.asStateFlow()

    private val _infoBanner = MutableStateFlow<String?>(null)
    val infoBanner: StateFlow<String?> = _infoBanner.asStateFlow()

    private val _lyrics = MutableStateFlow<List<LyricLine>>(emptyList())
    val lyrics: StateFlow<List<LyricLine>> = _lyrics.asStateFlow()

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics: StateFlow<Boolean> = _isLoadingLyrics.asStateFlow()

    private val _lyricOffsetMs = MutableStateFlow(0L)
    val lyricOffsetMs: StateFlow<Long> = _lyricOffsetMs.asStateFlow()

    private val _lyricSpeed = MutableStateFlow(1.0f)
    val lyricSpeed: StateFlow<Float> = _lyricSpeed.asStateFlow()

    /** true — скорость текста подобрана автоматически (а не зафиксирована вручную). */
    private val _lyricSpeedIsAuto = MutableStateFlow(true)
    val lyricSpeedIsAuto: StateFlow<Boolean> = _lyricSpeedIsAuto.asStateFlow()

    private var lyricOriginalDurationMs: Long = 0L
    private var lyricTempoMode: Int = 0
    private var lyricExplicitSpeed: Float? = null
    private var lyricAutoSpeed: Float = 1.0f
    private var lyricSpeedManuallyLocked: Boolean = false
    private var resolvedDurationForLyrics: Long = 0L

    private val _repeatOne = MutableStateFlow(false)
    val repeatOne: StateFlow<Boolean> = _repeatOne.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _playbackPitchShift = MutableStateFlow(false)
    val playbackPitchShift: StateFlow<Boolean> = _playbackPitchShift.asStateFlow()

    private val _loopA = MutableStateFlow<Long?>(null)
    val loopA: StateFlow<Long?> = _loopA.asStateFlow()

    private val _loopB = MutableStateFlow<Long?>(null)
    val loopB: StateFlow<Long?> = _loopB.asStateFlow()

    private val _eqEnabled = MutableStateFlow(audioEngine.eqEnabled)
    val eqEnabled: StateFlow<Boolean> = _eqEnabled.asStateFlow()

    private val _eqBands = MutableStateFlow(audioEngine.getBands())
    val eqBands: StateFlow<List<EqBandState>> = _eqBands.asStateFlow()

    private val _activePresetId = MutableStateFlow(audioEngine.activePresetId)
    val activePresetId: StateFlow<String> = _activePresetId.asStateFlow()

    private val _glassSettings = MutableStateFlow(
        GlassThemeSettings(
            enabled = store.isGlassThemeEnabled(),
            transparency = store.getGlassTransparency(),
            blurDp = store.getGlassBlurDp(),
            themeId = store.getAppThemeId()
        )
    )
    val glassSettings: StateFlow<GlassThemeSettings> = _glassSettings.asStateFlow()

    private val _canvasClipsEnabled = MutableStateFlow(store.isCanvasClipsEnabled())
    val canvasClipsEnabled: StateFlow<Boolean> = _canvasClipsEnabled.asStateFlow()

    private val _canvasClip = MutableStateFlow<CanvasClip?>(null)
    val canvasClip: StateFlow<CanvasClip?> = _canvasClip.asStateFlow()

    private val _libraryTabOrder = MutableStateFlow(store.getLibraryTabOrder())
    val libraryTabOrder: StateFlow<List<String>> = _libraryTabOrder.asStateFlow()

    init {
        connectMediaService()
        startPositionTicker()
        observeWidgetCommands()
        observeAutoDismissBanners()
        refreshOfflineAndOnlineState()
        restoreAuthSession()
    }

    /** Восстановление сохранённой сессии аккаунта при запуске приложения. */
    private fun restoreAuthSession() {
        viewModelScope.launch {
            val restored = authRepo.restoreSession() ?: return@launch
            _authUser.value = restored
            // Гарантируем, что для аккаунта существует локальный профиль (избранное, плейлисты)
            if (store.getProfiles().none { it.displayName.equals(restored.username, ignoreCase = true) }) {
                store.createOrLoginProfile(restored.username)
            }
            // Синхронизация данных при восстановлении сессии
            app.syncManager.syncAll(authRepo.getToken() ?: return@launch)
            reloadProfileData()
        }
    }

    // ─── Регистрация (3 шага: код на почту → пароль) ───

    /** Шаг 1: отправить код на почту */
    fun sendRegistrationCode(email: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            _isAuthBusy.value = true
            _errorMsg.value = null
            val result = authRepo.sendVerificationCode(email)
            result.onSuccess {
                _isAuthBusy.value = false
                onDone(true)
            }.onFailure { e ->
                _errorMsg.value = e.message ?: "Не удалось отправить код"
                _isAuthBusy.value = false
                onDone(false)
            }
        }
    }

    /** Шаг 2: подтвердить код */
    fun verifyRegistrationCode(email: String, code: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            _isAuthBusy.value = true
            _errorMsg.value = null
            val result = authRepo.verifyCode(email, code)
            result.onSuccess {
                _isAuthBusy.value = false
                onDone(true)
            }.onFailure { e ->
                _errorMsg.value = e.message ?: "Неверный код"
                _isAuthBusy.value = false
                onDone(false)
            }
        }
    }

    /** Шаг 3: завершить регистрацию (пароль 8+ символов) */
    fun completeRegistration(email: String, password: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isAuthBusy.value = true
            _errorMsg.value = null
            val result = authRepo.completeRegistration(email, password)
            result.onSuccess { user ->
                _authUser.value = user
                store.createOrLoginProfile(user.username)
                reloadProfileData()
                app.syncManager.syncAll(authRepo.getToken() ?: return@launch)
                _infoBanner.value = "Аккаунт создан: ${user.email}"
                onDone()
            }.onFailure { e ->
                _errorMsg.value = e.message ?: "Не удалось создать аккаунт"
            }
            _isAuthBusy.value = false
        }
    }

    // ─── Вход (email/телефон + пароль ИЛИ код) ───

    /** Вход по паролю (email или телефон) */
    fun loginAccount(login: String, password: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isAuthBusy.value = true
            _errorMsg.value = null
            val result = authRepo.login(login, password)
            result.onSuccess { user ->
                _authUser.value = user
                store.createOrLoginProfile(user.username)
                reloadProfileData()
                app.syncManager.syncAll(authRepo.getToken() ?: return@launch)
                reloadProfileData()
                _infoBanner.value = "С возвращением, ${user.username}!"
                onDone()
            }.onFailure { e ->
                _errorMsg.value = e.message ?: "Не удалось войти"
            }
            _isAuthBusy.value = false
        }
    }

    /** Отправить код для входа */
    fun sendLoginCode(login: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            _isAuthBusy.value = true
            _errorMsg.value = null
            val result = authRepo.sendLoginCode(login)
            result.onSuccess {
                _isAuthBusy.value = false
                onDone(true)
            }.onFailure { e ->
                _errorMsg.value = e.message ?: "Не удалось отправить код"
                _isAuthBusy.value = false
                onDone(false)
            }
        }
    }

    /** Вход по коду */
    fun loginWithCode(login: String, code: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isAuthBusy.value = true
            _errorMsg.value = null
            val result = authRepo.loginWithCode(login, code)
            result.onSuccess { user ->
                _authUser.value = user
                store.createOrLoginProfile(user.username)
                reloadProfileData()
                app.syncManager.syncAll(authRepo.getToken() ?: return@launch)
                _infoBanner.value = "С возвращением, ${user.username}!"
                onDone()
            }.onFailure { e ->
                _errorMsg.value = e.message ?: "Не удалось войти по коду"
            }
            _isAuthBusy.value = false
        }
    }

    // ─── Профиль ───

    /** Добавить/обновить телефон в профиле */
    fun updatePhone(phone: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            _isAuthBusy.value = true
            _errorMsg.value = null
            val result = authRepo.updatePhone(phone)
            result.onSuccess { user ->
                _authUser.value = user
                _infoBanner.value = if (phone.isNotBlank()) "Номер телефона добавлен" else "Номер телефона удалён"
                _isAuthBusy.value = false
                onDone(true)
            }.onFailure { e ->
                _errorMsg.value = e.message ?: "Ошибка обновления"
                _isAuthBusy.value = false
                onDone(false)
            }
        }
    }

    /** Изменить имя пользователя */
    fun updateUsername(username: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            _isAuthBusy.value = true
            _errorMsg.value = null
            val result = authRepo.updateUsername(username)
            result.onSuccess { user ->
                _authUser.value = user
                _infoBanner.value = "Имя пользователя изменено"
                _isAuthBusy.value = false
                onDone(true)
            }.onFailure { e ->
                _errorMsg.value = e.message ?: "Ошибка обновления имени"
                _isAuthBusy.value = false
                onDone(false)
            }
        }
    }

    /** Выход из аккаунта */
    fun logoutAccount() {
        authRepo.logout()
        _authUser.value = null
        _infoBanner.value = "Выход из аккаунта выполнен"
    }

    /** Выбор качества аудио в настройках; кэш стримов сбрасывается. */
    fun setAudioQuality(quality: AudioQuality) {
        store.setAudioQuality(quality)
        _audioQuality.value = quality
        repo.clearStreamCache()
        _infoBanner.value = "Качество аудио: ${quality.label}"
    }

    private fun observeAutoDismissBanners() {
        viewModelScope.launch {
            _errorMsg.collectLatest { msg ->
                if (msg != null) {
                    delay(5000L)
                    _errorMsg.value = null
                }
            }
        }
        viewModelScope.launch {
            _infoBanner.collectLatest { msg ->
                if (msg != null) {
                    delay(5000L)
                    _infoBanner.value = null
                }
            }
        }
    }

    private fun loadValidDownloadedTracks(): List<Track> {
        val allCandidates = (
            store.getDownloadedTracks() +
                store.getFavorites().filter { !it.downloadedUri.isNullOrBlank() } +
                store.getPlaylists().flatMap { it.tracks }.filter { !it.downloadedUri.isNullOrBlank() }
            ).distinctBy { it.id }
        return allCandidates.filter { repo.isUriReadable(it.downloadedUri) }
    }

    fun refreshOfflineAndOnlineState() {
        viewModelScope.launch {
            val offline = !repo.isNetworkAvailable()
            _isOffline.value = offline
            val locals = withContext(Dispatchers.IO) { repo.loadLocalTracks() }
            _localTracks.value = locals
            // Проверка читаемости content-URI — дисковый I/O: только на IO-потоке (анти-ANR)
            val dls = withContext(Dispatchers.IO) { loadValidDownloadedTracks() }
            _downloadedTracks.value = dls

            if (offline) {
                val combinedOffline = (dls + locals).distinctBy { it.id }
                _searchResults.value = combinedOffline
                _recommendations.value = RecommendationFeed(
                    tracks = combinedOffline,
                    reasonText = if (combinedOffline.isNotEmpty()) {
                        "Офлайн-режим • Доступно без сети: ${combinedOffline.size}"
                    } else {
                        "Нет интернета • Скачай треки онлайн или разреши доступ к файлам"
                    }
                )
            } else {
                refreshRecommendations()
                search(_searchQuery.value.ifBlank { "Phonk" })
            }
        }
    }

    fun getAllOfflineTracks(): List<Track> = (_downloadedTracks.value + _localTracks.value).distinctBy { it.id }

    private fun isPlayableOffline(track: Track): Boolean =
        track.isLocal || repo.isUriReadable(track.downloadedUri)

    private fun observeWidgetCommands() {
        // Регистрируемся как UI-обработчик команд виджета/уведомления.
        // Раньше это был collect в viewModelScope: с уходом Activity подписка
        // исчезала и кнопки ▶/⏸/⏭/⏮ на виджетах и в шторке умирали.
        WidgetActions.uiHandler = ::onWidgetCommand
    }

    /** Снимок очереди для headless-кнопок next/prev, когда UI мёртв. */
    private fun updateQueueSnapshot() {
        try {
            val items = _queue.value.mapNotNull { t ->
                val url = t.streamUrl?.takeIf { it.isNotBlank() && !it.startsWith("scsearch://") }
                    ?: t.downloadedUri?.takeIf { it.isNotBlank() && (it.startsWith("content") || it.startsWith("file")) }
                url?.let { u ->
                    MediaItem.Builder()
                        .setUri(u)
                        .setMediaId(t.id)
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(t.title)
                                .setArtist(t.artist)
                                .apply { t.artworkUrl?.let { setArtworkUri(Uri.parse(it)) } }
                                .build()
                        )
                        .build()
                }
            }
            WidgetActions.queueSnapshot = items
        } catch (_: Throwable) {
        }
    }

    private fun onWidgetCommand(cmd: String) {
        when (cmd) {
            WidgetActions.ACTION_TOGGLE_PLAY -> togglePlayPause()
            WidgetActions.ACTION_NEXT -> skipNext()
            WidgetActions.ACTION_PREV -> skipPrevious()
            WidgetActions.ACTION_PLAY_WAVE -> playSmartWave()
            WidgetActions.ACTION_TOGGLE_EQ -> {
                _eqEnabled.value = audioEngine.eqEnabled
            }
            WidgetActions.ACTION_WIDGET_PINNED -> {
                pushWidgetSnapshot()
                _infoBanner.value = "Виджет VibeMusic добавлен на рабочий стол!"
            }
        }
    }

    fun openWidgetPicker() {
        _showWidgetPicker.value = true
    }

    fun dismissWidgetPicker(suppressFuture: Boolean = false) {
        if (suppressFuture) store.suppressFutureWidgetPrompts()
        _showWidgetPicker.value = false
    }

    fun requestPinWidget(providerClass: Class<*>, title: String) {
        pushWidgetSnapshot()
        val requested = WidgetUpdater.requestPin(app, providerClass)
        if (requested) {
            _infoBanner.value = "Подтверди добавление виджета «$title» на экран"
            _showWidgetPicker.value = false
        } else {
            _infoBanner.value = "Удерживай рабочий стол -> Виджеты -> VibeMusic ($title)"
        }
    }

    fun handleWidgetLaunchIntent(cmd: String?) {
        if (cmd == WidgetActions.ACTION_PLAY_WAVE) {
            playSmartWave()
        }
    }

    fun playExternalAudioUri(uri: Uri) {
        viewModelScope.launch {
            try {
                var title = ""
                var artist = ""
                var durationMs = 0L
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(app, uri)
                    title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
                    artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                } catch (_: Throwable) {
                } finally {
                    try { retriever.release() } catch (_: Throwable) {}
                }
                if (title.isBlank()) {
                    app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val rawName = c.getString(0).orEmpty()
                            title = rawName.substringBeforeLast('.').ifBlank { rawName }
                        }
                    }
                }
                if (title.isBlank()) {
                    title = uri.lastPathSegment?.substringBeforeLast('.')?.ifBlank { null } ?: "Аудиофайл"
                }
                if (artist.isBlank()) artist = "Локальный файл"
                val extTrack = Track(
                    id = "ext_${uri.toString().hashCode()}",
                    title = title,
                    artist = artist,
                    artworkUrl = null,
                    durationMs = durationMs,
                    streamUrl = uri.toString(),
                    sourceUrl = uri.toString(),
                    isLocal = true,
                    formatInfo = "Открытый аудиофайл",
                    downloadedUri = uri.toString()
                )
                val queueList = (listOf(extTrack) + _localTracks.value).distinctBy { it.id }
                playFromList(queueList, 0)
            } catch (e: Throwable) {
                _errorMsg.value = "Не удалось открыть аудиофайл: ${e.message ?: "ошибка"}"
            }
        }
    }

    fun playSmartWave() {
        val list = _recommendations.value.tracks.ifEmpty { getAllOfflineTracks() }
        if (list.isNotEmpty()) {
            playFromList(list, 0)
        } else {
            viewModelScope.launch {
                refreshRecommendations()
                recJob?.join()
                val loaded = _recommendations.value.tracks
                if (loaded.isNotEmpty()) playFromList(loaded, 0)
            }
        }
    }

    fun refreshLocalTracks() {
        viewModelScope.launch {
            _localTracks.value = withContext(Dispatchers.IO) { repo.loadLocalTracks() }
            _downloadedTracks.value = withContext(Dispatchers.IO) { loadValidDownloadedTracks() }
        }
    }

    fun refreshRecommendations() {
        recJob?.cancel()
        recJob = viewModelScope.launch {
            _isLoadingRecs.value = true
            try {
                _recommendations.value = recEngine.buildPersonalRecommendations()
            } catch (_: Throwable) {
            } finally {
                _isLoadingRecs.value = false
            }
        }
    }

    fun hydratePlaylistIfNeeded(playlist: UserPlaylist) {
        if (!repo.isNetworkAvailable()) return
        val tracks = playlist.tracks
        val hasDuplicates = tracks.size > 1 && tracks.any { t ->
            !t.isLocal && (t.artworkUrl.isNullOrBlank() || tracks.count { it.artworkUrl == t.artworkUrl } > 1)
        }
        if (!hasDuplicates) return

        viewModelScope.launch {
            val hydrated = repo.hydrateCovers(tracks)
            // Merge вместо слепой записи: если пока грузились обложки пользователь
            // удалил/добавил трек — слепой снимок перезаписал бы его изменения
            val coversById = hydrated.mapNotNull { t ->
                t.artworkUrl?.takeIf { it.isNotBlank() }?.let { t.id to it }
            }.toMap()
            val current = store.getPlaylists().firstOrNull { it.id == playlist.id } ?: return@launch
            val merged = current.tracks.map { t ->
                val cover = coversById[t.id]
                if (cover != null && t.artworkUrl != cover) t.copy(artworkUrl = cover) else t
            }
            if (merged != current.tracks) {
                _playlists.value = store.updatePlaylistTracks(playlist.id, merged)
            }
        }
    }

    private fun connectMediaService() {
        val token = SessionToken(app, ComponentName(app, MusicService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            try {
                val ctrl = future.get()
                // Гонка с onCleared: если ViewModel уже очищена — контроллер
                // никогда бы не освободился (утечка MediaSession). Освобождаем сразу.
                if (viewModelCleared) {
                    try {
                        ctrl.release()
                    } catch (_: Throwable) {
                    }
                    return@addListener
                }
                controller = ctrl
                pendingMediaItem?.let { item ->
                    pendingMediaItem = null
                    ctrl.setMediaItem(item)
                    ctrl.prepare()
                    applyPlaybackParameters(ctrl)
                    ctrl.volume = 1f
                    ctrl.play()
                }
                ctrl.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _isPlaying.value = isPlaying
                        if (isPlaying) consecutivePlayErrors = 0
                        pushWidgetSnapshot()
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            _currentTrack.value?.let {
                                if (!currentTrackCompletedRecorded) {
                                    currentTrackCompletedRecorded = true
                                    store.recordSignal(it, 2.5)
                                }
                            }
                            if (_repeatOne.value) {
                                ctrl.seekTo(0)
                                ctrl.play()
                            } else {
                                skipNext()
                            }
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        val tr = _currentTrack.value
                        if (tr != null && !retryAttemptedForCurrent && !tr.isLocal && repo.isNetworkAvailable()) {
                            retryAttemptedForCurrent = true
                            playAtIndex(_currentIndex.value, forceFreshStream = true)
                        } else {
                            _isLoadingTrack.value = false
                            consecutivePlayErrors++
                            if (consecutivePlayErrors < 3 && _queue.value.size > 1) {
                                _errorMsg.value = "Ошибка потока — пробуем следующий трек"
                                skipNext()
                            } else {
                                consecutivePlayErrors = 0
                                _errorMsg.value = "Не удалось воспроизвести трек (проверь сеть или скачай офлайн)"
                            }
                        }
                    }
                })
            } catch (_: Throwable) {
            }
        }, { it.run() })
    }

    private fun startPositionTicker() {
        viewModelScope.launch {
            while (true) {
                controller?.let { ctrl ->
                    val curTrack = _currentTrack.value
                    val mediaMatches = curTrack != null && ctrl.currentMediaItem?.mediaId == curTrack.id
                    val pos = if (mediaMatches) ctrl.currentPosition.coerceAtLeast(0L) else 0L
                    val rawDur = if (mediaMatches && ctrl.playbackState == Player.STATE_READY) ctrl.duration else 0L
                    val dur = if (rawDur in 5_000L..3_600_000L) rawDur else 0L

                    val nowElapsed = android.os.SystemClock.elapsedRealtime()
                    val holdingSeek = seekTargetMs >= 0L && nowElapsed < seekHoldUntilMs &&
                        kotlin.math.abs(pos - seekTargetMs) > 1500L
                    if (!holdingSeek) {
                        if (seekTargetMs >= 0L && kotlin.math.abs(pos - seekTargetMs) <= 1500L) {
                            seekTargetMs = -1L
                        }
                        _positionMs.value = pos
                    }

                    if (curTrack != null && mediaMatches && dur > 0L) {
                        val isFirstLock = lockedDurationMediaId != curTrack.id
                        val curDur = _durationMs.value
                        val metaDur = curTrack.durationMs
                        val fmt = curTrack.formatInfo
                        val isMp3Like = fmt.contains("MP3", ignoreCase = true) ||
                            curTrack.streamUrl?.contains(".mp3", ignoreCase = true) == true
                        val hasReliableMeta = !curTrack.isLocal && metaDur > 15_000L

                        val stableDur = when {
                            isFirstLock -> {
                                lockedDurationMediaId = curTrack.id
                                when {
                                    // Если есть точная длительность из SoundCloud/Audius API:
                                    // для MP3 доверяем ей, а для HLS/контейнеров принимаем dur только если близок к метаданным
                                    hasReliableMeta && isMp3Like -> metaDur
                                    hasReliableMeta && kotlin.math.abs(dur - metaDur) > 8_000L -> metaDur
                                    else -> dur
                                }
                            }
                            // Позиция ушла за текущую длительность — значит лок был занижен.
                            // Принимаем только больший dur (раньше maxOf(dur, pos) давал
                            // «бесконечный рост» длительности на неготовых потоках)
                            pos > curDur + 1_000L -> if (dur > curDur) dur else curDur
                            curDur <= 5_000L -> dur
                            // Если HLS-плейлист сначала отдал неполную длину и потом сошёлся с реальной — плавно обновляем один раз
                            hasReliableMeta && !isMp3Like && kotlin.math.abs(curDur - metaDur) > 5_000L && kotlin.math.abs(dur - metaDur) <= 5_000L -> dur
                            // Без метаданных принимаем только рост (>3с): осцилляции HLS-плейлистов
                            // вниз больше не дёргают прогресс-бар туда-сюда
                            !hasReliableMeta && !isMp3Like && dur > curDur + 3_000L -> dur
                            else -> curDur
                        }

                        if (!curTrack.isLocal && !ctrl.isCurrentMediaItemSeekable &&
                            !curTrack.downloadedUri.isNullOrBlank() &&
                            repo.isNetworkAvailable() &&
                            unseekableBypassMediaId != curTrack.id
                        ) {
                            unseekableBypassMediaId = curTrack.id
                            playAtIndex(_currentIndex.value, forceFreshStream = false, bypassOffline = true, seekAfterLoadMs = pos)
                        }

                        if (stableDur > 0L) {
                            val curDur = _durationMs.value
                            val diff = kotlin.math.abs(stableDur - curDur)
                            // Debounce: обновляем _durationMs только если новое значение
                            // держится стабильным несколько тиков подряд (≈500мс),
                            // чтобы HLS-длительность не прыгала туда-сюда
                            val shouldCommit = if (curTrack.id == pendingDurMediaId) {
                                if (kotlin.math.abs(stableDur - pendingDurMs) <= 500L) {
                                    pendingDurStreak++
                                } else {
                                    pendingDurMs = stableDur
                                    pendingDurStreak = 0
                                }
                                pendingDurStreak >= 15 // ~500ms стабильности при 33ms тике
                            } else {
                                pendingDurMediaId = curTrack.id
                                pendingDurMs = stableDur
                                pendingDurStreak = 0
                                false
                            }

                            if ((shouldCommit || diff > 30_000L || stableDur != pendingDurMs) && stableDur != curDur) {
                                pendingDurMediaId = curTrack.id
                                pendingDurMs = stableDur
                                pendingDurStreak = 0
                                _durationMs.value = stableDur

                                // Пересчёт авто-скорости текста при изменении длительности
                                val durationDrift = kotlin.math.abs(stableDur - resolvedDurationForLyrics)
                                if (!lyricSpeedManuallyLocked &&
                                    stableDur > 15000L && lyricOriginalDurationMs > 15000L &&
                                    (resolvedDurationForLyrics <= 15000L || durationDrift > 1200L)
                                ) {
                                    resolvedDurationForLyrics = stableDur
                                    val recomputed = lyricsRepo.estimateSpeedForDuration(
                                        actualDurationMs = stableDur,
                                        originalDurationMs = lyricOriginalDurationMs,
                                        tempoMode = lyricTempoMode,
                                        explicitSpeed = lyricExplicitSpeed,
                                        lastLyricTimeMs = _lyrics.value.lastOrNull()?.timeMs ?: 0L
                                    )
                                    lyricAutoSpeed = recomputed
                                    _lyricSpeed.value = recomputed
                                }
                            }
                        }
                    }

                    val activeDur = _durationMs.value
                    if (curTrack != null && !currentTrackCompletedRecorded && activeDur > 20000L && pos >= (activeDur * 0.55).toLong()) {
                        currentTrackCompletedRecorded = true
                        store.recordSignal(curTrack, 2.0)
                    }

                    val ly = _lyrics.value
                    if (ly.isNotEmpty() && ly.first().timeMs >= 0) {
                        val spd = _lyricSpeed.value
                        val rate = _playbackSpeed.value.coerceIn(0.25f, 4f)
                        // 120 мс задержки звука — в реальном времени, тексты/позиция — во времени контента
                        val effectivePos = ((pos * spd).toLong() + _lyricOffsetMs.value + (120f * spd * rate).toLong()).coerceAtLeast(0L)
                        val activeIdx = ly.indexOfLast { it.timeMs <= effectivePos }
                        val activeLine = if (activeIdx >= 0) ly[activeIdx] else null
                        val active = activeLine?.text ?: ""
                        val prev3 = if (activeIdx >= 3) ly[activeIdx - 3].text else ""
                        val prev2 = if (activeIdx >= 2) ly[activeIdx - 2].text else ""
                        val prev = if (activeIdx > 0) ly[activeIdx - 1].text else ""
                        val next = if (activeIdx >= 0 && activeIdx + 1 < ly.size) ly[activeIdx + 1].text else ""
                        val next2 = if (activeIdx >= 0 && activeIdx + 2 < ly.size) ly[activeIdx + 2].text else ""
                        val next3 = if (activeIdx >= 0 && activeIdx + 3 < ly.size) ly[activeIdx + 3].text else ""
                        val lineEndMs = when {
                            activeLine == null -> 0L
                            activeLine.endMs > activeLine.timeMs -> activeLine.endMs
                            activeIdx + 1 < ly.size -> ly[activeIdx + 1].timeMs
                            else -> activeLine.timeMs + 3400L
                        }
                        val sungChars = if (activeLine != null && activeLine.words.isNotEmpty()) {
                            var charCount = 0
                            var cursor = 0
                            for (w in activeLine.words) {
                                val found = active.indexOf(w.text, cursor)
                                val wordEnd = if (found >= 0) found + w.text.length else (cursor + w.text.length).coerceAtMost(active.length)
                                if (w.startMs <= effectivePos) {
                                    charCount = wordEnd
                                }
                                cursor = (wordEnd + 1).coerceAtMost(active.length)
                            }
                            charCount
                        } else {
                            -1
                        }
                        val lineChanged = active != lastWidgetLyric || prev != lastPrevWidgetLyric || next != lastNextWidgetLyric
                        val nowMs = android.os.SystemClock.elapsedRealtime()
                        lastWidgetEffectivePosMs = effectivePos
                        if (lineChanged || (_isPlaying.value && nowMs - lastWidgetAnimAtMs >= 70L)) {
                            lastWidgetLyric = active
                            lastPrev3WidgetLyric = prev3
                            lastPrev2WidgetLyric = prev2
                            lastPrevWidgetLyric = prev
                            lastNextWidgetLyric = next
                            lastNext2WidgetLyric = next2
                            lastNext3WidgetLyric = next3
                            lastWidgetActiveLineObj = activeLine
                            lastWidgetActiveLineEndMs = lineEndMs
                            lastWidgetSungChars = sungChars
                            lastWidgetAnimAtMs = nowMs
                            WidgetUpdater.updateSmoothLyricFrame(
                                context = app,
                                effectivePosMs = effectivePos,
                                activeLine = activeLine,
                                activeLineEndMs = lineEndMs,
                                prev3Line = prev3,
                                prev2Line = prev2,
                                prevLine = prev,
                                nextLine = next,
                                next2Line = next2,
                                next3Line = next3,
                                sungCharCount = sungChars
                            )
                        }
                    }

                    val a = _loopA.value
                    val b = _loopB.value
                    if (a != null && b != null && b > a + 500 && pos >= b) {
                        ctrl.seekTo(a)
                    }
                }
                delay(if (_isPlaying.value) 33L else 180L)
            }
        }
    }

    private fun pushWidgetSnapshot() {
        val tr = _currentTrack.value
        val localUri = tr?.let {
            if (it.isLocal) it.streamUrl else it.downloadedUri
        }
        WidgetUpdater.updatePlaybackState(
            context = app,
            title = tr?.title ?: "VibeMusic",
            artist = tr?.artist ?: "Нажми для запуска",
            formatInfo = tr?.formatInfo ?: "VibeMusic Hi-Fi",
            artworkUrl = tr?.artworkUrl,
            isPlaying = _isPlaying.value,
            lyricLine = lastWidgetLyric,
            eqEnabled = _eqEnabled.value,
            prevLyricLine = lastPrevWidgetLyric,
            nextLyricLine = lastNextWidgetLyric,
            sungCharCount = lastWidgetSungChars,
            activeLyricObj = lastWidgetActiveLineObj,
            activeLineEndMs = lastWidgetActiveLineEndMs,
            next2LyricLine = lastNext2WidgetLyric,
            effectivePosMs = lastWidgetEffectivePosMs,
            localAudioUri = localUri,
            prev2LyricLine = lastPrev2WidgetLyric,
            prev3LyricLine = lastPrev3WidgetLyric,
            next3LyricLine = lastNext3WidgetLyric
        )
    }

    fun updateQuery(q: String) {
        _searchQuery.value = q
        searchJob?.cancel()
        if (q.trim().length >= 2) {
            searchJob = viewModelScope.launch {
                delay(480)
                search(q)
            }
        }
    }

    fun search(query: String = _searchQuery.value) {
        val clean = query.trim().ifEmpty { "Phonk" }
        searchJob?.cancel()
        val mySeq = ++searchSeqCounter
        searchJob = viewModelScope.launch {
            if (mySeq != searchSeqCounter) return@launch
            val offline = !repo.isNetworkAvailable()
            _isOffline.value = offline
            if (offline) {
                val allOffline = getAllOfflineTracks()
                val filtered = if (query.isBlank()) {
                    allOffline
                } else {
                    allOffline.filter {
                        it.title.contains(clean, true) || it.artist.contains(clean, true)
                    }.ifEmpty { allOffline }
                }
                _searchResults.value = filtered
                return@launch
            }

            _isSearching.value = true
            _errorMsg.value = null
            try {
                val found = repo.searchOnline(clean)
                _searchResults.value = found
                if (found.isEmpty()) {
                    _errorMsg.value = "По запросу «$clean» ничего не найдено"
                }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                val offlineNow = getAllOfflineTracks().filter {
                    it.title.contains(clean, true) || it.artist.contains(clean, true)
                }
                if (offlineNow.isNotEmpty()) {
                    _searchResults.value = offlineNow
                } else {
                    _errorMsg.value = "Ошибка поиска: ${e.message ?: "проверь интернет"}"
                }
            } finally {
                // Индикатор гасит только самый свежий поиск
                if (mySeq == searchSeqCounter) _isSearching.value = false
            }
        }
    }

    fun playFromList(tracks: List<Track>, index: Int) {
        if (index !in tracks.indices) return
        // Тап по сейчас играющему треку = play/pause-переключение:
        // позиция и буфер не сбрасываются, трек не перезапускается заново.
        val cur = _currentTrack.value
        if (cur != null && controller != null && cur.id == tracks[index].id) {
            // Контекст очереди — список, из которого сделан тап (skipNext/пред. идут по нему)
            _queue.value = tracks
            togglePlayPause()
            return
        }
        val offline = !repo.isNetworkAvailable()
        _isOffline.value = offline
        if (offline) {
            val picked = tracks[index]
            if (!isPlayableOffline(picked)) {
                val offlineOnly = tracks.filter { isPlayableOffline(it) }
                if (offlineOnly.isEmpty()) {
                    _errorMsg.value = "Нет интернета — этот трек не скачан. Открой «Скачано» или «На телефоне»."
                    return
                }
                _queue.value = offlineOnly
                playAtIndex(0)
                return
            }
        }
        consecutivePlayErrors = 0
        recordPossibleSkip()
        _queue.value = tracks
        playAtIndex(index)
    }

    fun shufflePlusPlay(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val offline = !repo.isNetworkAvailable()
        _isOffline.value = offline
        val playableList = if (offline) tracks.filter { isPlayableOffline(it) } else tracks
        if (playableList.isEmpty()) {
            _errorMsg.value = "Нет интернета — в этом списке нет скачанных треков"
            return
        }
        consecutivePlayErrors = 0
        recordPossibleSkip()
        val shuffled = playableList.toMutableList().apply { shuffle() }
        _queue.value = shuffled
        playAtIndex(0)
    }

    fun smartShufflePlay(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val offline = !repo.isNetworkAvailable()
        _isOffline.value = offline
        val playableList = if (offline) tracks.filter { isPlayableOffline(it) } else tracks
        if (playableList.isEmpty()) {
            _errorMsg.value = "Нет интернета — в избранном нет скачанных треков"
            return
        }
        consecutivePlayErrors = 0
        recordPossibleSkip()

        val artistWeights = store.getArtistWeights()
        val genreWeights = store.getGenreWeights()
        val tokenWeights = store.getTokenWeights()
        val skippedIds = store.getSkippedIds()
        val curId = _currentTrack.value?.id

        // Score every track by user taste + organic randomness so each tap builds a fresh cohesive mix
        val scored = playableList.map { tr ->
            val aKey = tr.artist.trim().lowercase()
            val gKey = tr.genre.trim().lowercase()
            var w = (artistWeights[aKey] ?: 0.0) * 0.9 + (genreWeights[gKey] ?: 0.0) * 0.7
            for (tok in store.extractKeywords(tr.title)) {
                w += (tokenWeights[tok] ?: 0.0) * 0.45
            }
            if (tr.id in skippedIds) w -= 4.0
            if (playableList.size > 1 && tr.id == curId) w -= 25.0
            // Organic random jitter drives fresh ordering on every press while keeping vibe continuity
            val jitter = Math.random() * 8.0
            tr to (w + jitter)
        }.sortedByDescending { it.second }.map { it.first }.toMutableList()

        // Anti-clumping pass: avoid playing the exact same artist back-to-back
        val smartQueue = mutableListOf<Track>()
        var lastArtist = ""
        while (scored.isNotEmpty()) {
            val pickIdx = scored.indexOfFirst {
                val a = it.artist.trim().lowercase()
                a.isBlank() || a != lastArtist
            }.takeIf { it >= 0 } ?: 0
            val chosen = scored.removeAt(pickIdx)
            smartQueue.add(chosen)
            lastArtist = chosen.artist.trim().lowercase()
        }

        _queue.value = smartQueue
        playAtIndex(0)
        _infoBanner.value = "Умный микс: ${smartQueue.size} избранных трек(ов)"
    }

    private fun recordPossibleSkip() {
        val prev = _currentTrack.value ?: return
        val pos = _positionMs.value
        val dur = _durationMs.value
        if (!currentTrackCompletedRecorded && dur > 30000L && pos in 1500L..14000L) {
            store.recordSignal(prev, -2.0, isSkip = true)
        }
    }

    private fun playAtIndex(
        index: Int,
        forceFreshStream: Boolean = false,
        bypassOffline: Boolean = false,
        seekAfterLoadMs: Long = 0L
    ) {
        val list = _queue.value
        if (index !in list.indices) return
        _currentIndex.value = index
        val track = list[index]
        _loopA.value = null
        _loopB.value = null
        lockedDurationMediaId = null
        if (!bypassOffline) unseekableBypassMediaId = null
        _positionMs.value = seekAfterLoadMs.coerceAtLeast(0L)
        _durationMs.value = track.durationMs.coerceAtLeast(0L)
        lastWidgetLyric = ""
        lastPrev3WidgetLyric = ""
        lastPrev2WidgetLyric = ""
        lastPrevWidgetLyric = ""
        lastNextWidgetLyric = ""
        lastNext2WidgetLyric = ""
        lastNext3WidgetLyric = ""
        lastWidgetActiveLineObj = null
        lastWidgetActiveLineEndMs = 0L
        lastWidgetEffectivePosMs = 0L
        lastWidgetSungChars = -1
        seekTargetMs = -1L
        seekHoldUntilMs = 0L
        currentTrackCompletedRecorded = false
        _lyrics.value = emptyList()
        _isLoadingLyrics.value = false
        if (!forceFreshStream) retryAttemptedForCurrent = false

        playJob?.cancel()
        val mySeq = ++playSeqCounter
        playJob = viewModelScope.launch {
            if (mySeq != playSeqCounter) return@launch
            _isLoadingTrack.value = true
            _errorMsg.value = null
            try {
                val resolved = repo.resolveStream(
                    track,
                    forceFresh = forceFreshStream,
                    bypassUnseekableOffline = bypassOffline
                )
                val updatedQueue = _queue.value.toMutableList()
                if (index in updatedQueue.indices) updatedQueue[index] = resolved
                _queue.value = updatedQueue
                _currentTrack.value = resolved
                _durationMs.value = resolved.durationMs
                updateQueueSnapshot()

                store.recordSignal(resolved, 1.0)
                pushWidgetSnapshot()

                val metadata = MediaMetadata.Builder()
                    .setTitle(resolved.title)
                    .setArtist(resolved.artist)
                    .apply {
                        resolved.artworkUrl?.let { setArtworkUri(Uri.parse(it)) }
                    }
                    .build()

                val streamUrl = resolved.streamUrl ?: throw IllegalStateException("Пустая ссылка потока")
                val mediaItem = MediaItem.Builder()
                    .setUri(streamUrl)
                    .setMediaId(resolved.id)
                    .setMediaMetadata(metadata)
                    .apply {
                        // MIME ставим только для настоящего HLS-потока по http(s).
                        // Локальные файлы (content://, file://) ExoPlayer определяет сам —
                        // старый признак formatInfo.contains("HLS") ломал офлайн-воспроизведение
                        // скачанных m4a/mp3 (плеер парсил файл как HLS-плейлист).
                        // URL SoundCloud-HLS может не содержать ".m3u8" (.../m3u8?token=...),
                        // поэтому учитываем и признак formatInfo — но только для http.
                        val looksLikeHls = streamUrl.contains(".m3u8", ignoreCase = true) ||
                            streamUrl.contains("/m3u8", ignoreCase = true) ||
                            resolved.formatInfo.contains("HLS", ignoreCase = true)
                        if (streamUrl.startsWith("http") && looksLikeHls) {
                            setMimeType(MimeTypes.APPLICATION_M3U8)
                        }
                    }
                    .build()

                val ctrl = controller
                if (ctrl != null) {
                    // Защита от гонки: если пока шёл резолв запустился ещё один трек — не трогаем контроллер
                    if (mySeq != playSeqCounter) return@launch
                    ctrl.setMediaItem(mediaItem)
                    ctrl.prepare()
                    if (seekAfterLoadMs > 500L) {
                        seekTargetMs = seekAfterLoadMs
                        seekHoldUntilMs = android.os.SystemClock.elapsedRealtime() + 2400L
                        ctrl.seekTo(seekAfterLoadMs)
                    }
                    applyPlaybackParameters(ctrl)
                    ctrl.volume = 1f
                    ctrl.play()
                } else {
                    pendingMediaItem = mediaItem
                }
                loadLyricsFor(resolved)
                loadCanvasForTrack(resolved)
                loadNotificationAndWidgetArtwork(resolved, index)
                prefetchNextTrack(index)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _errorMsg.value = "Не удалось запустить «${track.title}»: ${e.message ?: "ошибка"}"
            } finally {
                // Индикатор гасит только самый свежий job; отменённый стартовый не трогает флаг нового
                if (mySeq == playSeqCounter) _isLoadingTrack.value = false
            }
        }
    }

    private fun prefetchNextTrack(currentIdx: Int) {
        prefetchJob?.cancel()
        if (!repo.isNetworkAvailable()) return
        val list = _queue.value
        if (list.size <= 1) return
        val nextIdx = (currentIdx + 1) % list.size
        val nextTrack = list[nextIdx]
        if (nextTrack.isLocal || !nextTrack.downloadedUri.isNullOrBlank()) return

        prefetchJob = viewModelScope.launch {
            try {
                repo.resolveStream(nextTrack)
            } catch (_: Throwable) {
            }
        }
    }

    private fun loadLyricsFor(track: Track) {
        lyricsJob?.cancel()
        val initialDur = maxOf(track.durationMs, _durationMs.value)
        resolvedDurationForLyrics = initialDur
        lyricOriginalDurationMs = 0L
        lyricTempoMode = 0
        lyricExplicitSpeed = null
        lyricAutoSpeed = 1.0f
        _lyricOffsetMs.value = lyricsRepo.getTrackOffsetMs(track.title, track.artist)
        val savedCustomSpeed = lyricsRepo.getTrackCustomSpeed(track.title, track.artist)
        lyricSpeedManuallyLocked = savedCustomSpeed != null
        _lyricSpeedIsAuto.value = !lyricSpeedManuallyLocked
        _lyricSpeed.value = savedCustomSpeed ?: 1.0f

        lyricsJob = viewModelScope.launch {
            _isLoadingLyrics.value = true
            _lyrics.value = emptyList()
            try {
                val queryDur = maxOf(initialDur, _durationMs.value)
                resolvedDurationForLyrics = queryDur
                val res = lyricsRepo.fetchLyricsWithTempo(track.title, track.artist, queryDur)
                lyricOriginalDurationMs = res.originalDurationMs
                lyricTempoMode = res.tempoMode
                lyricExplicitSpeed = res.explicitSpeed

                val liveDur = _durationMs.value.coerceAtLeast(track.durationMs)
                val autoSpd = if (liveDur > 15000L && res.originalDurationMs > 15000L) {
                    resolvedDurationForLyrics = liveDur
                    lyricsRepo.estimateSpeedForDuration(
                        actualDurationMs = liveDur,
                        originalDurationMs = res.originalDurationMs,
                        tempoMode = res.tempoMode,
                        explicitSpeed = res.explicitSpeed,
                        lastLyricTimeMs = res.lines.lastOrNull()?.timeMs ?: 0L
                    )
                } else {
                    res.detectedSpeed
                }
                lyricAutoSpeed = autoSpd
                if (!lyricSpeedManuallyLocked) {
                    _lyricSpeed.value = autoSpd
                }
                _lyrics.value = res.lines
            } catch (_: Throwable) {
                // lyrics fetch failed — leave empty list and loading=false
            } finally {
                _isLoadingLyrics.value = false
            }
        }
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        val tr = _currentTrack.value ?: return
        val next = (_lyricOffsetMs.value + deltaMs).coerceIn(-15000L, 15000L)
        _lyricOffsetMs.value = next
        lyricsRepo.setTrackOffsetMs(tr.title, tr.artist, next)
    }

    fun resetLyricsOffset() {
        val tr = _currentTrack.value ?: return
        _lyricOffsetMs.value = 0L
        lyricsRepo.setTrackOffsetMs(tr.title, tr.artist, 0L)
    }

    fun adjustLyricsSpeed(delta: Float) {
        val tr = _currentTrack.value ?: return
        val clamped = (_lyricSpeed.value + delta).coerceIn(0.55f, 1.80f)
        val next = (kotlin.math.round(clamped * 100f) / 100f)
        lyricSpeedManuallyLocked = true
        _lyricSpeedIsAuto.value = false
        _lyricSpeed.value = next
        lyricsRepo.setTrackCustomSpeed(tr.title, tr.artist, next)
    }

    fun resetLyricsSpeed() {
        val tr = _currentTrack.value ?: return
        lyricSpeedManuallyLocked = false
        _lyricSpeedIsAuto.value = true
        _lyricSpeed.value = lyricAutoSpeed
        lyricsRepo.clearTrackCustomSpeed(tr.title, tr.artist)
    }

    fun downloadTrack(track: Track) {
        if (track.isLocal || repo.isUriReadable(track.downloadedUri)) {
            _infoBanner.value = "Трек уже сохранён офлайн на телефоне"
            return
        }
        if (!repo.isNetworkAvailable()) {
            _errorMsg.value = "Для скачивания нужен интернет"
            return
        }
        if (track.id in _downloadingIds.value) return

        viewModelScope.launch {
            _downloadingIds.value = _downloadingIds.value + track.id
            try {
                val downloaded = downloader.downloadMaxQuality(track)
                _downloadedTracks.value = store.saveDownloadedTrack(downloaded)
                _favorites.value = store.getFavorites()
                _playlists.value = store.getPlaylists()
                _searchResults.value = _searchResults.value.map { if (it.id == downloaded.id) downloaded else it }
                // Актуализируем и текущую очередь: ре-тап по треку пойдёт из локального файла
                _queue.value = _queue.value.map { if (it.id == downloaded.id) downloaded else it }
                updateQueueSnapshot()
                if (_currentTrack.value?.id == downloaded.id) {
                    _currentTrack.value = downloaded
                    // Виджет/уведомление получат свежий formatInfo (локальный файл)
                    pushWidgetSnapshot()
                }
                refreshLocalTracks()
                _infoBanner.value = "Скачано для офлайна: ${downloaded.title}"
            } catch (e: Throwable) {
                _errorMsg.value = "Ошибка скачивания: ${e.message ?: "проверьте память/сеть"}"
            } finally {
                _downloadingIds.value = _downloadingIds.value - track.id
            }
        }
    }

    fun downloadPlaylist(playlist: UserPlaylist) {
        if (!repo.isNetworkAvailable()) {
            _errorMsg.value = "Для скачивания плейлиста нужен интернет"
            return
        }
        val toDownload = playlist.tracks.filter {
            !it.isLocal && !repo.isUriReadable(it.downloadedUri) && it.id !in _downloadingIds.value
        }
        if (toDownload.isEmpty()) {
            _infoBanner.value = "Все треки плейлиста уже скачаны или скачиваются"
            return
        }
        viewModelScope.launch {
            _infoBanner.value = "Скачивание ${toDownload.size} трек(ов) в максимальном качестве..."
            var ok = 0
            for (tr in toDownload) {
                _downloadingIds.value = _downloadingIds.value + tr.id
                try {
                    val dl = downloader.downloadMaxQuality(tr)
                    store.saveDownloadedTrack(dl)
                    ok++
                } catch (_: Throwable) {
                } finally {
                    _downloadingIds.value = _downloadingIds.value - tr.id
                }
            }
            _downloadedTracks.value = withContext(Dispatchers.IO) { loadValidDownloadedTracks() }
            _favorites.value = store.getFavorites()
            _playlists.value = store.getPlaylists()
            val downloadedNow = store.getDownloadedTracks()
            _queue.value = _queue.value.map { q -> downloadedNow.firstOrNull { it.id == q.id } ?: q }
            // currentTrack тоже синхронизируем (как в downloadTrack) — виджет получит свежий formatInfo
            _currentTrack.value?.let { cur ->
                downloadedNow.firstOrNull { it.id == cur.id }?.let { fresh ->
                    _currentTrack.value = fresh
                    pushWidgetSnapshot()
                }
            }
            refreshLocalTracks()
            _infoBanner.value = "Скачано $ok из ${toDownload.size} треков для офлайна"
        }
    }

    fun togglePlayPause() {
        controller?.let { ctrl ->
            if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
        }
    }

    fun skipNext() {
        val list = _queue.value
        if (list.isEmpty()) return
        recordPossibleSkip()
        val offline = !repo.isNetworkAvailable()
        var candidateIdx = (_currentIndex.value + 1) % list.size
        if (offline) {
            var checked = 0
            while (checked < list.size && !isPlayableOffline(list[candidateIdx])) {
                candidateIdx = (candidateIdx + 1) % list.size
                checked++
            }
            if (!isPlayableOffline(list[candidateIdx])) {
                _errorMsg.value = "Нет интернета — скачанных треков в очереди больше нет"
                return
            }
        }
        playAtIndex(candidateIdx)
    }

    fun skipPrevious() {
        val ctrl = controller
        if (ctrl != null && ctrl.currentPosition > 3500) {
            ctrl.seekTo(0)
            return
        }
        val list = _queue.value
        if (list.isEmpty()) return
        val offline = !repo.isNetworkAvailable()
        var candidateIdx = if (_currentIndex.value <= 0) list.lastIndex else _currentIndex.value - 1
        if (offline) {
            var checked = 0
            while (checked < list.size && !isPlayableOffline(list[candidateIdx])) {
                candidateIdx = if (candidateIdx <= 0) list.lastIndex else candidateIdx - 1
                checked++
            }
            if (!isPlayableOffline(list[candidateIdx])) return
        }
        playAtIndex(candidateIdx)
    }

    fun seekTo(ms: Long) {
        val ctrl = controller ?: return
        val curTrack = _currentTrack.value
        val maxDur = maxOf(_durationMs.value, ctrl.duration.takeIf { it > 0L && it < 3_600_000L } ?: 0L, curTrack?.durationMs ?: 0L)
        val safeMs = if (maxDur > 2000L) ms.coerceIn(0L, maxDur - 500L) else ms.coerceAtLeast(0L)
        if (curTrack != null && !curTrack.isLocal && !ctrl.isCurrentMediaItemSeekable &&
            !curTrack.downloadedUri.isNullOrBlank() && repo.isNetworkAvailable() && unseekableBypassMediaId != curTrack.id
        ) {
            unseekableBypassMediaId = curTrack.id
            playAtIndex(_currentIndex.value, forceFreshStream = false, bypassOffline = true, seekAfterLoadMs = safeMs)
            return
        }
        seekTargetMs = safeMs
        seekHoldUntilMs = android.os.SystemClock.elapsedRealtime() + 2200L
        _positionMs.value = safeMs
        ctrl.seekTo(safeMs)
    }

    fun toggleRepeatOne() {
        _repeatOne.value = !_repeatOne.value
    }

    private fun applyPlaybackParameters(ctrl: MediaController? = controller) {
        val s = _playbackSpeed.value.coerceIn(0.5f, 2.0f)
        val p = if (_playbackPitchShift.value) s else 1.0f
        ctrl?.setPlaybackParameters(PlaybackParameters(s, p))
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = ((speed * 100f).toInt() / 100f).coerceIn(0.5f, 2.0f)
        _playbackSpeed.value = clamped
        applyPlaybackParameters()
    }

    fun resetLibraryTabOrder() {
        val defaults = listOf("PLAYLISTS", "DOWNLOADED", "FAVORITES", "LOCAL")
        _libraryTabOrder.value = defaults
        store.saveLibraryTabOrder(defaults)
    }

    fun swapLibraryTabs(fromIndex: Int, toIndex: Int) {
        val cur = _libraryTabOrder.value.toMutableList()
        if (fromIndex !in cur.indices || toIndex !in cur.indices || fromIndex == toIndex) return
        val item = cur.removeAt(fromIndex)
        cur.add(toIndex, item)
        _libraryTabOrder.value = cur
        store.saveLibraryTabOrder(cur)
    }

    fun togglePlaybackPitchShift() {
        _playbackPitchShift.value = !_playbackPitchShift.value
        applyPlaybackParameters()
    }

    fun toggleAbLoopStep() {
        val pos = _positionMs.value
        when {
            _loopA.value == null -> _loopA.value = pos
            _loopB.value == null -> {
                if (pos > (_loopA.value ?: 0L) + 500) {
                    _loopB.value = pos
                } else {
                    _loopA.value = null
                }
            }
            else -> {
                _loopA.value = null
                _loopB.value = null
            }
        }
    }

    fun toggleFavorite(track: Track) {
        val current = _favorites.value.toMutableList()
        val existing = current.indexOfFirst { it.id == track.id }
        if (existing >= 0) {
            current.removeAt(existing)
        } else {
            current.add(0, track)
            store.recordSignal(track, 3.0)
        }
        _favorites.value = current
        store.saveFavorites(current)
    }

    fun isFavorite(trackId: String): Boolean = _favorites.value.any { it.id == trackId }

    fun createPlaylist(name: String, initialTrack: Track? = null): UserPlaylist {
        val created = store.createPlaylist(name, listOfNotNull(initialTrack))
        _playlists.value = store.getPlaylists()
        _infoBanner.value = "Плейлист «${created.name}» создан"
        return created
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        _playlists.value = store.renamePlaylist(playlistId, newName)
    }

    fun deletePlaylist(playlistId: String) {
        _playlists.value = store.deletePlaylist(playlistId)
    }

    fun addTrackToPlaylist(playlistId: String, track: Track) {
        // Честный фидбек: если трек уже в плейлисте — store проигнорирует добавление,
        // но раньше пользователь видел ложное «Добавлено»
        val alreadyThere = _playlists.value
            .firstOrNull { it.id == playlistId }
            ?.tracks
            ?.any { it.id == track.id } == true
        val plName = _playlists.value.firstOrNull { it.id == playlistId }?.name ?: "плейлист"
        if (alreadyThere) {
            _infoBanner.value = "Трек уже в «$plName»"
            return
        }
        _playlists.value = store.addTrackToPlaylist(playlistId, track)
        _infoBanner.value = "Добавлено в «$plName»"
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        _playlists.value = store.removeTrackFromPlaylist(playlistId, trackId)
    }

    fun loginProfile(nameInput: String, soundCloudInput: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isLoggingIn.value = true
            _errorMsg.value = null
            try {
                val scClean = soundCloudInput.trim()
                if (scClean.isNotEmpty()) {
                    val (scName, avatar, likedTracks) = repo.resolveSoundCloudUserProfile(scClean)
                    val display = nameInput.trim().ifBlank { scName }
                    val profile = store.createOrLoginProfile(display, scClean, avatar)
                    if (likedTracks.isNotEmpty()) {
                        val curFavs = store.getFavorites(profile.id)
                        val existing = curFavs.map { it.id }.toSet()
                        val merged = likedTracks.filter { it.id !in existing } + curFavs
                        store.saveFavorites(merged, profile.id)
                        likedTracks.take(10).forEach { store.recordSignal(it, 2.5) }
                    }
                    reloadProfileData()
                    _infoBanner.value = "Вход: ${profile.displayName} (подтянуто ${likedTracks.size} лайков SoundCloud)"
                } else {
                    val profile = store.createOrLoginProfile(nameInput.ifBlank { "Слушатель" })
                    reloadProfileData()
                    _infoBanner.value = "Добро пожаловать, ${profile.displayName}!"
                }
                onDone()
            } catch (e: Throwable) {
                _errorMsg.value = e.message ?: "Ошибка входа"
            } finally {
                _isLoggingIn.value = false
            }
        }
    }

    fun switchProfile(profileId: String) {
        store.setActiveProfileId(profileId)
        reloadProfileData()
        _infoBanner.value = "Профиль: ${_activeProfile.value.displayName}"
    }

    fun logoutProfile() {
        val guest = store.logoutToGuest()
        reloadProfileData()
        _infoBanner.value = "Вышли в профиль «${guest.displayName}»"
    }

    private fun reloadProfileData() {
        _activeProfile.value = store.getActiveProfile()
        _profiles.value = store.getProfiles()
        _favorites.value = store.getFavorites()
        _playlists.value = store.getPlaylists()
        viewModelScope.launch {
            _downloadedTracks.value = withContext(Dispatchers.IO) { loadValidDownloadedTracks() }
        }
        refreshRecommendations()
    }

    fun importFromSpotify(input: String, customPlaylistName: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _isImporting.value = true
            _errorMsg.value = null
            try {
                val (sourceName, imported) = repo.importFromSpotifyOrText(input)
                val targetName = customPlaylistName.trim().ifBlank { sourceName }
                store.createPlaylist(targetName, imported)
                _playlists.value = store.getPlaylists()
                _infoBanner.value = "Плейлист «$targetName» (${imported.size} треков) добавлен со своими обложками!"
                refreshRecommendations()
                onDone()
            } catch (e: Throwable) {
                _errorMsg.value = e.message ?: "Не удалось импортировать треки"
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun setEqEnabled(enabled: Boolean) {
        audioEngine.setEnabled(enabled)
        _eqEnabled.value = enabled
        WidgetUpdater.setEqEnabled(app, enabled)
    }

    fun setBandGain(index: Int, gainDb: Float) {
        audioEngine.setBandGain(index, gainDb)
        _eqBands.value = audioEngine.getBands()
        _activePresetId.value = "custom"
    }

    fun applyEqPreset(preset: EqPreset) {
        audioEngine.applyPreset(preset)
        _eqBands.value = audioEngine.getBands()
        _activePresetId.value = preset.id
    }

    fun setGlassEnabled(enabled: Boolean) {
        store.setGlassThemeEnabled(enabled)
        _glassSettings.value = _glassSettings.value.copy(enabled = enabled)
        WidgetUpdater.refreshGlassAppearance(app)
    }

    fun setGlassTransparency(value: Float) {
        val clamped = value.coerceIn(0.05f, 0.90f)
        _glassSettings.value = _glassSettings.value.copy(transparency = clamped)
        WidgetUpdater.refreshGlassAppearance(app)
    }

    fun commitGlassTransparency() {
        val clamped = _glassSettings.value.transparency.coerceIn(0.05f, 0.90f)
        store.setGlassTransparency(clamped)
    }

    fun setGlassBlurDp(value: Float) {
        val clamped = value.coerceIn(0f, 72f)
        _glassSettings.value = _glassSettings.value.copy(blurDp = clamped)
        WidgetUpdater.refreshGlassAppearance(app)
    }

    fun commitGlassBlurDp() {
        val clamped = _glassSettings.value.blurDp.coerceIn(0f, 72f)
        store.setGlassBlurDp(clamped)
    }

    fun applyGlassPreset(enabled: Boolean, transparency: Float, blurDp: Float) {
        val t = transparency.coerceIn(0.05f, 0.90f)
        val b = blurDp.coerceIn(0f, 72f)
        store.setGlassThemeEnabled(enabled)
        store.setGlassTransparency(t)
        store.setGlassBlurDp(b)
        _glassSettings.value = GlassThemeSettings(
            enabled = enabled,
            transparency = t,
            blurDp = b,
            themeId = _glassSettings.value.themeId
        )
        WidgetUpdater.refreshGlassAppearance(app)
    }

    fun setAppTheme(themeId: String) {
        store.setAppThemeId(themeId)
        _glassSettings.value = _glassSettings.value.copy(themeId = themeId)
        WidgetUpdater.refreshGlassAppearance(app)
        MusicNotificationBridge.refreshTheme()
        val cur = _currentTrack.value
        if (cur != null && cur.artworkUrl.isNullOrBlank()) {
            loadNotificationAndWidgetArtwork(cur, _currentIndex.value)
        }
    }

    private fun loadNotificationAndWidgetArtwork(track: Track, queueIdx: Int) {
        artworkJob?.cancel()
        artworkJob = viewModelScope.launch {
            var workingTrack = track
            var bmp = downloadCoverBitmap(track.artworkUrl, if (track.isLocal) track.streamUrl else track.downloadedUri)

            // Fallback lookup when SoundCloud/local cover is missing or failed
            if (bmp == null && !track.isLocal && repo.isNetworkAvailable()) {
                val foundArt = try { repo.fetchIndividualArtwork(track) } catch (_: Throwable) { null }
                if (!foundArt.isNullOrBlank() && _currentTrack.value?.id == track.id) {
                    workingTrack = track.copy(artworkUrl = foundArt)
                    _currentTrack.value = workingTrack
                    val q = _queue.value.toMutableList()
                    if (queueIdx in q.indices && q[queueIdx].id == track.id) {
                        q[queueIdx] = workingTrack
                        _queue.value = q
                    }
                    bmp = downloadCoverBitmap(foundArt, track.downloadedUri)
                    pushWidgetSnapshot()
                }
            }

            if (_currentTrack.value?.id != track.id) return@launch

            val themeId = _glassSettings.value.themeId
            val finalBmp = bmp ?: createThemedFallbackCoverBitmap(themeId == "blue", themeId == "zulu")
            val bytes = withContext(Dispatchers.Default) {
                val size = minOf(finalBmp.width, finalBmp.height)
                val x = (finalBmp.width - size) / 2
                val y = (finalBmp.height - size) / 2
                val square = if (finalBmp.width == finalBmp.height) finalBmp else Bitmap.createBitmap(finalBmp, x, y, size, size)
                val scaled = Bitmap.createScaledBitmap(square, 320, 320, true)
                ByteArrayOutputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    out.toByteArray()
                }
            }
            if (_currentTrack.value?.id == track.id) {
                MusicNotificationBridge.updateArtworkBytes(track.id, bytes)
            }
        }
    }

    private suspend fun downloadCoverBitmap(artUrl: String?, localUri: String?): Bitmap? = withContext(Dispatchers.IO) {
        val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
        if (!artUrl.isNullOrBlank()) {
            if (artUrl.startsWith("content://")) {
                val uri = Uri.parse(artUrl)
                val sBmp = try { app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } } catch (_: Throwable) { null }
                if (sBmp != null) return@withContext sBmp
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val tBmp = try { app.contentResolver.loadThumbnail(uri, Size(320, 320), null) } catch (_: Throwable) { null }
                    if (tBmp != null) return@withContext tBmp
                }
            } else {
                val httpsUrl = if (artUrl.startsWith("http://", true)) "https://" + artUrl.substring(7) else artUrl
                val candidates = listOf(httpsUrl, httpsUrl.replace("-t500x500.", "-large.")).distinct()
                for (u in candidates) {
                    try {
                        val req = Request.Builder().url(u).header("User-Agent", ua).build()
                        val b = repo.sharedHttp.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) null
                            else resp.body?.byteStream()?.use { BitmapFactory.decodeStream(it) }
                        }
                        if (b != null) return@withContext b
                    } catch (_: Throwable) {
                    }
                }
            }
        }
        if (!localUri.isNullOrBlank()) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(app, Uri.parse(localUri))
                val pic = retriever.embeddedPicture
                if (pic != null && pic.isNotEmpty()) {
                    return@withContext BitmapFactory.decodeByteArray(pic, 0, pic.size)
                }
            } catch (_: Throwable) {
            } finally {
                try { retriever.release() } catch (_: Throwable) {}
            }
        }
        null
    }

    private fun createThemedFallbackCoverBitmap(isBlue: Boolean, isZulu: Boolean = false): Bitmap {
        val size = 320
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val colors = when {
            isZulu -> intArrayOf(0xFF123B22.toInt(), 0xFF000000.toInt(), 0xFF1DB954.toInt())
            isBlue -> intArrayOf(0xFF102A5C.toInt(), 0xFF050810.toInt(), 0xFF1D4ED8.toInt())
            else -> intArrayOf(0xFF2B1350.toInt(), 0xFF0B0B10.toInt(), 0xFF7C3AED.toInt())
        }
        p.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), colors, null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), p)

        p.shader = null
        p.color = when {
            isZulu -> 0xFF1ED760.toInt()
            isBlue -> 0xFF60A5FA.toInt()
            else -> 0xFFC084FC.toInt()
        }
        p.strokeWidth = 14f
        p.strokeCap = Paint.Cap.ROUND
        p.style = Paint.Style.STROKE
        c.drawArc(74f, 110f, 246f, 210f, 200f, 140f, false, p)
        c.drawArc(96f, 142f, 224f, 226f, 200f, 140f, false, p)
        c.drawArc(118f, 174f, 202f, 240f, 200f, 140f, false, p)
        return bmp
    }

    fun setCanvasClipsEnabled(enabled: Boolean) {
        store.setCanvasClipsEnabled(enabled)
        _canvasClipsEnabled.value = enabled
        if (!enabled) {
            canvasJob?.cancel()
            _canvasClip.value = null
        } else {
            _currentTrack.value?.let { loadCanvasForTrack(it) }
        }
    }

    private fun loadCanvasForTrack(track: Track) {
        canvasJob?.cancel()
        _canvasClip.value = null
        if (!_canvasClipsEnabled.value) return
        canvasJob = viewModelScope.launch {
            try {
                val clip = repo.resolveCanvasVideoClip(track.title, track.artist)
                if (_currentTrack.value?.id == track.id) {
                    _canvasClip.value = clip
                }
            } catch (_: Throwable) {
                if (_currentTrack.value?.id == track.id) {
                    _canvasClip.value = null
                }
            }
        }
    }

    fun clearError() {
        _errorMsg.value = null
    }

    fun clearInfoBanner() {
        _infoBanner.value = null
    }

    override fun onCleared() {
        viewModelCleared = true
        // Снимаем регистрацию UI-обработчика команд виджета: дальше команды
        // (play/next/prev) исполняет headless-fallback в MusicService
        if (WidgetActions.uiHandler == ::onWidgetCommand) {
            WidgetActions.uiHandler = null
        }
        controller?.release()
        controller = null
        super.onCleared()
    }
}
