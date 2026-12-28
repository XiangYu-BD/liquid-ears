package com.liquidears.app

import com.liquidears.app.core.bluetooth.BleProximityScanner
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.VivoAncDepth
import com.liquidears.app.core.model.VivoLongPressAction
import com.liquidears.app.core.model.VivoTapAction
import com.liquidears.app.core.model.VivoTransparencyMode
import com.liquidears.app.core.model.VivoWireProfile
import com.liquidears.app.core.model.parseHexBytes
import com.liquidears.app.core.model.toHexString
import com.liquidears.app.drivers.vivo.VivoGaiaProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VivoGaiaProtocolTest {

    @Test
    fun handshakeAndBatteryAlwaysUseGaiaV4() {
        val handshake = VivoGaiaProtocol.buildHandshake()
        assertEquals("FF 04 00 00 00 0A 03 00", handshake.toHexString())

        val batteryQuery = VivoGaiaProtocol.buildQueryBattery()
        assertEquals("FF 04 00 00 00 1B 02 07", batteryQuery.toHexString())
    }

    @Test
    fun noiseModeFramesMatchVerifiedProfiles() {
        val tws3Deep = VivoGaiaProtocol.buildSetNoiseMode(
            mode = NoiseMode.ANC,
            profile = VivoWireProfile.TWS_3_PRO_V3,
            ancDepth = VivoAncDepth.DEEP,
            transparencyMode = VivoTransparencyMode.STANDARD
        )
        assertEquals("FF 03 00 03 00 1B 01 30 00 02 01", tws3Deep.toHexString())

        val tws3VocalTrans = VivoGaiaProtocol.buildSetNoiseMode(
            mode = NoiseMode.TRANSPARENCY,
            profile = VivoWireProfile.TWS_3_PRO_V3,
            ancDepth = VivoAncDepth.DEEP,
            transparencyMode = VivoTransparencyMode.VOCAL_ENHANCE
        )
        assertEquals("FF 03 00 03 00 1B 01 30 02 02 02", tws3VocalTrans.toHexString())

        val air3Transparency = VivoGaiaProtocol.buildSetNoiseMode(
            mode = NoiseMode.TRANSPARENCY,
            profile = VivoWireProfile.AIR3_PRO_V3
        )
        assertEquals("FF 03 00 03 00 1B 01 30 02 04 00", air3Transparency.toHexString())

        val familyV4Off = VivoGaiaProtocol.buildSetNoiseMode(
            mode = NoiseMode.OFF,
            profile = VivoWireProfile.FAMILY_V4
        )
        assertEquals("FF 04 00 03 00 1B 01 30 01 03 01", familyV4Off.toHexString())
    }

    @Test
    fun streamDecoderHandlesNoiseFragmentationStickyPacketsAndChecksum() {
        val f1 = VivoGaiaProtocol.buildHandshake()
        val f2 = VivoGaiaProtocol.encodeFrame(
            version = 4,
            vendor = VivoGaiaProtocol.VENDOR_VIVO,
            command = VivoGaiaProtocol.CMD_REPORT_BATTERY,
            payload = byteArrayOf(0x00, 88, 86, 64, 0x04),
            flags = VivoGaiaProtocol.FLAG_CHECKSUM
        )

        val stream = byteArrayOf(0x12, 0x34) + f1 + f2
        val decoder = VivoGaiaProtocol.StreamDecoder()

        val firstChunk = decoder.offer(stream.copyOfRange(0, 6))
        assertTrue(firstChunk.isEmpty())

        val decoded = decoder.offer(stream.copyOfRange(6, stream.size))
        assertEquals(2, decoded.size)
        assertEquals(VivoGaiaProtocol.CMD_HANDSHAKE, decoded[0].command)
        assertEquals(VivoGaiaProtocol.CMD_REPORT_BATTERY, decoded[1].command)

        val parsedBattery = VivoGaiaProtocol.parseBatteryReport(decoded[1].payload)
        assertNotNull(parsedBattery)
        assertEquals(88, parsedBattery!!.leftPercent)
        assertEquals(86, parsedBattery.rightPercent)
        assertEquals(64, parsedBattery.casePercent)
        assertFalse(parsedBattery.leftCharging)
        assertFalse(parsedBattery.rightCharging)
        assertTrue(parsedBattery.caseCharging)
    }

    @Test
    fun batteryParserTreatsOxFFAsUnavailable() {
        val parsed = VivoGaiaProtocol.parseBatteryReport(
            byteArrayOf(0x00, 95, 0xFF.toByte(), 70, 0x01)
        )
        assertNotNull(parsed)
        assertEquals(95, parsed!!.leftPercent)
        assertNull(parsed.rightPercent)
        assertEquals(70, parsed.casePercent)
        assertTrue(parsed.leftCharging)
    }

    @Test
    fun fastPairManufacturerDataParsesUuidAndMac() {
        val sample = byteArrayOf(
            0x37, 0x08, 0x08, 0x01,
            0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0x11, 0x22, 0x33
        )
        val identity = VivoGaiaProtocol.parseFastPairManufacturerData(sample)
        assertNotNull(identity)
        assertEquals(VivoGaiaProtocol.FASTPAIR_UUID_NEW, identity!!.uuid)
        assertEquals(1, identity.protocolVersion)
        assertEquals("AA:BB:CC:11:22:33", identity.macAddress)

        // Android ScanRecord.getManufacturerSpecificData(0x0837) strips the 2-byte company ID
        val stripped = byteArrayOf(0x08, 0x01, 0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0x11, 0x22, 0x44)
        val matched = BleProximityScanner.matchVivoFastPair(stripped, VivoGaiaProtocol.FASTPAIR_UUID_NEW)
        assertNotNull(matched)
        assertEquals("AA:BB:CC:11:22:44", matched!!.macAddress)

        // Android 16/17 (SDK > 35) raw ScanRecord TLV extraction (mirrors official vivo APK H0.a.b)
        val rawAdv = byteArrayOf(
            0x02, 0x01, 0x06, // Flags AD block
            0x0B, 0xFF.toByte(), 0x37, 0x08, 0x08, 0x01,
            0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0x11, 0x22, 0x44,
            0x00
        )
        val extracted = BleProximityScanner.extractManufacturerDataFromRaw(rawAdv, VivoGaiaProtocol.FASTPAIR_UUID_NEW)
        assertNotNull(extracted)
        val fromRaw = BleProximityScanner.matchVivoFastPair(extracted, VivoGaiaProtocol.FASTPAIR_UUID_NEW)
        assertNotNull(fromRaw)
        assertEquals("AA:BB:CC:11:22:44", fromRaw!!.macAddress)
    }

    @Test
    fun parsesRealCapturedVivoTws3ProDualDeviceFrameAndTouchGestures() {
        // Sanitized vivo TWS 3 Pro 0x8249 multi-connect frame (UTF-8 + ASCII device names)
        val rawHex = "FF 03 00 32 00 1B 82 49 00 02 AA BB CC 11 22 33 5A 42 0C 01 0F E6 88 91 E7 9A 84 50 68 6F 6E 65 20 31 34 00 AA BB CC 44 55 66 28 01 0C 00 0B 44 45 4D 4F 2D 50 43 2D 30 31 00"
        val decoder = VivoGaiaProtocol.StreamDecoder()
        val frames = decoder.offer(rawHex.parseHexBytes()!!)
        assertEquals(1, frames.size)
        assertEquals(VivoGaiaProtocol.CMD_REPORT_MULTI_CONNECT, frames[0].command)

        val devices = VivoGaiaProtocol.parseMultiConnectReport(frames[0].payload)
        assertNotNull(devices)
        assertEquals(2, devices!!.size)
        assertEquals("我的Phone 14", devices[0].name)
        assertEquals("AA:BB:CC:11:22:33", devices[0].macAddress)
        assertTrue(devices[0].isConnected)
        assertEquals("DEMO-PC-01", devices[1].name)
        assertFalse(devices[1].isConnected)

        // Double tap & long press commands
        assertEquals(
            "FF 03 00 01 00 1B 01 02 13",
            VivoGaiaProtocol.buildSetDoubleTap(false, VivoTapAction.NEXT_TRACK, VivoWireProfile.TWS_3_PRO_V3).toHexString()
        )
        val parsedTap = VivoGaiaProtocol.parseDoubleTapReport(byteArrayOf(0x00, 0x01, 0x13))
        assertNotNull(parsedTap)
        assertEquals(VivoTapAction.PLAY_PAUSE, parsedTap!!.first)
        assertEquals(VivoTapAction.NEXT_TRACK, parsedTap.second)

        assertEquals(
            "FF 03 00 02 00 1B 01 50 03 02",
            VivoGaiaProtocol.buildSetTouchButton(VivoLongPressAction.NOISE_CONTROL, VivoWireProfile.TWS_3_PRO_V3).toHexString()
        )
        assertEquals(
            VivoLongPressAction.NOISE_CONTROL,
            VivoGaiaProtocol.parseTouchButtonReport(byteArrayOf(0x00, 0x03, 0x02))
        )
    }

    @Test
    fun proximityAlertSuppressesClosedLidBondedAndBusyOrRecentDisconnect() {
        val now = 10_000_000L
        // Bonded vivo closed-lid beacon must NEVER trigger BLE proximity popup
        assertTrue(
            BleProximityScanner.shouldSuppressProximityAlert(
                isBonded = true,
                isAnyEarbudConnected = false,
                isTargetConnected = false,
                wasRecentlyDisconnected = false,
                nowMs = now,
                lastAlertMs = 0L
            )
        )
        // Wearing another earbud (e.g. Sony XM3) must suppress proximity popup
        assertTrue(
            BleProximityScanner.shouldSuppressProximityAlert(
                isBonded = false,
                isAnyEarbudConnected = true,
                isTargetConnected = false,
                wasRecentlyDisconnected = false,
                nowMs = now,
                lastAlertMs = 0L
            )
        )
        // Just disconnected (closing lid) must suppress proximity popup
        assertTrue(
            BleProximityScanner.shouldSuppressProximityAlert(
                isBonded = false,
                isAnyEarbudConnected = false,
                isTargetConnected = false,
                wasRecentlyDisconnected = true,
                nowMs = now,
                lastAlertMs = 0L
            )
        )
        // Unpaired brand-new earbud while idle and outside cooldown is allowed
        assertFalse(
            BleProximityScanner.shouldSuppressProximityAlert(
                isBonded = false,
                isAnyEarbudConnected = false,
                isTargetConnected = false,
                wasRecentlyDisconnected = false,
                nowMs = now,
                lastAlertMs = 0L
            )
        )
        // Repeated alert inside 10-minute cooldown is suppressed
        assertTrue(
            BleProximityScanner.shouldSuppressProximityAlert(
                isBonded = false,
                isAnyEarbudConnected = false,
                isTargetConnected = false,
                wasRecentlyDisconnected = false,
                nowMs = now,
                lastAlertMs = now - 60_000L
            )
        )
    }
}
