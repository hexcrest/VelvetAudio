package com.velvetaudio.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.velvetaudio.app.data.local.db.PlaylistEntity
import com.velvetaudio.app.domain.model.CollectionDetail
import com.velvetaudio.app.domain.model.CollectionType
import com.velvetaudio.app.domain.model.MusicCollection
import com.velvetaudio.app.domain.model.Track
import com.velvetaudio.app.ui.components.DspSuiteContent
import com.velvetaudio.app.ui.components.ListenTogetherSheetContent
import com.velvetaudio.app.ui.components.MiniPlayerBar
import com.velvetaudio.app.ui.components.NowPlayingScreen
import com.velvetaudio.app.ui.components.YouTubeLoginScreen
import com.velvetaudio.app.ui.screens.BitChordSettingsScreen
import com.velvetaudio.app.ui.screens.CollectionDetailScreen
import com.velvetaudio.app.ui.screens.ExploreScreen
import com.velvetaudio.app.ui.screens.HomeScreen
import com.velvetaudio.app.ui.screens.LibraryScreen
import com.velvetaudio.app.ui.screens.SearchScreen
import com.velvetaudio.app.ui.theme.LiquidGlassSurface
import com.velvetaudio.app.ui.theme.LocalCanvasColor
import com.velvetaudio.app.ui.theme.VelvetColors
import com.velvetaudio.app.ui.theme.VelvetTheme
import com.velvetaudio.app.ui.viewmodel.MainViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val notificationPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            val viewModel: MainViewModel = hiltViewModel()
            val appearancePrefs by viewModel.appearancePrefs.collectAsState()

            LaunchedEffect(appearancePrefs.highRefreshRate120Hz) {
                applyPreferredRefreshRate(appearancePrefs.highRefreshRate120Hz)
            }

            VelvetTheme(
                glassIntensity = appearancePrefs.glassIntensity,
                amoledBlack = appearancePrefs.amoledPureBlack
            ) {
                VelvetAppRoot(viewModel = viewModel)
            }
        }
    }

    private fun applyPreferredRefreshRate(enableMax120Hz: Boolean) {
        val currentDisplay = if (Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        val modes = currentDisplay?.supportedModes ?: return
        val targetMode = if (enableMax120Hz) {
            modes.maxByOrNull { it.refreshRate }
        } else {
            modes.minByOrNull { kotlin.math.abs(it.refreshRate - 60f) }
        } ?: return

        val params = window.attributes
        if (params.preferredDisplayModeId != targetMode.modeId) {
            params.preferredDisplayModeId = targetMode.modeId
            window.attributes = params
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VelvetAppRoot(viewModel: MainViewModel) {
    val homeSections by viewModel.homeSections.collectAsState()
    val homeLoading by viewModel.homeLoading.collectAsState()
    val exploreState by viewModel.exploreState.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val selectedCollection by viewModel.selectedCollection.collectAsState()
    val collectionLoading by viewModel.collectionLoading.collectAsState()

    val playbackState by viewModel.playbackState.collectAsState()
    val connectedDevice by viewModel.connectedDevice.collectAsState()
    val availableOutputs by viewModel.availableOutputs.collectAsState()
    val dspSettings by viewModel.dspSettings.collectAsState()
    val iemProfiles by viewModel.iemProfiles.collectAsState()
    val playbackPrefs by viewModel.playbackPrefs.collectAsState()
    val appearancePrefs by viewModel.appearancePrefs.collectAsState()
    val socialState by viewModel.socialIntegrations.collectAsState()
    val listenTogetherSettings by viewModel.listenTogetherSettings.collectAsState()
    val listenTogetherState by viewModel.listenTogetherState.collectAsState()
    val proxySettings by viewModel.proxySettings.collectAsState()
    val authState by viewModel.authState.collectAsState()
    val lyrics by viewModel.lyricsState.collectAsState()
    val lyricsLoading by viewModel.lyricsLoading.collectAsState()
    val lyricsProviderOptions by viewModel.lyricsProviderOptions.collectAsState()
    val selectedLyricsProvider by viewModel.selectedLyricsProvider.collectAsState()
    val lyricsSyncOffsetMs by viewModel.lyricsSyncOffsetMs.collectAsState()
    val tasteRecommendations by viewModel.tasteRecommendations.collectAsState()
    val appUpdateState by viewModel.appUpdateState.collectAsState()
    val paletteColors by viewModel.paletteColors.collectAsState()

    val likedTracks by viewModel.likedTracks.collectAsState()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsState()
    val downloadedTracks by viewModel.downloadedTracks.collectAsState()
    val localTracks by viewModel.localTracks.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val ytLibrary by viewModel.ytLibrary.collectAsState()
    val ytLibrarySyncing by viewModel.ytLibrarySyncing.collectAsState()
    val spotifyImporting by viewModel.spotifyImporting.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()

    var currentTab by remember { mutableIntStateOf(0) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showDspModal by remember { mutableStateOf(false) }
    var showListenTogetherModal by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showLogin by remember { mutableStateOf(false) }
    var trackForPlaylistDialog by remember { mutableStateOf<Track?>(null) }
    var activeLocalPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(playbackState.errorMessage) {
        playbackState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
        }
    }

    val canvasColor = LocalCanvasColor.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasColor)
    ) {
        Scaffold(
            containerColor = canvasColor,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
                when (currentTab) {
                    0 -> HomeScreen(
                        sections = homeSections,
                        recentlyPlayed = recentlyPlayed,
                        tasteRecommendations = tasteRecommendations,
                        appUpdateState = appUpdateState,
                        isLoading = homeLoading,
                        activeTrackId = playbackState.currentTrack?.id,
                        connectedDevice = connectedDevice,
                        authState = authState,
                        listenTogetherState = listenTogetherState,
                        downloadProgress = downloadProgress,
                        onRefresh = viewModel::refreshHome,
                        onRefreshTaste = viewModel::refreshTasteRecommendations,
                        onUpdateAppNow = {
                            if (appUpdateState.downloadedApkPath != null) viewModel.installDownloadedUpdate()
                            else viewModel.downloadAndInstallUpdate()
                        },
                        onDismissUpdateBanner = viewModel::dismissUpdateBanner,
                        onPlayTrack = viewModel::playTrack,
                        onPlayQueue = viewModel::playQueue,
                        onOpenCollection = viewModel::openCollection,
                        onToggleLike = viewModel::toggleLike,
                        onDownload = viewModel::downloadTrack,
                        onAddToQueue = viewModel::addToQueue,
                        onStartRadio = viewModel::startRadio,
                        onAddToPlaylist = { trackForPlaylistDialog = it },
                        onOpenDsp = { showDspModal = true },
                        onOpenListenTogether = { showListenTogetherModal = true },
                        onOpenSettings = { showSettings = true },
                        onOpenLogin = { showLogin = true }
                    )

                    1 -> ExploreScreen(
                        state = exploreState,
                        activeTrackId = playbackState.currentTrack?.id,
                        downloadProgress = downloadProgress,
                        onRefresh = viewModel::refreshExplore,
                        onPlayTrack = viewModel::playTrack,
                        onOpenCollection = viewModel::openCollection,
                        onToggleLike = viewModel::toggleLike,
                        onDownload = viewModel::downloadTrack,
                        onAddToQueue = viewModel::addToQueue,
                        onStartRadio = viewModel::startRadio,
                        onAddToPlaylist = { trackForPlaylistDialog = it }
                    )

                    2 -> LibraryScreen(
                        authState = authState,
                        ytLibrary = ytLibrary,
                        ytLibrarySyncing = ytLibrarySyncing,
                        likedTracks = likedTracks,
                        localTracks = localTracks,
                        downloadedTracks = downloadedTracks,
                        recentlyPlayed = recentlyPlayed,
                        playlists = playlists,
                        activeTrackId = playbackState.currentTrack?.id,
                        downloadProgress = downloadProgress,
                        onSyncYtLibrary = viewModel::syncYouTubeLibraryNow,
                        onOpenLogin = { showLogin = true },
                        onScanLocal = viewModel::scanLocalHiRes,
                        onPlayTrack = viewModel::playTrack,
                        onPlayQueue = viewModel::playQueue,
                        onToggleLike = viewModel::toggleLike,
                        onDownload = viewModel::downloadTrack,
                        onDeleteDownload = viewModel::deleteDownload,
                        onAddToQueue = viewModel::addToQueue,
                        onStartRadio = viewModel::startRadio,
                        onAddToPlaylist = { trackForPlaylistDialog = it },
                        onCreatePlaylist = { viewModel.createPlaylist(it) },
                        onDeletePlaylist = viewModel::deletePlaylist,
                        onOpenLocalPlaylist = { activeLocalPlaylist = it },
                        onOpenYtCollection = viewModel::openCollection
                    )

                    3 -> SearchScreen(
                        state = searchState,
                        activeTrackId = playbackState.currentTrack?.id,
                        downloadProgress = downloadProgress,
                        onQueryChange = viewModel::updateSearchQuery,
                        onFilterChange = viewModel::setSearchFilter,
                        onSearchSubmit = viewModel::executeSearch,
                        onPlayTrack = viewModel::playTrack,
                        onOpenCollection = viewModel::openCollection,
                        onToggleLike = viewModel::toggleLike,
                        onDownload = viewModel::downloadTrack,
                        onAddToQueue = viewModel::addToQueue,
                        onStartRadio = viewModel::startRadio,
                        onAddToPlaylist = { trackForPlaylistDialog = it }
                    )
                }

                // Local Playlist Detail Overlay
                activeLocalPlaylist?.let { pl ->
                    val plTracks by viewModel.observePlaylistTracks(pl.id).collectAsState(initial = emptyList())
                    CollectionDetailScreen(
                        detail = CollectionDetail(
                            collection = MusicCollection(
                                id = pl.id,
                                title = pl.name,
                                subtitle = "${plTracks.size} tracks • Local Playlist",
                                type = CollectionType.PLAYLIST
                            ),
                            tracks = plTracks
                        ),
                        isLoading = false,
                        activeTrackId = playbackState.currentTrack?.id,
                        downloadProgress = downloadProgress,
                        onBack = { activeLocalPlaylist = null },
                        onPlayQueue = viewModel::playQueue,
                        onShuffleQueue = viewModel::shuffleQueue,
                        onRemixQueue = viewModel::remixPlaylist,
                        onOpenSubCollection = {},
                        onToggleLike = viewModel::toggleLike,
                        onDownload = viewModel::downloadTrack,
                        onAddToQueue = viewModel::addToQueue,
                        onStartRadio = viewModel::startRadio,
                        onAddToPlaylist = { trackForPlaylistDialog = it }
                    )
                }

                // Remote Collection Detail Overlay
                selectedCollection?.let { detail ->
                    CollectionDetailScreen(
                        detail = detail,
                        isLoading = collectionLoading,
                        activeTrackId = playbackState.currentTrack?.id,
                        downloadProgress = downloadProgress,
                        onBack = viewModel::closeCollection,
                        onPlayQueue = viewModel::playQueue,
                        onShuffleQueue = viewModel::shuffleQueue,
                        onRemixQueue = viewModel::remixPlaylist,
                        onOpenSubCollection = viewModel::openCollection,
                        onToggleLike = viewModel::toggleLike,
                        onDownload = viewModel::downloadTrack,
                        onAddToQueue = viewModel::addToQueue,
                        onStartRadio = viewModel::startRadio,
                        onAddToPlaylist = { trackForPlaylistDialog = it }
                    )
                }
            }
        }

        // Persistent iOS Liquid-Glass MiniPlayer + Floating Navigation Dock
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            playbackState.currentTrack?.let { activeTrack ->
                MiniPlayerBar(
                    track = activeTrack,
                    isPlaying = playbackState.isPlaying,
                    isBuffering = playbackState.isBuffering,
                    positionMs = playbackState.positionMs,
                    durationMs = playbackState.durationMs,
                    accentColor = paletteColors.primary,
                    onClick = { showNowPlaying = true },
                    onPlayPause = viewModel::togglePlayPause,
                    onNext = viewModel::skipNext
                )
            }

            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(26.dp),
                tint = Color(0xCC161624)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val navItems = listOf(
                        Triple(0, "Home", Icons.Rounded.Home),
                        Triple(1, "Explore", Icons.Rounded.Explore),
                        Triple(2, "Library", Icons.Rounded.LibraryMusic),
                        Triple(3, "Search", Icons.Rounded.Search)
                    )
                    navItems.forEach { (idx, label, icon) ->
                        NavigationBarItem(
                            selected = currentTab == idx,
                            onClick = {
                                currentTab = idx
                                viewModel.closeCollection()
                                activeLocalPlaylist = null
                            },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = VelvetColors.Magenta,
                                selectedTextColor = VelvetColors.Magenta,
                                unselectedIconColor = VelvetColors.TextSecondary,
                                unselectedTextColor = VelvetColors.TextSecondary,
                                indicatorColor = VelvetColors.Magenta.copy(alpha = 0.18f)
                            )
                        )
                    }
                }
            }
        }

        // Full-Screen 120Hz Liquid-Glass Now Playing Overlay
        AnimatedVisibility(
            visible = showNowPlaying && playbackState.currentTrack != null,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
            ),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
            )
        ) {
            NowPlayingScreen(
                playbackState = playbackState,
                paletteColors = paletteColors,
                connectedDevice = connectedDevice,
                availableOutputs = availableOutputs,
                dspSettings = dspSettings,
                iemProfiles = iemProfiles,
                playbackPrefs = playbackPrefs,
                appearancePrefs = appearancePrefs,
                listenTogetherState = listenTogetherState,
                lyrics = lyrics,
                lyricsLoading = lyricsLoading,
                onCollapse = { showNowPlaying = false },
                onOpenListenTogether = { showListenTogetherModal = true },
                onPlayPause = viewModel::togglePlayPause,
                onSeekTo = viewModel::seekTo,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onToggleLike = viewModel::toggleLike,
                onDownloadTrack = viewModel::downloadTrack,
                onStartRadio = viewModel::startRadio,
                onAddToPlaylist = { trackForPlaylistDialog = it },
                onPlayQueueIndex = { idx -> viewModel.playQueue(playbackState.queue, idx) },
                onRefreshLyrics = viewModel::refreshLyrics,
                onToggleTranslation = { viewModel.setShowLyricsTranslation(!playbackPrefs.showLyricsTranslation) },
                lyricsSyncOffsetMs = lyricsSyncOffsetMs,
                onAdjustLyricsOffset = viewModel::adjustLyricsOffset,
                onResetLyricsOffset = viewModel::resetLyricsOffset,
                lyricsProviderOptions = lyricsProviderOptions,
                selectedLyricsProvider = selectedLyricsProvider,
                onOpenLyricsProviderPicker = viewModel::loadAvailableLyricsProviders,
                onSelectLyricsProvider = viewModel::selectLyricsProvider,
                onApplyProfile = viewModel::applyIemProfile,
                onUpdateBand = viewModel::updatePeqBand,
                onUpdateDspUtilities = viewModel::updateDspUtilities,
                onToggleDspBypass = viewModel::toggleDspBypass,
                onSaveCustomProfile = viewModel::saveCustomIemProfile,
                onImportAutoEq = viewModel::importAutoEq,
                onDeleteProfile = viewModel::deleteCustomProfile,
                onStartSleepTimer = viewModel::startSleepTimer,
                onSetSpeedPitch = viewModel::setPlaybackSpeedPitch,
                onSetCrossfadeSec = viewModel::setCrossfadeSec
            )
        }

        // Full BitChord-Style Settings Screen Overlay
        AnimatedVisibility(
            visible = showSettings,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            BitChordSettingsScreen(
                authState = authState,
                playbackPrefs = playbackPrefs,
                appearancePrefs = appearancePrefs,
                socialState = socialState,
                listenTogetherSettings = listenTogetherSettings,
                proxySettings = proxySettings,
                spotifyImporting = spotifyImporting,
                appUpdateState = appUpdateState,
                onCheckForUpdates = viewModel::checkForUpdates,
                onDownloadAndInstallUpdate = viewModel::downloadAndInstallUpdate,
                onInstallDownloadedApk = viewModel::installDownloadedUpdate,
                onBack = { showSettings = false },
                onOpenLogin = { showLogin = true },
                onSignOut = viewModel::signOutYouTube,
                onSyncYtNow = viewModel::syncYouTubeLibraryNow,
                onImportSpotify = viewModel::importSpotifyPlaylist,
                onOpenDspSuite = { showDspModal = true },
                onOpenListenTogether = { showListenTogetherModal = true },
                onSetNetworkQuality = viewModel::setNetworkQuality,
                onSetCrossfadeSec = viewModel::setCrossfadeSec,
                onSetPlaybackFlags = viewModel::setPlaybackFlags,
                onUpdateAppearance = viewModel::updateAppearance,
                onUpdateSocial = viewModel::updateSocialIntegrations,
                onUpdateListenTogether = viewModel::updateListenTogetherSettings,
                onUpdateProxy = viewModel::updateProxySettings
            )
        }

        if (showLogin) {
            Box(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                YouTubeLoginScreen(
                    onAuthCaptured = { cookie, sapisid, label ->
                        viewModel.saveYouTubeAuth(cookie, sapisid, label)
                        showLogin = false
                    },
                    onContinueAsGuest = {
                        viewModel.signOutYouTube()
                        showLogin = false
                    },
                    onDismiss = { showLogin = false }
                )
            }
        }
    }

    if (showDspModal) {
        ModalBottomSheet(
            onDismissRequest = { showDspModal = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF12121B)
        ) {
            DspSuiteContent(
                dspSettings = dspSettings,
                profiles = iemProfiles,
                connectedDevice = connectedDevice,
                onApplyProfile = viewModel::applyIemProfile,
                onUpdateBand = viewModel::updatePeqBand,
                onUpdateUtilities = viewModel::updateDspUtilities,
                onToggleBypass = viewModel::toggleDspBypass,
                onSaveCustomProfile = viewModel::saveCustomIemProfile,
                onImportAutoEq = viewModel::importAutoEq,
                onDeleteProfile = viewModel::deleteCustomProfile
            )
        }
    }

    if (showListenTogetherModal) {
        ModalBottomSheet(
            onDismissRequest = { showListenTogetherModal = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF12121B)
        ) {
            ListenTogetherSheetContent(
                state = listenTogetherState,
                settings = listenTogetherSettings,
                onCreateParty = viewModel::createListenTogetherParty,
                onJoinParty = viewModel::joinListenTogetherParty,
                onLeaveParty = viewModel::leaveListenTogetherParty,
                onSendReaction = viewModel::sendPartyReaction,
                onShowMessage = viewModel::showMessage
            )
        }
    }

    trackForPlaylistDialog?.let { targetTrack ->
        var newPlaylistName by remember(targetTrack.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { trackForPlaylistDialog = null },
            title = { Text("Add to Playlist") },
            text = {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.foundation.rememberScrollState().let { scroll ->
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .verticalScroll(scroll)
                    },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (authState.isLoggedIn && ytLibrary.playlists.isNotEmpty()) {
                        Text(
                            text = "YouTube Music Playlists (Cloud Synced)",
                            color = VelvetColors.LosslessEmerald,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        ytLibrary.playlists.forEach { ytPl ->
                            TextButton(
                                onClick = {
                                    viewModel.addTrackToYouTubePlaylist(ytPl, targetTrack)
                                    trackForPlaylistDialog = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(ytPl.title, color = Color.White, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    if (playlists.isNotEmpty()) {
                        Text(
                            text = "App Playlists",
                            color = VelvetColors.GoldAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        playlists.forEach { pl ->
                            TextButton(
                                onClick = {
                                    viewModel.addTrackToPlaylist(pl.id, targetTrack)
                                    trackForPlaylistDialog = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(pl.name, color = Color.White, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    if ((!authState.isLoggedIn || ytLibrary.playlists.isEmpty()) && playlists.isEmpty()) {
                        Text("No playlists yet. Create one below.")
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = {
                            Text(
                                if (authState.isLoggedIn) "New Playlist (App + YouTube Music)"
                                else "New Local Playlist"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                viewModel.createPlaylist(newPlaylistName)
                                newPlaylistName = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("+ Create Playlist", color = VelvetColors.Magenta, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { trackForPlaylistDialog = null }) { Text("Close") }
            }
        )
    }
}
