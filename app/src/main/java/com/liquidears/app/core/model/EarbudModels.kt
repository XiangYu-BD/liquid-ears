package com.liquidears.app.core.model

enum class EarbudBrand(val displayName: String) {
    VIVO("vivo / iQOO"),
    SONY("Sony"),
    GENERIC("通用蓝牙")
}

enum class EarbudProfileType(val brand: EarbudBrand, val displayName: String) {
    VIVO_TWS_3_PRO(EarbudBrand.VIVO, "vivo TWS 3 Pro"),
    VIVO_TWS_GENERIC(EarbudBrand.VIVO, "vivo TWS"),
    SONY_WF_1000XM3(EarbudBrand.SONY, "Sony WF-1000XM3"),
    SONY_WH_1000XM3(EarbudBrand.SONY, "Sony WH-1000XM3"),
    GENERIC_BT(EarbudBrand.GENERIC, "蓝牙耳机")
}

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    HANDSHAKING,
    CONNECTED,
    ERROR
}

enum class NoiseMode(val label: String) {
    ANC("降噪"),
    OFF("关闭"),
    TRANSPARENCY("通透")
}

enum class VivoAncDepth(val label: String, val subLabel: String, val wireByte: Byte) {
    DEEP("深度", "49dB", 0x02),
    NORMAL("常规", "标准", 0x00),
    MILD("轻度", "低耳压", 0x01),
    SMART("智能", "动态", 0x03)
}

enum class VivoTransparencyMode(val label: String, val subLabel: String, val wireByte: Byte) {
    STANDARD("标准通透", "自然环境声", 0x01),
    VOCAL_ENHANCE("人声增强", "清晰对话", 0x02)
}

enum class VivoWireProfile(
    val id: String,
    val label: String,
    val gaiaVersion: Int,
    val sendRegisterChain: Boolean,
    val noiseQueryPayload: ByteArray,
    val defaultReduceSuffix: ByteArray
) {
    TWS_3_PRO_V3(
        id = "tws3pro_v3",
        label = "TWS 3 Pro (官方实核 v3)",
        gaiaVersion = 3,
        sendRegisterChain = true,
        noiseQueryPayload = byteArrayOf(),
        defaultReduceSuffix = byteArrayOf(0x02, 0x01)
    ),
    AIR3_PRO_V3(
        id = "air3pro_v3",
        label = "Air3 Pro 实测 (v3 · 04 00)",
        gaiaVersion = 3,
        sendRegisterChain = true,
        noiseQueryPayload = byteArrayOf(),
        defaultReduceSuffix = byteArrayOf(0x04, 0x00)
    ),
    FAMILY_V4(
        id = "family_v4",
        label = "vivo 家族默认 (v4 · 03 01)",
        gaiaVersion = 4,
        sendRegisterChain = false,
        noiseQueryPayload = byteArrayOf(0x00),
        defaultReduceSuffix = byteArrayOf(0x03, 0x01)
    )
}

enum class VivoDeepXMode(val label: String, val code: Byte) {
    STANDARD("原声", 0x00),
    MEGA_BASS("超重低音", 0x01),
    CLEAR_VOICE("清澈人声", 0x02),
    CLEAR_TREBLE("清亮高音", 0x03)
}

enum class VivoTapAction(val label: String, val leftCode: Byte, val rightCode: Byte) {
    PLAY_PAUSE("播放/暂停", 0x01, 0x11),
    NEXT_TRACK("下一首", 0x03, 0x13),
    PREV_TRACK("上一首", 0x02, 0x12),
    VOICE_ASSISTANT("语音助手", 0x00, 0x10),
    NONE("关闭", 0x06, 0x16);

    companion object {
        fun fromLeftCode(code: Byte): VivoTapAction =
            entries.firstOrNull { it.leftCode == code } ?: PLAY_PAUSE

        fun fromRightCode(code: Byte): VivoTapAction =
            entries.firstOrNull { it.rightCode == code } ?: PLAY_PAUSE
    }
}

enum class VivoLongPressAction(val label: String, val code: Byte) {
    NOISE_CONTROL("切换噪声控制", 0x02),
    REJECT_CALL("来电拒接", 0x03),
    NONE("关闭", 0x01);

    companion object {
        fun fromCode(code: Byte): VivoLongPressAction =
            entries.firstOrNull { it.code == code } ?: NOISE_CONTROL
    }
}

data class VivoDualDevice(
    val macAddress: String,
    val name: String,
    val status: Int // 0 = disconnected, 1 = connected idle, 2 = connected active
) {
    val isConnected: Boolean get() = status == 1 || status == 2
    val statusLabel: String
        get() = when (status) {
            2 -> "播放中"
            1 -> "已连接"
            else -> "已配对"
        }
}

data class ProximityDiscovery(
    val macAddress: String,
    val displayName: String,
    val profileType: EarbudProfileType,
    val rssi: Int,
    val isBonded: Boolean,
    val detectedAtMs: Long = System.currentTimeMillis()
)

enum class SonyEqPreset(val label: String, val code: Byte) {
    OFF("关闭 (省电)", 0x00),
    BRIGHT("明亮", 0x10),
    EXCITED("欢快", 0x11),
    MELLOW("柔和", 0x12),
    RELAXED("轻松", 0x13),
    VOCAL("人声", 0x14),
    TREBLE_BOOST("高音增强", 0x15),
    BASS_BOOST("低音增强", 0x16),
    SPEECH("演讲", 0x17)
}

enum class SonyLinkPriority(val label: String, val code: Byte) {
    SOUND_QUALITY("音质优先", 0x00),
    STABLE_CONNECTION("稳定优先 (省电)", 0x01)
}

enum class SonyAutoPowerOff(val label: String, val code: Byte) {
    MIN_5("5 分钟", 0x00),
    MIN_30("30 分钟", 0x01),
    MIN_60("60 分钟", 0x02),
    MIN_180("3 小时", 0x03),
    DISABLED("不自动关机", 0x11)
}

enum class SonyTouchPreset(val label: String, val gestureHint: String, val code: Byte) {
    AMBIENT_SOUND("环境声控制", "轻触切降噪/环境声 · 长按快速注意", 0x00),
    PLAYBACK("播放控制", "点按播/停 · 双击下首 · 三击上首", 0x20),
    VOLUME("音量控制", "轻触加音量 · 长按减音量", 0x10),
    VOICE_ASSISTANT("语音助手", "呼出手机语音助手", 0x30),
    NONE("未分配", "关闭触控防误触", 0xFF.toByte());

    companion object {
        fun fromWireByte(b: Byte): SonyTouchPreset = when (b.toInt() and 0xFF) {
            0x00 -> AMBIENT_SOUND
            0x10 -> VOLUME
            0x20, 0x21, 0x22 -> PLAYBACK
            0x30, 0x31, 0x32, 0x39, 0x40 -> VOICE_ASSISTANT
            0xFF -> NONE
            else -> AMBIENT_SOUND
        }
    }
}

data class BatteryComponent(
    val level: Int? = null,
    val charging: Boolean = false,
    val stale: Boolean = true
) {
    val isFresh: Boolean get() = level != null && !stale

    fun merge(newLevel: Int?, newCharging: Boolean): BatteryComponent {
        if (newLevel == null || newLevel !in 0..100) {
            return copy(stale = true)
        }
        return BatteryComponent(level = newLevel, charging = newCharging, stale = false)
    }

    fun markStale(): BatteryComponent = copy(stale = true)
}

data class BatteryTopology(
    val left: BatteryComponent = BatteryComponent(),
    val right: BatteryComponent = BatteryComponent(),
    val case: BatteryComponent = BatteryComponent()
) {
    fun markAllStale(): BatteryTopology = BatteryTopology(
        left = left.markStale(),
        right = right.markStale(),
        case = case.markStale()
    )

    val lowestFreshLevel: Int?
        get() = listOf(left, right, case)
            .filter { it.isFresh }
            .mapNotNull { it.level }
            .minOrNull()
}

data class EarbudCapabilities(
    val supportsAnc: Boolean = false,
    val supportsVivoAncDepth: Boolean = false,
    val supportsSpatialAudio: Boolean = false,
    val supportsLowLatency: Boolean = false,
    val supportsDeepXEq: Boolean = false,
    val supportsFindEarbuds: Boolean = false,
    val supportsVivoTouchAndDualLink: Boolean = false,
    val supportsSonyAmbientSlider: Boolean = false,
    val supportsDseeHx: Boolean = false,
    val supportsLinkPriority: Boolean = false,
    val supportsSonyEq: Boolean = false,
    val supportsAutoPowerOff: Boolean = false,
    val supportsSonyTouchAssign: Boolean = false
)

enum class ProtocolLogDirection { TX, RX, INFO, ERR }

data class ProtocolLogEntry(
    val timestampMs: Long = System.currentTimeMillis(),
    val direction: ProtocolLogDirection,
    val summary: String,
    val hex: String = ""
)

data class DiscoveredEarbud(
    val id: String,
    val name: String,
    val macAddress: String,
    val profileType: EarbudProfileType,
    val isMock: Boolean = false,
    val isBonded: Boolean = true
)

data class BatteryHealthEstimate(
    val sampleDurationMinutes: Int = 0,
    val totalMeasuredMinutes: Int = 0,
    val leftDrainPctPerHour: Float? = null,
    val rightDrainPctPerHour: Float? = null,
    val leftEstimatedHours: Float? = null,
    val rightEstimatedHours: Float? = null,
    val leftHealthPercent: Int? = null,
    val rightHealthPercent: Int? = null,
    val estimatedFullHours: Float? = null,
    val estimatedHealthPercent: Int? = null,
    val asymmetricWarning: Boolean = false,
    val fasterDrainEarLabel: String? = null,
    val isFromHistory: Boolean = false,
    val isPreliminaryCoarseEstimate: Boolean = false,
    val summaryText: String = "协议不直接上报电池健康度 · 佩戴播放数分钟后将按实测掉电推算左右耳各自健康度"
)

data class EarbudState(
    val device: DiscoveredEarbud? = null,
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val protocolVerified: Boolean = false,
    val settingsSynced: Boolean = false,
    val transportLabel: String = "未连接",
    val firmwareVersion: String? = null,
    val audioCodec: String? = null,
    val battery: BatteryTopology = BatteryTopology(),
    val batteryHealth: BatteryHealthEstimate = BatteryHealthEstimate(),
    val noiseMode: NoiseMode = NoiseMode.OFF,
    // vivo specific
    val vivoWireProfile: VivoWireProfile = VivoWireProfile.TWS_3_PRO_V3,
    val vivoAncDepth: VivoAncDepth = VivoAncDepth.DEEP,
    val vivoTransparencyMode: VivoTransparencyMode = VivoTransparencyMode.STANDARD,
    val spatialAudioEnabled: Boolean = false,
    val lowLatencyEnabled: Boolean = false,
    val vivoDeepXMode: VivoDeepXMode = VivoDeepXMode.STANDARD,
    val vivoLeftDoubleTap: VivoTapAction = VivoTapAction.PLAY_PAUSE,
    val vivoRightDoubleTap: VivoTapAction = VivoTapAction.NEXT_TRACK,
    val vivoLongPressAction: VivoLongPressAction = VivoLongPressAction.NOISE_CONTROL,
    val vivoDualDevices: List<VivoDualDevice> = emptyList(),
    val findEarbudsRinging: Boolean = false,
    val leftInEar: Boolean? = null,
    val rightInEar: Boolean? = null,
    // Sony specific
    val sonyWindNoiseReduction: Boolean = false,
    val sonyAmbientLevel: Int = 12,
    val sonyMaxAmbientLevel: Int = 19,
    val sonyFocusOnVoice: Boolean = false,
    val sonyDseeHxEnabled: Boolean = false,
    val sonyDseeActiveHint: Boolean = false,
    val sonyLinkPriority: SonyLinkPriority = SonyLinkPriority.STABLE_CONNECTION,
    val sonyEqPreset: SonyEqPreset = SonyEqPreset.OFF,
    val sonyAutoPowerOff: SonyAutoPowerOff = SonyAutoPowerOff.MIN_5,
    val sonyLeftTouchPreset: SonyTouchPreset = SonyTouchPreset.AMBIENT_SOUND,
    val sonyRightTouchPreset: SonyTouchPreset = SonyTouchPreset.PLAYBACK,
    val sonyPauseWhenTakenOff: Boolean = true,
    // Meta
    val capabilities: EarbudCapabilities = EarbudCapabilities(),
    val lastError: String? = null,
    val protocolLogs: List<ProtocolLogEntry> = emptyList()
)

fun ByteArray.toHexString(): String = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

fun String.parseHexBytes(): ByteArray? {
    val cleaned = replace(Regex("[^0-9A-Fa-f]"), "")
    if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
    return ByteArray(cleaned.length / 2) { idx ->
        cleaned.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
    }
}
