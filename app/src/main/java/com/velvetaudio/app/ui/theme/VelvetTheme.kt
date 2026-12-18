package com.velvetaudio.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

object VelvetColors {
    val Obsidian = Color(0xFF0A0A0F)
    val DeepSurface = Color(0xFF12121A)
    val GlassSurface = Color(0x16FFFFFF)
    val GlassBorder = Color(0x2BFFFFFF)
    val Magenta = Color(0xFFFF2D55)
    val Indigo = Color(0xFF7C3AED)
    val GoldAccent = Color(0xFFFDE68A)
    val LosslessEmerald = Color(0xFF34D399)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xB3E2E8F0)
    val TextMuted = Color(0x66CBD5E1)
}

private val VelvetDarkScheme = darkColorScheme(
    primary = VelvetColors.Magenta,
    onPrimary = Color.White,
    secondary = VelvetColors.Indigo,
    onSecondary = Color.White,
    tertiary = VelvetColors.GoldAccent,
    background = VelvetColors.Obsidian,
    onBackground = VelvetColors.TextPrimary,
    surface = VelvetColors.DeepSurface,
    onSurface = VelvetColors.TextPrimary,
    surfaceVariant = Color(0xFF1A1A26),
    onSurfaceVariant = VelvetColors.TextSecondary,
    outline = VelvetColors.GlassBorder
)

private val VelvetTypography = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp)
)

@Composable
fun VelvetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VelvetDarkScheme,
        typography = VelvetTypography,
        content = content
    )
}

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    tint: Color = VelvetColors.GlassSurface,
    borderColor: Color = VelvetColors.GlassBorder,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        tint.copy(alpha = (tint.alpha * 1.3f).coerceAtMost(0.28f)),
                        tint.copy(alpha = (tint.alpha * 0.7f).coerceAtLeast(0.05f))
                    )
                )
            )
            .border(BorderStroke(borderWidth, borderColor), shape),
        content = content
    )
}

@Composable
fun LiquidGlassCard(
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    tint: Color = VelvetColors.GlassSurface,
    content: @Composable () -> Unit
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = tint,
            border = BorderStroke(1.dp, VelvetColors.GlassBorder),
            content = content
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = tint,
            border = BorderStroke(1.dp, VelvetColors.GlassBorder),
            content = content
        )
    }
}

@Composable
fun DynamicMeshBackground(
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color = VelvetColors.Indigo,
    isPlaying: Boolean = true,
    modifier: Modifier = Modifier
) {
    val c1 by animateColorAsState(primaryColor, animationSpec = tween(1200), label = "mesh1")
    val c2 by animateColorAsState(secondaryColor, animationSpec = tween(1200), label = "mesh2")
    val c3 by animateColorAsState(tertiaryColor, animationSpec = tween(1200), label = "mesh3")

    val transition = rememberInfiniteTransition(label = "meshMotion")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isPlaying) 14000 else 28000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "meshPhase"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(VelvetColors.Obsidian)
    ) {
        val w = size.width
        val h = size.height
        val r1 = maxOf(w, h) * 0.72f
        val r2 = maxOf(w, h) * 0.68f
        val r3 = maxOf(w, h) * 0.62f

        val p1 = Offset(w * (0.28f + 0.14f * cos(phase)), h * (0.22f + 0.10f * sin(phase)))
        val p2 = Offset(w * (0.76f + 0.12f * sin(phase * 0.8f)), h * (0.45f + 0.14f * cos(phase * 0.8f)))
        val p3 = Offset(w * (0.45f + 0.15f * cos(phase + 2f)), h * (0.80f + 0.08f * sin(phase + 2f)))

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c1.copy(alpha = 0.55f), Color.Transparent),
                center = p1,
                radius = r1
            ),
            center = p1,
            radius = r1
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c2.copy(alpha = 0.45f), Color.Transparent),
                center = p2,
                radius = r2
            ),
            center = p2,
            radius = r2
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c3.copy(alpha = 0.35f), Color.Transparent),
                center = p3,
                radius = r3
            ),
            center = p3,
            radius = r3
        )
        // Subtle dark veil for legible white typography
        drawRect(color = Color(0x5208080D))
    }
}
