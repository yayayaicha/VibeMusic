package com.violetmusic.app

import android.app.Application
import com.violetmusic.app.audio.AudioEngineManager
import com.violetmusic.app.data.AuthRepository
import com.violetmusic.app.data.LyricsRepository
import com.violetmusic.app.data.MusicRepository
import com.violetmusic.app.data.OkHttpDownloader
import com.violetmusic.app.data.ProfileAndPlaylistStore
import com.violetmusic.app.data.RecommendationEngine
import com.violetmusic.app.data.SyncManager
import com.violetmusic.app.data.TrackDownloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.NewPipe

class VioletMusicApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var audioEngine: AudioEngineManager
        private set
    lateinit var store: ProfileAndPlaylistStore
        private set
    lateinit var musicRepository: MusicRepository
        private set
    lateinit var lyricsRepository: LyricsRepository
        private set
    lateinit var recommendationEngine: RecommendationEngine
        private set
    lateinit var trackDownloader: TrackDownloader
        private set
    lateinit var authRepository: AuthRepository
        private set
    lateinit var syncManager: SyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        NewPipe.init(OkHttpDownloader())
        audioEngine = AudioEngineManager(this)
        store = ProfileAndPlaylistStore(this)
        musicRepository = MusicRepository(this)
        lyricsRepository = LyricsRepository(this)
        recommendationEngine = RecommendationEngine(musicRepository, store)
        trackDownloader = TrackDownloader(this, musicRepository.sharedHttp, musicRepository)
        authRepository = AuthRepository(this)
        syncManager = SyncManager(this, store, AuthRepository.BASE_URL)

        appScope.launch {
            musicRepository.preWarmConnections()
        }
    }
}
