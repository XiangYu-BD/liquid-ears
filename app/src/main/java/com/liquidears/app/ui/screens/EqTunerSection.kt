package com.liquidears.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidears.app.core.audio.EqEngineMode
import com.liquidears.app.core.audio.GlobalEqMath
import com.liquidears.app.core.audio.GlobalEqPreset
import com.liquidears.app.core.audio.GlobalEqState
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.EarbudState
import com.liquidears.app.core.model.VivoDeepXMode
import com.liquidears.app.ui.liquidglass.InsetGroupedDivider
import com.liquidears.app.ui.liquidglass.InsetGroupedSection
import com.liquidears.app.ui.liquidglass.InsetGroupedSelectorRow
import com.liquidears.app.ui.liquidglass.LiquidGlassCard
import com.liquidears.app.ui.liquidglass.LiquidGlassIconButton
import com.liquidears.app.ui.liquidglass.LiquidGlassPillButton
import com.liquidears.app.ui.liquidglass.LiquidGlassSlider
import com.liquidears.app.ui.liquidglass.LiquidSwitch
import com.liquidears.app.ui.theme.LiquidPalette

/**
 * Dedicated "声学" (Acoustics) Studio Tab:
 *  1) Phone-side 10-band Global EQ Console (smooth Bezier curve + wrap presets + anti-clipping)
 *  2) 10 slender Apple-style LiquidGlassSlider faders (-6.0 .. +6.0 dB, 0.5 dB detent)
 *  3) Clearly separated Brand Hardware DSP EQ (vivo DeepX / Sony built-in EQ with battery guidance)
 */
@Composable
fun AcousticsTabContent(
    state: EarbudState,
    eqState: GlobalEqState,
    accentColor: Color,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (GlobalEqPreset) -> Unit,
    onSetBandGain: (Int, Float) -> Unit,
    onSetAutoPreAmp: (Boolean) -> Unit,
    onResetFlat: () -> Unit,
    onSetVivoDeepX: (VivoDeepXMode) -> Unit,
    onOpenSonyEqSheet: () -> Unit
) {
    val activeBrand = state.device?.profileType?.brand ?: EarbudBrand.VIVO

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Hero 10-Band Frequency Curve & Preset Studio Card
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            tint = LiquidPalette.GlassWhiteCore,
            highlightStrength = 1.15f,
            elevation = 8.dp,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (eqState.enabled) accentColor.copy(alpha = 0.14f) else Color(0x0E0F172A)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "手机端声学调音台",
                                tint = if (eqState.enabled) accentColor else LiquidPalette.TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "手机端 10 段调音台",
                                color = LiquidPalette.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${eqState.preset.label} · ${eqState.engineMode.label}",
                                color = when (eqState.engineMode) {
                                    EqEngineMode.UNAVAILABLE -> LiquidPalette.BatteryRed
                                    EqEngineMode.SPEAKER_BYPASSED -> LiquidPalette.BatteryAmber
                                    else -> LiquidPalette.TextMuted
                                },
                                fontSize = 11.sp
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (eqState.preset != GlobalEqPreset.FLAT) {
                            LiquidGlassIconButton(
                                icon = Icons.Rounded.RestartAlt,
                                contentDescription = "恢复平坦",
                                tint = LiquidPalette.TextSecondary,
                                onClick = onResetFlat
                            )
                        }
                        LiquidSwitch(
                            checked = eqState.enabled,
                            onCheckedChange = onToggleEnabled,
                            accentColor = accentColor
                        )
                    }
                }

                // Airy Bezier Frequency Response Display
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xBDF2F6FC))
                        .border(0.9.dp, Color(0xD8FFFFFF), RoundedCornerShape(22.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EqFrequencyCurveCanvas(
                        bandsDb = eqState.bandsDb,
                        active = eqState.enabled,
                        accentColor = accentColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(114.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        listOf("31Hz", "125Hz", "500Hz", "2kHz", "8kHz", "16kHz").forEach { tick ->
                            Text(
                                text = tick,
                                color = LiquidPalette.TextMuted,
                                fontSize = 10.sp
                            )
                        }
                    }
                }

                // Balanced 2-row equal-weight preset grid (3 on row 1, 2 or 3 on row 2 — zero orphan pills!)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlobalEqPreset.selectablePresets.take(3).forEach { preset ->
                            LiquidGlassPillButton(
                                text = preset.label,
                                selected = eqState.preset == preset && eqState.enabled,
                                accentColor = accentColor,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelectPreset(preset) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlobalEqPreset.selectablePresets.drop(3).forEach { preset ->
                            LiquidGlassPillButton(
                                text = preset.label,
                                selected = eqState.preset == preset && eqState.enabled,
                                accentColor = accentColor,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelectPreset(preset) }
                            )
                        }
                        if (eqState.preset == GlobalEqPreset.CUSTOM) {
                            LiquidGlassPillButton(
                                text = "自定义",
                                selected = eqState.enabled,
                                accentColor = accentColor,
                                modifier = Modifier.weight(1f),
                                onClick = {}
                            )
                        }
                    }
                }

                // Preset description + Anti-clipping Pre-Amp row
                InsetGroupedDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "自动防削波 (${"%.1f".format(eqState.preAmpDb)} dB)",
                            color = LiquidPalette.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${eqState.preset.subtitle} · 按当前耳机独立记忆",
                            color = LiquidPalette.TextMuted,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    LiquidSwitch(
                        checked = eqState.autoPreAmp,
                        onCheckedChange = onSetAutoPreAmp,
                        accentColor = LiquidPalette.BatteryGreen
                    )
                }

                if (eqState.enabled && eqState.outputBypassed) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x16F59E0B))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "耳机未在线 · 手机外放已自动直通原声，连上耳机即刻恢复当前曲线",
                            color = Color(0xFFB45309),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (!eqState.lastError.isNullOrBlank()) {
                    Text(
                        text = eqState.lastError,
                        color = LiquidPalette.BatteryRed,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // 2. Direct 10-Band Precision Faders Card (Custom Slender LiquidGlassSlider)
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            tint = LiquidPalette.GlassWhiteCore,
            elevation = 6.dp,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "频段精调",
                        color = LiquidPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "±6.0 dB · 0.5 dB 步进",
                        color = LiquidPalette.TextMuted,
                        fontSize = 11.sp
                    )
                }

                GlobalEqMath.BAND_LABELS.forEachIndexed { idx, freqLabel ->
                    val gain = eqState.bandsDb.getOrElse(idx) { 0f }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${freqLabel}Hz",
                            color = LiquidPalette.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.width(48.dp)
                        )
                        LiquidGlassSlider(
                            value = gain,
                            onValueChange = { onSetBandGain(idx, it) },
                            valueRange = GlobalEqMath.MIN_DB..GlobalEqMath.MAX_DB,
                            accentColor = accentColor,
                            enabled = eqState.enabled,
                            centerZero = true,
                            step = 0.5f,
                            height = 32.dp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (gain == 0f) "0.0" else "%+.1f".format(gain),
                            color = when {
                                !eqState.enabled -> LiquidPalette.TextMuted
                                gain > 0.05f -> accentColor
                                gain < -0.05f -> LiquidPalette.TextSecondary
                                else -> LiquidPalette.TextMuted
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(42.dp)
                        )
                    }
                }
            }
        }

        // 3. Hardware Built-in Earbud EQ (clearly separated from phone-side 10-band EQ)
        if (activeBrand == EarbudBrand.VIVO && state.capabilities.supportsDeepXEq) {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                tint = LiquidPalette.GlassWhiteCore,
                elevation = 6.dp,
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "vivo 耳机内置 DeepX 音效",
                            color = LiquidPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "由耳机芯片端处理；使用上方手机调音台时建议保持「原声」避免叠加失真",
                            color = LiquidPalette.TextMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VivoDeepXMode.entries.take(2).forEach { mode ->
                            LiquidGlassPillButton(
                                text = mode.label,
                                selected = state.vivoDeepXMode == mode,
                                accentColor = LiquidPalette.VivoCobalt,
                                modifier = Modifier.weight(1f),
                                onClick = { onSetVivoDeepX(mode) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VivoDeepXMode.entries.drop(2).forEach { mode ->
                            LiquidGlassPillButton(
                                text = mode.label,
                                selected = state.vivoDeepXMode == mode,
                                accentColor = LiquidPalette.VivoCobalt,
                                modifier = Modifier.weight(1f),
                                onClick = { onSetVivoDeepX(mode) }
                            )
                        }
                    }
                }
            }
        } else if (activeBrand == EarbudBrand.SONY && state.capabilities.supportsSonyEq) {
            InsetGroupedSection(
                title = "Sony 耳机端内置均衡器",
                trailingHint = "耗耳机电 · 建议关闭"
            ) {
                InsetGroupedSelectorRow(
                    title = "耳机内置 EQ 预设",
                    subtitle = "老电芯推荐保持「关闭 (省电)」，优先用上方手机端调音台",
                    valueText = state.sonyEqPreset.label,
                    accentValue = if (state.sonyEqPreset.code == 0x00.toByte()) {
                        LiquidPalette.BatteryGreen
                    } else {
                        LiquidPalette.SonyCopper
                    },
                    onClick = onOpenSonyEqSheet
                )
            }
        }
    }
}

@Composable
private fun EqFrequencyCurveCanvas(
    bandsDb: List<Float>,
    active: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val norm = GlobalEqMath.normalizeBands(bandsDb)
    val curveColor = if (active) accentColor else LiquidPalette.TextMuted

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h * 0.5f

        // Subtle horizontal 0 dB and +/-3 dB reference hairlines
        drawLine(
            color = Color(0x22152138),
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = Color(0x10152138),
            start = Offset(0f, h * 0.25f),
            end = Offset(w, h * 0.25f),
            strokeWidth = 0.8.dp.toPx()
        )
        drawLine(
            color = Color(0x10152138),
            start = Offset(0f, h * 0.75f),
            end = Offset(w, h * 0.75f),
            strokeWidth = 0.8.dp.toPx()
        )

        val stepX = if (norm.size > 1) w / (norm.size - 1) else w
        val pts = norm.mapIndexed { i, db ->
            val x = i * stepX
            val normalizedY = ((GlobalEqMath.MAX_DB - db) / (GlobalEqMath.MAX_DB - GlobalEqMath.MIN_DB))
                .coerceIn(0.08f, 0.92f)
            Offset(x, normalizedY * h)
        }

        if (pts.size >= 2) {
            val strokePath = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 0 until pts.lastIndex) {
                    val p0 = pts[i]
                    val p1 = pts[i + 1]
                    val cx = (p0.x + p1.x) * 0.5f
                    cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
            }

            val fillPath = Path().apply {
                addPath(strokePath)
                lineTo(pts.last().x, midY)
                lineTo(pts.first().x, midY)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        curveColor.copy(alpha = if (active) 0.24f else 0.08f),
                        curveColor.copy(alpha = 0.02f)
                    )
                )
            )
            drawPath(
                path = strokePath,
                color = curveColor,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
            )

            // Crisp optical glass control dots
            pts.forEach { pt ->
                drawCircle(
                    color = Color.White,
                    radius = 4.2.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = curveColor,
                    radius = 2.4.dp.toPx(),
                    center = pt
                )
            }
        }
    }
}
