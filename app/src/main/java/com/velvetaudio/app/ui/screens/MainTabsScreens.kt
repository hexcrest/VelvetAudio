package com.velvetaudio.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.velvetaudio.app.data.local.AuthState
import com.velvetaudio.app.data.local.db.PlaylistEntity
import com.velvetaudio.app.data.remote.innertube.YouTubeLibraryBundle
import com.velvetaudio.app.data.remote.innertube.YouTubeMusicRepository.SearchFilter
import com.velvetaudio.app.data.repository.AppUpdateState
import com.velvetaudio.app.data.repository.TasteRecommendationsState
import com.velvetaudio.app.domain.model.CollectionDetail
import com.velvetaudio.app.domain.model.ConnectedAudioDevice
import com.velvetaudio.app.domain.model.HomeCardItem
import com.velvetaudio.app.domain.model.HomeSection
import com.velvetaudio.app.domain.model.MusicCollection
import com.velvetaudio.app.domain.model.Track
import com.velvetaudio.app.social.ListenTogetherUiState
import com.velvetaudio.app.ui.components.CollectionCard
import com.velvetaudio.app.ui.components.TrackRowItem
import com.velvetaudio.app.ui.components.UsbDacStatusChip
import com.velvetaudio.app.ui.theme.LiquidGlassCard
import com.velvetaudio.app.ui.theme.LiquidGlassSurface
import com.velvetaudio.app.ui.theme.LocalCanvasColor
import com.velvetaudio.app.ui.theme.VelvetColors
import com.velvetaudio.app.ui.viewmodel.ExploreUiState
import com.velvetaudio.app.ui.viewmodel.SearchUiState

@Composable
fun HomeScreen(
    sections: List<HomeSection>,
    recentlyPlayed: List<Track>,
    tasteRecommendations: TasteRecommendationsState,
    appUpdateState: AppUpdateState = AppUpdateState(),
    isLoading: Boolean,
    activeTrackId: String?,
    connectedDevice: ConnectedAudioDevice,
    authState: AuthState,
    listenTogetherState: ListenTogetherUiState,
    downloadProgress: Map<String, Float>,
    onRefresh: () -> Unit,
    onRefreshTaste: () -> Unit,
    onUpdateAppNow: () -> Unit = {},
    onDismissUpdateBanner: () -> Unit = {},
    onPlayTrack: (Track) -> Unit,
    onPlayQueue: (List<Track>, Int) -> Unit,
    onOpenCollection: (MusicCollection) -> Unit,
    onToggleLike: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onStartRadio: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onOpenDsp: () -> Unit,
    onOpenListenTogether: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLogin: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 170.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "VelvetAudio",
                        color = VelvetColors.TextPrimary,
                        fontSize = 27.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (authState.isLoggedIn) authState.accountLabel else "Guest Mode • InnerTube + Hi-Res",
                        color = VelvetColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onOpenListenTogether,
                        shape = CircleShape,
                        color = if (listenTogetherState.isConnected) VelvetColors.LosslessEmerald.copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Groups,
                                contentDescription = "Listen Together",
                                tint = if (listenTogetherState.isConnected) VelvetColors.LosslessEmerald else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            if (listenTogetherState.isConnected) {
                                Text(
                                    listenTogetherState.roomCode,
                                    color = VelvetColors.LosslessEmerald,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    IconButton(onClick = onOpenDsp) {
                        Icon(Icons.Rounded.Equalizer, contentDescription = "DSP Suite", tint = VelvetColors.GoldAccent)
                    }
                    IconButton(onClick = onOpenLogin) {
                        Icon(
                            Icons.Rounded.AccountCircle,
                            contentDescription = "Account",
                            tint = if (authState.isLoggedIn) VelvetColors.LosslessEmerald else Color.White
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = Color.White)
                    }
                }
            }
        }

        if (appUpdateState.updateAvailable && !appUpdateState.bannerDismissed) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    shape = RoundedCornerShape(20.dp),
                    tint = VelvetColors.LosslessEmerald.copy(alpha = 0.16f)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    "Update Available • v${appUpdateState.latestVersion}",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = if (appUpdateState.statusMessage.isNotBlank()) appUpdateState.statusMessage
                                    else "New GitHub release ready to download & install",
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = onDismissUpdateBanner) {
                                    Text("Later", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                                }
                                Button(
                                    onClick = onUpdateAppNow,
                                    enabled = !appUpdateState.isDownloading,
                                    colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.LosslessEmerald)
                                ) {
                                    Text(
                                        when {
                                            appUpdateState.isDownloading -> "${(appUpdateState.downloadProgress * 100).toInt()}%"
                                            appUpdateState.downloadedApkPath != null -> "Install"
                                            else -> "Update"
                                        },
                                        color = Color.Black,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        if (appUpdateState.isDownloading) {
                            LinearProgressIndicator(
                                progress = { appUpdateState.downloadProgress },
                                color = VelvetColors.LosslessEmerald,
                                trackColor = Color.White.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        if (!authState.isLoggedIn) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    shape = RoundedCornerShape(20.dp),
                    tint = VelvetColors.Magenta.copy(alpha = 0.16f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Sync Your YouTube Music", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Load all your YT playlists, liked songs, albums & history", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                        }
                        Button(
                            onClick = onOpenLogin,
                            colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta)
                        ) {
                            Text("Sign In", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (connectedDevice.isUsbDac || connectedDevice.isWiredIem) {
            item {
                UsbDacStatusChip(
                    device = connectedDevice,
                    onClick = onOpenDsp,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }

        if (tasteRecommendations.tracks.isNotEmpty() || tasteRecommendations.isLoading) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    shape = RoundedCornerShape(22.dp),
                    tint = VelvetColors.Indigo.copy(alpha = 0.2f)
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = VelvetColors.GoldAccent, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "For You • Velvet Taste",
                                        color = VelvetColors.TextPrimary,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Text(
                                    text = tasteRecommendations.tasteSummary,
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (tasteRecommendations.tracks.isNotEmpty()) {
                                    Surface(
                                        onClick = { onPlayQueue(tasteRecommendations.tracks, 0) },
                                        shape = CircleShape,
                                        color = VelvetColors.Magenta
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text("Mix", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                IconButton(onClick = onRefreshTaste, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Taste Mix", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        if (tasteRecommendations.tracks.isNotEmpty()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(
                                    items = tasteRecommendations.tracks,
                                    key = { idx, t -> "taste_${idx}_${t.id}" }
                                ) { idx, track ->
                                    LiquidGlassCard(
                                        onClick = { onPlayQueue(tasteRecommendations.tracks, idx) },
                                        modifier = Modifier.width(154.dp),
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(124.dp)
                                                    .clip(RoundedCornerShape(12.dp))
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
                                                    Icon(Icons.Rounded.Album, null, tint = Color.White)
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(track.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(track.artist, color = VelvetColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        } else if (tasteRecommendations.isLoading) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = VelvetColors.GoldAccent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }

        if (recentlyPlayed.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Recently Played",
                        color = VelvetColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(recentlyPlayed.take(15)) { idx, track ->
                            LiquidGlassCard(
                                onClick = { onPlayQueue(recentlyPlayed, idx) },
                                modifier = Modifier.width(156.dp),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(126.dp)
                                            .clip(RoundedCornerShape(12.dp))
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
                                            Icon(Icons.Rounded.Album, null, tint = Color.White)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(track.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(track.artist, color = VelvetColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isLoading && sections.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = VelvetColors.Magenta)
                }
            }
        } else if (sections.isEmpty()) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("YouTube Music Feed Unavailable", color = Color.White, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Check internet connection or browse your Local Hi-Res & Downloaded library.",
                            color = VelvetColors.TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry Feed")
                        }
                    }
                }
            }
        } else {
            items(sections) { section ->
                HomeSectionBlock(
                    section = section,
                    activeTrackId = activeTrackId,
                    downloadProgress = downloadProgress,
                    onPlayTrack = onPlayTrack,
                    onOpenCollection = onOpenCollection,
                    onToggleLike = onToggleLike,
                    onDownload = onDownload,
                    onAddToQueue = onAddToQueue,
                    onStartRadio = onStartRadio,
                    onAddToPlaylist = onAddToPlaylist
                )
            }
        }
    }
}

@Composable
private fun HomeSectionBlock(
    section: HomeSection,
    activeTrackId: String?,
    downloadProgress: Map<String, Float>,
    onPlayTrack: (Track) -> Unit,
    onOpenCollection: (MusicCollection) -> Unit,
    onToggleLike: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onStartRadio: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit
) {
    val songItems = section.items.filterIsInstance<HomeCardItem.SongItem>()
    val collectionItems = section.items.filterIsInstance<HomeCardItem.CollectionItem>()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = section.title,
            color = VelvetColors.TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp)
        )

        if (collectionItems.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(collectionItems) { item ->
                    CollectionCard(
                        collection = item.collection,
                        onClick = { onOpenCollection(item.collection) }
                    )
                }
            }
        }

        if (songItems.isNotEmpty()) {
            Column(modifier = Modifier.padding(horizontal = 8.dp)) {
                songItems.take(6).forEach { song ->
                    TrackRowItem(
                        track = song.track,
                        isActive = song.track.id == activeTrackId,
                        downloadProgress = downloadProgress[song.track.id],
                        onPlay = { onPlayTrack(song.track) },
                        onToggleLike = { onToggleLike(song.track) },
                        onDownload = { onDownload(song.track) },
                        onAddToQueue = { onAddToQueue(song.track) },
                        onStartRadio = { onStartRadio(song.track) },
                        onAddToPlaylist = { onAddToPlaylist(song.track) }
                    )
                }
            }
        }
    }
}

@Composable
fun ExploreScreen(
    state: ExploreUiState,
    activeTrackId: String?,
    downloadProgress: Map<String, Float>,
    onRefresh: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onOpenCollection: (MusicCollection) -> Unit,
    onToggleLike: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onStartRadio: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("New Releases", "Charts", "Moods & Genres")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 170.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Explore", color = VelvetColors.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = Color.White)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VelvetColors.Magenta,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        val currentSections = when (selectedTab) {
            0 -> state.newReleases
            1 -> state.charts
            else -> state.moodsAndGenres
        }

        if (state.isLoading && currentSections.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = VelvetColors.Magenta)
                }
            }
        } else if (selectedTab == 2) {
            items(currentSections) { section ->
                Column(modifier = Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(section.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    val collections = section.items.filterIsInstance<HomeCardItem.CollectionItem>()
                    collections.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { item ->
                                LiquidGlassCard(
                                    onClick = { onOpenCollection(item.collection) },
                                    modifier = Modifier.weight(1f).height(64.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(VelvetColors.Indigo.copy(alpha = 0.25f), VelvetColors.Magenta.copy(alpha = 0.15f))
                                                )
                                            )
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = item.title,
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            items(currentSections) { section ->
                HomeSectionBlock(
                    section = section,
                    activeTrackId = activeTrackId,
                    downloadProgress = downloadProgress,
                    onPlayTrack = onPlayTrack,
                    onOpenCollection = onOpenCollection,
                    onToggleLike = onToggleLike,
                    onDownload = onDownload,
                    onAddToQueue = onAddToQueue,
                    onStartRadio = onStartRadio,
                    onAddToPlaylist = onAddToPlaylist
                )
            }
        }
    }
}

@Composable
fun LibraryScreen(
    authState: AuthState,
    ytLibrary: YouTubeLibraryBundle,
    ytLibrarySyncing: Boolean,
    likedTracks: List<Track>,
    localTracks: List<Track>,
    downloadedTracks: List<Track>,
    recentlyPlayed: List<Track>,
    playlists: List<PlaylistEntity>,
    activeTrackId: String?,
    downloadProgress: Map<String, Float>,
    onSyncYtLibrary: () -> Unit,
    onOpenLogin: () -> Unit,
    onScanLocal: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onPlayQueue: (List<Track>, Int) -> Unit,
    onToggleLike: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onStartRadio: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onOpenLocalPlaylist: (PlaylistEntity) -> Unit,
    onOpenYtCollection: (MusicCollection) -> Unit
) {
    val context = LocalContext.current
    var selectedSection by remember { mutableIntStateOf(0) }
    val sections = listOf("YouTube Music", "Playlists", "Songs", "Local Hi-Res", "Downloads", "Albums", "Artists", "History")
    var showCreatePlaylist by remember { mutableStateOf(false) }

    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onScanLocal()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 170.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Library", color = VelvetColors.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Row {
                    if (authState.isLoggedIn) {
                        IconButton(onClick = onSyncYtLibrary) {
                            if (ytLibrarySyncing) {
                                CircularProgressIndicator(color = VelvetColors.LosslessEmerald, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                            } else {
                                Icon(Icons.Rounded.Sync, contentDescription = "Sync YouTube Music", tint = VelvetColors.LosslessEmerald)
                            }
                        }
                    }
                    IconButton(onClick = { showCreatePlaylist = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "New Playlist", tint = VelvetColors.GoldAccent)
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                sections.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = selectedSection == idx,
                        onClick = { selectedSection = idx },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = VelvetColors.Indigo,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        when (selectedSection) {
            0 -> { // Full YouTube Music Library
                if (!authState.isLoggedIn) {
                    item {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            shape = RoundedCornerShape(18.dp),
                            tint = VelvetColors.Magenta.copy(alpha = 0.16f)
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Connect Your YouTube Music Account", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(
                                    "Sign in to load all your YouTube Music playlists, Liked Music, saved albums, subscribed artists, and YT listening history.",
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 13.sp
                                )
                                Button(
                                    onClick = onOpenLogin,
                                    colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta)
                                ) {
                                    Text("Sign in to YouTube Music")
                                }
                            }
                        }
                    }
                } else {
                    if (ytLibrary.playlists.isNotEmpty()) {
                        item {
                            Text("YT Music Playlists (${ytLibrary.playlists.size})", color = VelvetColors.GoldAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(ytLibrary.playlists) { col ->
                                    CollectionCard(collection = col, onClick = { onOpenYtCollection(col) })
                                }
                            }
                        }
                    }
                    if (ytLibrary.savedAlbums.isNotEmpty()) {
                        item {
                            Text("Saved YT Albums (${ytLibrary.savedAlbums.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(ytLibrary.savedAlbums) { col ->
                                    CollectionCard(collection = col, onClick = { onOpenYtCollection(col) })
                                }
                            }
                        }
                    }
                    if (ytLibrary.subscribedArtists.isNotEmpty()) {
                        item {
                            Text("Subscribed Artists (${ytLibrary.subscribedArtists.size})", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(ytLibrary.subscribedArtists) { col ->
                                    CollectionCard(collection = col, onClick = { onOpenYtCollection(col) })
                                }
                            }
                        }
                    }
                    if (ytLibrary.likedSongs.isNotEmpty()) {
                        item {
                            Text("YT Liked Music (${ytLibrary.likedSongs.size})", color = VelvetColors.Magenta, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                        }
                        itemsIndexed(ytLibrary.likedSongs, key = { idx, t -> "ytlike_${t.id}_$idx" }) { idx, track ->
                            TrackRowItem(
                                track = track,
                                isActive = track.id == activeTrackId,
                                downloadProgress = downloadProgress[track.id],
                                onPlay = { onPlayQueue(ytLibrary.likedSongs, idx) },
                                onToggleLike = { onToggleLike(track) },
                                onDownload = { onDownload(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onStartRadio = { onStartRadio(track) },
                                onAddToPlaylist = { onAddToPlaylist(track) }
                            )
                        }
                    }
                }
            }

            1 -> { // Playlists (Local + YT)
                items(playlists, key = { it.id }) { pl ->
                    LiquidGlassCard(
                        onClick = { onOpenLocalPlaylist(pl) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pl.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(pl.description.ifBlank { "Local Playlist" }, color = VelvetColors.TextSecondary, fontSize = 12.sp)
                            }
                            IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = VelvetColors.TextSecondary)
                            }
                        }
                    }
                }
                if (ytLibrary.playlists.isNotEmpty()) {
                    item {
                        Text(
                            "YouTube Music Playlists",
                            color = VelvetColors.GoldAccent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                    }
                    items(ytLibrary.playlists, key = { "ytpl_${it.id}" }) { col ->
                        LiquidGlassCard(
                            onClick = { onOpenYtCollection(col) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(col.title, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(col.subtitle, color = VelvetColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            2 -> { // Songs (Liked + YT Likes)
                val allSongs = (likedTracks + ytLibrary.likedSongs).distinctBy { it.id }
                itemsIndexed(allSongs, key = { _, t -> t.id }) { idx, track ->
                    TrackRowItem(
                        track = track,
                        isActive = track.id == activeTrackId,
                        downloadProgress = downloadProgress[track.id],
                        onPlay = { onPlayQueue(allSongs, idx) },
                        onToggleLike = { onToggleLike(track) },
                        onDownload = { onDownload(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onStartRadio = { onStartRadio(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) }
                    )
                }
            }

            3 -> { // Local Hi-Res
                item {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Local Hi-Res Scanner", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    "FLAC, ALAC, WAV, AIFF, MP3, M4A • ${localTracks.count { it.audioSpec.isLossless }} lossless",
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Button(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
                                    if (granted) onScanLocal() else permissionLauncher.launch(permission)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta)
                            ) {
                                Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan", fontSize = 12.sp)
                            }
                        }
                    }
                }
                if (localTracks.isNotEmpty()) {
                    item {
                        Row(modifier = Modifier.padding(horizontal = 20.dp)) {
                            Button(
                                onClick = { onPlayQueue(localTracks + likedTracks, 0) },
                                colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.LosslessEmerald.copy(alpha = 0.22f))
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = VelvetColors.LosslessEmerald)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Play Hi-Res + Liked Mixed Queue", color = VelvetColors.LosslessEmerald, fontSize = 12.sp)
                            }
                        }
                    }
                }
                itemsIndexed(localTracks, key = { _, t -> t.id }) { idx, track ->
                    TrackRowItem(
                        track = track,
                        isActive = track.id == activeTrackId,
                        downloadProgress = null,
                        onPlay = { onPlayQueue(localTracks, idx) },
                        onToggleLike = { onToggleLike(track) },
                        onDownload = {},
                        onAddToQueue = { onAddToQueue(track) },
                        onStartRadio = {},
                        onAddToPlaylist = { onAddToPlaylist(track) }
                    )
                }
            }

            4 -> { // Downloads
                itemsIndexed(downloadedTracks, key = { _, t -> t.id }) { idx, track ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.weight(1f)) {
                            TrackRowItem(
                                track = track,
                                isActive = track.id == activeTrackId,
                                downloadProgress = downloadProgress[track.id],
                                onPlay = { onPlayQueue(downloadedTracks, idx) },
                                onToggleLike = { onToggleLike(track) },
                                onDownload = {},
                                onAddToQueue = { onAddToQueue(track) },
                                onStartRadio = { onStartRadio(track) },
                                onAddToPlaylist = { onAddToPlaylist(track) }
                            )
                        }
                        IconButton(onClick = { onDeleteDownload(track.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete download", tint = VelvetColors.TextSecondary)
                        }
                    }
                }
            }

            5 -> { // Albums
                if (ytLibrary.savedAlbums.isNotEmpty()) {
                    items(ytLibrary.savedAlbums, key = { "ytalb_${it.id}" }) { col ->
                        LiquidGlassCard(
                            onClick = { onOpenYtCollection(col) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(col.title, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text("YouTube Album", color = VelvetColors.GoldAccent, fontSize = 11.sp)
                            }
                        }
                    }
                }
                val albums = (localTracks + likedTracks + downloadedTracks)
                    .filter { it.album.isNotBlank() }
                    .groupBy { it.album }
                items(albums.entries.toList()) { (albumName, tracks) ->
                    LiquidGlassCard(
                        onClick = { onPlayQueue(tracks, 0) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(albumName, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${tracks.size} tracks", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }

            6 -> { // Artists
                if (ytLibrary.subscribedArtists.isNotEmpty()) {
                    items(ytLibrary.subscribedArtists, key = { "ytart_${it.id}" }) { col ->
                        LiquidGlassCard(
                            onClick = { onOpenYtCollection(col) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(col.title, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text("YouTube Artist", color = VelvetColors.Magenta, fontSize = 11.sp)
                            }
                        }
                    }
                }
                val artists = (localTracks + likedTracks + downloadedTracks).groupBy { it.artist }
                items(artists.entries.toList()) { (artistName, tracks) ->
                    LiquidGlassCard(
                        onClick = { onPlayQueue(tracks, 0) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(artistName, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${tracks.size} tracks", color = VelvetColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }

            else -> { // History (Local + YT History)
                val combined = (recentlyPlayed + ytLibrary.ytHistory).distinctBy { it.id }
                itemsIndexed(combined, key = { idx, t -> "hist_${t.id}_$idx" }) { idx, track ->
                    TrackRowItem(
                        track = track,
                        isActive = track.id == activeTrackId,
                        downloadProgress = downloadProgress[track.id],
                        onPlay = { onPlayQueue(combined, idx) },
                        onToggleLike = { onToggleLike(track) },
                        onDownload = { onDownload(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onStartRadio = { onStartRadio(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) }
                    )
                }
            }
        }
    }

    if (showCreatePlaylist) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
            title = { Text("Create Playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) onCreatePlaylist(name)
                    showCreatePlaylist = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreatePlaylist = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun SearchScreen(
    state: SearchUiState,
    activeTrackId: String?,
    downloadProgress: Map<String, Float>,
    onQueryChange: (String) -> Unit,
    onFilterChange: (SearchFilter) -> Unit,
    onSearchSubmit: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onOpenCollection: (MusicCollection) -> Unit,
    onToggleLike: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onStartRadio: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(top = 14.dp)) {
        Text(
            "Search",
            color = VelvetColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = { Text("Songs, albums, artists, playlists...", color = VelvetColors.TextSecondary) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = VelvetColors.Magenta) },
            trailingIcon = {
                if (state.query.isNotBlank()) {
                    IconButton(onClick = onSearchSubmit) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Search", tint = Color.White)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = VelvetColors.Magenta,
                unfocusedBorderColor = VelvetColors.GlassBorder,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedContainerColor = VelvetColors.GlassSurface,
                unfocusedContainerColor = VelvetColors.GlassSurface
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SearchFilter.entries.forEach { filter ->
                FilterChip(
                    selected = state.filter == filter,
                    onClick = { onFilterChange(filter) },
                    label = { Text(filter.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = VelvetColors.Magenta,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        if (state.isSearching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = VelvetColors.Magenta)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 170.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.results.songs.isNotEmpty()) {
                    item {
                        Text(
                            "Songs",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                    }
                    items(state.results.songs, key = { "song_${it.id}" }) { track ->
                        TrackRowItem(
                            track = track,
                            isActive = track.id == activeTrackId,
                            downloadProgress = downloadProgress[track.id],
                            onPlay = { onPlayTrack(track) },
                            onToggleLike = { onToggleLike(track) },
                            onDownload = { onDownload(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onStartRadio = { onStartRadio(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) }
                        )
                    }
                }

                if (state.results.albums.isNotEmpty()) {
                    item {
                        Text("Albums", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.results.albums, key = { "album_${it.id}" }) { col ->
                                CollectionCard(collection = col, onClick = { onOpenCollection(col) })
                            }
                        }
                    }
                }

                if (state.results.artists.isNotEmpty()) {
                    item {
                        Text("Artists", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.results.artists, key = { "artist_${it.id}" }) { col ->
                                CollectionCard(collection = col, onClick = { onOpenCollection(col) })
                            }
                        }
                    }
                }

                if (state.results.playlists.isNotEmpty()) {
                    item {
                        Text("Playlists", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp))
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.results.playlists, key = { "pl_${it.id}" }) { col ->
                                CollectionCard(collection = col, onClick = { onOpenCollection(col) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CollectionDetailScreen(
    detail: CollectionDetail,
    isLoading: Boolean,
    activeTrackId: String?,
    downloadProgress: Map<String, Float>,
    onBack: () -> Unit,
    onPlayQueue: (List<Track>, Int) -> Unit,
    onShuffleQueue: (List<Track>) -> Unit,
    onRemixQueue: (List<Track>) -> Unit,
    onOpenSubCollection: (MusicCollection) -> Unit,
    onToggleLike: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onStartRadio: (Track) -> Unit,
    onAddToPlaylist: (Track) -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = LocalCanvasColor.current) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 170.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Text(
                        text = detail.collection.title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(180.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.White.copy(alpha = 0.08f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!detail.collection.artworkUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = detail.collection.artworkUrl,
                                contentDescription = detail.collection.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        } else {
                            Icon(Icons.Rounded.Album, null, tint = Color.White, modifier = Modifier.size(64.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(detail.collection.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    if (detail.collection.subtitle.isNotBlank()) {
                        Text(detail.collection.subtitle, color = VelvetColors.TextSecondary, fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    if (detail.tracks.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onPlayQueue(detail.tracks, 0) },
                                colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Magenta),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Play", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Button(
                                onClick = { onShuffleQueue(detail.tracks) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.14f)),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Shuffle, null, tint = Color.White, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Shuffle", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Button(
                                onClick = { onRemixQueue(detail.tracks) },
                                colors = ButtonDefaults.buttonColors(containerColor = VelvetColors.Indigo.copy(alpha = 0.65f)),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = VelvetColors.GoldAccent, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Remix", color = VelvetColors.GoldAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            if (isLoading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = VelvetColors.Magenta)
                    }
                }
            } else {
                if (detail.subCollections.isNotEmpty()) {
                    item {
                        Text(
                            "Featured Collections",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(detail.subCollections) { sub ->
                                CollectionCard(collection = sub, onClick = { onOpenSubCollection(sub) })
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                itemsIndexed(detail.tracks, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                    TrackRowItem(
                        track = track,
                        isActive = track.id == activeTrackId,
                        downloadProgress = downloadProgress[track.id],
                        onPlay = { onPlayQueue(detail.tracks, idx) },
                        onToggleLike = { onToggleLike(track) },
                        onDownload = { onDownload(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onStartRadio = { onStartRadio(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) }
                    )
                }
            }
        }
    }
}
