package com.liquidears.app.drivers.sony

import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.SonyAutoPowerOff
import com.liquidears.app.core.model.SonyEqPreset
import com.liquidears.app.core.model.SonyLinkPriority
import com.liquidears.app.core.model.SonyTouchPreset
import java.util.UUID

/**
 * Byte-accurate Sony MDR Protocol V1 (Table 1) codec for WF-1000XM3 / WH-1000XM3 / WH-1000XM4.
 *
 * Transport: Bluetooth Classic RFCOMM Service UUID 96CC203E-5068-46AD-B32D-E316F5E069BA
 *
 * Framing:
 *   0x3E  ESCAPE( <dataType:1> <seq:1> <len:be32> <payload:len> <sumChecksum:1> )  0x3C
 *
 * Safety guarantee:
 *   NEVER emits v2 opcode 0x22 (which triggers immediate POWER_OFF on v1 XM3 devices).
 */
object SonyMdrV1Protocol {

    val RFCOMM_UUID: UUID = UUID.fromString("96CC203E-5068-46AD-B32D-E316F5E069BA")

    const val START_MARKER: Byte = 0x3E // '>'
    const val END_MARKER: Byte = 0x3C   // '<'
    const val ESCAPE_SENTRY: Byte = 0x3D // '='
    const val ESCAPED_3C: Byte = 0x2C
    const val ESCAPED_3D: Byte = 0x2D
    const val ESCAPED_3E: Byte = 0x2E

    // Frame Data Types
    const val DATA_TYPE_ACK: Byte = 0x01
    const val DATA_TYPE_MDR: Byte = 0x0C

    // Handshake & Device Info
    const val CMD_CONNECT_GET_PROTOCOL_INFO: Byte = 0x00
    const val CMD_CONNECT_RET_PROTOCOL_INFO: Byte = 0x01
    const val CMD_CONNECT_GET_CAPABILITY_INFO: Byte = 0x02
    const val CMD_CONNECT_RET_CAPABILITY_INFO: Byte = 0x03
    const val CMD_CONNECT_GET_DEVICE_INFO: Byte = 0x04
    const val CMD_CONNECT_RET_DEVICE_INFO: Byte = 0x05
    const val CMD_CONNECT_GET_SUPPORT_FUNCTION: Byte = 0x06
    const val CMD_CONNECT_RET_SUPPORT_FUNCTION: Byte = 0x07

    // Battery (v1 SAFE: 0x10/0x11/0x13 — NEVER 0x22!)
    const val CMD_COMMON_GET_BATTERY_LEVEL: Byte = 0x10
    const val CMD_COMMON_RET_BATTERY_LEVEL: Byte = 0x11
    const val CMD_COMMON_NTFY_BATTERY_LEVEL: Byte = 0x13

    const val BATTERY_INQUIRED_SINGLE: Byte = 0x00
    const val BATTERY_INQUIRED_LEFT_RIGHT: Byte = 0x01
    const val BATTERY_INQUIRED_CRADLE: Byte = 0x02

    // Upscaling status indicator & Codec
    const val CMD_COMMON_GET_UPSCALING_EFFECT: Byte = 0x14
    const val CMD_COMMON_RET_UPSCALING_EFFECT: Byte = 0x15
    const val CMD_COMMON_NTFY_UPSCALING_EFFECT: Byte = 0x17
    const val CMD_COMMON_GET_AUDIO_CODEC: Byte = 0x18
    const val CMD_COMMON_RET_AUDIO_CODEC: Byte = 0x19
    const val CMD_COMMON_NTFY_AUDIO_CODEC: Byte = 0x1B

    // EQ (InquiredType PRESET_EQ = 0x01 on v1)
    const val CMD_EQEBB_GET_PARAM: Byte = 0x56
    const val CMD_EQEBB_RET_PARAM: Byte = 0x57
    const val CMD_EQEBB_SET_PARAM: Byte = 0x58
    const val CMD_EQEBB_NTFY_PARAM: Byte = 0x59

    // NC / Ambient Sound Control (InquiredType NC_AND_ASM = 0x02 on v1)
    const val CMD_NCASM_GET_CAPABILITY: Byte = 0x60
    const val CMD_NCASM_RET_CAPABILITY: Byte = 0x61
    const val CMD_NCASM_GET_PARAM: Byte = 0x66
    const val CMD_NCASM_RET_PARAM: Byte = 0x67
    const val CMD_NCASM_SET_PARAM: Byte = 0x68
    const val CMD_NCASM_NTFY_PARAM: Byte = 0x69

    // Audio settings (0x01 = Link Priority, 0x02 = DSEE HX on v1)
    const val CMD_AUDIO_GET_PARAM: Byte = 0xE6.toByte()
    const val CMD_AUDIO_RET_PARAM: Byte = 0xE7.toByte()
    const val CMD_AUDIO_SET_PARAM: Byte = 0xE8.toByte()
    const val CMD_AUDIO_NTFY_PARAM: Byte = 0xE9.toByte()

    // System settings (0x03 = Pause when taken off, 0x04 = Auto Power Off, 0x06 = Assignable Touch Keys)
    const val CMD_SYSTEM_GET_CAPABILITY: Byte = 0xF0.toByte()
    const val CMD_SYSTEM_RET_CAPABILITY: Byte = 0xF1.toByte()
    const val CMD_SYSTEM_GET_PARAM: Byte = 0xF6.toByte()
    const val CMD_SYSTEM_RET_PARAM: Byte = 0xF7.toByte()
    const val CMD_SYSTEM_SET_PARAM: Byte = 0xF8.toByte()
    const val CMD_SYSTEM_NTFY_PARAM: Byte = 0xF9.toByte()

    const val SYSTEM_INQUIRED_PAUSE_WHEN_OFF: Byte = 0x03
    const val SYSTEM_INQUIRED_AUTO_POWER_OFF: Byte = 0x04
    const val SYSTEM_INQUIRED_ASSIGNABLE_SETTINGS: Byte = 0x06

    data class Packet(
        val dataType: Byte,
        val seqNumber: Int,
        val payload: ByteArray,
        val raw: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Packet) return false
            return dataType == other.dataType &&
                seqNumber == other.seqNumber &&
                payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = dataType.toInt()
            result = 31 * result + seqNumber
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    sealed class ParsedBattery {
        data class Single(val level: Int, val charging: Boolean) : ParsedBattery()
        data class LeftRight(
            val leftLevel: Int,
            val leftCharging: Boolean,
            val rightLevel: Int,
            val rightCharging: Boolean
        ) : ParsedBattery()
        data class Cradle(val level: Int, val charging: Boolean) : ParsedBattery()
    }

    data class ParsedNcAsm(
        val mode: NoiseMode,
        val windReduction: Boolean,
        val ambientLevel: Int,
        val focusOnVoice: Boolean
    )

    fun sumChecksum(bytes: ByteArray, length: Int = bytes.size): Byte {
        var acc = 0
        for (i in 0 until length) {
            acc = (acc + (bytes[i].toInt() and 0xFF)) and 0xFF
        }
        return acc.toByte()
    }

    fun escapeSpecials(src: ByteArray): ByteArray {
        val out = ArrayList<Byte>(src.size + 8)
        for (b in src) {
            when (b) {
                END_MARKER -> {
                    out.add(ESCAPE_SENTRY)
                    out.add(ESCAPED_3C)
                }
                ESCAPE_SENTRY -> {
                    out.add(ESCAPE_SENTRY)
                    out.add(ESCAPED_3D)
                }
                START_MARKER -> {
                    out.add(ESCAPE_SENTRY)
                    out.add(ESCAPED_3E)
                }
                else -> out.add(b)
            }
        }
        return out.toByteArray()
    }

    fun unescapeSpecials(src: ByteArray): ByteArray? {
        val out = ArrayList<Byte>(src.size)
        var i = 0
        while (i < src.size) {
            val b = src[i]
            if (b == ESCAPE_SENTRY) {
                if (i + 1 >= src.size) return null
                i++
                when (src[i]) {
                    ESCAPED_3C -> out.add(END_MARKER)
                    ESCAPED_3D -> out.add(ESCAPE_SENTRY)
                    ESCAPED_3E -> out.add(START_MARKER)
                    else -> return null
                }
            } else {
                out.add(b)
            }
            i++
        }
        return out.toByteArray()
    }

    fun encodePacket(dataType: Byte, seqNumber: Int, payload: ByteArray = byteArrayOf()): ByteArray {
        val body = ByteArray(1 + 1 + 4 + payload.size + 1)
        body[0] = dataType
        body[1] = (seqNumber and 0x01).toByte()
        val len = payload.size
        body[2] = ((len shr 24) and 0xFF).toByte()
        body[3] = ((len shr 16) and 0xFF).toByte()
        body[4] = ((len shr 8) and 0xFF).toByte()
        body[5] = (len and 0xFF).toByte()
        payload.copyInto(body, destinationOffset = 6)
        body[body.lastIndex] = sumChecksum(body, body.size - 1)

        val escaped = escapeSpecials(body)
        val framed = ByteArray(escaped.size + 2)
        framed[0] = START_MARKER
        escaped.copyInto(framed, destinationOffset = 1)
        framed[framed.lastIndex] = END_MARKER
        return framed
    }

    /** ACK frame flips the inbound sequence bit (0 <-> 1). */
    fun encodeAck(inboundSeqNumber: Int): ByteArray =
        encodePacket(DATA_TYPE_ACK, (inboundSeqNumber xor 1) and 0x01, byteArrayOf())

    fun decodeInnerBody(escapedInner: ByteArray, fullRaw: ByteArray): Packet? {
        val unescaped = unescapeSpecials(escapedInner) ?: return null
        if (unescaped.size < 7) return null
        val expectedChecksum = sumChecksum(unescaped, unescaped.size - 1)
        if (unescaped.last() != expectedChecksum) return null

        val dataType = unescaped[0]
        val seq = unescaped[1].toInt() and 0xFF
        val payloadLen = ((unescaped[2].toInt() and 0xFF) shl 24) or
            ((unescaped[3].toInt() and 0xFF) shl 16) or
            ((unescaped[4].toInt() and 0xFF) shl 8) or
            (unescaped[5].toInt() and 0xFF)
        if (payloadLen < 0 || 6 + payloadLen + 1 != unescaped.size) return null

        val payload = unescaped.copyOfRange(6, 6 + payloadLen)
        return Packet(dataType, seq, payload, fullRaw)
    }

    // ---- Command Payload Builders ----

    fun payloadProtocolInfo(): ByteArray = byteArrayOf(CMD_CONNECT_GET_PROTOCOL_INFO, 0x00)
    fun payloadCapabilityInfo(): ByteArray = byteArrayOf(CMD_CONNECT_GET_CAPABILITY_INFO, 0x00)
    fun payloadSupportFunction(): ByteArray = byteArrayOf(CMD_CONNECT_GET_SUPPORT_FUNCTION, 0x00)
    fun payloadDeviceModel(): ByteArray = byteArrayOf(CMD_CONNECT_GET_DEVICE_INFO, 0x01)
    fun payloadDeviceFirmware(): ByteArray = byteArrayOf(CMD_CONNECT_GET_DEVICE_INFO, 0x02)

    fun payloadGetBattery(inquiredType: Byte): ByteArray =
        byteArrayOf(CMD_COMMON_GET_BATTERY_LEVEL, inquiredType)

    fun payloadGetAudioCodec(): ByteArray = byteArrayOf(CMD_COMMON_GET_AUDIO_CODEC, 0x00)
    fun payloadGetNcAsmCapability(): ByteArray = byteArrayOf(CMD_NCASM_GET_CAPABILITY, 0x02)
    fun payloadGetNcAsm(): ByteArray = byteArrayOf(CMD_NCASM_GET_PARAM, 0x02)
    fun payloadGetDseeHx(): ByteArray = byteArrayOf(CMD_AUDIO_GET_PARAM, 0x02)
    fun payloadGetUpscalingStatus(): ByteArray = byteArrayOf(CMD_COMMON_GET_UPSCALING_EFFECT, 0x00)
    fun payloadGetLinkPriority(): ByteArray = byteArrayOf(CMD_AUDIO_GET_PARAM, 0x01)
    fun payloadGetEqPreset(): ByteArray = byteArrayOf(CMD_EQEBB_GET_PARAM, 0x01)
    fun payloadGetAutoPowerOff(): ByteArray = byteArrayOf(CMD_SYSTEM_GET_PARAM, SYSTEM_INQUIRED_AUTO_POWER_OFF)
    fun payloadGetPauseWhenTakenOff(): ByteArray = byteArrayOf(CMD_SYSTEM_GET_PARAM, SYSTEM_INQUIRED_PAUSE_WHEN_OFF)
    fun payloadGetAssignableCapability(): ByteArray = byteArrayOf(CMD_SYSTEM_GET_CAPABILITY, SYSTEM_INQUIRED_ASSIGNABLE_SETTINGS)
    fun payloadGetAssignableSettings(): ByteArray = byteArrayOf(CMD_SYSTEM_GET_PARAM, SYSTEM_INQUIRED_ASSIGNABLE_SETTINGS)

    /**
     * Exact 8-byte NCASM_SET_PARAM for XM3 v1:
     *   [0x68] [0x02] [effect] [ncSettingType=0x02] [ncValue] [asmSettingType=0x01] [asmId] [asmLevel]
     */
    fun payloadSetNcAsm(
        mode: NoiseMode,
        windReduction: Boolean = false,
        ambientLevel: Int = 12,
        focusOnVoice: Boolean = false,
        maxStep: Int = 19
    ): ByteArray {
        val effect: Byte
        val ncValue: Byte
        val asmId: Byte
        val levelByte: Byte

        when (mode) {
            NoiseMode.OFF -> {
                effect = 0x00
                ncValue = 0x00
                asmId = 0x00
                levelByte = 0xFF.toByte()
            }
            NoiseMode.ANC -> {
                effect = 0x11
                if (windReduction) {
                    ncValue = 0x01 // SINGLE (Wind Noise Reduction)
                    levelByte = 0x01
                } else {
                    ncValue = 0x02 // DUAL (Full ANC)
                    levelByte = 0x00
                }
                asmId = 0x00
            }
            NoiseMode.TRANSPARENCY -> {
                effect = 0x11
                ncValue = 0x00 // OFF -> Ambient Sound active
                val clamped = ambientLevel.coerceIn(2, maxStep)
                asmId = if (focusOnVoice) 0x01 else 0x00
                levelByte = clamped.toByte()
            }
        }
        return byteArrayOf(
            CMD_NCASM_SET_PARAM,
            0x02, // NOISE_CANCELLING_AND_AMBIENT_SOUND_MODE
            effect,
            0x02, // DUAL_SINGLE_OFF
            ncValue,
            0x01, // LEVEL_ADJUSTMENT
            asmId,
            levelByte
        )
    }

    /** 0xE8 0x02 0x00 <0|1> — DSEE HX off (battery saver!) / auto */
    fun payloadSetDseeHx(enabled: Boolean): ByteArray =
        byteArrayOf(CMD_AUDIO_SET_PARAM, 0x02, 0x00, if (enabled) 0x01 else 0x00)

    /** 0xE8 0x01 0x00 <0|1> — 0 = Sound quality, 1 = Stable connection */
    fun payloadSetLinkPriority(priority: SonyLinkPriority): ByteArray =
        byteArrayOf(CMD_AUDIO_SET_PARAM, 0x01, 0x00, priority.code)

    /** 0x58 0x01 <preset> 0x00 */
    fun payloadSetEqPreset(preset: SonyEqPreset): ByteArray =
        byteArrayOf(CMD_EQEBB_SET_PARAM, 0x01, preset.code, 0x00)

    /** 0xF8 0x04 0x01 <active> <select> */
    fun payloadSetAutoPowerOff(setting: SonyAutoPowerOff): ByteArray {
        val select = if (setting == SonyAutoPowerOff.DISABLED) SonyAutoPowerOff.MIN_5.code else setting.code
        return byteArrayOf(CMD_SYSTEM_SET_PARAM, SYSTEM_INQUIRED_AUTO_POWER_OFF, 0x01, setting.code, select)
    }

    /** 0xF8 0x03 0x00 <0|1> — Pause music when earbuds are removed (WF-1000XM3 proximity sensors) */
    fun payloadSetPauseWhenTakenOff(enabled: Boolean): ByteArray =
        byteArrayOf(CMD_SYSTEM_SET_PARAM, SYSTEM_INQUIRED_PAUSE_WHEN_OFF, 0x00, if (enabled) 0x01 else 0x00)

    /** 0xF8 0x06 0x02 <leftPreset> <rightPreset> — WF-1000XM3 Left & Right touch sensor presets */
    fun payloadSetAssignableSettings(left: SonyTouchPreset, right: SonyTouchPreset): ByteArray =
        byteArrayOf(CMD_SYSTEM_SET_PARAM, SYSTEM_INQUIRED_ASSIGNABLE_SETTINGS, 0x02, left.code, right.code)

    // ---- Parsers ----

    fun parseBattery(payload: ByteArray): ParsedBattery? {
        if (payload.size < 4) return null
        val cmd = payload[0]
        if (cmd != CMD_COMMON_RET_BATTERY_LEVEL && cmd != CMD_COMMON_NTFY_BATTERY_LEVEL) return null
        return when (payload[1]) {
            BATTERY_INQUIRED_SINGLE -> {
                ParsedBattery.Single(
                    level = payload[2].toInt() and 0xFF,
                    charging = payload[3] == 0x01.toByte()
                )
            }
            BATTERY_INQUIRED_LEFT_RIGHT -> {
                if (payload.size < 6) return null
                ParsedBattery.LeftRight(
                    leftLevel = payload[2].toInt() and 0xFF,
                    leftCharging = payload[3] == 0x01.toByte(),
                    rightLevel = payload[4].toInt() and 0xFF,
                    rightCharging = payload[5] == 0x01.toByte()
                )
            }
            BATTERY_INQUIRED_CRADLE -> {
                ParsedBattery.Cradle(
                    level = payload[2].toInt() and 0xFF,
                    charging = payload[3] == 0x01.toByte()
                )
            }
            else -> null
        }
    }

    fun parseNcAsm(payload: ByteArray): ParsedNcAsm? {
        if (payload.size < 8) return null
        val cmd = payload[0]
        if (cmd != CMD_NCASM_RET_PARAM && cmd != CMD_NCASM_NTFY_PARAM) return null
        if (payload[1] != 0x02.toByte()) return null

        val effect = payload[2].toInt() and 0xFF
        val ncValue = payload[4].toInt() and 0xFF
        val asmId = payload[6].toInt() and 0xFF
        val asmLevel = payload[7].toInt() and 0xFF

        if (effect == 0x00 || asmLevel == 0xFF) {
            return ParsedNcAsm(
                mode = NoiseMode.OFF,
                windReduction = false,
                ambientLevel = 12,
                focusOnVoice = false
            )
        }
        return when (ncValue) {
            0x02 -> ParsedNcAsm(NoiseMode.ANC, windReduction = false, ambientLevel = 0, focusOnVoice = false)
            0x01 -> ParsedNcAsm(NoiseMode.ANC, windReduction = true, ambientLevel = 1, focusOnVoice = false)
            else -> ParsedNcAsm(
                mode = NoiseMode.TRANSPARENCY,
                windReduction = false,
                ambientLevel = asmLevel.coerceIn(2, 20),
                focusOnVoice = (asmId == 0x01)
            )
        }
    }

    fun parseCodec(payload: ByteArray): String? {
        if (payload.size < 3) return null
        if (payload[0] != CMD_COMMON_RET_AUDIO_CODEC && payload[0] != CMD_COMMON_NTFY_AUDIO_CODEC) return null
        return when (payload[2].toInt() and 0xFF) {
            0x01 -> "SBC"
            0x02 -> "AAC"
            0x10 -> "LDAC"
            0x20 -> "aptX"
            0x21 -> "aptX HD"
            else -> null
        }
    }

    fun parseDeviceInfoText(payload: ByteArray): Pair<Byte, String>? {
        if (payload.size < 4 || payload[0] != CMD_CONNECT_RET_DEVICE_INFO) return null
        val type = payload[1]
        val textLen = payload[2].toInt() and 0xFF
        if (3 + textLen > payload.size) return null
        val text = payload.copyOfRange(3, 3 + textLen).toString(Charsets.UTF_8).trim()
        return type to text
    }

    /** Parses F7/F9 06 <count> <leftPreset> <rightPreset> */
    fun parseAssignableSettings(payload: ByteArray): Pair<SonyTouchPreset, SonyTouchPreset>? {
        if (payload.size < 5) return null
        val cmd = payload[0]
        if (cmd != CMD_SYSTEM_RET_PARAM && cmd != CMD_SYSTEM_NTFY_PARAM) return null
        if (payload[1] != SYSTEM_INQUIRED_ASSIGNABLE_SETTINGS) return null
        val count = payload[2].toInt() and 0xFF
        if (count < 2 || payload.size < 3 + count) return null
        val left = SonyTouchPreset.fromWireByte(payload[3])
        val right = SonyTouchPreset.fromWireByte(payload[4])
        return left to right
    }

    /** Parses F7/F9 03 00 <0|1> */
    fun parsePauseWhenTakenOff(payload: ByteArray): Boolean? {
        if (payload.size < 4) return null
        val cmd = payload[0]
        if (cmd != CMD_SYSTEM_RET_PARAM && cmd != CMD_SYSTEM_NTFY_PARAM) return null
        if (payload[1] != SYSTEM_INQUIRED_PAUSE_WHEN_OFF) return null
        return payload[3] == 0x01.toByte()
    }

    /** Streaming parser extracting framed 0x3E ... 0x3C packets from RFCOMM input stream. */
    class StreamDecoder {
        private var inFrame = false
        private val current = ArrayList<Byte>(64)

        fun offer(chunk: ByteArray): List<Packet> {
            val packets = mutableListOf<Packet>()
            for (b in chunk) {
                when {
                    b == START_MARKER -> {
                        inFrame = true
                        current.clear()
                    }
                    b == END_MARKER && inFrame -> {
                        inFrame = false
                        val inner = current.toByteArray()
                        val fullRaw = ByteArray(inner.size + 2)
                        fullRaw[0] = START_MARKER
                        inner.copyInto(fullRaw, 1)
                        fullRaw[fullRaw.lastIndex] = END_MARKER
                        decodeInnerBody(inner, fullRaw)?.let { packets.add(it) }
                        current.clear()
                    }
                    inFrame -> {
                        if (current.size < 4096) {
                            current.add(b)
                        } else {
                            inFrame = false
                            current.clear()
                        }
                    }
                }
            }
            return packets
        }

        fun reset() {
            inFrame = false
            current.clear()
        }
    }
}
