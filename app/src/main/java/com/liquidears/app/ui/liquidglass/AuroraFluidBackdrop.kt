package com.liquidears.app.ui.liquidglass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.NoiseMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Unified Porcelain-White Pearl Fluid Backdrop.
 * Creates an airy, continuous alabaster-and-ice luminous surface from top status bar to bottom bar,
 * giving the white liquid glass lenses subtle pearlescent light to refract.
 */
@Composable
fun AuroraFluidBackdrop(
    brand: EarbudBrand,
    noiseMode: NoiseMode,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "pearlFluid")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    val orb1Target = when {
        noiseMode == NoiseMode.TRANSPARENCY -> Color(0xFFFFEED9)
        brand == EarbudBrand.SONY -> Color(0xFFF6E7D8)
        else -> Color(0xFFDCEBFF)
    }
    val orb2Target = when {
        noiseMode == NoiseMode.ANC -> Color(0xFFE1F3FF)
        noiseMode == NoiseMode.TRANSPARENCY -> Color(0xFFFFF4E3)
        brand == EarbudBrand.SONY -> Color(0xFFEBEFF7)
        else -> Color(0xFFE9E6FF)
    }
    val orb3Target = when {
        brand == EarbudBrand.SONY -> Color(0xFFF3EAE0)
        else -> Color(0xFFE4F0FC)
    }

    val orb1 by animateColorAsState(orb1Target, tween(900), label = "orb1")
    val orb2 by animateColorAsState(orb2Target, tween(900), label = "orb2")
    val orb3 by animateColorAsState(orb3Target, tween(900), label = "orb3")

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // Seamless alabaster-white porcelain gradient
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFF7F9FD),
                    Color(0xFFF1F4FA),
                    Color(0xFFF5F7FB)
                )
            )
        )

        val c1 = Offset(
            x = w * (0.20f + 0.10f * cos(phase)),
            y = h * (0.14f + 0.06f * sin(phase))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(orb1.copy(alpha = 0.85f), Color.Transparent),
                center = c1,
                radius = w * 0.90f
            ),
            radius = w * 0.90f,
            center = c1
        )

        val c2 = Offset(
            x = w * (0.86f + 0.08f * sin(phase * 0.8f)),
            y = h * (0.34f + 0.08f * cos(phase * 0.7f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(orb2.copy(alpha = 0.75f), Color.Transparent),
                center = c2,
                radius = w * 0.85f
            ),
            radius = w * 0.85f,
            center = c2
        )

        val c3 = Offset(
            x = w * (0.45f + 0.14f * sin(phase + 1.4f)),
            y = h * (0.86f + 0.05f * cos(phase + 0.6f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(orb3.copy(alpha = 0.68f), Color.Transparent),
                center = c3,
                radius = w * 0.95f
            ),
            radius = w * 0.95f,
            center = c3
        )
    }
}
