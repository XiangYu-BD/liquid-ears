package com.liquidears.app.ui.liquidglass

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liquidears.app.R
import com.liquidears.app.core.model.EarbudProfileType
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.ui.theme.LiquidPalette

/**
 * Studio-lit 3D transparent-alpha hardware showcase for:
 *  - vivo TWS 3 Pro (glossy midnight indigo ceramic charging case + sculpted dark buds)
 *  - Sony WF-1000XM3 (matte charcoal oval case + satin rose-copper lid + copper-accented buds)
 * With breathing acoustic liquid aura waves and dynamically coupled spatial levitation shadow.
 */
@Composable
fun EarbudHeroIllustration(
    profileType: EarbudProfileType,
    noiseMode: NoiseMode,
    modifier: Modifier = Modifier,
    size: Dp = 194.dp
) {
    val transition = rememberInfiniteTransition(label = "heroFloat")
    val floatProgress by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatY"
    )
    val ripple by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple"
    )

    val isSony = profileType == EarbudProfileType.SONY_WF_1000XM3 ||
        profileType == EarbudProfileType.SONY_WH_1000XM3

    val studioResId = when (profileType) {
        EarbudProfileType.VIVO_TWS_3_PRO,
        EarbudProfileType.VIVO_TWS_GENERIC -> R.drawable.hero_vivo_tws3pro
        EarbudProfileType.SONY_WF_1000XM3,
        EarbudProfileType.SONY_WH_1000XM3 -> R.drawable.hero_sony_xm3
        EarbudProfileType.GENERIC_BT -> null
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Acoustic breathing liquid waves + dynamically coupled studio contact shadow
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.5f
            val cy = h * 0.48f

            // Subtle ambient pearl halo behind hardware
            val haloColor = when {
                noiseMode == NoiseMode.TRANSPARENCY -> LiquidPalette.TransparencyWarm.copy(alpha = 0.12f)
                isSony -> LiquidPalette.SonyAmber.copy(alpha = 0.11f)
                else -> LiquidPalette.VivoCobalt.copy(alpha = 0.10f)
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(haloColor, Color.Transparent),
                    center = Offset(cx, cy),
                    radius = w * 0.48f
                ),
                radius = w * 0.48f,
                center = Offset(cx, cy)
            )

            // Delicate acoustic aura rings when ANC or Transparency is active
            if (noiseMode != NoiseMode.OFF) {
                val waveColor = if (noiseMode == NoiseMode.ANC) {
                    if (isSony) LiquidPalette.SonyAmber else LiquidPalette.AncGlacier
                } else {
                    LiquidPalette.TransparencyWarm
                }
                for (i in 0..1) {
                    val p = (ripple + i * 0.5f) % 1f
                    val r = w * (0.28f + p * 0.22f)
                    drawCircle(
                        color = waveColor.copy(alpha = (1f - p) * 0.28f),
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.8.dp.toPx())
                    )
                }
            }

            // Soft contact shadow directly under charging case that breathes inversely with levitation
            val shadowScale = 1f - floatProgress * 0.045f
            val shadowAlpha = (0.19f - floatProgress * 0.025f).coerceIn(0.10f, 0.24f)
            val shadowW = w * 0.56f * shadowScale
            val shadowH = h * 0.11f * shadowScale
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0E172A).copy(alpha = shadowAlpha),
                        Color(0xFF0E172A).copy(alpha = shadowAlpha * 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(cx, h * 0.875f),
                    radius = shadowW * 0.55f
                ),
                topLeft = Offset(cx - shadowW * 0.5f, h * 0.875f - shadowH * 0.5f),
                size = Size(shadowW, shadowH)
            )
        }

        if (studioResId != null) {
            Image(
                painter = painterResource(id = studioResId),
                contentDescription = profileType.displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = floatProgress * 3.5.dp.toPx()
                    }
            )
        } else {
            // Vector fallback for future generic Bluetooth earbuds
            GenericEarbudVector(floatOffset = floatProgress * 4f, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun GenericEarbudVector(floatOffset: Float, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val caseW = w * 0.54f
        val caseH = h * 0.40f
        val caseTop = h * 0.38f + floatOffset * 0.4f
        val caseLeft = cx - caseW / 2f

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFFDFEFF), Color(0xFFE6ECF7))
            ),
            topLeft = Offset(caseLeft, caseTop),
            size = Size(caseW, caseH),
            cornerRadius = CornerRadius(caseW * 0.34f, caseW * 0.34f)
        )
        drawRoundRect(
            color = Color(0x30101A2E),
            topLeft = Offset(caseLeft, caseTop),
            size = Size(caseW, caseH),
            cornerRadius = CornerRadius(caseW * 0.34f, caseW * 0.34f),
            style = Stroke(width = 1.6f)
        )
        drawCircle(
            color = LiquidPalette.BatteryGreen,
            radius = 4.dp.toPx(),
            center = Offset(cx, caseTop + caseH * 0.30f)
        )
    }
}
