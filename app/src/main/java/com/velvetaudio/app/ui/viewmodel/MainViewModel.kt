package com.velvetaudio.app.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.velvetaudio.app.audio.AudioDeviceMonitor
import com.velvetaudio.app.audio.PlaybackController
import com.velvetaudio.app.audio.PlaybackUiState
import com.velvetaudio.app.data.local.AppearancePreferences
import com.velvetaudio.app.data.local.AudioQualityTier
import com.velvetaudio.app.data.local.AuthState
import com.velvetaudio.app.data.local.DspSettingsState
import com.velvetaudio.app.data.local.ListenTogetherSettings
import com.velvetaudio.app.data.local.PlaybackPreferences
import com.velvetaudio.app.data.local.ProxySettings
import com.velvetaudio.app.data.local.SocialIntegrationsState
import com.velvetaudio.app.data.local.VelvetPreferences
import com.velvetaudio.app.data.local.db.PlaylistEntity
import com.velvetaudio.app.data.lyrics.LyricsProviderOption
import com.velvetaudio.app.data.lyrics.LyricsRepository
import com.velvetaudio.app.data.remote.innertube.YouTubeLibraryBundle
import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository
import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository.SearchFilter
import com.velvetaudio.app.data.repository.AppUpdateManager
import com.velvetaudio.app.data.repository.AppUpdateState
import com.velvetaudio.app.data.repository.DspProfileRepository
import com.velvetaudio.app.data.repository.LibraryRepository
import com.velvetaudio.app.data.repository.OfflineDownloadManager
import com.velvetaudio.app.data.repository.TasteRecommendationEngine
import com.velvetaudio.app.data.repository.TasteRecommendationsState
import com.velvetaudio.app.domain.model.CollectionDetail
import com.velvetaudio.app.domain.model.ConnectedAudioDevice
import com.velvetaudio.app.domain.model.HomeSection
import com.velvetaudio.app.domain.model.IemProfile
import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.domain.model.MusicCollection
import com.velvetaudio.app.domain.model.SearchResults
import com.velvetaudio.app.domain.model.Track
import com.velvetaudio.app.social.ListenTogetherManager
import com.velvetaudio.app.social.ListenTogetherUiState
import com.velvetaudio.app.social.RemoteSyncEvent
import com.velvetaudio.app.social.SpotifyImporter
import com.velvetaudio.app.ui.theme.VelvetColors
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

data class ArtworkPaletteColors(
    val primary: Color = VelvetColors.Magenta,
    val secondary: Color = VelvetColors.Indigo,
    val tertiary: Color = Color(0xFF1E1B4B)
)

data class ExploreUiState(
    val newReleases: List<HomeSection> = emptyList(),
    val charts: List<HomeSection> = emptyList(),
    val moodsAndGenres: List<HomeSection> = emptyList(),
    val isLoading: Boolean = false
)

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val results: SearchResults = SearchResults(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false
)

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ytRepository: YouTubeMusicRepository,
    private val libraryRepository: LibraryRepository,
    private val downloadManager: OfflineDownloadManager,
    private val playbackController: PlaybackController,
    private val audioDeviceMonitor: AudioDeviceMonitor,
    private val dspProfileRepository: DspProfileRepository,
    private val lyricsRepository: LyricsRepository,
    private val preferences: VelvetPreferences,
    private val listenTogetherManager: ListenTogetherManager,
    private val spotifyImporter: SpotifyImporter,
    private val tasteEngine: TasteRecommendationEngine,
    private val appUpdateManager: AppUpdateManager
) : ViewModel() {

    val playbackState: StateFlow<PlaybackUiState> = playbackController.state
    val appUpdateState: StateFlow<AppUpdateState> = appUpdateManager.state

    val connectedDevice: StateFlow<ConnectedAudioDevice> = audioDeviceMonitor.connectedDevice
    val availableOutputs: StateFlow<List<ConnectedAudioDevice>> = audioDeviceMonitor.availableOutputs

    val dspSettings: StateFlow<DspSettingsState> = dspProfileRepository.dspSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DspSettingsState())

    val iemProfiles: StateFlow<List<IemProfile>> = dspProfileRepository.profiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playbackPrefs: StateFlow<PlaybackPreferences> = preferences.playbackPreferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlaybackPreferences())

    val appearancePrefs: StateFlow<AppearancePreferences> = preferences.appearancePreferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppearancePreferences())

    val socialIntegrations: StateFlow<SocialIntegrationsState> = preferences.socialIntegrations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SocialIntegrationsState())

    val listenTogetherSettings: StateFlow<ListenTogetherSettings> = preferences.listenTogetherSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ListenTogetherSettings())

    val listenTogetherState: StateFlow<ListenTogetherUiState> = listenTogetherManager.state

    val proxySettings: StateFlow<ProxySettings> = preferences.proxySettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProxySettings())

    val authState: StateFlow<AuthState> = preferences.authState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AuthState())

    val likedTracks: StateFlow<List<Track>> = libraryRepository.likedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyPlayed: StateFlow<List<Track>> = libraryRepository.recentlyPlayed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadedTracks: StateFlow<List<Track>> = libraryRepository.downloadedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val localTracks: StateFlow<List<Track>> = libraryRepository.localTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistEntity>> = libraryRepository.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadProgress: StateFlow<Map<String, Float>> = downloadManager.downloadProgress

    private val _homeSections = MutableStateFlow<List<HomeSection>>(emptyList())
    val homeSections: StateFlow<List<HomeSection>> = _homeSections.asStateFlow()

    private val _homeLoading = MutableStateFlow(false)
    val homeLoading: StateFlow<Boolean> = _homeLoading.asStateFlow()

    private val _exploreState = MutableStateFlow(ExploreUiState())
    val exploreState: StateFlow<ExploreUiState> = _exploreState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _selectedCollection = MutableStateFlow<CollectionDetail?>(null)
    val selectedCollection: StateFlow<CollectionDetail?> = _selectedCollection.asStateFlow()

    private val _collectionLoading = MutableStateFlow(false)
    val collectionLoading: StateFlow<Boolean> = _collectionLoading.asStateFlow()

    private val _lyricsState = MutableStateFlow<LyricsResult?>(null)
    val lyricsState: StateFlow<LyricsResult?> = _lyricsState.asStateFlow()

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading.asStateFlow()

    private val _lyricsProviderOptions = MutableStateFlow<List<LyricsProviderOption>>(emptyList())
    val lyricsProviderOptions: StateFlow<List<LyricsProviderOption>> = _lyricsProviderOptions.asStateFlow()

    private val _selectedLyricsProvider = MutableStateFlow<String?>(null)
    val selectedLyricsProvider: StateFlow<String?> = _selectedLyricsProvider.asStateFlow()

    private val _lyricsSyncOffsetMs = MutableStateFlow(0L)
    val lyricsSyncOffsetMs: StateFlow<Long> = _lyricsSyncOffsetMs.asStateFlow()
    private val perTrackLyricsOffset = ConcurrentHashMap<String, Long>()
    private var lyricsJob: Job? = null
    private var lyricsProbeJob: Job? = null
    private var tasteJob: Job? = null

    private val _tasteRecommendations = MutableStateFlow(TasteRecommendationsState(isLoading = true))
    val tasteRecommendations: StateFlow<TasteRecommendationsState> = _tasteRecommendations.asStateFlow()

    private val _paletteColors = MutableStateFlow(ArtworkPaletteColors())
    val paletteColors: StateFlow<ArtworkPaletteColors> = _paletteColors.asStateFlow()

    private val _ytLibrary = MutableStateFlow(YouTubeLibraryBundle())
    val ytLibrary: StateFlow<YouTubeLibraryBundle> = _ytLibrary.asStateFlow()

    private val _ytLibrarySyncing = MutableStateFlow(false)
    val ytLibrarySyncing: StateFlow<Boolean> = _ytLibrarySyncing.asStateFlow()

    private val _spotifyImporting = MutableStateFlow(false)
    val spotifyImporting: StateFlow<Boolean> = _spotifyImporting.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        refreshHome()
        refreshExplore()
        observeCurrentTrackForLyricsAndPalette()
        observeAuthSync()
        observePartyReactions()
        observeTasteSignals()
        appUpdateManager.checkForUpdates(silent = true)
    }

    fun checkForUpdates() = appUpdateManager.checkForUpdates(silent = false)
    fun downloadAndInstallUpdate() = appUpdateManager.downloadAndInstallUpdate()
    fun installDownloadedUpdate() = appUpdateManager.installDownloadedApk()
    fun dismissUpdateBanner() = appUpdateManager.dismissBanner()

    private fun observePartyReactions() {
        viewModelScope.launch {
            listenTogetherManager.events.collect { ev ->
                if (ev is RemoteSyncEvent.Reaction) {
                    showMessage("${ev.sender} reacted ${ev.emoji}")
                }
            }
        }
    }

    private fun observeCurrentTrackForLyricsAndPalette() {
        viewModelScope.launch {
            playbackState
                .map { it.currentTrack }
                .distinctUntilChanged { old, new ->
                    old?.id == new?.id &&
                        old?.artworkUrl == new?.artworkUrl &&
                        old?.artist == new?.artist &&
                        old?.durationMs == new?.durationMs
                }
                .collect { track ->
                    if (track == null) {
                        lyricsJob?.cancel()
                        lyricsProbeJob?.cancel()
                        _lyricsState.value = null
                        _lyricsProviderOptions.value = emptyList()
                        _selectedLyricsProvider.value = null
                        _lyricsSyncOffsetMs.value = 0L
                        _paletteColors.value = ArtworkPaletteColors()
                    } else {
                        _lyricsSyncOffsetMs.value = perTrackLyricsOffset[track.id] ?: 0L
                        val existing = _lyricsState.value
                        if (existing == null || existing.trackId != track.id) {
                            lyricsProbeJob?.cancel()
                            _lyricsProviderOptions.value = emptyList()
                            _selectedLyricsProvider.value = null
                            _lyricsState.value = null
                            startLyricsLoad(track, forceRefresh = false)
                            launch { extractPaletteFromArtwork(track.artworkUrl) }
                        } else if (!existing.isSynced) {
                            // Metadata (artist / durationMs) was enriched after stream resolve: retry synced lyrics!
                            startLyricsLoad(track, forceRefresh = true)
                        }
                    }
                }
        }
        // Re-verify lyrics once ExoPlayer reports real duration if initial lookup ran before duration was known
        viewModelScope.launch {
            playbackState
                .map { it.currentTrack?.id to it.durationMs }
                .distinctUntilChanged { old, new -> old.first == new.first && (old.second > 0L) == (new.second > 0L) }
                .collect { (trackId, durMs) ->
                    val track = playbackState.value.currentTrack
                    if (track != null && track.id == trackId && durMs > 5000L && track.durationMs == 0L) {
                        startLyricsLoad(track.copy(durationMs = durMs), forceRefresh = true)
                    }
                }
        }
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun observeTasteSignals() {
        viewModelScope.launch {
            combine(likedTracks, recentlyPlayed, ytLibrary) { likes, recents, yt ->
                Triple(likes.size, recents.firstOrNull()?.id, yt.likedSongs.size + yt.ytHistory.size)
            }
                .debounce(900L)
                .distinctUntilChanged()
                .collect {
                    refreshTasteRecommendations()
                }
        }
    }

    fun refreshTasteRecommendations() {
        tasteJob?.cancel()
        tasteJob = viewModelScope.launch {
            _tasteRecommendations.update { it.copy(isLoading = true) }
            val result = runCatching {
                tasteEngine.generateRecommendations(
                    likedTracks = likedTracks.value,
                    recentlyPlayed = recentlyPlayed.value,
                    downloadedTracks = downloadedTracks.value,
                    localTracks = localTracks.value,
                    ytLibrary = ytLibrary.value
                )
            }.getOrElse {
                TasteRecommendationsState(isLoading = false)
            }
            _tasteRecommendations.value = result
        }
    }

    private fun observeAuthSync() {
        viewModelScope.launch {
            authState.collect { auth ->
                if (auth.isLoggedIn) {
                    syncYouTubeLibraryNow()
                } else {
                    _ytLibrary.value = YouTubeLibraryBundle()
                }
            }
        }
    }

    fun syncYouTubeLibraryNow() {
        viewModelScope.launch {
            _ytLibrarySyncing.value = true
            val bundle = runCatching { ytRepository.getFullYouTubeLibrary() }
                .getOrDefault(YouTubeLibraryBundle())
            _ytLibrary.value = bundle
            _ytLibrarySyncing.value = false
        }
    }

    fun refreshHome() {
        viewModelScope.launch {
            _homeLoading.value = true
            _homeSections.value = runCatching { ytRepository.getHomeFeed() }.getOrDefault(emptyList())
            _homeLoading.value = false
        }
    }

    fun refreshExplore() {
        viewModelScope.launch {
            _exploreState.update { it.copy(isLoading = true) }
            val newReleases = runCatching { ytRepository.getNewReleases() }.getOrDefault(emptyList())
            val charts = runCatching { ytRepository.getCharts() }.getOrDefault(emptyList())
            val moods = runCatching { ytRepository.getMoodsAndGenres() }.getOrDefault(emptyList())
            _exploreState.value = ExploreUiState(
                newReleases = newReleases,
                charts = charts,
                moodsAndGenres = moods,
                isLoading = false
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _searchState.update { it.copy(query = query) }
    }

    fun setSearchFilter(filter: SearchFilter) {
        _searchState.update { it.copy(filter = filter) }
        if (_searchState.value.query.isNotBlank()) {
            executeSearch()
        }
    }

    fun executeSearch() {
        val q = _searchState.value.query.trim()
        if (q.isBlank()) return
        val filter = _searchState.value.filter
        viewModelScope.launch {
            _searchState.update { it.copy(isSearching = true, hasSearched = true) }
            val res = runCatching { ytRepository.searchAll(q, filter) }.getOrDefault(SearchResults())
            _searchState.update { it.copy(results = res, isSearching = false) }
        }
    }

    fun openCollection(collection: MusicCollection) {
        viewModelScope.launch {
            _collectionLoading.value = true
            _selectedCollection.value = CollectionDetail(collection = collection)
            val detail = runCatching { ytRepository.getCollectionDetail(collection) }
                .getOrDefault(CollectionDetail(collection = collection))
            _selectedCollection.value = detail
            _collectionLoading.value = false
        }
    }

    fun closeCollection() {
        _selectedCollection.value = null
    }

    fun playTrack(track: Track) = playbackController.playTrack(track)
    fun playQueue(tracks: List<Track>, startIndex: Int = 0) = playbackController.playQueue(tracks, startIndex)

    fun shuffleQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        playbackController.playQueue(tracks.shuffled(), 0, shuffle = true)
    }

    fun remixPlaylist(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val shuffled = tracks.shuffled()
            // Enable Automix crossfade for seamless DJ mix
            preferences.setPlaybackFlags(automix = true)
            if (playbackPrefs.value.crossfadeDurationSec == 0) {
                preferences.setCrossfadeSec(4)
            }
            val seed = shuffled.first()
            val radio = if (seed.sourceType == com.velvetaudio.app.domain.model.AudioSourceType.YOUTUBE_MUSIC) {
                runCatching { ytRepository.getPersonalizedRadio(seed) }.getOrDefault(emptyList())
            } else emptyList()
            val mixed = (shuffled + radio).distinctBy { it.id }
            playbackController.playQueue(mixed, 0)
            showMessage("Remixing ${shuffled.size} tracks with AutoMix DJ")
        }
    }

    fun addToQueue(track: Track) {
        playbackController.addToQueue(track)
        showMessage("Added \"${track.title}\" to queue")
    }

    fun startRadio(seedTrack: Track) {
        viewModelScope.launch {
            showMessage("Starting Personalized Radio...")
            val radioTracks = runCatching { ytRepository.getPersonalizedRadio(seedTrack) }
                .getOrDefault(emptyList())
            val fullQueue = listOf(seedTrack) + radioTracks.filter { it.id != seedTrack.id }
            playbackController.playQueue(fullQueue, 0)
        }
    }

    fun togglePlayPause() = playbackController.togglePlayPause()
    fun seekTo(ms: Long) = playbackController.seekTo(ms)
    fun skipNext() = playbackController.skipNext()
    fun skipPrevious() = playbackController.skipPrevious()
    fun toggleShuffle() = playbackController.toggleShuffle()
    fun cycleRepeatMode() = playbackController.cycleRepeatMode()

    fun startSleepTimer(minutes: Int) {
        playbackController.startSleepTimer(minutes)
        if (minutes > 0) showMessage("Sleep timer set for $minutes min")
        else showMessage("Sleep timer cancelled")
    }

    fun toggleLike(track: Track) {
        viewModelScope.launch {
            val liked = libraryRepository.toggleLike(track)
            if (track.sourceType == com.velvetaudio.app.domain.model.AudioSourceType.YOUTUBE_MUSIC && authState.value.isLoggedIn) {
                ytRepository.syncLikeToYouTube(track.id, liked)
            }
            showMessage(if (liked) "Saved to Liked Songs" else "Removed from Liked Songs")
        }
    }

    fun downloadTrack(track: Track) {
        viewModelScope.launch {
            showMessage("Downloading \"${track.title}\"...")
            val result = downloadManager.downloadTrack(track)
            if (result.isSuccess) {
                showMessage("Downloaded \"${track.title}\" for offline playback")
            } else {
                showMessage("Download failed: ${result.exceptionOrNull()?.message ?: "Unknown error"}")
            }
        }
    }

    fun deleteDownload(trackId: String) {
        viewModelScope.launch {
            downloadManager.deleteDownload(trackId)
            showMessage("Removed offline download")
        }
    }

    fun scanLocalHiRes() {
        viewModelScope.launch {
            val tracks = libraryRepository.scanLocalHiRes()
            val losslessCount = tracks.count { it.audioSpec.isLossless }
            showMessage("Scanned ${tracks.size} local tracks ($losslessCount lossless)")
        }
    }

    fun createPlaylist(name: String, description: String = "") {
        viewModelScope.launch {
            var enrichedDesc = description.trim()
            var createdOnYt = false
            if (authState.value.isLoggedIn) {
                val ytId = runCatching { ytRepository.createYouTubePlaylist(name, enrichedDesc) }.getOrNull()
                if (!ytId.isNullOrBlank()) {
                    createdOnYt = true
                    enrichedDesc = if (enrichedDesc.isBlank()) "ytId:$ytId" else "$enrichedDesc\nytId:$ytId"
                    syncYouTubeLibraryNow()
                }
            }
            libraryRepository.createPlaylist(name, enrichedDesc)
            showMessage(
                if (createdOnYt) "Created \"$name\" in VelvetAudio & YouTube Music"
                else "Created local playlist \"$name\""
            )
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: Track) {
        viewModelScope.launch {
            libraryRepository.addTrackToPlaylist(playlistId, track)
            val pl = playlists.value.firstOrNull { it.id == playlistId }
            val embeddedYtId = pl?.description
                ?.lines()
                ?.firstOrNull { it.startsWith("ytId:") }
                ?.removePrefix("ytId:")
                ?.trim()
                ?: ytLibrary.value.playlists.firstOrNull {
                    pl != null && it.title.equals(pl.name, ignoreCase = true) && it.id != "VLLM"
                }?.id

            if (authState.value.isLoggedIn && !embeddedYtId.isNullOrBlank() &&
                track.sourceType == com.velvetaudio.app.domain.model.AudioSourceType.YOUTUBE_MUSIC
            ) {
                val ytOk = runCatching { ytRepository.addTrackToYouTubePlaylist(embeddedYtId, track.id) }.getOrDefault(false)
                if (ytOk) {
                    showMessage("Added to \"${pl?.name ?: "Playlist"}\" (App & YouTube Music)")
                    syncYouTubeLibraryNow()
                    return@launch
                }
            }
            showMessage("Added to playlist \"${pl?.name ?: "Playlist"}\"")
        }
    }

    fun addTrackToYouTubePlaylist(ytPlaylist: MusicCollection, track: Track) {
        viewModelScope.launch {
            if (!authState.value.isLoggedIn) {
                showMessage("Sign in to YouTube Music to add to YouTube playlists")
                return@launch
            }
            if (track.sourceType != com.velvetaudio.app.domain.model.AudioSourceType.YOUTUBE_MUSIC) {
                showMessage("YouTube Music playlists only support YouTube Music tracks")
                return@launch
            }
            val ok = runCatching {
                if (ytPlaylist.id == "VLLM") {
                    if (!track.isLiked) libraryRepository.toggleLike(track)
                    ytRepository.syncLikeToYouTube(track.id, true)
                } else {
                    ytRepository.addTrackToYouTubePlaylist(ytPlaylist.id, track.id)
                }
            }.getOrDefault(false)

            if (ok) {
                showMessage("Added \"${track.title}\" to YouTube Music playlist \"${ytPlaylist.title}\"")
                syncYouTubeLibraryNow()
                if (_selectedCollection.value?.collection?.id == ytPlaylist.id) {
                    openCollection(ytPlaylist)
                }
            } else {
                showMessage("Could not add to \"${ytPlaylist.title}\" on YouTube Music — check login session")
            }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch { libraryRepository.deletePlaylist(playlistId) }
    }

    fun observePlaylistTracks(playlistId: String): Flow<List<Track>> =
        libraryRepository.observePlaylistTracks(playlistId)

    // Listen Together
    fun createListenTogetherParty() {
        val st = playbackState.value
        listenTogetherManager.createParty(
            currentTrack = st.currentTrack,
            queue = st.queue,
            currentIndex = st.currentIndex,
            positionMs = st.positionMs,
            isPlaying = st.isPlaying
        )
    }

    fun joinListenTogetherParty(roomCode: String, serverOverride: String?) {
        listenTogetherManager.joinParty(roomCode, serverOverride)
    }

    fun leaveListenTogetherParty() {
        listenTogetherManager.leaveParty()
        showMessage("Left Listen Together party")
    }

    fun sendPartyReaction(emoji: String) {
        listenTogetherManager.sendReaction(emoji)
    }

    // Spotify Import
    fun importSpotifyPlaylist(url: String) {
        viewModelScope.launch {
            _spotifyImporting.value = true
            val res = spotifyImporter.importPublicPlaylist(url)
            _spotifyImporting.value = false
            if (res.isSuccess) {
                val r = res.getOrNull()!!
                showMessage("Imported \"${r.playlistName}\" (${r.matchedCount}/${r.totalCount} tracks)")
            } else {
                showMessage("Spotify import failed: ${res.exceptionOrNull()?.message}")
            }
        }
    }

    // DSP Controls
    fun applyIemProfile(profile: IemProfile) {
        viewModelScope.launch { dspProfileRepository.applyProfile(profile) }
    }

    fun updatePeqBand(index: Int, gainDb: Float? = null, freqHz: Float? = null, qFactor: Float? = null, enabled: Boolean? = null) {
        viewModelScope.launch { dspProfileRepository.updateBand(index, gainDb, freqHz, qFactor, enabled) }
    }

    fun updateDspUtilities(
        preampDb: Float? = null,
        crossfeedEnabled: Boolean? = null,
        channelBalanceDb: Float? = null,
        softwareVolumePercent: Float? = null,
        bitPerfectEnabled: Boolean? = null,
        autoApplyIemProfile: Boolean? = null
    ) {
        viewModelScope.launch {
            dspProfileRepository.updateUtilities(
                preampDb = preampDb,
                crossfeedEnabled = crossfeedEnabled,
                channelBalanceDb = channelBalanceDb,
                softwareVolumePercent = softwareVolumePercent,
                bitPerfectEnabled = bitPerfectEnabled,
                autoApplyIemProfile = autoApplyIemProfile
            )
            if (bitPerfectEnabled != null) {
                val track = playbackState.value.currentTrack
                if (track != null) {
                    audioDeviceMonitor.applyPreferredMixerAttributes(
                        trackSampleRateHz = track.audioSpec.sampleRateHz,
                        trackBitDepth = track.audioSpec.bitDepth,
                        bitPerfectRequested = bitPerfectEnabled && track.audioSpec.isLossless
                    )
                }
            }
        }
    }

    fun toggleDspBypass() {
        viewModelScope.launch { dspProfileRepository.toggleBypass() }
    }

    fun saveCustomIemProfile(name: String, deviceMatchKeyword: String?) {
        viewModelScope.launch {
            dspProfileRepository.saveCustomProfile(name, deviceMatchKeyword)
            showMessage("Saved IEM profile \"$name\"")
        }
    }

    fun importAutoEq(profileName: String, rawText: String, deviceKeyword: String? = null) {
        viewModelScope.launch {
            val res = dspProfileRepository.importAutoEqText(profileName, rawText, deviceKeyword)
            if (res.isSuccess) {
                showMessage("Imported AutoEq profile \"${res.getOrNull()?.name}\"")
            } else {
                showMessage(res.exceptionOrNull()?.message ?: "Invalid AutoEq format")
            }
        }
    }

    fun deleteCustomProfile(id: String) {
        viewModelScope.launch { dspProfileRepository.deleteCustomProfile(id) }
    }

    // Lyrics
    fun refreshLyrics() {
        val track = playbackState.value.currentTrack ?: return
        startLyricsLoad(track, forceRefresh = true)
    }

    fun loadAvailableLyricsProviders() {
        val track = playbackState.value.currentTrack ?: return
        val durMs = playbackState.value.durationMs
        val effectiveTrack = if (track.durationMs <= 0L && durMs > 5000L) track.copy(durationMs = durMs) else track
        lyricsProbeJob?.cancel()
        lyricsProbeJob = viewModelScope.launch {
            _selectedLyricsProvider.value = preferences.getPreferredLyricsProvider(effectiveTrack.id)
            lyricsRepository.probeAllProviders(effectiveTrack) { options ->
                if (playbackState.value.currentTrack?.id == effectiveTrack.id) {
                    _lyricsProviderOptions.value = options
                }
            }
        }
    }

    fun selectLyricsProvider(sourceName: String?) {
        val track = playbackState.value.currentTrack ?: return
        val durMs = playbackState.value.durationMs
        val effectiveTrack = if (track.durationMs <= 0L && durMs > 5000L) track.copy(durationMs = durMs) else track
        viewModelScope.launch {
            preferences.setPreferredLyricsProvider(effectiveTrack.id, sourceName)
            _selectedLyricsProvider.value = sourceName
            if (sourceName == null) {
                showMessage("Lyrics source set to Auto (Best Synced)")
                startLyricsLoad(effectiveTrack, forceRefresh = false)
            } else {
                val cachedFromProbe = _lyricsProviderOptions.value
                    .firstOrNull { it.sourceName.equals(sourceName, ignoreCase = true) }
                    ?.result
                if (cachedFromProbe != null) {
                    _lyricsState.value = cachedFromProbe
                    showMessage("Switched lyrics to $sourceName")
                } else {
                    _lyricsLoading.value = true
                    val fetched = lyricsRepository.fetchFromSpecificProvider(effectiveTrack, sourceName, forceRefresh = true)
                    if (playbackState.value.currentTrack?.id == effectiveTrack.id) {
                        if (fetched != null) {
                            _lyricsState.value = fetched
                            showMessage("Switched lyrics to $sourceName")
                        } else {
                            showMessage("No lyrics found on $sourceName for this track")
                        }
                    }
                    _lyricsLoading.value = false
                }
            }
        }
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        val trackId = playbackState.value.currentTrack?.id ?: return
        val updated = (_lyricsSyncOffsetMs.value + deltaMs).coerceIn(-15_000L, 15_000L)
        perTrackLyricsOffset[trackId] = updated
        _lyricsSyncOffsetMs.value = updated
    }

    fun resetLyricsOffset() {
        val trackId = playbackState.value.currentTrack?.id ?: return
        perTrackLyricsOffset.remove(trackId)
        _lyricsSyncOffsetMs.value = 0L
    }

    private fun startLyricsLoad(track: Track, forceRefresh: Boolean) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            loadLyricsForTrack(track, forceRefresh = forceRefresh)
        }
    }

    private suspend fun loadLyricsForTrack(track: Track, forceRefresh: Boolean = false) {
        _lyricsLoading.value = true
        val res = lyricsRepository.getLyrics(track, forceRefresh = forceRefresh)
        if (playbackState.value.currentTrack?.id == track.id && res != null) {
            val current = _lyricsState.value
            // Never overwrite existing synced lyrics for the same track with plain/unsynced text
            val keepCurrentSynced = current != null && current.trackId == track.id && current.isSynced && !res.isSynced
            if (!keepCurrentSynced) {
                _lyricsState.value = res
            }
        }
        _lyricsLoading.value = false
    }

    // Settings & Preferences
    fun setNetworkQuality(wifi: AudioQualityTier, mobile: AudioQualityTier) {
        viewModelScope.launch { preferences.setNetworkQuality(wifi, mobile) }
    }

    fun setCrossfadeSec(sec: Int) {
        viewModelScope.launch { preferences.setCrossfadeSec(sec) }
    }

    fun setPlaybackFlags(
        automix: Boolean? = null,
        gapless: Boolean? = null,
        skipSilence: Boolean? = null,
        normalize: Boolean? = null,
        wordGlow: Boolean? = null,
        lyricsBlur: Boolean? = null,
        interludeDots: Boolean? = null
    ) {
        viewModelScope.launch {
            preferences.setPlaybackFlags(automix, gapless, skipSilence, normalize, wordGlow, lyricsBlur, interludeDots)
        }
    }

    fun setPlaybackSpeedPitch(speed: Float, pitch: Float) {
        viewModelScope.launch { preferences.setPlaybackSpeedPitch(speed, pitch) }
    }

    fun setShowLyricsTranslation(show: Boolean) {
        viewModelScope.launch { preferences.setShowLyricsTranslation(show) }
    }

    fun updateAppearance(state: AppearancePreferences) {
        viewModelScope.launch { preferences.updateAppearance(state) }
    }

    fun updateSocialIntegrations(state: SocialIntegrationsState) {
        viewModelScope.launch { preferences.updateSocialIntegrations(state) }
    }

    fun updateListenTogetherSettings(state: ListenTogetherSettings) {
        viewModelScope.launch { preferences.updateListenTogetherSettings(state) }
    }

    fun updateProxySettings(state: ProxySettings) {
        viewModelScope.launch { preferences.updateProxySettings(state) }
    }

    fun saveYouTubeAuth(cookieHeader: String, sapisid: String, label: String) {
        viewModelScope.launch {
            preferences.saveYouTubeAuth(cookieHeader, sapisid, label)
            val realName = ytRepository.fetchSignedInProfileName()
            if (!realName.isNullOrBlank()) {
                preferences.saveYouTubeAuth(cookieHeader, sapisid, realName)
            }
            showMessage("Signed in to YouTube Music (${realName ?: label})")
            refreshHome()
            syncYouTubeLibraryNow()
        }
    }

    fun signOutYouTube() {
        viewModelScope.launch {
            preferences.clearYouTubeAuth()
            showMessage("Switched to Guest Mode")
            refreshHome()
        }
    }

    fun showMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    private suspend fun extractPaletteFromArtwork(artworkUrl: String?) {
        if (artworkUrl.isNullOrBlank()) {
            _paletteColors.value = ArtworkPaletteColors()
            return
        }
        runCatching {
            val loader = ImageLoader(context)
            val request = ImageRequest.Builder(context)
                .data(artworkUrl)
                .allowHardware(false)
                .size(160)
                .build()
            val result = loader.execute(request) as? SuccessResult ?: return@runCatching
            val bitmap: Bitmap = (result.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching
            val palette = Palette.from(bitmap).generate()
            val primary = palette.getVibrantColor(palette.getDominantColor(0xFFFF2D55.toInt()))
            val secondary = palette.getDarkVibrantColor(palette.getMutedColor(0xFF7C3AED.toInt()))
            val tertiary = palette.getDarkMutedColor(0xFF1A102B.toInt())
            _paletteColors.value = ArtworkPaletteColors(
                primary = Color(primary),
                secondary = Color(secondary),
                tertiary = Color(tertiary)
            )
        }
    }
}
