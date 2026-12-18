package com.velvetaudio.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.velvetaudio.app.data.local.GlassIntensity
import kotlin.math.cos
import kotlin.math.sin

val LocalGlassIntensity = compositionLocalOf { GlassIntensity.RICH }
val LocalCanvasColor = compositionLocalOf { VelvetColors.Obsidian }

object VelvetColors {
    val Obsidian = Color(0xFF0A0A0F)
    val DeepSurface = Color(0xFF12121B)
    val GlassSurface = Color(0x18FFFFFF)
    val GlassBorder = Color(0x36FFFFFF)
    val Magenta = Color(0xFFFF2D55)
    val Indigo = Color(0xFF7C3AED)
    val GoldAccent = Color(0xFFFDE68A)
    val LosslessEmerald = Color(0xFF34D399)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xB8E2E8F0)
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
fun VelvetTheme(
    glassIntensity: GlassIntensity = GlassIntensity.RICH,
    amoledBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val bg = if (amoledBlack) Color.Black else VelvetColors.Obsidian
    val scheme = VelvetDarkScheme.copy(background = bg)
    CompositionLocalProvider(
        LocalGlassIntensity provides glassIntensity,
        LocalCanvasColor provides bg
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = VelvetTypography,
            content = content
        )
    }
}

/**
 * iOS Frosted Liquid-Glass container with specular top-edge refraction rim.
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = VelvetColors.GlassSurface,
    borderWidth: Dp = 1.dp,
    elevation: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val mult = LocalGlassIntensity.current.alphaMultiplier
    val topAlpha = (tint.alpha * 1.45f * mult).coerceIn(0.06f, 0.34f)
    val botAlpha = (tint.alpha * 0.65f * mult).coerceIn(0.03f, 0.22f)

    val specularBorder = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = (0.34f * mult).coerceAtMost(0.48f)),
            Color.White.copy(alpha = 0.07f),
            Color.White.copy(alpha = (0.16f * mult).coerceAtMost(0.24f))
        )
    )

    Box(
        modifier = modifier
            .shadow(elevation = elevation, shape = shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        tint.copy(alpha = topAlpha),
                        Color(0xFF141422).copy(alpha = (0.55f * mult).coerceIn(0.35f, 0.78f)),
                        tint.copy(alpha = botAlpha)
                    )
                )
            )
            .border(BorderStroke(borderWidth, specularBorder), shape),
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
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
        label = "glassPress"
    )
    val mult = LocalGlassIntensity.current.alphaMultiplier
    val specularBorder = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = (0.30f * mult).coerceAtMost(0.44f)),
            Color.White.copy(alpha = 0.07f)
        )
    )

    if (onClick != null) {
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            shape = shape,
            color = tint.copy(alpha = (tint.alpha * mult).coerceIn(0.05f, 0.30f)),
            border = BorderStroke(1.dp, specularBorder),
            content = content
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = tint.copy(alpha = (tint.alpha * mult).coerceIn(0.05f, 0.30f)),
            border = BorderStroke(1.dp, specularBorder),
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
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val baseBg = LocalCanvasColor.current
    if (!enabled) {
        Box(modifier = modifier.fillMaxSize().background(baseBg))
        return
    }

    val c1 by animateColorAsState(primaryColor, animationSpec = tween(1100), label = "mesh1")
    val c2 by animateColorAsState(secondaryColor, animationSpec = tween(1100), label = "mesh2")
    val c3 by animateColorAsState(tertiaryColor, animationSpec = tween(1100), label = "mesh3")

    val transition = rememberInfiniteTransition(label = "meshMotion")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isPlaying) 13000 else 26000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "meshPhase"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(baseBg)
    ) {
        val w = size.width
        val h = size.height
        val r1 = maxOf(w, h) * 0.76f
        val r2 = maxOf(w, h) * 0.70f
        val r3 = maxOf(w, h) * 0.65f
        val r4 = maxOf(w, h) * 0.58f

        val p1 = Offset(w * (0.26f + 0.16f * cos(phase)), h * (0.20f + 0.11f * sin(phase)))
        val p2 = Offset(w * (0.78f + 0.14f * sin(phase * 0.8f)), h * (0.44f + 0.15f * cos(phase * 0.8f)))
        val p3 = Offset(w * (0.42f + 0.16f * cos(phase + 2f)), h * (0.82f + 0.09f * sin(phase + 2f)))
        val p4 = Offset(w * (0.72f - 0.12f * cos(phase * 1.1f)), h * (0.16f + 0.10f * sin(phase * 1.1f)))

        drawCircle(
            brush = Brush.radialGradient(listOf(c1.copy(alpha = 0.56f), Color.Transparent), p1, r1),
            center = p1,
            radius = r1
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(c2.copy(alpha = 0.46f), Color.Transparent), p2, r2),
            center = p2,
            radius = r2
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(c3.copy(alpha = 0.38f), Color.Transparent), p3, r3),
            center = p3,
            radius = r3
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(c1.copy(alpha = 0.24f), Color.Transparent), p4, r4),
            center = p4,
            radius = r4
        )
        drawRect(color = Color(0x4D07070C))
    }
}
