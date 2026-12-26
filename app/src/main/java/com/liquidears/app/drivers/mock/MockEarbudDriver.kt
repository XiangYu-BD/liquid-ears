package com.liquidears.app.drivers.mock

import android.bluetooth.BluetoothDevice
import com.liquidears.app.core.driver.EarbudDriver
import com.liquidears.app.core.model.BatteryComponent
import com.liquidears.app.core.model.BatteryTopology
import com.liquidears.app.core.model.ConnectionState
import com.liquidears.app.core.model.DiscoveredEarbud
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.EarbudProfileType
import com.liquidears.app.core.model.EarbudState
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.ProtocolLogDirection
import com.liquidears.app.core.model.ProtocolLogEntry
import com.liquidears.app.core.model.SonyAutoPowerOff
import com.liquidears.app.core.model.SonyEqPreset
import com.liquidears.app.core.model.SonyLinkPriority
import com.liquidears.app.core.model.SonyTouchPreset
import com.liquidears.app.core.model.VivoAncDepth
import com.liquidears.app.core.model.VivoDeepXMode
import com.liquidears.app.core.model.VivoDualDevice
import com.liquidears.app.core.model.VivoLongPressAction
import com.liquidears.app.core.model.VivoTapAction
import com.liquidears.app.core.model.VivoTransparencyMode
import com.liquidears.app.core.model.VivoWireProfile
import com.liquidears.app.core.model.toHexString
import com.liquidears.app.drivers.sony.SonyEarbudDriver
import com.liquidears.app.drivers.sony.SonyMdrV1Protocol
import com.liquidears.app.drivers.vivo.VivoEarbudDriver
import com.liquidears.app.drivers.vivo.VivoGaiaProtocol
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Interactive simulation driver emitting real wire-format hex packets into Protocol Lab
 * so the user can experience the full AirPods-style Liquid Glass UI before real earbuds connect.
 */
class MockEarbudDriver(override val brand: EarbudBrand) : EarbudDriver {

    private val _state = MutableStateFlow(EarbudState())
    override val state: StateFlow<EarbudState> = _state.asStateFlow()

    override suspend fun connect(device: DiscoveredEarbud, bluetoothDevice: BluetoothDevice?) {
        _state.update {
            it.copy(
                device = device,
                connectionState = ConnectionState.HANDSHAKING,
                transportLabel = "演示通道握手中…"
            )
        }
        delay(220)

        if (device.profileType == EarbudProfileType.SONY_WF_1000XM3) {
            val initFrame = SonyMdrV1Protocol.encodePacket(
                SonyMdrV1Protocol.DATA_TYPE_MDR, 0, SonyMdrV1Protocol.payloadGetNcAsm()
            )
            _state.value = EarbudState(
                device = device,
                connectionState = ConnectionState.CONNECTED,
                protocolVerified = true,
                settingsSynced = true,
                transportLabel = "演示模式 · Sony MDR v1",
                firmwareVersion = "3.1.2",
                audioCodec = "AAC",
                battery = BatteryTopology(
                    left = BatteryComponent(76, charging = false, stale = false),
                    right = BatteryComponent(72, charging = false, stale = false),
                    case = BatteryComponent(60, charging = false, stale = false)
                ),
                noiseMode = NoiseMode.ANC,
                sonyWindNoiseReduction = false,
                sonyAmbientLevel = 12,
                sonyMaxAmbientLevel = 19,
                sonyFocusOnVoice = true,
                sonyDseeHxEnabled = false,
                sonyDseeActiveHint = false,
                sonyLinkPriority = SonyLinkPriority.STABLE_CONNECTION,
                sonyEqPreset = SonyEqPreset.OFF,
                sonyAutoPowerOff = SonyAutoPowerOff.MIN_5,
                sonyLeftTouchPreset = SonyTouchPreset.PLAYBACK,
                sonyRightTouchPreset = SonyTouchPreset.AMBIENT_SOUND,
                sonyPauseWhenTakenOff = true,
                capabilities = SonyEarbudDriver.sonyCapabilities(),
                protocolLogs = listOf(
                    ProtocolLogEntry(direction = ProtocolLogDirection.INFO, summary = "已加载 Sony WF-1000XM3 交互演示状态"),
                    ProtocolLogEntry(direction = ProtocolLogDirection.TX, summary = "演示帧 NCASM 查询", hex = initFrame.toHexString())
                )
            )
        } else {
            val hs = VivoGaiaProtocol.buildHandshake()
            val bat = VivoGaiaProtocol.buildQueryBattery()
            _state.value = EarbudState(
                device = device,
                connectionState = ConnectionState.CONNECTED,
                protocolVerified = true,
                settingsSynced = true,
                transportLabel = "演示模式 · vivo GAIA v3",
                firmwareVersion = "3.10.15",
                audioCodec = "aptX Adaptive",
                battery = BatteryTopology(
                    left = BatteryComponent(88, charging = false, stale = false),
                    right = BatteryComponent(86, charging = false, stale = false),
                    case = BatteryComponent(64, charging = true, stale = false)
                ),
                noiseMode = NoiseMode.ANC,
                vivoWireProfile = VivoWireProfile.TWS_3_PRO_V3,
                vivoAncDepth = VivoAncDepth.DEEP,
                spatialAudioEnabled = true,
                lowLatencyEnabled = false,
                vivoDeepXMode = VivoDeepXMode.STANDARD,
                vivoLeftDoubleTap = VivoTapAction.PLAY_PAUSE,
                vivoRightDoubleTap = VivoTapAction.NEXT_TRACK,
                vivoLongPressAction = VivoLongPressAction.NOISE_CONTROL,
                vivoDualDevices = listOf(
                    VivoDualDevice("AA:BB:CC:11:22:33", "主力手机", 2),
                    VivoDualDevice("AA:BB:CC:44:55:66", "主力电脑", 1)
                ),
                leftInEar = true,
                rightInEar = true,
                capabilities = VivoEarbudDriver.vivoCapabilities(),
                protocolLogs = listOf(
                    ProtocolLogEntry(direction = ProtocolLogDirection.INFO, summary = "已加载 vivo TWS 3 Pro 交互演示状态"),
                    ProtocolLogEntry(direction = ProtocolLogDirection.TX, summary = "演示帧 GAIA 握手 0x0300", hex = hs.toHexString()),
                    ProtocolLogEntry(direction = ProtocolLogDirection.TX, summary = "演示帧 电量查询 0x0207 (v4)", hex = bat.toHexString())
                )
            )
        }
    }

    override suspend fun disconnect() {
        _state.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTED,
                transportLabel = "演示已断开",
                battery = it.battery.markAllStale()
            )
        }
    }

    override suspend fun refreshStatus() {
        log(ProtocolLogDirection.INFO, "演示刷新完成")
    }

    override suspend fun setNoiseMode(mode: NoiseMode) {
        val st = _state.value
        val hex = if (brand == EarbudBrand.SONY) {
            SonyMdrV1Protocol.encodePacket(
                SonyMdrV1Protocol.DATA_TYPE_MDR,
                0,
                SonyMdrV1Protocol.payloadSetNcAsm(mode, st.sonyWindNoiseReduction, st.sonyAmbientLevel, st.sonyFocusOnVoice)
            ).toHexString()
        } else {
            VivoGaiaProtocol.buildSetNoiseMode(mode, st.vivoWireProfile, st.vivoAncDepth, st.vivoTransparencyMode).toHexString()
        }
        _state.update { it.copy(noiseMode = mode) }
        log(ProtocolLogDirection.TX, "切换降噪 -> ${mode.label}", hex)
    }

    override suspend fun setVivoAncDepth(depth: VivoAncDepth) {
        val st = _state.value
        val hex = VivoGaiaProtocol.buildSetNoiseMode(NoiseMode.ANC, st.vivoWireProfile, depth, st.vivoTransparencyMode).toHexString()
        _state.update { it.copy(vivoAncDepth = depth, noiseMode = NoiseMode.ANC) }
        log(ProtocolLogDirection.TX, "vivo 降噪深度 -> ${depth.label} (${depth.subLabel})", hex)
    }

    override suspend fun setVivoTransparencyMode(mode: VivoTransparencyMode) {
        val st = _state.value
        val hex = VivoGaiaProtocol.buildSetNoiseMode(NoiseMode.TRANSPARENCY, st.vivoWireProfile, st.vivoAncDepth, mode).toHexString()
        _state.update { it.copy(vivoTransparencyMode = mode, noiseMode = NoiseMode.TRANSPARENCY) }
        log(ProtocolLogDirection.TX, "vivo 通透模式 -> ${mode.label}", hex)
    }

    override suspend fun setVivoWireProfile(profile: VivoWireProfile) {
        _state.update { it.copy(vivoWireProfile = profile) }
        log(ProtocolLogDirection.INFO, "切换模拟 Profile -> ${profile.label}")
    }

    override suspend fun setSpatialAudio(enabled: Boolean) {
        val hex = VivoGaiaProtocol.buildSetSpatialAudio(enabled, _state.value.vivoWireProfile).toHexString()
        _state.update { it.copy(spatialAudioEnabled = enabled) }
        log(ProtocolLogDirection.TX, "空间音频 -> ${if (enabled) "开" else "关"}", hex)
    }

    override suspend fun setLowLatency(enabled: Boolean) {
        val hex = VivoGaiaProtocol.buildSetLowLatency(enabled, _state.value.vivoWireProfile).toHexString()
        _state.update { it.copy(lowLatencyEnabled = enabled) }
        log(ProtocolLogDirection.TX, "游戏低延迟 -> ${if (enabled) "开" else "关"}", hex)
    }

    override suspend fun setVivoDeepX(mode: VivoDeepXMode) {
        val hex = VivoGaiaProtocol.buildSetDeepX(mode, _state.value.vivoWireProfile).toHexString()
        _state.update { it.copy(vivoDeepXMode = mode) }
        log(ProtocolLogDirection.TX, "DeepX -> ${mode.label}", hex)
    }

    override suspend fun setVivoDoubleTap(isLeft: Boolean, action: VivoTapAction) {
        val hex = VivoGaiaProtocol.buildSetDoubleTap(isLeft, action, _state.value.vivoWireProfile).toHexString()
        _state.update {
            if (isLeft) it.copy(vivoLeftDoubleTap = action) else it.copy(vivoRightDoubleTap = action)
        }
        log(ProtocolLogDirection.TX, "${if (isLeft) "左耳" else "右耳"}双击 -> ${action.label}", hex)
    }

    override suspend fun setVivoLongPress(action: VivoLongPressAction) {
        val hex = VivoGaiaProtocol.buildSetTouchButton(action, _state.value.vivoWireProfile).toHexString()
        _state.update { it.copy(vivoLongPressAction = action) }
        log(ProtocolLogDirection.TX, "长按功能 -> ${action.label}", hex)
    }

    override suspend fun setFindEarbuds(ringing: Boolean) {
        val hex = VivoGaiaProtocol.buildFindEarbuds(ringing, _state.value.vivoWireProfile).toHexString()
        _state.update { it.copy(findEarbudsRinging = ringing) }
        log(ProtocolLogDirection.TX, "查找耳机 -> ${if (ringing) "响铃中" else "已停止"}", hex)
    }

    override suspend fun setSonyAmbient(
        mode: NoiseMode,
        windReduction: Boolean,
        ambientLevel: Int,
        focusOnVoice: Boolean
    ) {
        val hex = SonyMdrV1Protocol.encodePacket(
            SonyMdrV1Protocol.DATA_TYPE_MDR,
            0,
            SonyMdrV1Protocol.payloadSetNcAsm(mode, windReduction, ambientLevel, focusOnVoice)
        ).toHexString()
        _state.update {
            it.copy(
                noiseMode = mode,
                sonyWindNoiseReduction = windReduction,
                sonyAmbientLevel = ambientLevel,
                sonyFocusOnVoice = focusOnVoice
            )
        }
        log(ProtocolLogDirection.TX, "Sony NCASM -> ${mode.label} Lv.$ambientLevel", hex)
    }

    override suspend fun setSonyDseeHx(enabled: Boolean) {
        val hex = SonyMdrV1Protocol.encodePacket(
            SonyMdrV1Protocol.DATA_TYPE_MDR,
            0,
            SonyMdrV1Protocol.payloadSetDseeHx(enabled)
        ).toHexString()
        _state.update { it.copy(sonyDseeHxEnabled = enabled, sonyDseeActiveHint = enabled) }
        log(ProtocolLogDirection.TX, "Sony DSEE HX -> ${if (enabled) "开启 (耗电)" else "关闭 (省电约 +35% 续航)"}", hex)
    }

    override suspend fun setSonyLinkPriority(priority: SonyLinkPriority) {
        val hex = SonyMdrV1Protocol.encodePacket(
            SonyMdrV1Protocol.DATA_TYPE_MDR,
            0,
            SonyMdrV1Protocol.payloadSetLinkPriority(priority)
        ).toHexString()
        _state.update { it.copy(sonyLinkPriority = priority) }
        log(ProtocolLogDirection.TX, "Sony 连接模式 -> ${priority.label}", hex)
    }

    override suspend fun setSonyEqPreset(preset: SonyEqPreset) {
        val hex = SonyMdrV1Protocol.encodePacket(
            SonyMdrV1Protocol.DATA_TYPE_MDR,
            0,
            SonyMdrV1Protocol.payloadSetEqPreset(preset)
        ).toHexString()
        _state.update { it.copy(sonyEqPreset = preset) }
        log(ProtocolLogDirection.TX, "Sony EQ -> ${preset.label}", hex)
    }

    override suspend fun setSonyAutoPowerOff(setting: SonyAutoPowerOff) {
        val hex = SonyMdrV1Protocol.encodePacket(
            SonyMdrV1Protocol.DATA_TYPE_MDR,
            0,
            SonyMdrV1Protocol.payloadSetAutoPowerOff(setting)
        ).toHexString()
        _state.update { it.copy(sonyAutoPowerOff = setting) }
        log(ProtocolLogDirection.TX, "Sony 自动关机 -> ${setting.label}", hex)
    }

    override suspend fun setSonyTouchAssign(left: SonyTouchPreset, right: SonyTouchPreset) {
        val hex = SonyMdrV1Protocol.encodePacket(
            SonyMdrV1Protocol.DATA_TYPE_MDR,
            0,
            SonyMdrV1Protocol.payloadSetAssignableSettings(left, right)
        ).toHexString()
        _state.update { it.copy(sonyLeftTouchPreset = left, sonyRightTouchPreset = right) }
        log(ProtocolLogDirection.TX, "Sony 触摸板 -> 左:${left.label} / 右:${right.label}", hex)
    }

    override suspend fun setSonyPauseWhenTakenOff(enabled: Boolean) {
        val hex = SonyMdrV1Protocol.encodePacket(
            SonyMdrV1Protocol.DATA_TYPE_MDR,
            0,
            SonyMdrV1Protocol.payloadSetPauseWhenTakenOff(enabled)
        ).toHexString()
        _state.update { it.copy(sonyPauseWhenTakenOff = enabled) }
        log(ProtocolLogDirection.TX, "Sony 摘下自动暂停 -> ${if (enabled) "开" else "关"}", hex)
    }

    override suspend fun sendRawHex(hex: String): Boolean {
        log(ProtocolLogDirection.TX, "演示模式记录原始帧（连接真机后直接下发）", hex.uppercase())
        return true
    }

    override fun clearLogs() {
        _state.update { it.copy(protocolLogs = emptyList()) }
    }

    private fun log(dir: ProtocolLogDirection, summary: String, hex: String = "") {
        _state.update { st ->
            st.copy(
                protocolLogs = (st.protocolLogs + ProtocolLogEntry(direction = dir, summary = summary, hex = hex))
                    .takeLast(120)
            )
        }
    }

    companion object {
        val DEMO_VIVO = DiscoveredEarbud(
            id = "demo-vivo-tws3pro",
            name = "vivo TWS 3 Pro",
            macAddress = "AA:BB:CC:33:03:99",
            profileType = EarbudProfileType.VIVO_TWS_3_PRO,
            isMock = true
        )

        val DEMO_SONY = DiscoveredEarbud(
            id = "demo-sony-wf1000xm3",
            name = "WF-1000XM3",
            macAddress = "CC:98:8B:10:00:33",
            profileType = EarbudProfileType.SONY_WF_1000XM3,
            isMock = true
        )
    }
}
