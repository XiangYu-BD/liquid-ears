package com.liquidears.app.ui.liquidglass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidears.app.ui.theme.LiquidPalette
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DashboardTab(val label: String, val icon: ImageVector) {
    EARBUD("耳机", Icons.Rounded.Headphones),
    ACOUSTICS("声学", Icons.Rounded.GraphicEq),
    CONTROLS("操控", Icons.Rounded.Tune)
}

/**
 * Apple iOS 26 style Floating White Liquid Glass bottom tab capsule.
 * Sits gracefully above the system gesture bar with an AGSL-lit translucent crystal shell
 * and a spring-sliding raised glass lens pill under the selected destination.
 */
@Composable
fun FloatingLiquidTabBar(
    selectedTab: DashboardTab,
    accentColor: Color,
    onSelectTab: (DashboardTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val tabs = DashboardTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    LiquidGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(Color(0xF4F7FAFE)),
        cornerRadius = 32.dp,
        tint = Color(0xF2FAFBFD),
        highlightStrength = 1.3f,
        elevation = 16.dp,
        contentPadding = PaddingValues(5.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val slotWidth = maxWidth / tabs.size
            val lensOffset by animateDpAsState(
                targetValue = slotWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "tabLensOffset"
            )

            // Raised crystal-white sliding glass lens under active tab
            Box(
                modifier = Modifier
                    .offset(x = lensOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .shadow(
                        elevation = 7.dp,
                        shape = CircleShape,
                        ambientColor = Color(0x22152138),
                        spotColor = Color(0x1A152138)
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFFFFFFFF),
                                Color(0xFFF3F7FE)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White,
                                accentColor.copy(alpha = 0.24f)
                            )
                        ),
                        shape = CircleShape
                    )
            )

            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val itemScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.0f else 0.94f,
                        animationSpec = spring(
                            dampingRatio = 0.70f,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "tabScale"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) accentColor else LiquidPalette.TextSecondary,
                        animationSpec = tween(200),
                        label = "tabColor"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!isSelected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectTab(tab)
                                }
                            }
                            .graphicsLayer {
                                scaleX = itemScale
                                scaleY = itemScale
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = contentColor,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            color = contentColor,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Slender Apple iOS-style Liquid Glass Slider.
 * Replaces chunky Material 3 track bricks and trailing stop-dots with a crisp 4.5dp frosted track,
 * optional bipolar center-zero fill (ideal for EQ faders), and a luminous white floating crystal knob.
 */
@Composable
fun LiquidGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    centerZero: Boolean = false,
    step: Float? = null,
    height: Dp = 34.dp
) {
    val haptic = LocalHapticFeedback.current
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentValue by rememberUpdatedState(value)
    var isDragging by remember { mutableStateOf(false) }
    var lastQuantized by remember { mutableFloatStateOf(value) }

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val zeroFraction = if (centerZero) {
        ((0f - valueRange.start) / span).coerceIn(0f, 1f)
    } else 0f

    val thumbRadiusTarget = if (isDragging) 11.5.dp else 9.5.dp
    val thumbRadius by animateDpAsState(
        targetValue = thumbRadiusTarget,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "sliderThumb"
    )

    fun emitFromFraction(rawFrac: Float) {
        val clamped = rawFrac.coerceIn(0f, 1f)
        val rawVal = valueRange.start + clamped * span
        val quantized = if (step != null && step > 0f) {
            ((rawVal / step).roundToInt() * step).coerceIn(valueRange.start, valueRange.endInclusive)
        } else {
            rawVal
        }
        if (abs(quantized - lastQuantized) > 0.001f) {
            lastQuantized = quantized
            if (step != null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            currentOnChange(quantized)
        } else if (abs(quantized - currentValue) > 0.001f) {
            currentOnChange(quantized)
        }
    }

    val activeFillColor = if (enabled) accentColor else LiquidPalette.TextMuted.copy(alpha = 0.5f)
    val trackBgColor = Color(0x17152138)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(valueRange, step) {
                detectTapGestures { offset ->
                    val padPx = 12.dp.toPx()
                    val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                    val frac = (offset.x - padPx) / usable
                    emitFromFraction(frac)
                }
            }
            .pointerInput(valueRange, step) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        lastQuantized = currentValue
                        val padPx = 12.dp.toPx()
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        emitFromFraction((offset.x - padPx) / usable)
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val padPx = 12.dp.toPx()
                        val usable = (size.width - padPx * 2f).coerceAtLeast(1f)
                        emitFromFraction((change.position.x - padPx) / usable)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padPx = 12.dp.toPx()
            val trackH = 4.5.dp.toPx()
            val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
            val cy = size.height * 0.5f
            val thumbX = padPx + fraction * usableW

            // Base frosted recessed track
            drawRoundRect(
                color = trackBgColor,
                topLeft = Offset(padPx, cy - trackH * 0.5f),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackH * 0.5f, trackH * 0.5f)
            )

            // Center 0 dB hairline tick for bipolar EQ faders
            if (centerZero) {
                val zeroX = padPx + zeroFraction * usableW
                drawRoundRect(
                    color = Color(0x36152138),
                    topLeft = Offset(zeroX - 0.8.dp.toPx(), cy - 5.dp.toPx()),
                    size = Size(1.6.dp.toPx(), 10.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                )
            }

            // Active glowing fill segment
            val fillStartX = if (centerZero) {
                padPx + minOf(zeroFraction, fraction) * usableW
            } else {
                padPx
            }
            val fillEndX = if (centerZero) {
                padPx + maxOf(zeroFraction, fraction) * usableW
            } else {
                thumbX
            }
            val fillW = (fillEndX - fillStartX).coerceAtLeast(0f)
            if (fillW > 0.5f) {
                drawRoundRect(
                    color = activeFillColor,
                    topLeft = Offset(fillStartX, cy - trackH * 0.5f),
                    size = Size(fillW, trackH),
                    cornerRadius = CornerRadius(trackH * 0.5f, trackH * 0.5f)
                )
            }

            // Soft contact shadow + luminous white molded glass thumb
            val r = thumbRadius.toPx()
            drawCircle(
                color = Color(0x28101A2E),
                radius = r + 2.dp.toPx(),
                center = Offset(thumbX, cy + 1.5.dp.toPx())
            )
            drawCircle(
                color = Color(0x16101A2E),
                radius = r + 4.dp.toPx(),
                center = Offset(thumbX, cy + 2.5.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = r,
                center = Offset(thumbX, cy)
            )
            // Subtle accent halo ring while dragging
            if (isDragging && enabled) {
                drawCircle(
                    color = activeFillColor.copy(alpha = 0.25f),
                    radius = r - 1.dp.toPx(),
                    center = Offset(thumbX, cy),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.4.dp.toPx())
                )
            } else {
                drawCircle(
                    color = Color(0x180F172A),
                    radius = r - 0.5.dp.toPx(),
                    center = Offset(thumbX, cy),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8.dp.toPx())
                )
            }
        }
    }
}

/**
 * Compact iOS-proportioned toggle switch with spring-animated floating crystal thumb.
 */
@Composable
fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) accentColor else Color(0x24152138),
        animationSpec = tween(220),
        label = "switchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 21.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "switchThumb"
    )

    Box(
        modifier = modifier
            .width(48.dp)
            .height(28.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clip(CircleShape)
            .background(trackColor)
            .border(0.7.dp, Color(0x45FFFFFF), CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .shadow(
                    elevation = 3.dp,
                    shape = CircleShape,
                    ambientColor = Color(0x280F172A),
                    spotColor = Color(0x200F172A)
                )
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/**
 * Authentic iOS AirPods Settings inset grouped card container with optional header label.
 */
@Composable
fun InsetGroupedSection(
    title: String,
    trailingHint: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = LiquidPalette.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            if (!trailingHint.isNullOrBlank()) {
                Text(
                    text = trailingHint,
                    color = LiquidPalette.TextMuted,
                    fontSize = 11.sp
                )
            }
        }
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            tint = LiquidPalette.GlassWhiteCore,
            elevation = 6.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
fun InsetGroupedDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(Color(0x140F172A))
    )
}

@Composable
fun InsetGroupedSelectorRow(
    title: String,
    valueText: String,
    subtitle: String? = null,
    accentValue: Color = LiquidPalette.TextSecondary,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (enabled) 1f else 0.6f }
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = LiquidPalette.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = LiquidPalette.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = valueText,
                color = accentValue,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = LiquidPalette.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun InsetGroupedSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    accentColor: Color,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (enabled) 1f else 0.6f }
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = LiquidPalette.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = LiquidPalette.TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        LiquidSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            accentColor = accentColor,
            enabled = enabled
        )
    }
}

data class SheetOption(
    val id: String,
    val label: String,
    val subtitle: String? = null
)

/**
 * Zero-bleed-through porcelain White Liquid Glass choice bottom sheet.
 * Replaces clipped horizontal pill strips so every option is fully visible and effortless to tap.
 */
@Composable
fun LiquidOptionSheet(
    title: String,
    subtitle: String? = null,
    options: List<SheetOption>,
    selectedId: String,
    accentColor: Color,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x520F172A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        LiquidGlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(Color(0xFAFAFBFD))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            cornerRadius = 32.dp,
            tint = Color(0xF8FFFFFF),
            highlightStrength = 1.15f,
            elevation = 20.dp,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // iOS grabber bar
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color(0x28152138))
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = LiquidPalette.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                color = LiquidPalette.TextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                    LiquidGlassIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = LiquidPalette.TextSecondary,
                        onClick = onDismiss
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                options.forEach { opt ->
                    val selected = opt.id == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (selected) accentColor.copy(alpha = 0.11f) else Color(0x090F172A)
                            )
                            .border(
                                width = if (selected) 1.dp else 0.6.dp,
                                color = if (selected) accentColor.copy(alpha = 0.42f) else Color(0x120F172A),
                                shape = RoundedCornerShape(18.dp)
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(opt.id)
                                onDismiss()
                            }
                            .padding(horizontal = 15.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = opt.label,
                                color = if (selected) accentColor else LiquidPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                            if (!opt.subtitle.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = opt.subtitle,
                                    color = LiquidPalette.TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        if (selected) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "已选中",
                                tint = accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
