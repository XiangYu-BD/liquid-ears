package com.liquidears.app

import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.SonyAutoPowerOff
import com.liquidears.app.core.model.SonyEqPreset
import com.liquidears.app.core.model.SonyLinkPriority
import com.liquidears.app.core.model.SonyTouchPreset
import com.liquidears.app.core.model.toHexString
import com.liquidears.app.drivers.sony.SonyMdrV1Protocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SonyMdrV1ProtocolTest {

    @Test
    fun escapeAndUnescapeRoundTripSpecialMarkers() {
        val raw = byteArrayOf(0x01, 0x3C, 0x3D, 0x3E, 0x7F)
        val escaped = SonyMdrV1Protocol.escapeSpecials(raw)
        assertEquals("01 3D 2C 3D 2D 3D 2E 7F", escaped.toHexString())

        val restored = SonyMdrV1Protocol.unescapeSpecials(escaped)
        assertNotNull(restored)
        assertArrayEquals(raw, restored)
    }

    @Test
    fun packetFramingAckAndStreamDecodingWorkCorrectly() {
        val payload = SonyMdrV1Protocol.payloadSetDseeHx(enabled = false)
        assertEquals("E8 02 00 00", payload.toHexString())

        val framed = SonyMdrV1Protocol.encodePacket(
            dataType = SonyMdrV1Protocol.DATA_TYPE_MDR,
            seqNumber = 0,
            payload = payload
        )
        val ack = SonyMdrV1Protocol.encodeAck(inboundSeqNumber = 0)

        val decoder = SonyMdrV1Protocol.StreamDecoder()
        val packets = decoder.offer(framed + ack)
        assertEquals(2, packets.size)

        assertEquals(SonyMdrV1Protocol.DATA_TYPE_MDR, packets[0].dataType)
        assertEquals(0, packets[0].seqNumber)
        assertArrayEquals(payload, packets[0].payload)

        assertEquals(SonyMdrV1Protocol.DATA_TYPE_ACK, packets[1].dataType)
        assertEquals(1, packets[1].seqNumber)
        assertEquals(0, packets[1].payload.size)
    }

    @Test
    fun ncAsmEncodesAndParsesAllXm3Modes() {
        // Ambient level 12 -> 68 02 11 02 00 01 00 0C
        val amb = SonyMdrV1Protocol.payloadSetNcAsm(
            mode = NoiseMode.TRANSPARENCY,
            windReduction = false,
            ambientLevel = 12,
            focusOnVoice = false
        )
        assertEquals("68 02 11 02 00 01 00 0C", amb.toHexString())

        // Verified hardware response shape: 69 02 01 02 00 01 00 0C
        val parsedAmb = SonyMdrV1Protocol.parseNcAsm(
            byteArrayOf(0x69, 0x02, 0x01, 0x02, 0x00, 0x01, 0x00, 0x0C)
        )
        assertNotNull(parsedAmb)
        assertEquals(NoiseMode.TRANSPARENCY, parsedAmb!!.mode)
        assertEquals(12, parsedAmb.ambientLevel)
        assertFalse(parsedAmb.focusOnVoice)

        // Full dual-sensor ANC
        val anc = SonyMdrV1Protocol.payloadSetNcAsm(mode = NoiseMode.ANC, windReduction = false)
        assertEquals("68 02 11 02 02 01 00 00", anc.toHexString())

        val parsedAnc = SonyMdrV1Protocol.parseNcAsm(
            byteArrayOf(0x67, 0x02, 0x01, 0x02, 0x02, 0x01, 0x00, 0x00)
        )
        assertEquals(NoiseMode.ANC, parsedAnc!!.mode)
        assertFalse(parsedAnc.windReduction)

        // Off
        val off = SonyMdrV1Protocol.payloadSetNcAsm(mode = NoiseMode.OFF)
        assertEquals("68 02 00 02 00 01 00 FF", off.toHexString())
    }

    @Test
    fun parsesWf1000Xm3LeftRightAndCradleBattery() {
        val lr = SonyMdrV1Protocol.parseBattery(byteArrayOf(0x11, 0x01, 65, 0x00, 60, 0x01))
        assertTrue(lr is SonyMdrV1Protocol.ParsedBattery.LeftRight)
        lr as SonyMdrV1Protocol.ParsedBattery.LeftRight
        assertEquals(65, lr.leftLevel)
        assertFalse(lr.leftCharging)
        assertEquals(60, lr.rightLevel)
        assertTrue(lr.rightCharging)

        val cradle = SonyMdrV1Protocol.parseBattery(byteArrayOf(0x13, 0x02, 80, 0x01))
        assertTrue(cradle is SonyMdrV1Protocol.ParsedBattery.Cradle)
        cradle as SonyMdrV1Protocol.ParsedBattery.Cradle
        assertEquals(80, cradle.level)
        assertTrue(cradle.charging)
    }

    @Test
    fun buildsEqLinkAndAutoPowerOffPayloads() {
        assertEquals(
            "58 01 16 00",
            SonyMdrV1Protocol.payloadSetEqPreset(SonyEqPreset.BASS_BOOST).toHexString()
        )
        assertEquals(
            "E8 01 00 01",
            SonyMdrV1Protocol.payloadSetLinkPriority(SonyLinkPriority.STABLE_CONNECTION).toHexString()
        )
        assertEquals(
            "F8 04 01 11 00",
            SonyMdrV1Protocol.payloadSetAutoPowerOff(SonyAutoPowerOff.DISABLED).toHexString()
        )
    }

    @Test
    fun encodesAndParsesXm3AssignableTouchSensorsAndWearingPause() {
        assertEquals("F0 06", SonyMdrV1Protocol.payloadGetAssignableCapability().toHexString())
        assertEquals("F6 06", SonyMdrV1Protocol.payloadGetAssignableSettings().toHexString())
        assertEquals(
            "F8 06 02 10 20",
            SonyMdrV1Protocol.payloadSetAssignableSettings(
                left = SonyTouchPreset.VOLUME,
                right = SonyTouchPreset.PLAYBACK
            ).toHexString()
        )
        val parsed = SonyMdrV1Protocol.parseAssignableSettings(
            byteArrayOf(0xF7.toByte(), 0x06, 0x02, 0x00, 0x10)
        )
        assertNotNull(parsed)
        assertEquals(SonyTouchPreset.AMBIENT_SOUND, parsed!!.first)
        assertEquals(SonyTouchPreset.VOLUME, parsed.second)

        assertEquals("F8 03 00 01", SonyMdrV1Protocol.payloadSetPauseWhenTakenOff(true).toHexString())
        assertEquals(
            true,
            SonyMdrV1Protocol.parsePauseWhenTakenOff(byteArrayOf(0xF7.toByte(), 0x03, 0x00, 0x01))
        )
    }
}
