package com.liquidears.app.ui.liquidglass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.ui.theme.LiquidPalette

/**
 * Android 13+ (API 33+) AGSL RuntimeShader tuned for Apple iOS 26 White Unified Liquid Glass:
 * - Translucent crystal-white body lens that transmits the soft pearl mist behind it
 * - Pure white directional Fresnel specular highlight along top-left curved bevel
 * - Subtle cool-silver refractive edge thickness on bottom-right bevel for tactile molded-glass depth
 */
private const val WHITE_LIQUID_GLASS_AGSL = """
    uniform float2 resolution;
    uniform float cornerRadius;
    uniform float4 tintColor;
    uniform float highlightStrength;

    float sdRoundRect(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = resolution * 0.5;
        float2 p = fragCoord - halfSize;
        float r = min(cornerRadius, min(halfSize.x, halfSize.y));
        float dist = sdRoundRect(p, halfSize, r);

        if (dist > 0.5) {
            return half4(0.0);
        }

        float2 uv = fragCoord / max(resolution, float2(1.0));
        float2 dir = normalize(p + float2(0.0001));

        // Inner optical bevel width
        float edgeDepth = clamp(-dist / max(min(resolution.x, resolution.y) * 0.14, 14.0), 0.0, 1.0);
        float rimMask = pow(1.0 - edgeDepth, 2.5);

        // Directional top-left bright glass specular + subtle cool-pearl bottom-right refraction
        float topLeftLight = clamp(dot(dir, normalize(float2(-0.70, -0.72))) * 0.5 + 0.5, 0.0, 1.0);
        float bottomRightShade = clamp(dot(dir, normalize(float2(0.68, 0.74))) * 0.5 + 0.5, 0.0, 1.0);

        float crown = smoothstep(0.55, 0.0, uv.y) * 0.18 * highlightStrength;
        float specular = pow(topLeftLight, 2.2) * rimMask * 0.45 * highlightStrength;
        float bevelTint = pow(bottomRightShade, 2.6) * rimMask * 0.14;

        float3 baseRgb = tintColor.rgb;
        // Cool pearlescent glass thickness tint on bottom-right bevel
        float3 coolGlass = float3(0.86, 0.90, 0.97);
        float3 rgb = mix(baseRgb, coolGlass, bevelTint);
        // Pure luminous specular white on crown and top-left rim
        rgb = mix(rgb, float3(1.0, 1.0, 1.0), clamp(specular + crown, 0.0, 0.85));

        float alpha = clamp(tintColor.a + rimMask * 0.14 + crown * 0.25, 0.0, 0.96);

        // Crisp optical hairline outer rim
        float hairline = smoothstep(2.2, 0.0, -dist) * (0.45 + 0.50 * topLeftLight) * highlightStrength;
        rgb = mix(rgb, float3(1.0, 1.0, 1.0), hairline * 0.85);
        alpha = clamp(alpha + hairline * 0.22, 0.0, 0.98);

        return half4(half3(rgb) * half(alpha), half(alpha));
    }
"""

@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    tint: Color = LiquidPalette.GlassWhiteCore,
    highlightStrength: Float = 1.0f,
    elevation: Dp = 10.dp,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.978f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        label = "glassScale"
    )
    val density = LocalDensity.current
    val radiusPx = with(density) { cornerRadius.toPx() }

    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(WHITE_LIQUID_GLASS_AGSL) }.getOrNull()
        } else null
    }

    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
    } else Modifier

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color(0x1E1A2B4C),
                spotColor = Color(0x161A2B4C)
            )
            .clip(shape)
            .drawBehind {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
                    shader.setFloatUniform("resolution", size.width, size.height)
                    shader.setFloatUniform("cornerRadius", radiusPx)
                    shader.setFloatUniform(
                        "tintColor",
                        tint.red,
                        tint.green,
                        tint.blue,
                        tint.alpha
                    )
                    shader.setFloatUniform("highlightStrength", highlightStrength)
                    drawRect(brush = ShaderBrush(shader))
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xEBFFFFFF),
                                tint.copy(alpha = (tint.alpha + 0.08f).coerceAtMost(0.92f)),
                                Color(0xD8F1F5FC)
                            )
                        )
                    )
                }
            }
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.95f),
                        Color(0x40CBD5E1),
                        Color.White.copy(alpha = 0.72f)
                    )
                ),
                shape = shape
            )
            .then(clickableModifier)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun LiquidGlassPillButton(
    text: String,
    selected: Boolean,
    accentColor: Color = LiquidPalette.VivoCobalt,
    icon: ImageVector? = null,
    subText: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .shadow(
                elevation = if (selected) 4.dp else 1.dp,
                shape = shape,
                ambientColor = Color(0x160F172A),
                spotColor = Color(0x140F172A)
            )
            .clip(shape)
            .background(if (selected) Color(0xF6FFFFFF) else Color(0xF0F4F7FC))
            .background(if (selected) accentColor.copy(alpha = 0.11f) else Color.Transparent)
            .border(
                width = if (selected) 1.15.dp else 0.85.dp,
                color = if (selected) accentColor.copy(alpha = 0.48f) else Color(0x1C0F172A),
                shape = shape
            )
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = text,
                    tint = if (selected) accentColor else LiquidPalette.TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = text,
                color = if (selected) accentColor else LiquidPalette.TextPrimary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
            if (!subText.isNullOrBlank()) {
                Text(
                    text = subText,
                    color = if (selected) accentColor.copy(alpha = 0.78f) else LiquidPalette.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun LiquidGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = LiquidPalette.TextPrimary,
    active: Boolean = false,
    accentColor: Color = LiquidPalette.VivoCobalt,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    LiquidGlassCard(
        modifier = Modifier.size(40.dp),
        cornerRadius = 20.dp,
        tint = if (active) accentColor.copy(alpha = 0.16f) else LiquidPalette.GlassWhiteElevated,
        highlightStrength = if (active) 1.15f else 0.95f,
        elevation = 4.dp,
        contentPadding = PaddingValues(0.dp),
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) accentColor else tint,
            modifier = Modifier
                .align(Alignment.Center)
                .size(19.dp)
        )
    }
}

/**
 * Authentic iOS 26 White Liquid Glass 3-segment capsule (降噪 · 关闭 · 通透).
 * Recessed cool-frost well with an elevated pure-white crystal sliding pill.
 */
@Composable
fun LiquidNoiseModeBar(
    currentMode: NoiseMode,
    accentColor: Color,
    onSelect: (NoiseMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val modes = listOf(NoiseMode.ANC, NoiseMode.OFF, NoiseMode.TRANSPARENCY)
    val selectedIndex = modes.indexOf(currentMode).coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(Color(0x11152138))
            .border(0.8.dp, Color(0xAAFFFFFF), CircleShape)
            .padding(4.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val segmentWidth = maxWidth / 3
            val thumbOffset by animateDpAsState(
                targetValue = segmentWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.74f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "ancThumbOffset"
            )

            // Raised crystal-white sliding glass thumb
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .shadow(
                        elevation = 6.dp,
                        shape = CircleShape,
                        ambientColor = Color(0x20152138),
                        spotColor = Color(0x18152138)
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFFFFFFF),
                                Color(0xFFF6F9FE)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White,
                                accentColor.copy(alpha = 0.22f)
                            )
                        ),
                        shape = CircleShape
                    )
            )

            Row(modifier = Modifier.fillMaxSize()) {
                modes.forEach { mode ->
                    val isSelected = mode == currentMode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!isSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSelect(mode)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.label,
                            color = if (isSelected) accentColor else LiquidPalette.TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
