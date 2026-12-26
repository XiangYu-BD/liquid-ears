package com.liquidears.app.drivers.vivo

import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.VivoAncDepth
import com.liquidears.app.core.model.VivoDeepXMode
import com.liquidears.app.core.model.VivoDualDevice
import com.liquidears.app.core.model.VivoLongPressAction
import com.liquidears.app.core.model.VivoTapAction
import com.liquidears.app.core.model.VivoTransparencyMode
import com.liquidears.app.core.model.VivoWireProfile
import java.util.UUID

/**
 * Byte-accurate Compact GAIA codec for vivo / iQOO TWS earbuds.
 *
 * Wire format (RFCOMM SPP UUID 00000837-d102-11e1-9b23-00025b00a5a5):
 *   FF [version] [flags] [payloadLen] [vendor_hi] [vendor_lo] [cmd_hi] [cmd_lo] [payload...] [xor?]
 *
 * BLE GATT format (Service 00001100-..., WriteNoResponse 00001101-..., Notify 00001102-...):
 *   [vendor_hi] [vendor_lo] [cmd_hi] [cmd_lo] [payload...]
 *
 * Version layering (verified against real vivo TWS hardware):
 *   - Handshake 0x0300 (vendor 0x000A): ALWAYS v4
 *   - Notification register chain 0x0202..0x0206 (vendor 0x001B): ALWAYS v4
 *   - Battery 0x0207 / 0x8207 (vendor 0x001B): ALWAYS v4
 *   - Noise control & other controls (vendor 0x001B): follows [VivoWireProfile.gaiaVersion] (v3 or v4)
 */
object VivoGaiaProtocol {

    const val PREAMBLE: Int = 0xFF
    const val FLAG_CHECKSUM: Int = 0x01
    const val FLAG_LENGTH_EXTENSION: Int = 0x02
    const val COMMAND_HEADER_BYTES: Int = 4
    const val MAX_FRAME_BYTES: Int = 65_544

    const val VENDOR_GAIA: Int = 0x000A
    const val VENDOR_VIVO: Int = 0x001B

    // Handshake & notification chain
    const val CMD_HANDSHAKE: Int = 0x0300
    const val CMD_HANDSHAKE_ACK: Int = 0x8300
    val REGISTER_NOTIFY_CHAIN: IntArray = intArrayOf(0x0202, 0x0203, 0x0204, 0x0205, 0x0206)

    // Battery (ALWAYS v4!)
    const val CMD_QUERY_BATTERY: Int = 0x0207
    const val CMD_REPORT_BATTERY: Int = 0x8207

    // Wearing status (real-time)
    const val CMD_QUERY_WEARING: Int = 0x020D
    const val CMD_REPORT_WEARING: Int = 0x820D

    // Authoritative Noise Mode (0x0130 = SET, 0x0230 = QUERY, 0x8130 = ACK, 0x8230 = REPORT)
    // Mode byte: 0 = ANC, 1 = OFF, 2 = TRANSPARENCY
    const val CMD_SET_NOISE_MODE: Int = 0x0130
    const val CMD_QUERY_NOISE_MODE: Int = 0x0230
    const val CMD_ACK_NOISE_MODE: Int = 0x8130
    const val CMD_REPORT_NOISE_MODE: Int = 0x8230

    // DeepX / EQ
    const val CMD_SET_EQ: Int = 0x0118
    const val CMD_QUERY_EQ: Int = 0x0218
    const val CMD_ACK_EQ: Int = 0x8118
    const val CMD_REPORT_EQ: Int = 0x8218

    // Device Info
    const val CMD_QUERY_MODEL: Int = 0x021B
    const val CMD_REPORT_MODEL: Int = 0x821B
    const val CMD_QUERY_FIRMWARE: Int = 0x021C
    const val CMD_REPORT_FIRMWARE: Int = 0x821C

    // Find Earbuds
    const val CMD_FIND_EARBUDS: Int = 0x0120
    const val CMD_ACK_FIND_EARBUDS: Int = 0x8120

    // Spatial Audio & Low Latency
    const val CMD_SET_SPATIAL_AUDIO: Int = 0x0139
    const val CMD_QUERY_SPATIAL_AUDIO: Int = 0x0239
    const val CMD_ACK_SPATIAL_AUDIO: Int = 0x8139
    const val CMD_REPORT_SPATIAL_AUDIO: Int = 0x8239

    const val CMD_SET_LOW_LATENCY: Int = 0x0151
    const val CMD_QUERY_LOW_LATENCY: Int = 0x0251
    const val CMD_ACK_LOW_LATENCY: Int = 0x8151
    const val CMD_REPORT_LOW_LATENCY: Int = 0x8251

    // Touch Gesture Customization (0x0102/0x0202/0x8202 double-tap, 0x0150/0x0250/0x8150/0x8250 long-press)
    const val CMD_SET_DOUBLE_TAP: Int = 0x0102
    const val CMD_QUERY_DOUBLE_TAP: Int = 0x0202
    const val CMD_ACK_DOUBLE_TAP: Int = 0x8102
    const val CMD_REPORT_DOUBLE_TAP: Int = 0x8202

    const val CMD_SET_TOUCH_BUTTON: Int = 0x0150
    const val CMD_QUERY_TOUCH_BUTTON: Int = 0x0250
    const val CMD_ACK_TOUCH_BUTTON: Int = 0x8150
    const val CMD_REPORT_TOUCH_BUTTON: Int = 0x8250
    const val TOUCH_BUTTON_SUBCMD: Byte = 0x03

    // Dual-Device / Multi-Connect List (0x0249 / 0x8249, verified on live vivo TWS 3 Pro!)
    const val CMD_QUERY_MULTI_CONNECT: Int = 0x0249
    const val CMD_REPORT_MULTI_CONNECT: Int = 0x8249

    // Transport UUIDs
    val RFCOMM_UUID: UUID = UUID.fromString("00000837-d102-11e1-9b23-00025b00a5a5")
    val GATT_SERVICE_UUID: UUID = UUID.fromString("00001100-d102-11e1-9b23-00025b00a5a5")
    val GATT_WRITE_UUID: UUID = UUID.fromString("00001101-d102-11e1-9b23-00025b00a5a5")
    val GATT_NOTIFY_UUID: UUID = UUID.fromString("00001102-d102-11e1-9b23-00025b00a5a5")

    // FastPair BLE manufacturer identifiers
    const val FASTPAIR_UUID_NEW: Int = 0x0837
    const val FASTPAIR_UUID_LEGACY: Int = 0x8486

    data class Frame(
        val version: Int,
        val flags: Int,
        val vendor: Int,
        val command: Int,
        val payload: ByteArray,
        val raw: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Frame) return false
            return version == other.version &&
                flags == other.flags &&
                vendor == other.vendor &&
                command == other.command &&
                payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = version
            result = 31 * result + flags
            result = 31 * result + vendor
            result = 31 * result + command
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    data class ParsedBattery(
        val leftPercent: Int?,
        val rightPercent: Int?,
        val casePercent: Int?,
        val leftCharging: Boolean,
        val rightCharging: Boolean,
        val caseCharging: Boolean
    )

    data class ParsedNoise(
        val mode: NoiseMode,
        val reduceByte: Byte?,
        val transparentByte: Byte?,
        val acknowledged: Boolean
    )

    data class FastPairIdentity(
        val uuid: Int,
        val bleType: Int,
        val protocolVersion: Int,
        val modelId: Int?,
        val macAddress: String?
    )

    fun xorChecksum(bytes: ByteArray, length: Int = bytes.size): Int {
        var acc = 0
        for (i in 0 until length) {
            acc = acc xor (bytes[i].toInt() and 0xFF)
        }
        return acc and 0xFF
    }

    fun encodeFrame(
        version: Int,
        vendor: Int,
        command: Int,
        payload: ByteArray = byteArrayOf(),
        flags: Int = 0
    ): ByteArray {
        require(version in 0..255) { "version out of range: $version" }
        require(vendor in 0..0xFFFF) { "vendor out of range: $vendor" }
        require(command in 0..0xFFFF) { "command out of range: $command" }

        val extended = (flags and FLAG_LENGTH_EXTENSION) != 0 || payload.size > 254
        val effectiveFlags = if (extended) (flags or FLAG_LENGTH_EXTENSION) else flags
        val headerSize = if (extended) 5 else 4
        val checksumBytes = if ((effectiveFlags and FLAG_CHECKSUM) != 0) 1 else 0

        val out = ByteArray(headerSize + COMMAND_HEADER_BYTES + payload.size + checksumBytes)
        out[0] = PREAMBLE.toByte()
        out[1] = (version and 0xFF).toByte()
        out[2] = (effectiveFlags and 0xFF).toByte()
        if (extended) {
            out[3] = ((payload.size shr 8) and 0xFF).toByte()
            out[4] = (payload.size and 0xFF).toByte()
        } else {
            out[3] = (payload.size and 0xFF).toByte()
        }
        out[headerSize] = ((vendor shr 8) and 0xFF).toByte()
        out[headerSize + 1] = (vendor and 0xFF).toByte()
        out[headerSize + 2] = ((command shr 8) and 0xFF).toByte()
        out[headerSize + 3] = (command and 0xFF).toByte()
        payload.copyInto(out, destinationOffset = headerSize + COMMAND_HEADER_BYTES)
        if (checksumBytes == 1) {
            out[out.lastIndex] = xorChecksum(out, out.size - 1).toByte()
        }
        return out
    }

    /** BLE GATT channel uses bare vendor(2)+cmd(2)+payload without FF/ver/flags/len preamble. */
    fun encodeGattPayload(vendor: Int, command: Int, payload: ByteArray = byteArrayOf()): ByteArray {
        val out = ByteArray(COMMAND_HEADER_BYTES + payload.size)
        out[0] = ((vendor shr 8) and 0xFF).toByte()
        out[1] = (vendor and 0xFF).toByte()
        out[2] = ((command shr 8) and 0xFF).toByte()
        out[3] = (command and 0xFF).toByte()
        payload.copyInto(out, destinationOffset = COMMAND_HEADER_BYTES)
        return out
    }

    fun decodeGattPayload(raw: ByteArray, defaultVersion: Int = 4): Frame? {
        if (raw.size < COMMAND_HEADER_BYTES) return null
        val vendor = ((raw[0].toInt() and 0xFF) shl 8) or (raw[1].toInt() and 0xFF)
        val command = ((raw[2].toInt() and 0xFF) shl 8) or (raw[3].toInt() and 0xFF)
        val payload = raw.copyOfRange(COMMAND_HEADER_BYTES, raw.size)
        return Frame(defaultVersion, 0, vendor, command, payload, raw.copyOf())
    }

    // ---- High-level Command Builders ----

    fun buildHandshake(): ByteArray =
        encodeFrame(version = 4, vendor = VENDOR_GAIA, command = CMD_HANDSHAKE)

    fun buildRegisterChain(): List<ByteArray> =
        REGISTER_NOTIFY_CHAIN.map { cmd ->
            encodeFrame(version = 4, vendor = VENDOR_VIVO, command = cmd)
        }

    /** Battery query is ALWAYS GAIA v4 across all vivo TWS generations. */
    fun buildQueryBattery(): ByteArray =
        encodeFrame(version = 4, vendor = VENDOR_VIVO, command = CMD_QUERY_BATTERY)

    fun buildQueryNoiseMode(profile: VivoWireProfile): ByteArray =
        encodeFrame(
            version = profile.gaiaVersion,
            vendor = VENDOR_VIVO,
            command = CMD_QUERY_NOISE_MODE,
            payload = profile.noiseQueryPayload
        )

    fun buildSetNoiseMode(
        mode: NoiseMode,
        profile: VivoWireProfile,
        ancDepth: VivoAncDepth = VivoAncDepth.DEEP,
        transparencyMode: VivoTransparencyMode = VivoTransparencyMode.STANDARD
    ): ByteArray {
        val modeByte: Byte = when (mode) {
            NoiseMode.ANC -> 0x00
            NoiseMode.OFF -> 0x01
            NoiseMode.TRANSPARENCY -> 0x02
        }
        val payload = if (profile == VivoWireProfile.TWS_3_PRO_V3) {
            // Verified directly from com.vivo.vivotws: [noiseMode, reduceNoiseModel, transparentConfig]
            byteArrayOf(modeByte, ancDepth.wireByte, transparencyMode.wireByte)
        } else {
            ByteArray(1 + profile.defaultReduceSuffix.size).apply {
                this[0] = modeByte
                profile.defaultReduceSuffix.copyInto(this, destinationOffset = 1)
            }
        }
        return encodeFrame(
            version = profile.gaiaVersion,
            vendor = VENDOR_VIVO,
            command = CMD_SET_NOISE_MODE,
            payload = payload
        )
    }

    fun buildQueryFirmware(profile: VivoWireProfile): ByteArray =
        encodeFrame(version = profile.gaiaVersion, vendor = VENDOR_VIVO, command = CMD_QUERY_FIRMWARE)

    fun buildQueryModel(profile: VivoWireProfile): ByteArray =
        encodeFrame(version = profile.gaiaVersion, vendor = VENDOR_VIVO, command = CMD_QUERY_MODEL)

    fun buildQueryWearing(profile: VivoWireProfile): ByteArray =
        encodeFrame(version = profile.gaiaVersion, vendor = VENDOR_VIVO, command = CMD_QUERY_WEARING)

    fun buildQuerySpatialAudio(profile: VivoWireProfile): ByteArray =
        encodeFrame(version = profile.gaiaVersion, vendor = VENDOR_VIVO, command = CMD_QUERY_SPATIAL_AUDIO)

    fun buildSetSpatialAudio(enabled: Boolean, profile: VivoWireProfile): ByteArray =
        encodeFrame(
            version = profile.gaiaVersion,
            vendor = VENDOR_VIVO,
            command = CMD_SET_SPATIAL_AUDIO,
            payload = byteArrayOf(if (enabled) 0x01 else 0x00)
        )

    fun buildQueryLowLatency(profile: VivoWireProfile): ByteArray =
        encodeFrame(version = profile.gaiaVersion, vendor = VENDOR_VIVO, command = CMD_QUERY_LOW_LATENCY)

    fun buildSetLowLatency(enabled: Boolean, profile: VivoWireProfile): ByteArray =
        encodeFrame(
            version = profile.gaiaVersion,
            vendor = VENDOR_VIVO,
            command = CMD_SET_LOW_LATENCY,
            payload = byteArrayOf(if (enabled) 0x01 else 0x00)
        )

    fun buildSetDeepX(mode: VivoDeepXMode, profile: VivoWireProfile): ByteArray =
        encodeFrame(
            version = profile.gaiaVersion,
            vendor = VENDOR_VIVO,
            command = CMD_SET_EQ,
            payload = byteArrayOf(mode.code)
        )

    fun buildFindEarbuds(ringing: Boolean, profile: VivoWireProfile): ByteArray =
        encodeFrame(
            version = profile.gaiaVersion,
            vendor = VENDOR_VIVO,
            command = CMD_FIND_EARBUDS,
            payload = byteArrayOf(if (ringing) 0x01 else 0x00)
        )

    fun buildQueryDoubleTap(profile: VivoWireProfile): ByteArray =
        encodeFrame(version = profile.gaiaVersion, vendor = VENDOR_VIVO, command = CMD_QUERY_DOUBLE_TAP)

    fun buildSetDoubleTap(isLeft: Boolean, action: VivoTapAction, profile: VivoWireProfile): ByteArray =
        encodeFrame(
            version = profile.gaiaVersion,
            vendor = VENDOR_VIVO,
            command = CMD_SET_DOUBLE_TAP,
            payload = byteArrayOf(if (isLeft) action.leftCode else action.rightCode)
        )

    fun buildQueryTouchButton(profile: VivoWireProfile): ByteArray =
        encodeFrame(version = profile.gaiaVersion, vendor = VENDOR_VIVO, command = CMD_QUERY_TOUCH_BUTTON)

    fun buildSetTouchButton(action: VivoLongPressAction, profile: VivoWireProfile): ByteArray =
        encodeFrame(
            version = profile.gaiaVersion,
            vendor = VENDOR_VIVO,
            command = CMD_SET_TOUCH_BUTTON,
            payload = byteArrayOf(TOUCH_BUTTON_SUBCMD, action.code)
        )

    fun buildQueryMultiConnect(profile: VivoWireProfile): ByteArray =
        encodeFrame(version = profile.gaiaVersion, vendor = VENDOR_VIVO, command = CMD_QUERY_MULTI_CONNECT)

    // ---- Parsers ----

    /** 0x8207 payload: [00] [left%] [right%] [case%] [chargeBitmask] */
    fun parseBatteryReport(payload: ByteArray): ParsedBattery? {
        if (payload.size < 5) return null
        val leftRaw = payload[1].toInt() and 0xFF
        val rightRaw = payload[2].toInt() and 0xFF
        val caseRaw = payload[3].toInt() and 0xFF
        val chargeMask = payload[4].toInt() and 0xFF
        return ParsedBattery(
            leftPercent = leftRaw.takeIf { it in 0..100 },
            rightPercent = rightRaw.takeIf { it in 0..100 },
            casePercent = caseRaw.takeIf { it in 0..100 },
            leftCharging = (chargeMask and 0x01) != 0,
            rightCharging = (chargeMask and 0x02) != 0,
            caseCharging = (chargeMask and 0x04) != 0
        )
    }

    /** 0x8130 / 0x8230 payload: [status=00] [noiseMode] [reduceNoiseModel?] [transparentConfig?] */
    fun parseNoiseReport(command: Int, payload: ByteArray): ParsedNoise? {
        if (payload.size < 2) return null
        val status = payload[0].toInt() and 0xFF
        val modeByte = payload[1].toInt() and 0xFF
        val mode = when (modeByte) {
            0x00 -> NoiseMode.ANC
            0x01 -> NoiseMode.OFF
            0x02 -> NoiseMode.TRANSPARENCY
            else -> return null
        }
        return ParsedNoise(
            mode = mode,
            reduceByte = payload.getOrNull(2),
            transparentByte = payload.getOrNull(3),
            acknowledged = (command == CMD_ACK_NOISE_MODE || status == 0x00)
        )
    }

    /** 0x821C / 0x821B ASCII payload: [status=00] [ascii bytes...] */
    fun parseAsciiReport(payload: ByteArray): String? {
        if (payload.size <= 1) return null
        val text = payload.copyOfRange(1, payload.size)
            .takeWhile { it != 0.toByte() }
            .toByteArray()
            .toString(Charsets.UTF_8)
            .trim()
        return text.ifEmpty { null }
    }

    /** 0x8202 payload: [status=00] [leftCode] [rightCode] */
    fun parseDoubleTapReport(payload: ByteArray): Pair<VivoTapAction, VivoTapAction>? {
        if (payload.size < 3 || payload[0] != 0x00.toByte()) return null
        return VivoTapAction.fromLeftCode(payload[1]) to VivoTapAction.fromRightCode(payload[2])
    }

    /** 0x8150 / 0x8250 payload: [status=00] [subcmd=03] [funcCode] */
    fun parseTouchButtonReport(payload: ByteArray): VivoLongPressAction? {
        if (payload.size < 3 || payload[0] != 0x00.toByte() || payload[1] != TOUCH_BUTTON_SUBCMD) return null
        return VivoLongPressAction.fromCode(payload[2])
    }

    /**
     * 0x8249 payload: [status=00] [count] followed by count records of:
     *   [MAC:6] [meta:3] [devStatus:1] [nameLen:1] [UTF-8 name (may include trailing NUL)]
     */
    fun parseMultiConnectReport(payload: ByteArray): List<VivoDualDevice>? {
        if (payload.size < 2 || payload[0] != 0x00.toByte()) return null
        val count = payload[1].toInt() and 0xFF
        var offset = 2
        val result = mutableListOf<VivoDualDevice>()
        repeat(count) {
            if (offset + 11 > payload.size) return null
            val mac = (offset until offset + 6).joinToString(":") { "%02X".format(payload[it].toInt() and 0xFF) }
            val devStatus = payload[offset + 9].toInt() and 0xFF
            val nameLen = payload[offset + 10].toInt() and 0xFF
            if (offset + 11 + nameLen > payload.size) return null
            val rawName = payload.copyOfRange(offset + 11, offset + 11 + nameLen)
                .takeWhile { it != 0.toByte() }
                .toByteArray()
                .toString(Charsets.UTF_8)
                .trim()
            result.add(VivoDualDevice(macAddress = mac, name = rawName.ifEmpty { mac }, status = devStatus))
            offset += 11 + nameLen
        }
        return result
    }

    /** BLE Manufacturer Specific Data parser (0x0837 / 0x8486) for AirPods-style open-case popup. */
    fun parseFastPairManufacturerData(bytes: ByteArray): FastPairIdentity? {
        if (bytes.size < 4) return null
        val uuid = (bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8)
        if (uuid != FASTPAIR_UUID_NEW && uuid != FASTPAIR_UUID_LEGACY) return null
        val bleType = bytes[2].toInt() and 0xFF
        if (bleType != 0x08) return null
        val version = bytes[3].toInt() and 0xFF
        if (version != 0x01 && version != 0x02) return null

        val modelId: Int? = if (bytes.size > 15) {
            val marker = bytes[15].toInt() and 0xFF
            if (version == 0x02 && marker == 0xFF && bytes.size > 19) {
                (bytes[18].toInt() and 0xFF) or ((bytes[19].toInt() and 0xFF) shl 8)
            } else {
                marker
            }
        } else null

        val mac: String? = if (bytes.size >= 10) {
            (4 until 10).joinToString(":") { "%02X".format(bytes[it].toInt() and 0xFF) }
        } else null

        return FastPairIdentity(uuid, bleType, version, modelId, mac)
    }

    /** Streaming Compact GAIA decoder handling sticky packets, fragmentation, noise & optional XOR. */
    class StreamDecoder {
        private var buffer = ByteArray(256)
        private var size = 0

        fun offer(chunk: ByteArray): List<Frame> {
            append(chunk)
            val frames = mutableListOf<Frame>()
            while (true) {
                discardUntilPreamble()
                if (size < 4) return frames

                val flags = buffer[2].toInt() and 0xFF
                val extended = (flags and FLAG_LENGTH_EXTENSION) != 0
                val headerSize = if (extended) 5 else 4
                if (size < headerSize) return frames

                val payloadLen = if (extended) {
                    ((buffer[3].toInt() and 0xFF) shl 8) or (buffer[4].toInt() and 0xFF)
                } else {
                    buffer[3].toInt() and 0xFF
                }
                val checksumBytes = if ((flags and FLAG_CHECKSUM) != 0) 1 else 0
                val totalLen = headerSize + COMMAND_HEADER_BYTES + payloadLen + checksumBytes

                if (totalLen > MAX_FRAME_BYTES) {
                    discard(1)
                    continue
                }
                if (size < totalLen) return frames

                val raw = take(totalLen)
                if (checksumBytes == 1 && xorChecksum(raw, raw.size - 1) != (raw.last().toInt() and 0xFF)) {
                    continue
                }
                val vendor = ((raw[headerSize].toInt() and 0xFF) shl 8) or (raw[headerSize + 1].toInt() and 0xFF)
                val command = ((raw[headerSize + 2].toInt() and 0xFF) shl 8) or (raw[headerSize + 3].toInt() and 0xFF)
                val payloadStart = headerSize + COMMAND_HEADER_BYTES
                val payload = raw.copyOfRange(payloadStart, payloadStart + payloadLen)
                frames.add(
                    Frame(
                        version = raw[1].toInt() and 0xFF,
                        flags = flags,
                        vendor = vendor,
                        command = command,
                        payload = payload,
                        raw = raw
                    )
                )
            }
        }

        fun reset() {
            size = 0
        }

        private fun append(chunk: ByteArray) {
            if (chunk.isEmpty()) return
            if (size + chunk.size > buffer.size) {
                var newCap = buffer.size * 2
                while (newCap < size + chunk.size) newCap *= 2
                buffer = buffer.copyOf(newCap)
            }
            chunk.copyInto(buffer, destinationOffset = size)
            size += chunk.size
        }

        private fun discardUntilPreamble() {
            var idx = 0
            while (idx < size && (buffer[idx].toInt() and 0xFF) != PREAMBLE) {
                idx++
            }
            if (idx > 0) discard(idx)
        }

        private fun discard(count: Int) {
            val n = count.coerceAtMost(size)
            val remaining = size - n
            if (remaining > 0) {
                buffer.copyInto(buffer, destinationOffset = 0, startIndex = n, endIndex = size)
            }
            size = remaining
        }

        private fun take(count: Int): ByteArray {
            val out = buffer.copyOfRange(0, count)
            discard(count)
            return out
        }
    }
}
