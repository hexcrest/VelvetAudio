package com.velvetaudio.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.velvetaudio.app.audio.PlaybackUiState
import com.velvetaudio.app.data.local.AppearancePreferences
import com.velvetaudio.app.data.local.DspSettingsState
import com.velvetaudio.app.data.local.PlaybackPreferences
import com.velvetaudio.app.data.lyrics.LyricsProviderOption
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.ConnectedAudioDevice
import com.velvetaudio.app.domain.model.IemProfile
import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.domain.model.Track
import com.velvetaudio.app.social.ListenTogetherUiState
import com.velvetaudio.app.ui.theme.DynamicMeshBackground
import com.velvetaudio.app.ui.theme.LiquidGlassSurface
import com.velvetaudio.app.ui.theme.VelvetColors
import com.velvetaudio.app.ui.viewmodel.ArtworkPaletteColors
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    playbackState: PlaybackUiState,
    paletteColors: ArtworkPaletteColors,
    connectedDevice: ConnectedAudioDevice,
    availableOutputs: List<ConnectedAudioDevice>,
    dspSettings: DspSettingsState,
    iemProfiles: List<IemProfile>,
    playbackPrefs: PlaybackPreferences,
    appearancePrefs: AppearancePreferences,
    listenTogetherState: ListenTogetherUiState,
    lyrics: LyricsResult?,
    lyricsLoading: Boolean,
    onCollapse: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onStartRadio: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRefreshLyrics: () -> Unit,
    onToggleTranslation: () -> Unit,
    lyricsSyncOffsetMs: Long = 0L,
    onAdjustLyricsOffset: (Long) -> Unit = {},
    onResetLyricsOffset: () -> Unit = {},
    lyricsProviderOptions: List<LyricsProviderOption> = emptyList(),
    selectedLyricsProvider: String? = null,
    onOpenLyricsProviderPicker: () -> Unit = {},
    onSelectLyricsProvider: (String?) -> Unit = {},
    onApplyProfile: (IemProfile) -> Unit,
    onUpdateBand: (Int, Float?, Float?, Float?, Boolean?) -> Unit,
    onUpdateDspUtilities: (Float?, Boolean?, Float?, Float?, Boolean?, Boolean?) -> Unit,
    onToggleDspBypass: () -> Unit,
    onSaveCustomProfile: (String, String?) -> Unit,
    onImportAutoEq: (String, String, String?) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onSetSpeedPitch: (Float, Float) -> Unit,
    onSetCrossfadeSec: (Int) -> Unit
) {
    val track = playbackState.currentTrack ?: return

    var showLyrics by remember { mutableStateOf(false) }
    var showDspSheet by remember { mutableStateOf(false) }
    var showSpecsSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showOutputDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }

    val artworkScale by animateFloatAsState(
        targetValue = if (playbackState.isPlaying) 1.0f else 0.91f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow),
        label = "artScale"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        DynamicMeshBackground(
            primaryColor = paletteColors.primary,
            secondaryColor = paletteColors.secondary,
            tertiaryColor = paletteColors.tertiary,
            isPlaying = playbackState.isPlaying,
            enabled = appearancePrefs.dynamicArtworkTheme
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: Collapse + USB-C DAC Chip + More Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onCollapse) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Collapse",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }

                UsbDacStatusChip(
                    device = connectedDevice,
                    onClick = { showOutputDialog = true },
                    modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)
                )

                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Rounded.MoreHoriz, contentDescription = "Options", tint = Color.White)
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        containerColor = Color(0xFF1A1A26)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Add to Playlist", color = Color.White) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, tint = VelvetColors.GoldAccent) },
                            onClick = { showMenu = false; onAddToPlaylist(track) }
                        )
                        if (track.sourceType == AudioSourceType.YOUTUBE_MUSIC) {
                            DropdownMenuItem(
                                text = { Text("Start Personalized Radio", color = Color.White) },
                                leadingIcon = { Icon(Icons.Rounded.Radio, null, tint = VelvetColors.Indigo) },
                                onClick = { showMenu = false; onStartRadio(track) }
                            )
                            if (!track.isDownloaded) {
                                DropdownMenuItem(
                                    text = { Text("Download Offline", color = Color.White) },
                                    leadingIcon = { Icon(Icons.Rounded.Download, null, tint = VelvetColors.LosslessEmerald) },
                                    onClick = { showMenu = false; onDownloadTrack(track) }
                                )
                            }
                        }
                        DropdownMenuItem(
                            text = { Text("Sleep Timer", color = Color.White) },
                            leadingIcon = { Icon(Icons.Rounded.Bedtime, null, tint = Color.White) },
                            onClick = { showMenu = false; showSleepDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Speed, Pitch & AutoMix", color = Color.White) },
                            leadingIcon = { Icon(Icons.Rounded.Speed, null, tint = Color.White) },
                            onClick = { showMenu = false; showSpeedDialog = true }
                        )
                    }
                }
            }

            // Main center area: Artwork or Kinetic Glowing Lyrics
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = showLyrics,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "centerMode"
                ) { lyricsMode ->
                    if (lyricsMode) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Compact track header when viewing lyrics
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.1f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!track.artworkUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = track.artworkUrl,
                                            contentDescription = track.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.matchParentSize()
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Album, null, tint = Color.White)
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(track.artist, color = VelvetColors.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                AudioQualityBadge(spec = track.audioSpec, compact = true, onClick = { showSpecsSheet = true })
                            }

                            KineticLyricsView(
                                lyrics = lyrics,
                                isLoading = lyricsLoading,
                                positionMs = playbackState.positionMs,
                                isPlaying = playbackState.isPlaying,
                                glowColor = paletteColors.primary,
                                showTranslation = playbackPrefs.showLyricsTranslation,
                                wordGlowEnabled = playbackPrefs.wordGlowLyrics,
                                blurEnabled = playbackPrefs.lyricsBlurEnabled,
                                interludeDotsEnabled = playbackPrefs.lyricsInterludeDots,
                                onToggleTranslation = onToggleTranslation,
                                onSeekTo = onSeekTo,
                                onRefreshLyrics = onRefreshLyrics,
                                syncOffsetMs = lyricsSyncOffsetMs,
                                onAdjustSyncOffset = onAdjustLyricsOffset,
                                onResetSyncOffset = onResetLyricsOffset,
                                providerOptions = lyricsProviderOptions,
                                selectedProviderOverride = selectedLyricsProvider,
                                onOpenProviderPicker = onOpenLyricsProviderPicker,
                                onSelectProvider = onSelectLyricsProvider,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.84f)
                                    .aspectRatio(1f)
                                    .graphicsLayer {
                                        scaleX = artworkScale
                                        scaleY = artworkScale
                                    }
                                    .shadow(
                                        elevation = 28.dp,
                                        shape = RoundedCornerShape(26.dp),
                                        ambientColor = paletteColors.primary,
                                        spotColor = paletteColors.primary
                                    )
                                    .clip(RoundedCornerShape(26.dp))
                                    .background(Color.White.copy(alpha = 0.08f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!track.artworkUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = track.artworkUrl,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.matchParentSize()
                                    )
                                } else {
                                    Icon(Icons.Rounded.Album, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(96.dp))
                                }
                            }

                            Spacer(modifier = Modifier.height(22.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        text = track.title,
                                        color = Color.White,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = track.artist,
                                        color = VelvetColors.TextSecondary,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { onToggleLike(track) }) {
                                    Icon(
                                        imageVector = if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "Like",
                                        tint = if (track.isLiked) VelvetColors.Magenta else Color.White,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AudioQualityBadge(
                                    spec = track.audioSpec,
                                    onClick = { showSpecsSheet = true }
                                )
                                Surface(
                                    onClick = onToggleDspBypass,
                                    shape = RoundedCornerShape(50),
                                    color = if (dspSettings.bypassAllDsp) Color.White.copy(alpha = 0.1f) else VelvetColors.Indigo.copy(alpha = 0.35f)
                                ) {
                                    Text(
                                        text = if (dspSettings.bypassAllDsp) "EQ Off (A/B)" else "PEQ: ${dspSettings.activeProfileName}",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Scrubber + Transport Controls
            val duration = playbackState.durationMs.coerceAtLeast(1L)
            val currentPos = if (isScrubbing) (scrubValue * duration).toLong() else playbackState.positionMs
            val sliderFraction = (currentPos.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

            Slider(
                value = sliderFraction,
                onValueChange = {
                    isScrubbing = true
                    scrubValue = it
                },
                onValueChangeFinished = {
                    onSeekTo((scrubValue * duration).toLong())
                    isScrubbing = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatTimeMs(currentPos), color = VelvetColors.TextSecondary, fontSize = 11.sp)
                if (playbackState.sleepTimerRemainingMs != null) {
                    Text(
                        "Sleep ${formatTimeMs(playbackState.sleepTimerRemainingMs)}",
                        color = VelvetColors.GoldAccent,
                        fontSize = 11.sp
                    )
                }
                Text(formatTimeMs(duration), color = VelvetColors.TextSecondary, fontSize = 11.sp)
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (playbackState.shuffleEnabled) VelvetColors.Magenta else VelvetColors.TextSecondary
                    )
                }
                IconButton(onClick = onSkipPrevious, modifier = Modifier.size(50.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                Surface(
                    onClick = onPlayPause,
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier.size(66.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(color = VelvetColors.Obsidian, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = VelvetColors.Obsidian,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = onSkipNext, modifier = Modifier.size(50.dp)) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = onCycleRepeat) {
                    Icon(
                        imageVector = if (playbackState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Repeat",
                        tint = if (playbackState.repeatMode != Player.REPEAT_MODE_OFF) VelvetColors.Magenta else VelvetColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Bottom Liquid-Glass Utility Pill Bar
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { showLyrics = !showLyrics }) {
                        Icon(
                            Icons.Rounded.Lyrics,
                            contentDescription = "Lyrics",
                            tint = if (showLyrics) VelvetColors.Magenta else Color.White.copy(alpha = 0.8f)
                        )
                    }
                    IconButton(onClick = { showDspSheet = true }) {
                        Icon(
                            Icons.Rounded.Equalizer,
                            contentDescription = "PEQ & DSP",
                            tint = if (!dspSettings.bypassAllDsp) VelvetColors.GoldAccent else Color.White.copy(alpha = 0.8f)
                        )
                    }
                    IconButton(onClick = { showSpecsSheet = true }) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "Audio Specs",
                            tint = Color.White.copy(alpha = 0.8f)
                        )
                    }
                    IconButton(onClick = onOpenListenTogether) {
                        Icon(
                            Icons.Rounded.Groups,
                            contentDescription = "Listen Together",
                            tint = if (listenTogetherState.isConnected) VelvetColors.LosslessEmerald else Color.White.copy(alpha = 0.8f)
                        )
                    }
                    IconButton(onClick = { showQueueSheet = true }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Queue",
                            tint = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
    }

    if (showDspSheet) {
        ModalBottomSheet(
            onDismissRequest = { showDspSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF12121B)
        ) {
            DspSuiteContent(
                dspSettings = dspSettings,
                profiles = iemProfiles,
                connectedDevice = connectedDevice,
                onApplyProfile = onApplyProfile,
                onUpdateBand = onUpdateBand,
                onUpdateUtilities = onUpdateDspUtilities,
                onToggleBypass = onToggleDspBypass,
                onSaveCustomProfile = onSaveCustomProfile,
                onImportAutoEq = onImportAutoEq,
                onDeleteProfile = onDeleteProfile
            )
        }
    }

    if (showSpecsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSpecsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF12121B)
        ) {
            AudioSpecsSheetContent(
                track = track,
                device = connectedDevice,
                dspSettings = dspSettings,
                onToggleBitPerfect = { enabled ->
                    onUpdateDspUtilities(null, null, null, null, enabled, null)
                }
            )
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF12121B)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Up Next (${playbackState.queue.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    itemsIndexed(playbackState.queue) { idx, qTrack ->
                        val isCurr = idx == playbackState.currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurr) VelvetColors.Magenta.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable {
                                    onPlayQueueIndex(idx)
                                    showQueueSheet = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    qTrack.title,
                                    color = if (isCurr) VelvetColors.Magenta else Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${qTrack.artist} • ${qTrack.audioSpec.shortBadge()}",
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showOutputDialog) {
        AlertDialog(
            onDismissRequest = { showOutputDialog = false },
            title = { Text("Audio Output Devices") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableOutputs.forEach { dev ->
                        val isCurrent = dev.id == connectedDevice.id
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            tint = if (isCurrent) VelvetColors.Indigo.copy(alpha = 0.35f) else VelvetColors.GlassSurface
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("${dev.name} (${dev.typeLabel})", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(
                                    "Max ${dev.supportedBitDepths.maxOrNull() ?: 16}-bit / ${dev.supportedSampleRates.maxOrNull()?.div(1000) ?: 48} kHz",
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOutputDialog = false }) { Text("Close") }
            }
        )
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = { Text("Sleep Timer") },
            text = {
                Column {
                    listOf(0 to "Off", 15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "60 minutes", 90 to "90 minutes").forEach { (mins, label) ->
                        TextButton(
                            onClick = {
                                onStartSleepTimer(mins)
                                showSleepDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label, color = Color.White)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSpeedDialog) {
        var speed by remember { mutableFloatStateOf(playbackPrefs.playbackSpeed) }
        var pitch by remember { mutableFloatStateOf(playbackPrefs.playbackPitch) }
        var crossfade by remember { mutableFloatStateOf(playbackPrefs.crossfadeDurationSec.toFloat()) }
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text("Speed, Pitch & AutoMix") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(String.format(Locale.US, "Playback Speed: %.2fx", speed))
                    Slider(value = speed, onValueChange = { speed = it; onSetSpeedPitch(speed, pitch) }, valueRange = 0.5f..2.0f)

                    Text(String.format(Locale.US, "Pitch: %.2fx", pitch))
                    Slider(value = pitch, onValueChange = { pitch = it; onSetSpeedPitch(speed, pitch) }, valueRange = 0.5f..2.0f)

                    Text("AutoMix / DJ Crossfade: ${crossfade.toInt()}s")
                    Slider(value = crossfade, onValueChange = { crossfade = it; onSetCrossfadeSec(it.toInt()) }, valueRange = 0f..12f)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    speed = 1f; pitch = 1f; onSetSpeedPitch(1f, 1f)
                }) { Text("Reset Speed") }
                TextButton(onClick = { showSpeedDialog = false }) { Text("Done") }
            }
        )
    }
}
