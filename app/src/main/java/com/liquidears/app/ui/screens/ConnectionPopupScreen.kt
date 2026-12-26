package com.liquidears.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidears.app.core.model.ConnectionState
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.EarbudProfileType
import com.liquidears.app.core.model.EarbudState
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.ProximityDiscovery
import com.liquidears.app.ui.liquidglass.EarbudHeroIllustration
import com.liquidears.app.ui.liquidglass.LiquidGlassCard
import com.liquidears.app.ui.liquidglass.LiquidGlassIconButton
import com.liquidears.app.ui.liquidglass.LiquidGlassPillButton
import com.liquidears.app.ui.liquidglass.LiquidNoiseModeBar
import com.liquidears.app.ui.theme.LiquidPalette

/**
 * Authentic iPhone AirPods-style White Unified Liquid Glass floating bottom sheet popup.
 * Supports:
 *  - Proximity Discovery Mode (BLE open-lid near phone -> 1-tap connect)
 *  - Live Connected / Demo Mode (3D studio render + L/R/Case battery rings + instant Noise Control)
 *  - Honest Disconnected Mode (prompts quick reconnect instead of fake connected status)
 */
@Composable
fun ConnectionPopupScreen(
    state: EarbudState,
    proximityDiscovery: ProximityDiscovery? = null,
    proximityFallbackName: String? = null,
    onConnectProximity: () -> Unit = {},
    onRefreshActive: () -> Unit = {},
    onSetNoiseMode: (NoiseMode) -> Unit,
    onOpenFullApp: () -> Unit,
    onDismiss: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val isProximity = proximityDiscovery != null
    val activeProfile = proximityDiscovery?.profileType
        ?: state.device?.profileType
        ?: EarbudProfileType.VIVO_TWS_3_PRO
    val brand = activeProfile.brand
    val accent = if (brand == EarbudBrand.SONY) LiquidPalette.SonyCopper else LiquidPalette.VivoCobalt
    val isLiveReady = state.connectionState == ConnectionState.CONNECTED || state.device?.isMock == true

    val subtitleText = when {
        isProximity -> {
            val prox = proximityDiscovery!!
            if (prox.isBonded) "开盖靠近手机 · 已配对 (${prox.rssi} dBm)"
            else "发现附近新耳机 (${prox.rssi} dBm)"
        }
        state.device?.isMock == true -> {
            "演示预览" + (state.audioCodec?.let { " · $it" } ?: "")
        }
        state.connectionState == ConnectionState.CONNECTED -> {
            "已连接" + (state.audioCodec?.let { " · $it" } ?: "")
        }
        else -> state.transportLabel
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = spring(
                    dampingRatio = 0.74f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        ) {
            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(36.dp))
                    .background(Color(0xFAFAFBFD))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                cornerRadius = 36.dp,
                tint = Color(0xFAFFFFFF),
                highlightStrength = 1.25f,
                elevation = 20.dp,
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(modifier = Modifier.width(40.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = proximityDiscovery?.displayName
                                    ?: proximityFallbackName
                                    ?: state.device?.name
                                    ?: "LiquidEars",
                                color = LiquidPalette.TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = subtitleText,
                                color = LiquidPalette.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        LiquidGlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "关闭弹窗",
                            tint = LiquidPalette.TextSecondary,
                            onClick = onDismiss
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    EarbudHeroIllustration(
                        profileType = activeProfile,
                        noiseMode = if (isProximity) NoiseMode.ANC else state.noiseMode,
                        size = 166.dp
                    )

                    if (isProximity) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (proximityDiscovery!!.isBonded) {
                                "点击下方按钮立即连接音频与降噪控制"
                            } else {
                                "点击前往系统蓝牙配对，配对后自动接管控制"
                            },
                            color = LiquidPalette.TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassPillButton(
                                text = "稍后",
                                selected = false,
                                modifier = Modifier.weight(1f),
                                onClick = onDismiss
                            )
                            LiquidGlassPillButton(
                                text = if (proximityDiscovery.isBonded) "一键连接" else "去配对",
                                selected = true,
                                accentColor = accent,
                                icon = Icons.AutoMirrored.Rounded.BluetoothSearching,
                                modifier = Modifier.weight(1.4f),
                                onClick = onConnectProximity
                            )
                        }
                    } else if (isLiveReady) {
                        BatteryRingStrip(
                            left = state.battery.left,
                            right = state.battery.right,
                            caseBat = state.battery.case,
                            isConnected = state.connectionState == ConnectionState.CONNECTED
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        LiquidNoiseModeBar(
                            currentMode = state.noiseMode,
                            accentColor = accent,
                            onSelect = onSetNoiseMode
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassPillButton(
                                text = "高级控制",
                                selected = false,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenFullApp
                            )
                            LiquidGlassPillButton(
                                text = "完成",
                                selected = true,
                                accentColor = accent,
                                modifier = Modifier.weight(1f),
                                onClick = onDismiss
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = state.lastError ?: "请确认耳机已开盖或取出佩戴，然后点击重试",
                            color = LiquidPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassPillButton(
                                text = "打开主界面",
                                selected = false,
                                modifier = Modifier.weight(1f),
                                onClick = onOpenFullApp
                            )
                            LiquidGlassPillButton(
                                text = "重新连接",
                                selected = true,
                                accentColor = accent,
                                icon = Icons.Rounded.Refresh,
                                modifier = Modifier.weight(1f),
                                onClick = onRefreshActive
                            )
                        }
                    }
                }
            }
        }
    }
}
