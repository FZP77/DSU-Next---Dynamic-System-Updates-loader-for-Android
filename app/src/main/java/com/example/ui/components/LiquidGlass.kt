package com.example.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.GlassQuality
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlacierIndigo
import com.example.ui.theme.GlacierTeal
import com.example.ui.theme.IceBg
import com.example.ui.theme.ObsidianBg
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class LiquidGlassConfig(
    val effectiveQuality: GlassQuality = GlassQuality.MEDIUM,
    val animationsPaused: Boolean = false
)

val LocalLiquidGlass = compositionLocalOf { LiquidGlassConfig() }

fun resolveEffectiveGlassQuality(
    preference: GlassQuality,
    sdkInt: Int,
    isLowRamDevice: Boolean,
    isPowerSaveMode: Boolean
): GlassQuality {
    if (preference != GlassQuality.AUTO) {
        return when (preference) {
            GlassQuality.FULL -> when {
                sdkInt >= Build.VERSION_CODES.TIRAMISU -> GlassQuality.FULL
                sdkInt >= Build.VERSION_CODES.S -> GlassQuality.MEDIUM
                else -> GlassQuality.LIGHT
            }
            GlassQuality.MEDIUM -> if (sdkInt >= Build.VERSION_CODES.S) GlassQuality.MEDIUM else GlassQuality.LIGHT
            GlassQuality.LIGHT -> GlassQuality.LIGHT
            GlassQuality.AUTO -> GlassQuality.LIGHT
        }
    }
    return when {
        isLowRamDevice || isPowerSaveMode -> GlassQuality.LIGHT
        sdkInt >= Build.VERSION_CODES.TIRAMISU -> GlassQuality.FULL
        sdkInt >= Build.VERSION_CODES.S -> GlassQuality.MEDIUM
        else -> GlassQuality.LIGHT
    }
}

/**
 * AGSL specular refraction rim shader for Android 13+ (API 33+) "Full" Liquid Glass tier.
 * Gently refracts highlights along the surface edges without hurting mid-range GPU throughput.
 */
private const val LIQUID_EDGE_SHADER = """
    uniform shader content;
    uniform float2 resolution;
    uniform float intensity;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0));
        float2 edge = min(uv, 1.0 - uv);
        float border = smoothstep(0.0, 0.14, min(edge.x, edge.y));
        float2 centerDir = uv - 0.5;
        float2 refracted = fragCoord + centerDir * (1.0 - border) * intensity;
        half4 baseColor = content.eval(refracted);
        float sheen = (1.0 - border) * 0.08 * clamp(1.2 - uv.y - uv.x * 0.6, 0.0, 1.0);
        return half4(baseColor.rgb + sheen, baseColor.a);
    }
"""

/**
 * Animated ambient frosted-glacier backdrop with radial glowing orbs.
 * Automatically pauses movement during installation, Power Save Mode, or Reduce Motion.
 */
@Composable
fun LiquidGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val config = LocalLiquidGlass.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val animProgress: Float = if (config.animationsPaused || config.effectiveQuality == GlassQuality.LIGHT) {
        0.15f
    } else {
        val transition = rememberInfiniteTransition(label = "glass_ambient")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb_phase"
        )
        phase
    }

    val baseBrush = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(listOf(ObsidianBg, Color(0xFF0A1220), Color(0xFF070D18)))
        } else {
            Brush.verticalGradient(listOf(IceBg, Color(0xFFE7EFFA), Color(0xFFEFF5FC)))
        }
    }

    Box(modifier = modifier.fillMaxSize().background(baseBrush)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val alphaMult = if (isDark) 0.22f else 0.16f

            val c1 = Offset(
                x = w * (0.20f + 0.08f * cos(animProgress)),
                y = h * (0.14f + 0.04f * sin(animProgress))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlacierCyan.copy(alpha = alphaMult), Color.Transparent),
                    center = c1,
                    radius = w * 0.65f
                ),
                radius = w * 0.65f,
                center = c1
            )

            val c2 = Offset(
                x = w * (0.85f + 0.06f * sin(animProgress * 0.8f)),
                y = h * (0.38f + 0.05f * cos(animProgress * 0.8f))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlacierTeal.copy(alpha = alphaMult * 0.85f), Color.Transparent),
                    center = c2,
                    radius = w * 0.55f
                ),
                radius = w * 0.55f,
                center = c2
            )

            val c3 = Offset(
                x = w * (0.45f + 0.07f * cos(animProgress * 0.6f + 1.2f)),
                y = h * (0.88f + 0.03f * sin(animProgress * 0.6f + 1.2f))
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlacierIndigo.copy(alpha = alphaMult * 0.72f), Color.Transparent),
                    center = c3,
                    radius = w * 0.60f
                ),
                radius = w * 0.60f,
                center = c3
            )
        }
        content()
    }
}

/**
 * Primary Liquid Glass panel container for hero cards, floating nav bar, and modal sheets.
 * Uses real RenderEffect/RuntimeShader only on elevated glass panels (never stacked inside lists).
 */
@Composable
fun LiquidGlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    elevatedBlur: Boolean = false,
    accentTint: Color? = null,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val config = LocalLiquidGlass.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val fillColors = remember(isDark, accentTint, config.effectiveQuality) {
        val base = if (isDark) Color(0xFF101A2C) else Color(0xFFFFFFFF)
        val topAlpha = when {
            isDark && config.effectiveQuality == GlassQuality.LIGHT -> 0.88f
            isDark -> 0.66f
            config.effectiveQuality == GlassQuality.LIGHT -> 0.92f
            else -> 0.78f
        }
        val botAlpha = (topAlpha - 0.12f).coerceAtLeast(0.45f)
        val tintedTop = accentTint?.copy(alpha = if (isDark) 0.18f else 0.12f)
        if (tintedTop != null) {
            listOf(base.copy(alpha = topAlpha), base.copy(alpha = botAlpha))
        } else {
            listOf(base.copy(alpha = topAlpha), base.copy(alpha = botAlpha))
        }
    }

    val specularBorder = remember(isDark, accentTint) {
        val edgeBright = if (isDark) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.95f)
        val edgeTint = (accentTint ?: if (isDark) GlacierCyan else Color(0xFF0284C7)).copy(alpha = if (isDark) 0.30f else 0.20f)
        val edgeSoft = if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFF94A3B8).copy(alpha = 0.24f)
        Brush.linearGradient(
            colors = listOf(edgeBright, edgeTint, edgeSoft, edgeBright.copy(alpha = if (isDark) 0.14f else 0.55f))
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .then(
                if (elevatedBlur && config.effectiveQuality != GlassQuality.LIGHT) {
                    Modifier.graphicsLayer {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && config.effectiveQuality == GlassQuality.FULL) {
                            try {
                                val shader = RuntimeShader(LIQUID_EDGE_SHADER)
                                shader.setFloatUniform("resolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                                shader.setFloatUniform("intensity", 5f)
                                val shaderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                                renderEffect = shaderEffect.asComposeRenderEffect()
                            } catch (_: Exception) {
                                // Safely ignore if OEM GPU rejects shader
                            }
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            // Subtle crisp surface separation without blurring foreground text
                            shadowElevation = 12f
                        }
                    }
                } else Modifier
            )
            .background(Brush.linearGradient(fillColors))
            .then(
                if (accentTint != null) {
                    Modifier.drawBehind {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(accentTint.copy(alpha = if (isDark) 0.16f else 0.10f), Color.Transparent),
                                center = Offset(size.width * 0.15f, size.height * 0.15f),
                                radius = size.maxDimension * 0.9f
                            )
                        )
                    }
                } else Modifier
            )
            .border(width = borderWidth, brush = specularBorder, shape = shape),
        content = content
    )
}

/**
 * Lightweight glass card strictly for list rows (zero blur overhead, razor sharp 60 fps scrolling).
 */
@Composable
fun GlassListCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    accentTint: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bgColor = if (isDark) Color(0xFF0E1727).copy(alpha = 0.80f) else Color.White.copy(alpha = 0.84f)
    val borderColor = accentTint?.copy(alpha = 0.35f)
        ?: if (isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFCBD5E1).copy(alpha = 0.70f)

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape),
        content = content
    )
}

@Composable
fun Modifier.springPressScale(interactionSource: MutableInteractionSource): Modifier {
    val config = LocalLiquidGlass.current
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !config.animationsPaused) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 550f),
        label = "press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
