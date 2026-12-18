package com.velvetaudio.app.ui.components

import android.os.Build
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.app.domain.model.LyricLine
import com.velvetaudio.app.domain.model.LyricWord
import com.velvetaudio.app.domain.model.LyricsResult
import com.velvetaudio.app.ui.theme.VelvetColors
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun KineticLyricsView(
    lyrics: LyricsResult?,
    isLoading: Boolean,
    positionMs: Long,
    glowColor: Color,
    showTranslation: Boolean,
    wordGlowEnabled: Boolean = true,
    blurEnabled: Boolean = true,
    interludeDotsEnabled: Boolean = true,
    onToggleTranslation: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRefreshLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var manualScrollPauseUntil by remember { mutableLongStateOf(0L) }
    var isManualMode by remember { mutableStateOf(false) }

    // Detect manual scroll and pause auto-scroll for 3 seconds
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            manualScrollPauseUntil = System.currentTimeMillis() + 3000L
            isManualMode = true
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
    val activeIndex = remember(lines, positionMs) {
        if (lines.isEmpty() || lyrics?.isSynced != true) -1
        else {
            val idx = lines.indexOfLast { positionMs >= it.startTimeMs }
            idx
        }
    }

    // Spring-physics scroll positioning active line into the upper-middle focal area
    LaunchedEffect(activeIndex, isManualMode) {
        if (!isManualMode && activeIndex >= 0 && lyrics?.isSynced == true) {
            val layoutInfo = listState.layoutInfo
            val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }
            val focalY = (layoutInfo.viewportSize.height * 0.28f).toInt()
            if (targetItem != null) {
                val delta = (targetItem.offset - focalY).toFloat()
                if (abs(delta) > 8f) {
                    listState.animateScrollBy(
                        value = delta,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessLow
                        )
                    )
                }
            } else {
                listState.animateScrollToItem(activeIndex, scrollOffset = -focalY)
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
            }
        } else {
            val hasTranslations = remember(lines) { lines.any { !it.translation.isNullOrBlank() } }

            // Check if currently in a >4s instrumental interlude
            val introInterlude = interludeDotsEnabled && lyrics.isSynced && lines.first().startTimeMs > 4000L && positionMs < lines.first().startTimeMs

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 64.dp, bottom = 120.dp, start = 24.dp, end = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (introInterlude) {
                    item(key = "intro_interlude") {
                        InterludeDotsRow(
                            startMs = 0L,
                            endMs = lines.first().startTimeMs,
                            positionMs = positionMs,
                            glowColor = glowColor
                        )
                    }
                }

                itemsIndexed(
                    items = lines,
                    key = { index, line -> "${index}_${line.startTimeMs}" }
                ) { index, line ->
                    val isActive = if (lyrics.isSynced) index == activeIndex else false
                    val distance = if (activeIndex >= 0 && lyrics.isSynced) abs(index - activeIndex) else 0

                    val targetAlpha = when {
                        !lyrics.isSynced -> 0.92f
                        isManualMode -> if (isActive) 1f else 0.72f
                        isActive -> 1f
                        distance == 1 -> 0.35f
                        distance == 2 -> 0.24f
                        else -> 0.15f
                    }
                    val animatedAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(350),
                        label = "lineAlpha"
                    )

                    val targetScale = if (isActive) 1.06f else 1.0f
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
                        distance == 1 -> 2.dp
                        distance == 2 -> 3.5.dp
                        else -> 6.dp
                    }
                    val animatedBlur by animateDpAsState(
                        targetValue = targetBlurDp,
                        animationSpec = tween(320),
                        label = "lineBlur"
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = animatedScale
                                scaleY = animatedScale
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                            }
                            .then(
                                if (Build.VERSION.SDK_INT >= 31 && animatedBlur > 0.2.dp) {
                                    Modifier.blur(animatedBlur)
                                } else {
                                    Modifier
                                }
                            )
                            .alpha(animatedAlpha)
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
                    ) {
                        if (isActive && lyrics.isSynced) {
                            if (wordGlowEnabled) {
                                ActiveGlowingLyricLine(
                                    line = line,
                                    positionMs = positionMs,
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
                                fontSize = if (lyrics.isSynced) 24.sp else 19.sp,
                                lineHeight = if (lyrics.isSynced) 32.sp else 27.sp,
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

                    // Interlude dots after this line if gap to next vocal > 4 seconds
                    val nextLine = lines.getOrNull(index + 1)
                    if (interludeDotsEnabled && lyrics.isSynced && nextLine != null) {
                        val gapStart = if (line.words.isNotEmpty()) line.words.last().endTimeMs else (line.startTimeMs + 2500L)
                        val gapDuration = nextLine.startTimeMs - gapStart
                        val inGap = gapDuration > 4000L && positionMs in gapStart until nextLine.startTimeMs
                        AnimatedVisibility(
                            visible = inGap,
                            enter = fadeIn(tween(300)),
                            exit = fadeOut(tween(300))
                        ) {
                            InterludeDotsRow(
                                startMs = gapStart,
                                endMs = nextLine.startTimeMs,
                                positionMs = positionMs,
                                glowColor = glowColor,
                                modifier = Modifier.padding(top = 16.dp)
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
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.42f)
                ) {
                    Text(
                        text = buildString {
                            append("Lyrics • ${lyrics.sourceName}")
                            if (lyrics.hasWordTiming) append(" • Word-Sync")
                            else if (!lyrics.isSynced) append(" • Plain")
                        },
                        color = VelvetColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (hasTranslations) {
                        IconButton(
                            onClick = onToggleTranslation,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showTranslation) glowColor.copy(alpha = 0.45f)
                                    else Color.Black.copy(alpha = 0.42f)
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
                            .background(Color.Black.copy(alpha = 0.42f))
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveGlowingLyricLine(
    line: LyricLine,
    positionMs: Long,
    glowColor: Color
) {
    if (line.words.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            line.words.forEach { word ->
                val dur = (word.endTimeMs - word.startTimeMs).coerceAtLeast(80L).toFloat()
                val progress = ((positionMs - word.startTimeMs).toFloat() / dur).coerceIn(0f, 1f)
                SweepGlowText(
                    text = word.text,
                    sweepProgress = progress,
                    glowColor = glowColor
                )
            }
        }
    } else {
        // Line-level .lrc smooth word-sweep shimmer fallback
        val dur = (line.endTimeMs - line.startTimeMs).coerceAtLeast(900L).toFloat()
        val lineProgress = ((positionMs - line.startTimeMs).toFloat() / dur).coerceIn(0f, 1f)
        SweepGlowText(
            text = line.text,
            sweepProgress = lineProgress,
            glowColor = glowColor
        )
    }
}

@Composable
private fun SweepGlowText(
    text: String,
    sweepProgress: Float,
    glowColor: Color
) {
    val activeAlphaGlow = (0.35f + 0.65f * sweepProgress)
    Text(
        text = text,
        style = TextStyle(
            fontSize = 26.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            shadow = Shadow(
                color = glowColor.copy(alpha = 0.72f * activeAlphaGlow),
                offset = Offset.Zero,
                blurRadius = 22f * activeAlphaGlow
            )
        ),
        modifier = Modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val width = size.width.coerceAtLeast(1f)
                val edge = sweepProgress.coerceIn(0f, 1f)
                val softWidth = 0.14f
                val startFade = (edge - softWidth).coerceIn(0f, 1f)
                val endFade = (edge + softWidth).coerceIn(0f, 1f)

                val brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0f to Color.White,
                        startFade to Color.White,
                        endFade to Color.White.copy(alpha = 0.35f),
                        1f to Color.White.copy(alpha = 0.35f)
                    ),
                    start = Offset.Zero,
                    end = Offset(width, 0f)
                )
                drawRect(brush = brush, blendMode = BlendMode.SrcIn)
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
                    .background(
                        Color.White.copy(alpha = 0.25f + 0.75f * dotFill)
                    )
                    .then(
                        if (dotFill > 0.1f) {
                            Modifier.background(glowColor.copy(alpha = 0.25f * dotFill))
                        } else Modifier
                    )
            )
        }
    }
}
