package com.liquidears.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidears.app.core.audio.GlobalEqPreset
import com.liquidears.app.core.audio.GlobalEqState
import com.liquidears.app.core.driver.DriverRegistry
import com.liquidears.app.core.model.BatteryComponent
import com.liquidears.app.core.model.ConnectionState
import com.liquidears.app.core.model.DiscoveredEarbud
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.EarbudProfileType
import com.liquidears.app.core.model.EarbudState
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.SonyAutoPowerOff
import com.liquidears.app.core.model.SonyEqPreset
import com.liquidears.app.core.model.SonyLinkPriority
import com.liquidears.app.core.model.SonyTouchPreset
import com.liquidears.app.core.model.VivoAncDepth
import com.liquidears.app.core.model.VivoDeepXMode
import com.liquidears.app.core.model.VivoLongPressAction
import com.liquidears.app.core.model.VivoTapAction
import com.liquidears.app.core.model.VivoTransparencyMode
import com.liquidears.app.core.model.VivoWireProfile
import com.liquidears.app.ui.liquidglass.AuroraFluidBackdrop
import com.liquidears.app.ui.liquidglass.DashboardTab
import com.liquidears.app.ui.liquidglass.EarbudHeroIllustration
import com.liquidears.app.ui.liquidglass.FloatingLiquidTabBar
import com.liquidears.app.ui.liquidglass.InsetGroupedDivider
import com.liquidears.app.ui.liquidglass.InsetGroupedSection
import com.liquidears.app.ui.liquidglass.InsetGroupedSelectorRow
import com.liquidears.app.ui.liquidglass.InsetGroupedSwitchRow
import com.liquidears.app.ui.liquidglass.LiquidGlassCard
import com.liquidears.app.ui.liquidglass.LiquidGlassIconButton
import com.liquidears.app.ui.liquidglass.LiquidGlassPillButton
import com.liquidears.app.ui.liquidglass.LiquidGlassSlider
import com.liquidears.app.ui.liquidglass.LiquidNoiseModeBar
import com.liquidears.app.ui.liquidglass.LiquidOptionSheet
import com.liquidears.app.ui.liquidglass.LiquidSwitch
import com.liquidears.app.ui.liquidglass.SheetOption
import com.liquidears.app.ui.theme.LiquidPalette

private enum class ActiveChoiceSheet {
    VIVO_LEFT_TAP,
    VIVO_RIGHT_TAP,
    VIVO_LONG_PRESS,
    SONY_LEFT_TOUCH,
    SONY_RIGHT_TOUCH,
    SONY_LINK_PRIORITY,
    SONY_EQ_PRESET,
    SONY_AUTO_POWER_OFF
}

@Composable
fun MainDashboardScreen(
    state: EarbudState,
    eqState: GlobalEqState,
    bondedEarbuds: List<DiscoveredEarbud>,
    connectedDeviceIds: Set<String>,
    demoEarbuds: List<DiscoveredEarbud>,
    hasBluetoothPermission: Boolean,
    hasOverlayPermission: Boolean,
    autoPopupEnabled: Boolean,
    companionServiceEnabled: Boolean,
    proximityScanEnabled: Boolean,
    onRequestPermission: () -> Unit,
    onRefreshBonded: () -> Unit,
    onSelectDevice: (DiscoveredEarbud) -> Unit,
    onRefreshActive: () -> Unit,
    onSetNoiseMode: (NoiseMode) -> Unit,
    onSetVivoAncDepth: (VivoAncDepth) -> Unit,
    onSetVivoTransparencyMode: (VivoTransparencyMode) -> Unit,
    onSetVivoWireProfile: (VivoWireProfile) -> Unit,
    onSetSpatialAudio: (Boolean) -> Unit,
    onSetLowLatency: (Boolean) -> Unit,
    onSetVivoDeepX: (VivoDeepXMode) -> Unit,
    onSetVivoDoubleTap: (Boolean, VivoTapAction) -> Unit,
    onSetVivoLongPress: (VivoLongPressAction) -> Unit,
    onSetFindEarbuds: (Boolean) -> Unit,
    onSetSonyAmbient: (NoiseMode, Boolean, Int, Boolean) -> Unit,
    onSetSonyDseeHx: (Boolean) -> Unit,
    onSetSonyLinkPriority: (SonyLinkPriority) -> Unit,
    onSetSonyEqPreset: (SonyEqPreset) -> Unit,
    onSetSonyAutoPowerOff: (SonyAutoPowerOff) -> Unit,
    onSetSonyTouchAssign: (SonyTouchPreset, SonyTouchPreset) -> Unit,
    onSetSonyPauseWhenTakenOff: (Boolean) -> Unit,
    onSetEqEnabled: (Boolean) -> Unit,
    onSelectEqPreset: (GlobalEqPreset) -> Unit,
    onSetEqBandGain: (Int, Float) -> Unit,
    onSetEqAutoPreAmp: (Boolean) -> Unit,
    onResetEqFlat: () -> Unit,
    onSetAutoPopupEnabled: (Boolean) -> Unit,
    onSetCompanionServiceEnabled: (Boolean) -> Unit,
    onSetProximityScanEnabled: (Boolean) -> Unit,
    onOpenOverlayPermissionSettings: () -> Unit,
    onOpenAppPermissionSettings: () -> Unit,
    onPreviewPopup: () -> Unit,
    onResetBatteryHealth: () -> Unit,
    onSendRawHex: (String) -> Unit,
    onClearLogs: () -> Unit
) {
    val activeBrand = state.device?.profileType?.brand ?: EarbudBrand.VIVO
    val accentColor = when {
        state.noiseMode == NoiseMode.TRANSPARENCY -> LiquidPalette.TransparencyWarm
        activeBrand == EarbudBrand.SONY -> LiquidPalette.SonyCopper
        else -> LiquidPalette.VivoCobalt
    }

    var selectedTab by rememberSaveable { mutableStateOf(DashboardTab.EARBUD) }
    var showProtocolLab by remember { mutableStateOf(false) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var activeSheet by remember { mutableStateOf<ActiveChoiceSheet?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Unified Porcelain-White Pearl Fluid Backdrop
        AuroraFluidBackdrop(
            brand = activeBrand,
            noiseMode = state.noiseMode
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Minimal Apple-style Top Bar: Single Elevated Device Capsule + Quiet Refresh Glass Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LiquidGlassCard(
                    cornerRadius = 22.dp,
                    tint = LiquidPalette.GlassWhiteElevated,
                    elevation = 5.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                    onClick = {
                        onRefreshBonded()
                        showDevicePicker = true
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val dotColor = when {
                            state.device?.isMock == true -> accentColor
                            state.connectionState == ConnectionState.CONNECTED -> LiquidPalette.BatteryGreen
                            state.connectionState == ConnectionState.CONNECTING ||
                                state.connectionState == ConnectionState.HANDSHAKING -> LiquidPalette.BatteryAmber
                            state.connectionState == ConnectionState.ERROR -> LiquidPalette.BatteryRed
                            else -> LiquidPalette.TextMuted
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = state.device?.name ?: "选择耳机",
                            color = LiquidPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.device?.isMock == true) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color(0x120F172A))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "演示",
                                    color = LiquidPalette.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "切换耳机",
                            tint = LiquidPalette.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                LiquidGlassIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "刷新耳机状态",
                    tint = LiquidPalette.TextSecondary,
                    onClick = onRefreshActive
                )
            }

            // Runtime Bluetooth Permission Banner (shown only if permission not yet granted)
            if (!hasBluetoothPermission) {
                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .padding(bottom = 10.dp),
                    cornerRadius = 22.dp,
                    tint = Color(0xF0FFF8ED),
                    elevation = 4.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "需要蓝牙连接权限",
                                color = LiquidPalette.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "授权后自动连接已配对的 vivo / Sony 及通用蓝牙耳机",
                                color = LiquidPalette.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        LiquidGlassPillButton(
                            text = "去授权",
                            selected = true,
                            accentColor = LiquidPalette.VivoCobalt,
                            onClick = onRequestPermission
                        )
                    }
                }
            }

            // Main Tab Content with gentle Apple-style crossfade & generous clearance for floating tab capsule
            Crossfade(
                targetState = selectedTab,
                animationSpec = tween(220),
                label = "dashboardTabFade",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { tab ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp)
                        .padding(top = 4.dp, bottom = 114.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (tab) {
                        DashboardTab.EARBUD -> EarbudHomeTab(
                            state = state,
                            accentColor = accentColor,
                            onRefreshActive = onRefreshActive,
                            onSetNoiseMode = onSetNoiseMode,
                            onSetVivoAncDepth = onSetVivoAncDepth,
                            onSetVivoTransparencyMode = onSetVivoTransparencyMode,
                            onSetSpatialAudio = onSetSpatialAudio,
                            onSetLowLatency = onSetLowLatency,
                            onSetFindEarbuds = onSetFindEarbuds,
                            onSetSonyAmbient = onSetSonyAmbient,
                            onSetSonyDseeHx = onSetSonyDseeHx,
                            onResetBatteryHealth = onResetBatteryHealth
                        )

                        DashboardTab.ACOUSTICS -> AcousticsTabContent(
                            state = state,
                            eqState = eqState,
                            accentColor = accentColor,
                            onToggleEnabled = onSetEqEnabled,
                            onSelectPreset = onSelectEqPreset,
                            onSetBandGain = onSetEqBandGain,
                            onSetAutoPreAmp = onSetEqAutoPreAmp,
                            onResetFlat = onResetEqFlat,
                            onSetVivoDeepX = onSetVivoDeepX,
                            onOpenSonyEqSheet = { activeSheet = ActiveChoiceSheet.SONY_EQ_PRESET }
                        )

                        DashboardTab.CONTROLS -> ControlsTabContent(
                            state = state,
                            accentColor = accentColor,
                            hasOverlayPermission = hasOverlayPermission,
                            autoPopupEnabled = autoPopupEnabled,
                            companionServiceEnabled = companionServiceEnabled,
                            proximityScanEnabled = proximityScanEnabled,
                            onOpenSheet = { activeSheet = it },
                            onSetSonyPauseWhenTakenOff = onSetSonyPauseWhenTakenOff,
                            onSetAutoPopupEnabled = onSetAutoPopupEnabled,
                            onSetCompanionServiceEnabled = onSetCompanionServiceEnabled,
                            onSetProximityScanEnabled = onSetProximityScanEnabled,
                            onOpenOverlayPermissionSettings = onOpenOverlayPermissionSettings,
                            onOpenAppPermissionSettings = onOpenAppPermissionSettings,
                            onPreviewPopup = onPreviewPopup,
                            onOpenProtocolLab = { showProtocolLab = true }
                        )
                    }
                }
            }
        }

        // Soft porcelain dissolve gradient behind the floating Liquid Glass tab capsule
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(114.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            LiquidPalette.PorcelainBase.copy(alpha = 0.88f),
                            LiquidPalette.PorcelainBase.copy(alpha = 0.98f)
                        )
                    )
                )
        )

        // Apple iOS 26 Floating White Liquid Glass Bottom Tab Capsule
        FloatingLiquidTabBar(
            selectedTab = selectedTab,
            accentColor = accentColor,
            onSelectTab = { selectedTab = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp)
        )

        // Opaque Porcelain White Liquid Glass Device Picker Overlay (with live online badges)
        if (showDevicePicker) {
            DevicePickerOverlay(
                activeDeviceId = state.device?.id,
                bondedEarbuds = bondedEarbuds,
                connectedDeviceIds = connectedDeviceIds,
                demoEarbuds = demoEarbuds,
                accentColor = accentColor,
                onSelect = { dev ->
                    showDevicePicker = false
                    onSelectDevice(dev)
                },
                onRefreshBonded = onRefreshBonded,
                onDismiss = { showDevicePicker = false }
            )
        }

        // Opaque Porcelain iOS Choice Sheet for gestures, EQ, Link Priority & Auto Power Off
        activeSheet?.let { sheet ->
            when (sheet) {
                ActiveChoiceSheet.VIVO_LEFT_TAP -> LiquidOptionSheet(
                    title = "左耳双击功能",
                    subtitle = "实时写入 vivo 耳机触控配置",
                    options = VivoTapAction.entries.map { SheetOption(it.name, it.label) },
                    selectedId = state.vivoLeftDoubleTap.name,
                    accentColor = LiquidPalette.VivoCobalt,
                    onSelect = { id ->
                        VivoTapAction.entries.firstOrNull { it.name == id }?.let { onSetVivoDoubleTap(true, it) }
                    },
                    onDismiss = { activeSheet = null }
                )

                ActiveChoiceSheet.VIVO_RIGHT_TAP -> LiquidOptionSheet(
                    title = "右耳双击功能",
                    subtitle = "实时写入 vivo 耳机触控配置",
                    options = VivoTapAction.entries.map { SheetOption(it.name, it.label) },
                    selectedId = state.vivoRightDoubleTap.name,
                    accentColor = LiquidPalette.VivoCobalt,
                    onSelect = { id ->
                        VivoTapAction.entries.firstOrNull { it.name == id }?.let { onSetVivoDoubleTap(false, it) }
                    },
                    onDismiss = { activeSheet = null }
                )

                ActiveChoiceSheet.VIVO_LONG_PRESS -> LiquidOptionSheet(
                    title = "长按耳机柄功能",
                    subtitle = "左右耳柄长按触发",
                    options = VivoLongPressAction.entries.map { SheetOption(it.name, it.label) },
                    selectedId = state.vivoLongPressAction.name,
                    accentColor = LiquidPalette.VivoCobalt,
                    onSelect = { id ->
                        VivoLongPressAction.entries.firstOrNull { it.name == id }?.let(onSetVivoLongPress)
                    },
                    onDismiss = { activeSheet = null }
                )

                ActiveChoiceSheet.SONY_LEFT_TOUCH -> LiquidOptionSheet(
                    title = "左耳触摸板功能",
                    subtitle = "Sony WF-1000XM3 左侧触控传感器",
                    options = SonyTouchPreset.entries.map { SheetOption(it.name, it.label, it.gestureHint) },
                    selectedId = state.sonyLeftTouchPreset.name,
                    accentColor = LiquidPalette.SonyCopper,
                    onSelect = { id ->
                        SonyTouchPreset.entries.firstOrNull { it.name == id }?.let {
                            onSetSonyTouchAssign(it, state.sonyRightTouchPreset)
                        }
                    },
                    onDismiss = { activeSheet = null }
                )

                ActiveChoiceSheet.SONY_RIGHT_TOUCH -> LiquidOptionSheet(
                    title = "右耳触摸板功能",
                    subtitle = "Sony WF-1000XM3 右侧触控传感器",
                    options = SonyTouchPreset.entries.map { SheetOption(it.name, it.label, it.gestureHint) },
                    selectedId = state.sonyRightTouchPreset.name,
                    accentColor = LiquidPalette.SonyCopper,
                    onSelect = { id ->
                        SonyTouchPreset.entries.firstOrNull { it.name == id }?.let {
                            onSetSonyTouchAssign(state.sonyLeftTouchPreset, it)
                        }
                    },
                    onDismiss = { activeSheet = null }
                )

                ActiveChoiceSheet.SONY_LINK_PRIORITY -> LiquidOptionSheet(
                    title = "蓝牙连接优先级",
                    subtitle = "稳定优先可减少复杂环境下的偶发断连并略省电",
                    options = SonyLinkPriority.entries.map { SheetOption(it.name, it.label) },
                    selectedId = state.sonyLinkPriority.name,
                    accentColor = LiquidPalette.SonyCopper,
                    onSelect = { id ->
                        SonyLinkPriority.entries.firstOrNull { it.name == id }?.let(onSetSonyLinkPriority)
                    },
                    onDismiss = { activeSheet = null }
                )

                ActiveChoiceSheet.SONY_EQ_PRESET -> LiquidOptionSheet(
                    title = "Sony 耳机内置 EQ",
                    subtitle = "开启耳机内置 EQ 会增加老电芯耗电，日常推荐「关闭 (省电)」",
                    options = SonyEqPreset.entries.map { SheetOption(it.name, it.label) },
                    selectedId = state.sonyEqPreset.name,
                    accentColor = LiquidPalette.SonyCopper,
                    onSelect = { id ->
                        SonyEqPreset.entries.firstOrNull { it.name == id }?.let(onSetSonyEqPreset)
                    },
                    onDismiss = { activeSheet = null }
                )

                ActiveChoiceSheet.SONY_AUTO_POWER_OFF -> LiquidOptionSheet(
                    title = "摘下后自动关机定时",
                    subtitle = "长时间未佩戴时自动关机保护电芯",
                    options = SonyAutoPowerOff.entries.map { SheetOption(it.name, it.label) },
                    selectedId = state.sonyAutoPowerOff.name,
                    accentColor = LiquidPalette.SonyCopper,
                    onSelect = { id ->
                        SonyAutoPowerOff.entries.firstOrNull { it.name == id }?.let(onSetSonyAutoPowerOff)
                    },
                    onDismiss = { activeSheet = null }
                )
            }
        }

        // Hidden Geek Drawer: Protocol Lab Sheet (opaque porcelain backed)
        if (showProtocolLab) {
            ProtocolLabOverlay(
                state = state,
                onDismiss = { showProtocolLab = false },
                onSelectVivoProfile = onSetVivoWireProfile,
                onSendRawHex = onSendRawHex,
                onRefresh = onRefreshActive,
                onClearLogs = onClearLogs
            )
        }
    }
}

/**
 * Tab 1 ("耳机"): Tranquil 1-screen AirPods-grade overview:
 *  - Sculptural White Liquid Glass Hero Card with 3D studio hardware render + unified status + 3 battery rings
 *  - Noise Control Card with spring-sliding glass capsule + brand sub-controls
 *  - Compact high-frequency quick controls (vivo spatial/low-latency/find OR Sony DSEE HX + battery health)
 */
@Composable
private fun EarbudHomeTab(
    state: EarbudState,
    accentColor: Color,
    onRefreshActive: () -> Unit,
    onSetNoiseMode: (NoiseMode) -> Unit,
    onSetVivoAncDepth: (VivoAncDepth) -> Unit,
    onSetVivoTransparencyMode: (VivoTransparencyMode) -> Unit,
    onSetSpatialAudio: (Boolean) -> Unit,
    onSetLowLatency: (Boolean) -> Unit,
    onSetFindEarbuds: (Boolean) -> Unit,
    onSetSonyAmbient: (NoiseMode, Boolean, Int, Boolean) -> Unit,
    onSetSonyDseeHx: (Boolean) -> Unit,
    onResetBatteryHealth: () -> Unit
) {
    val activeBrand = state.device?.profileType?.brand ?: EarbudBrand.VIVO

    // 1. Unified Sculptural Hero + Battery White Liquid Glass Card
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 32.dp,
        tint = LiquidPalette.GlassWhiteCore,
        highlightStrength = 1.2f,
        elevation = 10.dp,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            EarbudHeroIllustration(
                profileType = state.device?.profileType ?: EarbudProfileType.VIVO_TWS_3_PRO,
                noiseMode = state.noiseMode,
                size = 192.dp
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Single concise hardware status & telemetry line (no duplicate device name clutter)
            val statusSummary = buildList {
                when {
                    state.device?.isMock == true -> add("演示预览")
                    state.connectionState == ConnectionState.CONNECTED -> add("已连接")
                    state.connectionState == ConnectionState.HANDSHAKING -> add("正在握手中…")
                    state.connectionState == ConnectionState.CONNECTING -> add("正在连接…")
                    else -> add(state.transportLabel)
                }
                if (state.connectionState == ConnectionState.CONNECTED || state.device?.isMock == true) {
                    state.audioCodec?.let { add(it) }
                    state.firmwareVersion?.let { add("固件 $it") }
                }
            }.joinToString(" · ")

            Text(
                text = statusSummary,
                color = LiquidPalette.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!state.lastError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x14EF4444))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.lastError,
                        color = Color(0xFFB91C1C),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    LiquidGlassPillButton(
                        text = "重试",
                        selected = false,
                        accentColor = accentColor,
                        onClick = onRefreshActive
                    )
                }
            } else if (state.connectionState == ConnectionState.DISCONNECTED && state.device?.isMock != true) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x0B0F172A))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "开盖或取出佩戴后自动连上",
                        color = LiquidPalette.TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    LiquidGlassPillButton(
                        text = "重连",
                        selected = false,
                        accentColor = accentColor,
                        onClick = onRefreshActive
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            BatteryRingStrip(
                left = state.battery.left,
                right = state.battery.right,
                caseBat = state.battery.case,
                isConnected = state.connectionState == ConnectionState.CONNECTED || state.device?.isMock == true,
                leftInEar = state.leftInEar,
                rightInEar = state.rightInEar,
                isGenericSingleBattery = activeBrand == EarbudBrand.GENERIC
            )
        }
    }

    // 2. Unified White Liquid Glass Noise Control Card
    if (state.capabilities.supportsAnc) {
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            tint = LiquidPalette.GlassWhiteCore,
            elevation = 8.dp,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "噪声控制",
                        color = LiquidPalette.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = when (state.noiseMode) {
                            NoiseMode.ANC -> if (activeBrand == EarbudBrand.SONY && state.sonyWindNoiseReduction) {
                                "风噪抑制"
                            } else if (activeBrand == EarbudBrand.VIVO) {
                                "${state.vivoAncDepth.label}降噪 · ${state.vivoAncDepth.subLabel}"
                            } else {
                                "主动降噪"
                            }
                            NoiseMode.OFF -> "关闭"
                            NoiseMode.TRANSPARENCY -> if (activeBrand == EarbudBrand.SONY) {
                                "环境声 Lv.${state.sonyAmbientLevel}"
                            } else {
                                state.vivoTransparencyMode.label
                            }
                        },
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                LiquidNoiseModeBar(
                    currentMode = state.noiseMode,
                    accentColor = accentColor,
                    onSelect = onSetNoiseMode
                )

                // vivo ANC depth levels (official 0x0130 bytes: 02/00/01/03)
                AnimatedVisibility(
                    visible = state.capabilities.supportsVivoAncDepth && state.noiseMode == NoiseMode.ANC,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VivoAncDepth.entries.forEach { depth ->
                            LiquidGlassPillButton(
                                text = depth.label,
                                selected = state.vivoAncDepth == depth,
                                accentColor = LiquidPalette.AncGlacier,
                                modifier = Modifier.weight(1f),
                                onClick = { onSetVivoAncDepth(depth) }
                            )
                        }
                    }
                }

                // vivo Dual-Transparency mode pills
                AnimatedVisibility(
                    visible = state.capabilities.supportsVivoAncDepth && state.noiseMode == NoiseMode.TRANSPARENCY,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        VivoTransparencyMode.entries.forEach { tMode ->
                            LiquidGlassPillButton(
                                text = tMode.label,
                                subText = tMode.subLabel,
                                selected = state.vivoTransparencyMode == tMode,
                                accentColor = LiquidPalette.TransparencyWarm,
                                modifier = Modifier.weight(1f),
                                onClick = { onSetVivoTransparencyMode(tMode) }
                            )
                        }
                    }
                }

                // Sony XM3 Wind Reduction / Slender LiquidGlassSlider for Ambient Level
                AnimatedVisibility(
                    visible = state.capabilities.supportsSonyAmbientSlider && state.noiseMode != NoiseMode.OFF,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    if (state.noiseMode == NoiseMode.ANC) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LiquidGlassPillButton(
                                text = "双麦强降噪",
                                selected = !state.sonyWindNoiseReduction,
                                accentColor = LiquidPalette.SonyCopper,
                                icon = Icons.Rounded.Headphones,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onSetSonyAmbient(NoiseMode.ANC, false, 0, false)
                                }
                            )
                            LiquidGlassPillButton(
                                text = "风噪抑制",
                                selected = state.sonyWindNoiseReduction,
                                accentColor = LiquidPalette.SonyCopper,
                                icon = Icons.Rounded.Air,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onSetSonyAmbient(NoiseMode.ANC, true, 1, false)
                                }
                            )
                        }
                    } else if (state.noiseMode == NoiseMode.TRANSPARENCY) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "环境声通透级别 (${state.sonyAmbientLevel}/${state.sonyMaxAmbientLevel})",
                                    color = LiquidPalette.TextSecondary,
                                    fontSize = 13.sp
                                )
                                LiquidGlassPillButton(
                                    text = "专注人声",
                                    selected = state.sonyFocusOnVoice,
                                    accentColor = LiquidPalette.TransparencyWarm,
                                    onClick = {
                                        onSetSonyAmbient(
                                            NoiseMode.TRANSPARENCY,
                                            false,
                                            state.sonyAmbientLevel,
                                            !state.sonyFocusOnVoice
                                        )
                                    }
                                )
                            }
                            LiquidGlassSlider(
                                value = state.sonyAmbientLevel.toFloat(),
                                onValueChange = { value ->
                                    onSetSonyAmbient(
                                        NoiseMode.TRANSPARENCY,
                                        false,
                                        value.toInt(),
                                        state.sonyFocusOnVoice
                                    )
                                },
                                valueRange = 2f..state.sonyMaxAmbientLevel.toFloat(),
                                accentColor = LiquidPalette.TransparencyWarm,
                                step = 1f,
                                height = 34.dp
                            )
                        }
                    }
                }
            }
        }
    }

    // 3. Compact High-Frequency Brand Shortcuts (keeps Tab 1 balanced & serene)
    if (activeBrand == EarbudBrand.VIVO) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FeatureGlassTile(
                title = "空间音频",
                subtitle = if (state.spatialAudioEnabled) "沉浸声场已开" else "已关闭",
                icon = Icons.Rounded.SpatialAudio,
                active = state.spatialAudioEnabled,
                accentColor = LiquidPalette.VivoCobalt,
                modifier = Modifier.weight(1f),
                onClick = { onSetSpatialAudio(!state.spatialAudioEnabled) }
            )
            FeatureGlassTile(
                title = "低延迟游戏",
                subtitle = if (state.lowLatencyEnabled) "低延迟已开" else "常规模式",
                icon = Icons.Rounded.SportsEsports,
                active = state.lowLatencyEnabled,
                accentColor = LiquidPalette.VivoIndigo,
                modifier = Modifier.weight(1f),
                onClick = { onSetLowLatency(!state.lowLatencyEnabled) }
            )
        }

        // Clean full-width Find Earbuds bar
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            tint = if (state.findEarbudsRinging) Color(0xF0FFF5EB) else LiquidPalette.GlassWhiteCore,
            elevation = 5.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            onClick = { onSetFindEarbuds(!state.findEarbudsRinging) }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.findEarbudsRinging) {
                                    LiquidPalette.TransparencyWarm.copy(alpha = 0.16f)
                                } else {
                                    Color(0x0E0F172A)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = "查找耳机",
                            tint = if (state.findEarbudsRinging) LiquidPalette.TransparencyWarm else LiquidPalette.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "查找耳机",
                            color = LiquidPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (state.findEarbudsRinging) "双耳响铃中 · 轻点停止" else "令双耳发出提示音定位",
                            color = if (state.findEarbudsRinging) LiquidPalette.TransparencyWarm else LiquidPalette.TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
                Text(
                    text = if (state.findEarbudsRinging) "停止" else "播放声音",
                    color = if (state.findEarbudsRinging) LiquidPalette.TransparencyWarm else LiquidPalette.VivoCobalt,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Persistent Left vs Right Battery Health Card (also tracks right-ear wear bias on vivo!)
        BatteryHealthAssessmentCard(
            health = state.batteryHealth,
            accentColor = accentColor,
            onResetHistory = onResetBatteryHealth
        )
    } else if (activeBrand == EarbudBrand.SONY) {
        // Sony DSEE HX Power-Saving Core Switch
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            tint = if (state.sonyDseeHxEnabled) Color(0xECFFF6EC) else Color(0xECF1FCF5),
            elevation = 6.dp,
            contentPadding = PaddingValues(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryChargingFull,
                            contentDescription = null,
                            tint = if (state.sonyDseeHxEnabled) LiquidPalette.TransparencyWarm else LiquidPalette.BatteryGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "DSEE HX 音质增强（省电核心）",
                            color = LiquidPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (state.sonyDseeHxEnabled) {
                            "当前已开：XM3 老电池建议关闭以显著拉长续航"
                        } else {
                            "已关闭省电：有效减轻老电芯功耗压力"
                        },
                        color = LiquidPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                LiquidSwitch(
                    checked = state.sonyDseeHxEnabled,
                    onCheckedChange = onSetSonyDseeHx,
                    accentColor = LiquidPalette.TransparencyWarm
                )
            }
        }

        // Persistent Left vs Right Battery Health Card
        BatteryHealthAssessmentCard(
            health = state.batteryHealth,
            accentColor = accentColor,
            onResetHistory = onResetBatteryHealth
        )
    } else if (activeBrand == EarbudBrand.GENERIC) {
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            tint = LiquidPalette.GlassWhiteCore,
            elevation = 5.dp,
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "通用蓝牙耳机模式",
                    color = LiquidPalette.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "已自动接入标准 HFP 电量与编解码监测；前往「声学」标签可为该副耳机保存专属 10 段调音曲线（断连后外放自动直通）。",
                    color = LiquidPalette.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }

        BatteryHealthAssessmentCard(
            health = state.batteryHealth,
            accentColor = accentColor,
            onResetHistory = onResetBatteryHealth
        )
    }
}

@Composable
private fun BatteryHealthAssessmentCard(
    health: com.liquidears.app.core.model.BatteryHealthEstimate,
    accentColor: Color,
    onResetHistory: () -> Unit
) {
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 26.dp,
        tint = LiquidPalette.GlassWhiteCore,
        elevation = 5.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "左右耳电池健康评估",
                    color = LiquidPalette.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (health.isPreliminaryCoarseEstimate) {
                        Text(
                            text = "首段初估",
                            color = LiquidPalette.BatteryAmber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x18F59E0B))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = health.estimatedHealthPercent?.let { "短板约 $it%" } ?: "采集中",
                        color = when {
                            health.estimatedHealthPercent == null -> LiquidPalette.TextMuted
                            health.estimatedHealthPercent < 55 -> LiquidPalette.BatteryRed
                            health.estimatedHealthPercent < 80 -> LiquidPalette.BatteryAmber
                            else -> LiquidPalette.BatteryGreen
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (health.totalMeasuredMinutes > 0 || health.estimatedHealthPercent != null) {
                        Text(
                            text = "重置",
                            color = accentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.10f))
                                .clickable(onClick = onResetHistory)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EarHealthMiniTile(
                    title = "左耳 (L)",
                    healthPct = health.leftHealthPercent,
                    estHours = health.leftEstimatedHours,
                    drainPerHour = health.leftDrainPctPerHour,
                    modifier = Modifier.weight(1f)
                )
                EarHealthMiniTile(
                    title = "右耳 (R)",
                    healthPct = health.rightHealthPercent,
                    estHours = health.rightEstimatedHours,
                    drainPerHour = health.rightDrainPctPerHour,
                    modifier = Modifier.weight(1f)
                )
            }

            if (health.asymmetricWarning && !health.fasterDrainEarLabel.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x18F59E0B))
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "检测到${health.fasterDrainEarLabel}掉电明显偏快 · 单耳佩戴建议左右轮换",
                        color = Color(0xFFB45309),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Text(
                text = health.summaryText,
                color = LiquidPalette.TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun EarHealthMiniTile(
    title: String,
    healthPct: Int?,
    estHours: Float?,
    drainPerHour: Float?,
    modifier: Modifier = Modifier
) {
    val pctColor = when {
        healthPct == null -> LiquidPalette.TextMuted
        healthPct < 55 -> LiquidPalette.BatteryRed
        healthPct < 80 -> LiquidPalette.BatteryAmber
        else -> LiquidPalette.BatteryGreen
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x090F172A))
            .border(0.6.dp, Color(0x120F172A), RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = LiquidPalette.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = healthPct?.let { "约 $it%" } ?: "待采样",
                color = pctColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = if (estHours != null && drainPerHour != null) {
                "满电约 ${"%.1f".format(estHours)}h · ${"%.0f".format(drainPerHour)}%/h"
            } else {
                "连续佩戴 ≥5% 降幅生成"
            },
            color = LiquidPalette.TextMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Tab 3 ("操控"): Authentic iOS AirPods Settings Inset Grouped list.
 * Zero clipped horizontal pill rows — every selector opens a crisp porcelain choice sheet.
 */
@Composable
private fun ControlsTabContent(
    state: EarbudState,
    accentColor: Color,
    hasOverlayPermission: Boolean,
    autoPopupEnabled: Boolean,
    companionServiceEnabled: Boolean,
    proximityScanEnabled: Boolean,
    onOpenSheet: (ActiveChoiceSheet) -> Unit,
    onSetSonyPauseWhenTakenOff: (Boolean) -> Unit,
    onSetAutoPopupEnabled: (Boolean) -> Unit,
    onSetCompanionServiceEnabled: (Boolean) -> Unit,
    onSetProximityScanEnabled: (Boolean) -> Unit,
    onOpenOverlayPermissionSettings: () -> Unit,
    onOpenAppPermissionSettings: () -> Unit,
    onPreviewPopup: () -> Unit,
    onOpenProtocolLab: () -> Unit
) {
    val activeBrand = state.device?.profileType?.brand ?: EarbudBrand.VIVO
    val isMock = state.device?.isMock == true
    val isSyncingControls = !isMock && !state.settingsSynced && (
        state.connectionState == ConnectionState.CONNECTING ||
            state.connectionState == ConnectionState.HANDSHAKING ||
            state.connectionState == ConnectionState.CONNECTED
        )
    val controlsInteractive = isMock || (state.connectionState == ConnectionState.CONNECTED && state.settingsSynced)
    val syncTrailingHint = when {
        isSyncingControls -> "同步中…"
        !controlsInteractive -> "连上耳机后可修改"
        else -> null
    }
    fun syncedLabel(actual: String): String = when {
        isSyncingControls -> "同步中…"
        !controlsInteractive -> "未连接"
        else -> actual
    }
    fun syncedColor(accent: Color): Color = if (controlsInteractive) accent else LiquidPalette.TextMuted

    // 1. Touch Gestures & Wearing Detection
    if (activeBrand == EarbudBrand.VIVO && state.capabilities.supportsVivoTouchAndDualLink) {
        InsetGroupedSection(
            title = "触控手势自定义",
            trailingHint = syncTrailingHint
        ) {
            InsetGroupedSelectorRow(
                title = "左耳双击",
                valueText = syncedLabel(state.vivoLeftDoubleTap.label),
                accentValue = syncedColor(LiquidPalette.VivoCobalt),
                enabled = controlsInteractive,
                onClick = { onOpenSheet(ActiveChoiceSheet.VIVO_LEFT_TAP) }
            )
            InsetGroupedDivider()
            InsetGroupedSelectorRow(
                title = "右耳双击",
                valueText = syncedLabel(state.vivoRightDoubleTap.label),
                accentValue = syncedColor(LiquidPalette.VivoCobalt),
                enabled = controlsInteractive,
                onClick = { onOpenSheet(ActiveChoiceSheet.VIVO_RIGHT_TAP) }
            )
            InsetGroupedDivider()
            InsetGroupedSelectorRow(
                title = "长按耳机柄",
                valueText = syncedLabel(state.vivoLongPressAction.label),
                accentValue = syncedColor(LiquidPalette.VivoCobalt),
                enabled = controlsInteractive,
                onClick = { onOpenSheet(ActiveChoiceSheet.VIVO_LONG_PRESS) }
            )
        }

        // vivo Dual-Device Connection List
        InsetGroupedSection(
            title = "双设备连接",
            trailingHint = if (state.vivoDualDevices.isNotEmpty()) "已记录 ${state.vivoDualDevices.size} 台" else null
        ) {
            if (state.vivoDualDevices.isEmpty()) {
                Text(
                    text = "连接 vivo 耳机后将自动同步双设备记录",
                    color = LiquidPalette.TextMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                state.vivoDualDevices.forEachIndexed { idx, dev ->
                    if (idx > 0) InsetGroupedDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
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
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (dev.isConnected) LiquidPalette.BatteryGreen else LiquidPalette.TextMuted
                                    )
                            )
                            Text(
                                text = dev.name,
                                color = LiquidPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = dev.statusLabel,
                            color = if (dev.isConnected) LiquidPalette.VivoCobalt else LiquidPalette.TextMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    } else if (activeBrand == EarbudBrand.SONY) {
        if (state.capabilities.supportsSonyTouchAssign) {
            InsetGroupedSection(
                title = "触摸板与佩戴感应",
                trailingHint = syncTrailingHint
            ) {
                InsetGroupedSelectorRow(
                    title = "左耳触摸板",
                    subtitle = if (controlsInteractive) state.sonyLeftTouchPreset.gestureHint else "等待读取耳机当前配置",
                    valueText = syncedLabel(state.sonyLeftTouchPreset.label),
                    accentValue = syncedColor(LiquidPalette.SonyCopper),
                    enabled = controlsInteractive,
                    onClick = { onOpenSheet(ActiveChoiceSheet.SONY_LEFT_TOUCH) }
                )
                InsetGroupedDivider()
                InsetGroupedSelectorRow(
                    title = "右耳触摸板",
                    subtitle = if (controlsInteractive) state.sonyRightTouchPreset.gestureHint else "等待读取耳机当前配置",
                    valueText = syncedLabel(state.sonyRightTouchPreset.label),
                    accentValue = syncedColor(LiquidPalette.SonyCopper),
                    enabled = controlsInteractive,
                    onClick = { onOpenSheet(ActiveChoiceSheet.SONY_RIGHT_TOUCH) }
                )
                InsetGroupedDivider()
                InsetGroupedSwitchRow(
                    title = "摘下耳机自动暂停",
                    subtitle = if (isSyncingControls) "正在读取耳机当前设置…" else "利用 XM3 红外佩戴传感器自动停播",
                    checked = state.sonyPauseWhenTakenOff,
                    accentColor = LiquidPalette.SonyCopper,
                    enabled = controlsInteractive,
                    onCheckedChange = onSetSonyPauseWhenTakenOff
                )
            }
        }

        InsetGroupedSection(
            title = "连接与电源",
            trailingHint = syncTrailingHint
        ) {
            InsetGroupedSelectorRow(
                title = "蓝牙连接优先级",
                subtitle = "复杂干扰环境下选择稳定优先更少断连",
                valueText = syncedLabel(state.sonyLinkPriority.label),
                accentValue = syncedColor(LiquidPalette.SonyCopper),
                enabled = controlsInteractive,
                onClick = { onOpenSheet(ActiveChoiceSheet.SONY_LINK_PRIORITY) }
            )
            InsetGroupedDivider()
            InsetGroupedSelectorRow(
                title = "摘下后自动关机",
                valueText = syncedLabel(state.sonyAutoPowerOff.label),
                accentValue = syncedColor(LiquidPalette.SonyCopper),
                enabled = controlsInteractive,
                onClick = { onOpenSheet(ActiveChoiceSheet.SONY_AUTO_POWER_OFF) }
            )
        }
    } else if (activeBrand == EarbudBrand.GENERIC) {
        InsetGroupedSection(title = "通用蓝牙设备") {
            Text(
                text = "当前设备通过 Android 标准蓝牙协议接入，支持电量监控、外放自动旁路与专属 10 段均衡器；耳机专属按键功能请直接使用耳机自带手势。",
                color = LiquidPalette.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(vertical = 10.dp)
            )
        }
    }

    // 2. System Integration & Popup Settings
    InsetGroupedSection(title = "系统联动与弹窗") {
        InsetGroupedSwitchRow(
            title = "通知栏实时电量与防冻结保活",
            subtitle = "静默显示左右/盒电量与快捷降噪，保证后台调音台不失效",
            checked = companionServiceEnabled,
            accentColor = accentColor,
            onCheckedChange = onSetCompanionServiceEnabled
        )
        InsetGroupedDivider()
        InsetGroupedSwitchRow(
            title = "靠近发现新耳机（BLE 感应）",
            subtitle = "仅亮屏且未连耳机时扫描附近未配对新耳机（已配对耳机由真实连接自动弹卡，杜绝合盖误弹）",
            checked = proximityScanEnabled,
            accentColor = accentColor,
            onCheckedChange = onSetProximityScanEnabled
        )
        InsetGroupedDivider()
        InsetGroupedSwitchRow(
            title = "连接时自动弹出悬浮卡片",
            subtitle = "同时支持下拉快捷磁贴与桌面液态玻璃小组件",
            checked = autoPopupEnabled,
            accentColor = accentColor,
            onCheckedChange = onSetAutoPopupEnabled
        )
        InsetGroupedDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (hasOverlayPermission) {
                    "悬浮窗已开启 · 自动弹窗就绪"
                } else {
                    "自动弹窗需开启「悬浮窗」与「后台弹出界面」"
                },
                color = if (hasOverlayPermission) LiquidPalette.BatteryGreen else LiquidPalette.TextSecondary,
                fontSize = 11.sp,
                fontWeight = if (hasOverlayPermission) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (!hasOverlayPermission) {
                LiquidGlassPillButton(
                    text = "开悬浮窗",
                    selected = true,
                    accentColor = accentColor,
                    onClick = onOpenOverlayPermissionSettings
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            LiquidGlassPillButton(
                text = "后台权限",
                selected = false,
                accentColor = accentColor,
                onClick = onOpenAppPermissionSettings
            )
        }
        InsetGroupedDivider()
        Text(
            text = "防误杀提示：已支持重启自动恢复守护服务；在小米/HyperOS 建议于多任务卡片下拉「锁定」LiquidEars，避免一键清理时中断通知栏与调音台。",
            color = LiquidPalette.TextMuted,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            modifier = Modifier.padding(vertical = 10.dp)
        )
    }

    // 3. Quiet Utility & Diagnostics Section (moved out of top bar for clean iOS minimalism)
    InsetGroupedSection(title = "工具与调试") {
        InsetGroupedSelectorRow(
            title = "预览开盖悬浮弹窗",
            subtitle = "模拟查看 AirPods 风格连接卡片样式",
            valueText = "预览",
            onClick = onPreviewPopup
        )
        InsetGroupedDivider()
        InsetGroupedSelectorRow(
            title = "协议实验室",
            subtitle = "查看蓝牙实时指令帧、切换 Profile 或手动探测",
            valueText = "${state.protocolLogs.size} 条",
            onClick = onOpenProtocolLab
        )
    }

    Text(
        text = "LiquidEars · ${DriverRegistry.supportedBrandsSummary()}",
        color = LiquidPalette.TextMuted,
        fontSize = 11.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
}

@Composable
private fun DevicePickerOverlay(
    activeDeviceId: String?,
    bondedEarbuds: List<DiscoveredEarbud>,
    connectedDeviceIds: Set<String>,
    demoEarbuds: List<DiscoveredEarbud>,
    accentColor: Color,
    onSelect: (DiscoveredEarbud) -> Unit,
    onRefreshBonded: () -> Unit,
    onDismiss: () -> Unit
) {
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
            highlightStrength = 1.2f,
            elevation = 20.dp,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    Text(
                        text = "切换耳机设备",
                        color = LiquidPalette.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidGlassIconButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "重新扫描",
                            tint = LiquidPalette.TextSecondary,
                            onClick = onRefreshBonded
                        )
                        LiquidGlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = LiquidPalette.TextSecondary,
                            onClick = onDismiss
                        )
                    }
                }

                if (bondedEarbuds.isNotEmpty()) {
                    Text(
                        text = "已配对真机",
                        color = LiquidPalette.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    bondedEarbuds.forEach { dev ->
                        val online = dev.id in connectedDeviceIds
                        DevicePickerRow(
                            device = dev,
                            selected = dev.id == activeDeviceId,
                            isOnline = online,
                            accentColor = if (dev.profileType.brand == EarbudBrand.SONY) {
                                LiquidPalette.SonyCopper
                            } else {
                                LiquidPalette.VivoCobalt
                            },
                            onClick = { onSelect(dev) }
                        )
                    }
                } else {
                    Text(
                        text = "未发现已配对的蓝牙耳机，可先在系统蓝牙配对或使用下方演示设备",
                        color = LiquidPalette.TextMuted,
                        fontSize = 12.sp
                    )
                }

                Text(
                    text = "交互演示设备",
                    color = LiquidPalette.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                demoEarbuds.forEach { demo ->
                    DevicePickerRow(
                        device = demo,
                        selected = demo.id == activeDeviceId,
                        isOnline = false,
                        accentColor = if (demo.profileType.brand == EarbudBrand.SONY) {
                            LiquidPalette.SonyCopper
                        } else {
                            LiquidPalette.VivoCobalt
                        },
                        onClick = { onSelect(demo) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DevicePickerRow(
    device: DiscoveredEarbud,
    selected: Boolean,
    isOnline: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) accentColor.copy(alpha = 0.10f) else Color(0x090F172A))
            .border(
                width = if (selected) 1.dp else 0.6.dp,
                color = if (selected) accentColor.copy(alpha = 0.45f) else Color(0x120F172A),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = if (device.isMock) Icons.Rounded.Headphones else Icons.Rounded.Bluetooth,
                contentDescription = null,
                tint = if (selected) accentColor else LiquidPalette.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = device.name,
                        color = LiquidPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!device.isMock) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (isOnline) LiquidPalette.BatteryGreen.copy(alpha = 0.14f)
                                    else Color(0x120F172A)
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isOnline) "蓝牙已连" else "未连接",
                                color = if (isOnline) Color(0xFF15803D) else LiquidPalette.TextMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
                Text(
                    text = if (device.isMock) {
                        "本地交互演示 · 预览界面与协议帧"
                    } else {
                        "${device.profileType.brand.displayName} · ${device.macAddress}"
                    },
                    color = LiquidPalette.TextMuted,
                    fontSize = 11.sp
                )
            }
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "已选中",
                tint = accentColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun BatteryRingStrip(
    left: BatteryComponent,
    right: BatteryComponent,
    caseBat: BatteryComponent,
    isConnected: Boolean = true,
    leftInEar: Boolean? = null,
    rightInEar: Boolean? = null,
    isGenericSingleBattery: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (isGenericSingleBattery) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            BatteryRingItem(
                label = "整机电量",
                component = if (left.level != null) left else right,
                inCaseHint = false,
                wearTag = if (isConnected) "蓝牙在线" else null
            )
        }
        return
    }

    val leftInCase = isConnected && left.level == null && right.level != null
    val rightInCase = isConnected && right.level == null && left.level != null

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        BatteryRingItem(
            label = "左耳",
            component = left,
            inCaseHint = leftInCase,
            wearTag = if (isConnected && leftInEar == true && left.level != null) "佩戴中" else null
        )
        BatteryRingItem(
            label = "右耳",
            component = right,
            inCaseHint = rightInCase,
            wearTag = if (isConnected && rightInEar == true && right.level != null) "佩戴中" else null
        )
        BatteryRingItem(label = "充电盒", component = caseBat, inCaseHint = false)
    }
}

@Composable
private fun BatteryRingItem(
    label: String,
    component: BatteryComponent,
    inCaseHint: Boolean = false,
    wearTag: String? = null
) {
    val level = component.level
    val ringColor = when {
        level == null || component.stale -> Color(0x458B95A9)
        component.charging -> LiquidPalette.BatteryGreen
        level <= 20 -> LiquidPalette.BatteryRed
        level <= 40 -> LiquidPalette.BatteryAmber
        else -> LiquidPalette.BatteryGreen
    }
    val sweep = ((level ?: 0).coerceIn(0, 100) / 100f) * 360f

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier.size(64.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round)
                drawArc(
                    color = Color(0x140F172A),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = stroke
                )
                if (level != null) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = stroke
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = when {
                        level != null -> "$level%"
                        inCaseHint -> "在盒"
                        else -> "--"
                    },
                    color = if (level == null || component.stale) LiquidPalette.TextMuted else LiquidPalette.TextPrimary,
                    fontSize = if (inCaseHint) 13.sp else 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (component.charging) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = "充电中",
                        tint = LiquidPalette.BatteryGreen,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
        Text(
            text = label,
            color = LiquidPalette.TextSecondary,
            fontSize = 12.sp
        )
        if (!wearTag.isNullOrBlank()) {
            Text(
                text = wearTag,
                color = LiquidPalette.BatteryGreen,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(LiquidPalette.BatteryGreen.copy(alpha = 0.12f))
                    .padding(horizontal = 7.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun FeatureGlassTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    active: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tileTint = if (active) {
        Color(0xEBFFFFFF)
    } else {
        LiquidPalette.GlassWhiteCore
    }
    LiquidGlassCard(
        modifier = modifier.height(106.dp),
        cornerRadius = 24.dp,
        tint = tileTint,
        highlightStrength = if (active) 1.2f else 0.95f,
        elevation = if (active) 8.dp else 5.dp,
        contentPadding = PaddingValues(14.dp),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (active) accentColor.copy(alpha = 0.14f) else Color(0x0E0F172A)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = if (active) accentColor else LiquidPalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (active) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "已启用",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column {
                Text(
                    text = title,
                    color = LiquidPalette.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = if (active) accentColor else LiquidPalette.TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
