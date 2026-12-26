package com.liquidears.app

import com.liquidears.app.core.audio.GlobalEqMath
import com.liquidears.app.core.audio.GlobalEqPreset
import com.liquidears.app.core.bluetooth.BatteryHealthStore
import com.liquidears.app.core.bluetooth.BatteryHealthTracker
import com.liquidears.app.core.bluetooth.PersistedEarHealth
import com.liquidears.app.core.model.BatteryComponent
import com.liquidears.app.core.model.BatteryTopology
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.NoiseMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalEqAndHealthTest {

    @Test
    fun allPresetsHave10ValidBandsAndSafePreAmp() {
        for (preset in GlobalEqPreset.entries) {
            assertEquals("Preset ${preset.id} must have 10 bands", 10, preset.bandsDb.size)
            val preAmp = GlobalEqMath.computeAutoPreAmpDb(preset.bandsDb, autoPreAmp = true)
            assertTrue("Pre-amp must be <= 0 dB", preAmp <= 0f)
            val maxPeak = preset.bandsDb.maxOrNull() ?: 0f
            if (maxPeak > 0f) {
                assertEquals(-maxPeak, preAmp, 0.01f)
            } else {
                assertEquals(0f, preAmp, 0.01f)
            }
        }
    }

    @Test
    fun bandClampingQuantizationAndRoundTrip() {
        assertEquals(6.0f, GlobalEqMath.clampGain(12.3f), 0.001f)
        assertEquals(-6.0f, GlobalEqMath.clampGain(-9.8f), 0.001f)
        assertEquals(1.5f, GlobalEqMath.clampGain(1.42f), 0.001f)

        val serialized = GlobalEqMath.serializeBands(GlobalEqPreset.HARMAN.bandsDb)
        val restored = GlobalEqMath.deserializeBands(serialized)
        assertNotNull(restored)
        assertEquals(GlobalEqPreset.HARMAN.bandsDb, restored)
    }

    @Test
    fun batteryHealthTrackerEstimatesDrainAndFlagsAsymmetry() {
        val tracker = BatteryHealthTracker()
        val t0 = 1_000_000L
        val s0 = tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                left = BatteryComponent(level = 90, charging = false, stale = false),
                right = BatteryComponent(level = 90, charging = false, stale = false)
            ),
            nowMs = t0
        )
        assertNull("Should not fake health before real discharge", s0.estimatedHealthPercent)

        // 30 minutes later: Left dropped 25% (50%/h -> 2.0h full -> ~33% of 6h rated), Right dropped 10% (20%/h)
        val s1 = tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                left = BatteryComponent(level = 65, charging = false, stale = false),
                right = BatteryComponent(level = 80, charging = false, stale = false)
            ),
            nowMs = t0 + 30 * 60_000L
        )
        assertNotNull(s1.estimatedHealthPercent)
        assertEquals(33, s1.estimatedHealthPercent)
        assertTrue("Should flag severe L/R drain asymmetry", s1.asymmetricWarning)
        assertEquals(2.0f, s1.estimatedFullHours!!, 0.05f)

        // When charging starts, anchor resets safely
        val s2 = tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                left = BatteryComponent(level = 70, charging = true, stale = false),
                right = BatteryComponent(level = 85, charging = true, stale = false)
            ),
            nowMs = t0 + 40 * 60_000L
        )
        assertFalse(s2.asymmetricWarning)
        assertNull(s2.estimatedHealthPercent)
    }

    @Test
    fun batteryHealthPersistsAcrossRestartsAndReportsPerEarMetrics() {
        val memoryStore = object : BatteryHealthStore {
            private val map = mutableMapOf<String, PersistedEarHealth>()
            override fun load(deviceKey: String): PersistedEarHealth = map[deviceKey] ?: PersistedEarHealth()
            override fun save(deviceKey: String, data: PersistedEarHealth) { map[deviceKey] = data }
            override fun clear(deviceKey: String) { map.remove(deviceKey) }
        }

        val t0 = 5_000_000L
        val tracker1 = BatteryHealthTracker(memoryStore)
        tracker1.recordSample(
            deviceKey = "bt-xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                left = BatteryComponent(100, charging = false, stale = false),
                right = BatteryComponent(100, charging = false, stale = false)
            ),
            nowMs = t0
        )
        // After 20 min: Left drops 10% (30%/h -> 3.33h -> ~56%), Right drops 20% (60%/h -> 1.67h -> ~28%)
        val live = tracker1.recordSample(
            deviceKey = "bt-xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                left = BatteryComponent(90, charging = false, stale = false),
                right = BatteryComponent(80, charging = false, stale = false)
            ),
            nowMs = t0 + 20 * 60_000L
        )
        assertEquals(56, live.leftHealthPercent)
        assertEquals(28, live.rightHealthPercent)
        assertEquals(28, live.estimatedHealthPercent)
        assertTrue(live.asymmetricWarning)
        assertEquals("右耳", live.fasterDrainEarLabel)

        // Simulate app restart -> new tracker reads persisted history immediately
        val tracker2 = BatteryHealthTracker(memoryStore)
        val restored = tracker2.peekEstimate("bt-xm3", EarbudBrand.SONY, NoiseMode.ANC)
        assertTrue(restored.isFromHistory)
        assertEquals(56, restored.leftHealthPercent)
        assertEquals(28, restored.rightHealthPercent)
        assertEquals("右耳", restored.fasterDrainEarLabel)
        assertEquals(20, restored.totalMeasuredMinutes)

        // Reset clears history cleanly
        tracker2.resetHistory("bt-xm3")
        val cleared = tracker2.peekEstimate("bt-xm3", EarbudBrand.SONY, NoiseMode.ANC)
        assertNull(cleared.estimatedHealthPercent)
        assertEquals(0, cleared.totalMeasuredMinutes)
    }

    @Test
    fun briefRfcommReconnectPreservesAnchorWhileLongDisconnectResets() {
        val tracker = BatteryHealthTracker()
        val t0 = 10_000_000L

        // 16:03 -> R starts at 100%
        tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                right = BatteryComponent(100, charging = false, stale = false)
            ),
            nowMs = t0
        )

        // 16:31 (28 min later) -> brief 2-second RFCOMM reconnect when left bud joins (stale frame!)
        tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                right = BatteryComponent(100, charging = false, stale = true)
            ),
            nowMs = t0 + 28 * 60_000L
        )
        tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                left = BatteryComponent(100, charging = false, stale = false),
                right = BatteryComponent(100, charging = false, stale = false)
            ),
            nowMs = t0 + 28 * 60_000L + 2_000L
        )

        // 17:03 (60 min total from t0) -> R drops 100% -> 70% (true rate = 30%/h -> 3.33h -> 56% of 6h)
        val afterDrop = tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                left = BatteryComponent(100, charging = false, stale = false),
                right = BatteryComponent(70, charging = false, stale = false)
            ),
            nowMs = t0 + 60 * 60_000L
        )
        assertEquals(30.0f, afterDrop.rightDrainPctPerHour!!, 0.2f)
        assertEquals(56, afterDrop.rightHealthPercent)

        // Now simulate a 15-minute real disconnect (> 5 min grace) -> anchor must reset cleanly
        tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                right = BatteryComponent(70, charging = false, stale = true)
            ),
            nowMs = t0 + 61 * 60_000L
        )
        val afterLongOffline = tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(
                right = BatteryComponent(70, charging = false, stale = false)
            ),
            nowMs = t0 + 76 * 60_000L
        )
        assertNull("After >5 min offline disconnect, live rate anchor must reset", afterLongOffline.rightDrainPctPerHour)
    }

    @Test
    fun idleStandbyDoesNotInflateActivePlaybackEndurance() {
        val tracker = BatteryHealthTracker()
        val t0 = 20_000_000L

        // Start wearing at 100%
        tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(right = BatteryComponent(100, charging = false, stale = false)),
            nowMs = t0,
            isAudioActive = false
        )

        // 60 minutes of silent napping (audio inactive -> 0 active playback minutes accumulated)
        for (min in 1..60) {
            tracker.tickAudioActivity("xm3", isAudioActive = false, nowMs = t0 + min * 60_000L)
        }

        // Followed by 30 minutes of actual music playback -> drops 100% -> 70% (true rate = 60%/h -> 1.67h)
        for (min in 61..89) {
            tracker.tickAudioActivity("xm3", isAudioActive = true, nowMs = t0 + min * 60_000L)
        }
        val est = tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(right = BatteryComponent(70, charging = false, stale = false)),
            nowMs = t0 + 90 * 60_000L,
            isAudioActive = true
        )
        assertNotNull(est.rightDrainPctPerHour)
        assertEquals(60.0f, est.rightDrainPctPerHour!!, 1.0f)
        assertEquals(30, est.sampleDurationMinutes)
    }

    @Test
    fun sonyCoarseFirstStepMarkedPreliminaryUntilDeeperDrop() {
        val tracker = BatteryHealthTracker()
        val t0 = 30_000_000L

        tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(right = BatteryComponent(100, charging = false, stale = false)),
            nowMs = t0,
            isAudioActive = true
        )

        // First coarse bucket 100 -> 70 (30% drop) -> marked preliminary
        val firstStep = tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(right = BatteryComponent(70, charging = false, stale = false)),
            nowMs = t0 + 60 * 60_000L,
            isAudioActive = true
        )
        assertTrue("First 100->70 Sony step must be flagged preliminary", firstStep.isPreliminaryCoarseEstimate)
        assertTrue(firstStep.summaryText.contains("首段初估"))

        // Second coarse bucket 70 -> 50 (50% cumulative drop) -> converges and clears preliminary flag
        val secondStep = tracker.recordSample(
            deviceKey = "xm3",
            brand = EarbudBrand.SONY,
            noiseMode = NoiseMode.ANC,
            battery = BatteryTopology(right = BatteryComponent(50, charging = false, stale = false)),
            nowMs = t0 + 100 * 60_000L,
            isAudioActive = true
        )
        assertFalse("50% cumulative drop should clear preliminary flag", secondStep.isPreliminaryCoarseEstimate)
    }
}
