package com.velvetaudio.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.velvetaudio.app.domain.model.AudioSourceType
import com.velvetaudio.app.domain.model.AudioSpec
import com.velvetaudio.app.domain.model.ConnectedAudioDevice
import com.velvetaudio.app.domain.model.MusicCollection
import com.velvetaudio.app.domain.model.Track
import com.velvetaudio.app.ui.theme.LiquidGlassSurface
import com.velvetaudio.app.ui.theme.VelvetColors

@Composable
fun AudioQualityBadge(
    spec: AudioSpec,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isLossless = spec.sourceType == AudioSourceType.LOCAL && spec.isLossless
    val bgColor = if (isLossless) VelvetColors.LosslessEmerald.copy(alpha = 0.18f)
    else Color.White.copy(alpha = 0.12f)
    val contentColor = if (isLossless) VelvetColors.LosslessEmerald else VelvetColors.GoldAccent

    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = RoundedCornerShape(50),
        color = bgColor,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (compact) spec.shortBadge() else spec.displayBadge(),
                color = contentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun UsbDacStatusChip(
    device: ConnectedAudioDevice,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when {
        device.isUsbDac -> Icons.Rounded.Usb
        device.isWiredIem -> Icons.Rounded.Headphones
        else -> Icons.Rounded.Headphones
    }
    val tint = if (device.bitPerfectActive) VelvetColors.LosslessEmerald
    else if (device.isUsbDac) VelvetColors.GoldAccent
    else VelvetColors.TextPrimary

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.11f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Text(
                text = buildString {
                    append(device.name)
                    if (device.isUsbDac || device.isWiredIem) {
                        append(" • ${device.activeBitDepth}b/${AudioSpec.formatSampleRate(device.activeSampleRateHz)}")
                    }
                    if (device.bitPerfectActive) append(" • Bit-Perfect")
                },
                color = tint,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TrackRowItem(
    track: Track,
    isActive: Boolean,
    downloadProgress: Float?,
    onPlay: () -> Unit,
    onToggleLike: () -> Unit,
    onDownload: () -> Unit,
    onAddToQueue: () -> Unit,
    onStartRadio: () -> Unit,
    onAddToPlaylist: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isActive) VelvetColors.Magenta.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onPlay)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(10.dp))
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
                Icon(Icons.Rounded.Album, contentDescription = null, tint = VelvetColors.TextSecondary)
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isActive) VelvetColors.Magenta else VelvetColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = track.artist,
                    color = VelvetColors.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.sourceType == AudioSourceType.LOCAL && track.audioSpec.isLossless) {
                    Text(
                        text = "• ${track.audioSpec.shortBadge()}",
                        color = VelvetColors.LosslessEmerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (downloadProgress != null) {
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { downloadProgress },
                    modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                    color = VelvetColors.Magenta
                )
            }
        }

        if (track.isDownloaded && track.sourceType == AudioSourceType.YOUTUBE_MUSIC) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = "Downloaded",
                tint = VelvetColors.LosslessEmerald,
                modifier = Modifier.size(16.dp).padding(end = 2.dp)
            )
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = VelvetColors.TextSecondary)
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = Color(0xFF1A1A26)
            ) {
                DropdownMenuItem(
                    text = { Text(if (track.isLiked) "Remove Like" else "Like Song", color = Color.White) },
                    leadingIcon = {
                        Icon(
                            if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = VelvetColors.Magenta
                        )
                    },
                    onClick = { menuExpanded = false; onToggleLike() }
                )
                DropdownMenuItem(
                    text = { Text("Add to Queue", color = Color.White) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = Color.White) },
                    onClick = { menuExpanded = false; onAddToQueue() }
                )
                DropdownMenuItem(
                    text = { Text("Add to Playlist", color = Color.White) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = VelvetColors.GoldAccent) },
                    onClick = { menuExpanded = false; onAddToPlaylist() }
                )
                if (track.sourceType == AudioSourceType.YOUTUBE_MUSIC) {
                    DropdownMenuItem(
                        text = { Text("Start Personalized Radio", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.Radio, contentDescription = null, tint = VelvetColors.Indigo) },
                        onClick = { menuExpanded = false; onStartRadio() }
                    )
                    if (!track.isDownloaded) {
                        DropdownMenuItem(
                            text = { Text("Download Offline", color = Color.White) },
                            leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null, tint = VelvetColors.LosslessEmerald) },
                            onClick = { menuExpanded = false; onDownload() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CollectionCard(
    collection: MusicCollection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(148.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(140.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(VelvetColors.Indigo.copy(alpha = 0.4f), VelvetColors.Magenta.copy(alpha = 0.3f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!collection.artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = collection.artworkUrl,
                    contentDescription = collection.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                Icon(Icons.Rounded.Album, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(44.dp))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = collection.title,
            color = VelvetColors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (collection.subtitle.isNotBlank()) {
            Text(
                text = collection.subtitle,
                color = VelvetColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MiniPlayerBar(
    track: Track,
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    accentColor: Color,
    onClick: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        tint = accentColor.copy(alpha = 0.20f)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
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
                        Icon(Icons.Rounded.Album, contentDescription = null, tint = Color.White)
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = VelvetColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = track.artist,
                            color = VelvetColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text(
                            text = "• ${track.audioSpec.shortBadge()}",
                            color = if (track.audioSpec.isLossless) VelvetColors.LosslessEmerald else VelvetColors.GoldAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp).padding(2.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    IconButton(onClick = onPlayPause) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White
                        )
                    }
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White)
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = VelvetColors.Magenta,
                trackColor = Color.White.copy(alpha = 0.1f)
            )
        }
    }
}

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
