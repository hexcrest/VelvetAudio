package com.velvetaudio.app.ui.components

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.app.data.lyrics.LyricsProviderOption
import com.velvetaudio.app.domain.model.LyricLine
import com.velvetaudio.app.domain.model.LyricWord
import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.ui.theme.VelvetColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KineticLyricsView(
    lyrics: LyricsResult?,
    isLoading: Boolean,
    positionMs: Long,
    isPlaying: Boolean,
    glowColor: Color,
    showTranslation: Boolean,
    wordGlowEnabled: Boolean = true,
    blurEnabled: Boolean = true,
    interludeDotsEnabled: Boolean = true,
    onToggleTranslation: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRefreshLyrics: () -> Unit,
    syncOffsetMs: Long = 0L,
    onAdjustSyncOffset: (Long) -> Unit = {},
    onResetSyncOffset: () -> Unit = {},
    providerOptions: List<LyricsProviderOption> = emptyList(),
    selectedProviderOverride: String? = null,
    onOpenProviderPicker: () -> Unit = {},
    onSelectProvider: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Keep screen awake ONLY while Lyrics Mode is active; restore previous flag immediately on exit.
    val hostView = LocalView.current
    DisposableEffect(hostView) {
        val prevKeepScreenOn = hostView.keepScreenOn
        hostView.keepScreenOn = true
        onDispose {
            hostView.keepScreenOn = prevKeepScreenOn
        }
    }

    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var manualScrollPauseUntil by remember { mutableLongStateOf(0L) }
    var isManualMode by remember { mutableStateOf(false) }
    var showProviderSheet by remember { mutableStateOf(false) }

    // Continuous 120Hz phase-locked playhead so word glow glides smoothly without 80ms step jitter
    var smoothPositionMs by remember { mutableLongStateOf(positionMs) }
    var anchorPosMs by remember { mutableLongStateOf(positionMs) }
    var anchorSystemMs by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var anchoredTrackId by remember { mutableStateOf(lyrics?.trackId) }

    LaunchedEffect(positionMs, isPlaying, lyrics?.trackId) {
        val now = SystemClock.uptimeMillis()
        val estimated = if (isPlaying) anchorPosMs + (now - anchorSystemMs) else anchorPosMs
        val drift = positionMs - estimated
        if (anchoredTrackId != lyrics?.trackId || !isPlaying || abs(drift) > 160L) {
            anchoredTrackId = lyrics?.trackId
            anchorPosMs = positionMs
            anchorSystemMs = now
            smoothPositionMs = positionMs
        } else {
            // Softly pull phase drift toward ExoPlayer's position without resetting frame clock
            anchorPosMs = estimated + (drift * 0.35f).toLong()
            anchorSystemMs = now
        }
    }

    LaunchedEffect(isPlaying, lyrics?.trackId) {
        if (!isPlaying) return@LaunchedEffect
        while (isActive) {
            withFrameMillis {
                val now = SystemClock.uptimeMillis()
                smoothPositionMs = (anchorPosMs + (now - anchorSystemMs)).coerceAtLeast(0L)
            }
        }
    }

    // Detect ONLY real user finger drags so programmatic auto-scroll never pauses itself!
    val userScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    manualScrollPauseUntil = System.currentTimeMillis() + 3000L
                    isManualMode = true
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(manualScrollPauseUntil) {
        if (manualScrollPauseUntil > 0L) {
            val wait = manualScrollPauseUntil - System.currentTimeMillis()
            if (wait > 0L) delay(wait)
            isManualMode = false
        }
    }

    val lines = lyrics?.lines.orEmpty()
    val effectivePos = (smoothPositionMs + syncOffsetMs).coerceAtLeast(0L)
    val activeIndex = remember(lines, effectivePos, lyrics?.isSynced) {
        if (lines.isEmpty() || lyrics?.isSynced != true) -1
        else lines.indexOfLast { effectivePos >= it.startTimeMs }
    }

    val introInterlude = interludeDotsEnabled &&
        lyrics?.isSynced == true &&
        lines.isNotEmpty() &&
        lines.first().startTimeMs > 4000L &&
        effectivePos < lines.first().startTimeMs

    // Spring-physics scroll positioning active line into the upper-middle focal area
    LaunchedEffect(activeIndex, isManualMode, introInterlude, lyrics?.trackId, lyrics?.isSynced) {
        if (!isManualMode && activeIndex >= 0 && lyrics?.isSynced == true) {
            val lazyIndex = activeIndex + if (introInterlude) 1 else 0
            val layoutInfo = listState.layoutInfo
            val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == lazyIndex }
            val viewportH = layoutInfo.viewportSize.height
            val focalY = if (viewportH > 0) (viewportH * 0.26f).toInt() else 220
            if (targetItem != null && viewportH > 0) {
                val delta = (targetItem.offset - focalY).toFloat()
                if (abs(delta) > 6f) {
                    listState.animateScrollBy(
                        value = delta,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow
                        )
                    )
                }
            } else {
                listState.animateScrollToItem(lazyIndex, scrollOffset = -focalY)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (isLoading && lyrics == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Searching synced lyrics...",
                    color = VelvetColors.TextSecondary,
                    fontSize = 14.sp
                )
            }
        } else if (lyrics == null || lines.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "No lyrics available",
                    color = VelvetColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Checked Local Cache, LRCLIB, NetEase, KuGou, YouTube Music, and Genius.",
                    color = VelvetColors.TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        onClick = onRefreshLyrics,
                        shape = CircleShape,
                        color = VelvetColors.GlassSurface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Retry Search", color = Color.White, fontSize = 13.sp)
                        }
                    }
                    Surface(
                        onClick = {
                            onOpenProviderPicker()
                            showProviderSheet = true
                        },
                        shape = CircleShape,
                        color = glowColor.copy(alpha = 0.35f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Choose Provider", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            val hasTranslations = remember(lines) { lines.any { !it.translation.isNullOrBlank() } }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 64.dp, bottom = 120.dp, start = 20.dp, end = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(userScrollConnection)
            ) {
                if (introInterlude) {
                    item(key = "intro_interlude") {
                        InterludeDotsRow(
                            startMs = 0L,
                            endMs = lines.first().startTimeMs,
                            positionMs = effectivePos,
                            glowColor = glowColor,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }

                itemsIndexed(
                    items = lines,
                    key = { index, line -> "${lyrics.trackId}_${index}_${line.startTimeMs}" }
                ) { index, line ->
                    val isActive = if (lyrics.isSynced) index == activeIndex else false
                    val distance = if (activeIndex >= 0 && lyrics.isSynced) abs(index - activeIndex) else 0

                    val targetAlpha = when {
                        !lyrics.isSynced -> 0.92f
                        isManualMode -> if (isActive) 1f else 0.72f
                        isActive -> 1f
                        distance == 1 -> 0.38f
                        distance == 2 -> 0.25f
                        else -> 0.16f
                    }
                    val animatedAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(260),
                        label = "lineAlpha"
                    )

                    val targetScale = if (isActive) 1.05f else 1.0f
                    val animatedScale by animateFloatAsState(
                        targetValue = targetScale,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        ),
                        label = "lineScale"
                    )

                    val targetBlurDp: Dp = when {
                        !blurEnabled || !lyrics.isSynced || isManualMode || isActive -> 0.dp
                        distance == 1 -> 1.8.dp
                        distance == 2 -> 3.2.dp
                        else -> 5.5.dp
                    }
                    val animatedBlur by animateDpAsState(
                        targetValue = targetBlurDp,
                        animationSpec = tween(260),
                        label = "lineBlur"
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = animatedScale
                                scaleY = animatedScale
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .then(
                                if (Build.VERSION.SDK_INT >= 31 && animatedBlur > 0.2.dp) {
                                    Modifier.blur(animatedBlur)
                                } else {
                                    Modifier
                                }
                            )
                            .alpha(animatedAlpha)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isActive) glowColor.copy(alpha = 0.14f) else Color.Transparent
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (lyrics.isSynced) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    manualScrollPauseUntil = 0L
                                    isManualMode = false
                                    onSeekTo(line.startTimeMs)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        if (isActive && lyrics.isSynced) {
                            if (wordGlowEnabled) {
                                ActiveGlowingLyricLine(
                                    line = line,
                                    positionMs = effectivePos,
                                    glowColor = glowColor
                                )
                            } else {
                                Text(
                                    text = line.text,
                                    color = Color.White,
                                    fontSize = 26.sp,
                                    lineHeight = 34.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        } else {
                            Text(
                                text = line.text,
                                color = Color.White,
                                fontSize = if (lyrics.isSynced) 23.sp else 19.sp,
                                lineHeight = if (lyrics.isSynced) 31.sp else 27.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (showTranslation && !line.translation.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = line.translation,
                                color = VelvetColors.TextSecondary,
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Interlude dots after this line only after vocals finish AND gap to next vocal > 4 seconds
                    val nextLine = lines.getOrNull(index + 1)
                    if (interludeDotsEnabled && lyrics.isSynced && nextLine != null) {
                        val gapStart = if (line.words.isNotEmpty()) {
                            line.words.last().endTimeMs
                        } else {
                            synthesizeWordTimings(line).lastOrNull()?.endTimeMs ?: line.endTimeMs
                        }
                        val gapDuration = nextLine.startTimeMs - gapStart
                        val inGap = gapDuration > 4000L && effectivePos in gapStart until nextLine.startTimeMs
                        AnimatedVisibility(
                            visible = inGap,
                            enter = fadeIn(tween(260)),
                            exit = fadeOut(tween(260))
                        ) {
                            InterludeDotsRow(
                                startMs = gapStart,
                                endMs = nextLine.startTimeMs,
                                positionMs = effectivePos,
                                glowColor = glowColor,
                                modifier = Modifier.padding(top = 12.dp, start = 10.dp)
                            )
                        }
                    }
                }
            }

            // Subtle bottom source badge + translation toggle
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp, start = 20.dp, end = 20.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = {
                        onOpenProviderPicker()
                        showProviderSheet = true
                    },
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        Text(
                            text = buildString {
                                append("Lyrics • ${lyrics.sourceName}")
                                if (lyrics.hasWordTiming) append(" • Syllable Sync")
                                else if (lyrics.isSynced) append(" • Synced")
                                else append(" • Plain")
                            },
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Change lyrics provider",
                            tint = VelvetColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (lyrics.isSynced) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.Black.copy(alpha = 0.45f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "-0.5s",
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onAdjustSyncOffset(-500L) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = if (syncOffsetMs == 0L) "Sync" else String.format("%+.1fs", syncOffsetMs / 1000f),
                                    color = if (syncOffsetMs == 0L) Color.White else VelvetColors.GoldAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onResetSyncOffset() }
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = "+0.5s",
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onAdjustSyncOffset(500L) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    if (hasTranslations) {
                        IconButton(
                            onClick = onToggleTranslation,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showTranslation) glowColor.copy(alpha = 0.45f)
                                    else Color.Black.copy(alpha = 0.45f)
                                )
                        ) {
                            Icon(
                                Icons.Rounded.Translate,
                                contentDescription = "Toggle translation",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onRefreshLyrics,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "Refresh lyrics",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        if (showProviderSheet) {
            ModalBottomSheet(
                onDismissRequest = { showProviderSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = Color(0xFF141420)
            ) {
                val activeSource = lyrics?.sourceName
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Choose Lyrics Provider",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Compare synced, syllable-by-syllable, and plain lyrics across sources for this song.",
                        color = VelvetColors.TextSecondary,
                        fontSize = 12.sp
                    )

                    val isAutoActive = selectedProviderOverride == null
                    Surface(
                        onClick = {
                            onSelectProvider(null)
                            showProviderSheet = false
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isAutoActive) glowColor.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.06f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto (Best Synced)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    "Automatically picks the best synced source (default)",
                                    color = VelvetColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            if (isAutoActive) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = VelvetColors.LosslessEmerald, modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    val displayOptions = providerOptions.ifEmpty {
                        listOf("LRCLIB", "NetEase", "KuGou", "YouTube Music", "Genius").map {
                            LyricsProviderOption(sourceName = it, isChecking = true)
                        }
                    }

                    displayOptions.forEach { option ->
                        val res = option.result
                        val isSelected = selectedProviderOverride?.equals(option.sourceName, ignoreCase = true) == true ||
                            (selectedProviderOverride == null && activeSource?.equals(option.sourceName, ignoreCase = true) == true)
                        val statusBadge = when {
                            option.isChecking -> "Checking..."
                            res == null -> "Unavailable"
                            res.hasWordTiming -> "Word-by-Word • ${res.lines.size} lines"
                            res.isSynced -> "Synced • ${res.lines.size} lines"
                            else -> "Plain text • ${res.lines.size} lines"
                        }
                        val statusColor = when {
                            option.isChecking -> VelvetColors.TextSecondary
                            res == null -> Color(0xFF6B7280)
                            res.hasWordTiming -> VelvetColors.GoldAccent
                            res.isSynced -> VelvetColors.LosslessEmerald
                            else -> VelvetColors.TextSecondary
                        }
                        val snippet = res?.lines
                            ?.firstOrNull { it.text.isNotBlank() }
                            ?.text
                            ?.take(64)

                        Surface(
                            onClick = {
                                if (!option.isChecking) {
                                    onSelectProvider(option.sourceName)
                                    showProviderSheet = false
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) glowColor.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.06f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = option.sourceName,
                                            color = if (res == null && !option.isChecking) VelvetColors.TextSecondary else Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = Color.Black.copy(alpha = 0.38f)
                                        ) {
                                            Text(
                                                text = statusBadge,
                                                color = statusColor,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    if (!snippet.isNullOrBlank()) {
                                        Text(
                                            text = "\"$snippet…\"",
                                            color = VelvetColors.TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                if (option.isChecking) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = VelvetColors.Magenta)
                                } else if (isSelected) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Active", tint = VelvetColors.LosslessEmerald, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveGlowingLyricLine(
    line: LyricLine,
    positionMs: Long,
    glowColor: Color
) {
    val words = remember(line) {
        if (line.words.isNotEmpty()) line.words
        else synthesizeWordTimings(line)
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        words.forEach { word ->
            val dur = (word.endTimeMs - word.startTimeMs).coerceAtLeast(80L).toFloat()
            val progress = ((positionMs - word.startTimeMs).toFloat() / dur).coerceIn(0f, 1f)
            SweepGlowText(
                text = word.text,
                sweepProgress = progress,
                glowColor = glowColor
            )
        }
    }
}

/**
 * Distributes the full sung line span proportionally across words when an .lrc file has line-level
 * timestamps, matching natural vocal pacing instead of rushing ahead and stalling mid-line.
 */
internal fun synthesizeWordTimings(line: LyricLine): List<LyricWord> {
    val tokens = Regex("""\S+\s*""").findAll(line.text).map { it.value }.toList()
    if (tokens.isEmpty()) return listOf(LyricWord(line.text, line.startTimeMs, line.endTimeMs))

    val rawSpan = (line.endTimeMs - line.startTimeMs).coerceAtLeast(900L)
    val phraseDur = if (rawSpan <= 8_500L) {
        // Normal lyric line: spread vocals smoothly across ~94% of the interval until the next line
        val breathGap = (rawSpan * 0.06f).toLong().coerceIn(80L, 300L)
        (rawSpan - breathGap).coerceAtLeast(750L)
    } else {
        // Pre-interlude line (>8.5s gap): give full natural vocal sustain before interlude dots appear
        val estimatedVocalSpan = (tokens.size * 440L + line.text.length * 85L).coerceIn(3600L, 7800L)
        minOf(rawSpan - 500L, estimatedVocalSpan).coerceAtLeast(1200L)
    }

    val weights = tokens.map { token ->
        val trimmed = token.trim()
        val charWeight = trimmed.length.coerceAtLeast(1).toFloat() + 1.2f
        val lastCh = trimmed.lastOrNull()
        val endsWithPause = lastCh != null && lastCh in charArrayOf(',', '.', '!', '?', ';', ':', '…')
        if (endsWithPause) charWeight * 1.22f else charWeight
    }
    val totalWeight = weights.sum().coerceAtLeast(1f)

    var cursor = line.startTimeMs
    return tokens.mapIndexed { idx, token ->
        val ratio = weights[idx] / totalWeight
        val wDur = if (idx == tokens.lastIndex) {
            (line.startTimeMs + phraseDur - cursor).coerceAtLeast(140L)
        } else {
            (phraseDur * ratio).toLong().coerceAtLeast(110L)
        }
        val word = LyricWord(text = token, startTimeMs = cursor, endTimeMs = cursor + wDur)
        cursor += wDur
        word
    }
}

@Composable
private fun SweepGlowText(
    text: String,
    sweepProgress: Float,
    glowColor: Color
) {
    val t = sweepProgress.coerceIn(0f, 1f)
    // Smooth Hermite easing for liquid Apple Music Sing word illumination
    val easedProgress = t * t * (3f - 2f * t)
    val activeGlow = if (t in 0.01f..0.99f) 1f else if (t >= 0.99f) 0.72f else 0.15f
    val singingLift = if (t in 0.02f..0.98f) -3.2f * kotlin.math.sin(t * Math.PI).toFloat() else 0f

    Text(
        text = text,
        style = TextStyle(
            fontSize = 26.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            shadow = Shadow(
                color = glowColor.copy(alpha = 0.85f * activeGlow),
                offset = Offset.Zero,
                blurRadius = 26f * activeGlow
            )
        ),
        modifier = Modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                translationY = singingLift
            }
            .drawWithContent {
                drawContent()
                val width = size.width.coerceAtLeast(1f)
                val edge = easedProgress
                val dimWhite = Color.White.copy(alpha = 0.36f)
                when {
                    edge <= 0.005f -> drawRect(color = dimWhite, blendMode = BlendMode.SrcIn)
                    edge >= 0.995f -> drawRect(color = Color.White, blendMode = BlendMode.SrcIn)
                    else -> {
                        val softWidth = 0.24f
                        val s = (edge - softWidth).coerceIn(0.001f, 0.98f)
                        val e = (edge + softWidth).coerceIn(s + 0.01f, 0.999f)
                        val brush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0f to Color.White,
                                s to Color.White,
                                e to dimWhite,
                                1f to dimWhite
                            ),
                            start = Offset.Zero,
                            end = Offset(width, 0f)
                        )
                        drawRect(brush = brush, blendMode = BlendMode.SrcIn)
                    }
                }
            }
    )
}

@Composable
private fun InterludeDotsRow(
    startMs: Long,
    endMs: Long,
    positionMs: Long,
    glowColor: Color,
    modifier: Modifier = Modifier
) {
    val total = (endMs - startMs).coerceAtLeast(1000L).toFloat()
    val progress = ((positionMs - startMs).toFloat() / total).coerceIn(0f, 1f)

    Row(
        modifier = modifier.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { idx ->
            val segStart = idx / 3f
            val segEnd = (idx + 1) / 3f
            val dotFill = ((progress - segStart) / (segEnd - segStart)).coerceIn(0f, 1f)
            val scale by animateFloatAsState(
                targetValue = if (dotFill > 0.05f && dotFill < 0.98f) 1.32f else if (dotFill >= 0.98f) 1.12f else 0.85f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "dotScale_$idx"
            )
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.25f + 0.75f * dotFill))
                    .then(
                        if (dotFill > 0.1f) Modifier.background(glowColor.copy(alpha = 0.28f * dotFill))
                        else Modifier
                    )
            )
        }
    }
}
