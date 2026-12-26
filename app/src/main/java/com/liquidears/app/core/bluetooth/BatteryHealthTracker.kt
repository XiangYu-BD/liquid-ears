package com.liquidears.app.core.bluetooth

import android.content.Context
import com.liquidears.app.core.model.BatteryHealthEstimate
import com.liquidears.app.core.model.BatteryTopology
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.NoiseMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PersistedEarHealth(
    val leftTotalDropPct: Float = 0f,
    val leftTotalHours: Float = 0f,
    val rightTotalDropPct: Float = 0f,
    val rightTotalHours: Float = 0f,
    val lastUpdatedMs: Long = 0L
) {
    val hasHistory: Boolean
        get() = (leftTotalDropPct >= 5f && leftTotalHours >= 0.05f) ||
            (rightTotalDropPct >= 5f && rightTotalHours >= 0.05f)
}

interface BatteryHealthStore {
    fun load(deviceKey: String): PersistedEarHealth
    fun save(deviceKey: String, data: PersistedEarHealth)
    fun clear(deviceKey: String)
}

class SharedPrefsBatteryHealthStore(context: Context) : BatteryHealthStore {
    private val prefs = context.getSharedPreferences("liquid_ears_battery_health", Context.MODE_PRIVATE)

    override fun load(deviceKey: String): PersistedEarHealth {
        val p = sanitize(deviceKey)
        return PersistedEarHealth(
            leftTotalDropPct = prefs.getFloat("${p}_l_drop", 0f),
            leftTotalHours = prefs.getFloat("${p}_l_hrs", 0f),
            rightTotalDropPct = prefs.getFloat("${p}_r_drop", 0f),
            rightTotalHours = prefs.getFloat("${p}_r_hrs", 0f),
            lastUpdatedMs = prefs.getLong("${p}_ts", 0L)
        )
    }

    override fun save(deviceKey: String, data: PersistedEarHealth) {
        val p = sanitize(deviceKey)
        prefs.edit()
            .putFloat("${p}_l_drop", data.leftTotalDropPct)
            .putFloat("${p}_l_hrs", data.leftTotalHours)
            .putFloat("${p}_r_drop", data.rightTotalDropPct)
            .putFloat("${p}_r_hrs", data.rightTotalHours)
            .putLong("${p}_ts", data.lastUpdatedMs)
            .apply()
    }

    override fun clear(deviceKey: String) {
        val p = sanitize(deviceKey)
        prefs.edit()
            .remove("${p}_l_drop")
            .remove("${p}_l_hrs")
            .remove("${p}_r_drop")
            .remove("${p}_r_hrs")
            .remove("${p}_ts")
            .apply()
    }

    private fun sanitize(key: String): String = key.replace(Regex("[^A-Za-z0-9_-]"), "_")
}

/**
 * Honest empirical battery health estimator based strictly on observed real-time discharge telemetry,
 * with independent Left/Right tracking and optional disk persistence so measurements survive app restarts.
 * Neither Sony MDR v1 nor vivo GAIA exposes cell cycle count, voltage, or health % directly.
 */
class BatteryHealthTracker(private val store: BatteryHealthStore? = null) {

    private data class EarTrack(
        val anchorMs: Long,
        val anchorLevel: Int,
        var lastSampleMs: Long = anchorMs,
        var activePlaybackMs: Long = 0L,
        var committedActiveMs: Long = 0L,
        var lastCommittedLevel: Int = anchorLevel,
        var lastCommittedWallMs: Long = anchorMs,
        var disconnectedAtMs: Long? = null
    )

    private data class DeviceSession(
        var leftTrack: EarTrack? = null,
        var rightTrack: EarTrack? = null,
        var history: PersistedEarHealth = PersistedEarHealth(),
        var historyLoaded: Boolean = false
    )

    private val sessions = mutableMapOf<String, DeviceSession>()

    @Synchronized
    fun peekEstimate(
        deviceKey: String,
        brand: EarbudBrand,
        noiseMode: NoiseMode
    ): BatteryHealthEstimate {
        val session = getOrLoadSession(deviceKey)
        if (!session.history.hasHistory) {
            return BatteryHealthEstimate()
        }
        val histL = historyRate(session.history.leftTotalDropPct, session.history.leftTotalHours)
        val histR = historyRate(session.history.rightTotalDropPct, session.history.rightTotalHours)
        val totalMins = (max(session.history.leftTotalHours, session.history.rightTotalHours) * 60f).roundToInt()
        val maxDrop = max(session.history.leftTotalDropPct, session.history.rightTotalDropPct)
        return computeEstimate(
            brand = brand,
            noiseMode = noiseMode,
            elapsedMinutes = 0,
            totalMeasuredMinutes = totalMins,
            leftDrainPctPerHour = histL,
            rightDrainPctPerHour = histR,
            isFromHistory = true,
            maxObservedDropPct = maxDrop
        )
    }

    @Synchronized
    fun resetHistory(deviceKey: String) {
        sessions.remove(deviceKey)
        store?.clear(deviceKey)
    }

    /**
     * Lightweight 1-minute audio-activity heartbeat so idle standby / napping periods with earbuds
     * connected do not inflate active playback endurance estimates.
     */
    @Synchronized
    fun tickAudioActivity(
        deviceKey: String,
        isAudioActive: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val session = sessions[deviceKey] ?: return
        listOfNotNull(session.leftTrack, session.rightTrack).forEach { track ->
            if (track.disconnectedAtMs == null) {
                val dt = (nowMs - track.lastSampleMs).coerceIn(0L, BRIEF_RECONNECT_GRACE_MS)
                if (isAudioActive && dt > 0L) {
                    track.activePlaybackMs += dt
                }
                track.lastSampleMs = nowMs
            }
        }
    }

    @Synchronized
    fun recordSample(
        deviceKey: String,
        brand: EarbudBrand,
        noiseMode: NoiseMode,
        battery: BatteryTopology,
        nowMs: Long = System.currentTimeMillis(),
        isAudioActive: Boolean = true
    ): BatteryHealthEstimate {
        val session = getOrLoadSession(deviceKey)

        val (liveLeftRate, leftDelta) = updateEarTrack(
            current = session.leftTrack,
            setTrack = { session.leftTrack = it },
            level = battery.left.takeIf { it.isFresh }?.level,
            charging = battery.left.charging,
            isAudioActive = isAudioActive,
            nowMs = nowMs
        )
        val (liveRightRate, rightDelta) = updateEarTrack(
            current = session.rightTrack,
            setTrack = { session.rightTrack = it },
            level = battery.right.takeIf { it.isFresh }?.level,
            charging = battery.right.charging,
            isAudioActive = isAudioActive,
            nowMs = nowMs
        )

        // Persist valid incremental discharge chunks (with rolling cap at 12h per ear so new battery swaps adapt quickly)
        if (store != null && (leftDelta != null || rightDelta != null)) {
            var h = session.history
            leftDelta?.let { (drop, hrs) ->
                val capped = applyRollingCap(h.leftTotalDropPct + drop, h.leftTotalHours + hrs)
                h = h.copy(leftTotalDropPct = capped.first, leftTotalHours = capped.second, lastUpdatedMs = nowMs)
            }
            rightDelta?.let { (drop, hrs) ->
                val capped = applyRollingCap(h.rightTotalDropPct + drop, h.rightTotalHours + hrs)
                h = h.copy(rightTotalDropPct = capped.first, rightTotalHours = capped.second, lastUpdatedMs = nowMs)
            }
            session.history = h
            store.save(deviceKey, h)
        }

        val elapsedMins = listOfNotNull(session.leftTrack, session.rightTrack)
            .maxOfOrNull { (it.activePlaybackMs / 60_000L).toInt().coerceAtLeast(0) }
            ?: 0

        val histL = if (store != null) historyRate(session.history.leftTotalDropPct, session.history.leftTotalHours) else null
        val histR = if (store != null) historyRate(session.history.rightTotalDropPct, session.history.rightTotalHours) else null

        val effectiveLeft = liveLeftRate ?: histL
        val effectiveRight = liveRightRate ?: histR
        val usingHistoryOnly = liveLeftRate == null && liveRightRate == null && (histL != null || histR != null)
        val totalMins = if (store != null) {
            max(
                elapsedMins,
                (max(session.history.leftTotalHours, session.history.rightTotalHours) * 60f).roundToInt()
            )
        } else {
            elapsedMins
        }

        val liveDropL = session.leftTrack?.let { (it.anchorLevel - (battery.left.takeIf { b -> b.isFresh }?.level ?: it.anchorLevel)).coerceAtLeast(0) } ?: 0
        val liveDropR = session.rightTrack?.let { (it.anchorLevel - (battery.right.takeIf { b -> b.isFresh }?.level ?: it.anchorLevel)).coerceAtLeast(0) } ?: 0
        val maxObservedDrop = max(
            max(liveDropL.toFloat(), liveDropR.toFloat()),
            max(session.history.leftTotalDropPct, session.history.rightTotalDropPct)
        )

        return computeEstimate(
            brand = brand,
            noiseMode = noiseMode,
            elapsedMinutes = elapsedMins,
            totalMeasuredMinutes = totalMins,
            leftDrainPctPerHour = effectiveLeft,
            rightDrainPctPerHour = effectiveRight,
            isFromHistory = usingHistoryOnly,
            maxObservedDropPct = maxObservedDrop
        )
    }

    private fun getOrLoadSession(deviceKey: String): DeviceSession {
        val session = sessions.getOrPut(deviceKey) { DeviceSession() }
        if (!session.historyLoaded) {
            session.historyLoaded = true
            if (store != null) {
                session.history = store.load(deviceKey)
            }
        }
        return session
    }

    private fun updateEarTrack(
        current: EarTrack?,
        setTrack: (EarTrack?) -> Unit,
        level: Int?,
        charging: Boolean,
        isAudioActive: Boolean,
        nowMs: Long
    ): Pair<Float?, Pair<Float, Float>?> {
        if (charging) {
            setTrack(null)
            return null to null
        }
        // On transient RFCOMM reconnect / stale frame (level == null), preserve the active anchor
        // instead of wiping elapsed wear time; expire only if offline exceeds BRIEF_RECONNECT_GRACE_MS.
        if (level == null) {
            if (current != null && current.disconnectedAtMs == null) {
                current.disconnectedAtMs = nowMs
            }
            return null to null
        }

        val offlineMs = current?.disconnectedAtMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L
        val expiredOffline = current?.disconnectedAtMs != null && offlineMs > BRIEF_RECONNECT_GRACE_MS

        // Reset baseline on first reading, upward jump (recharged), >5min disconnect, or >4h gap
        if (current == null ||
            expiredOffline ||
            level > current.anchorLevel ||
            (nowMs - current.lastCommittedWallMs) > 4 * 3_600_000L
        ) {
            setTrack(EarTrack(anchorMs = nowMs, anchorLevel = level))
            return null to null
        }
        current.disconnectedAtMs = null

        val dt = (nowMs - current.lastSampleMs - offlineMs).coerceAtLeast(0L)
        if (isAudioActive && dt > 0L) {
            current.activePlaybackMs += dt
        }
        current.lastSampleMs = nowMs

        val totalDrop = current.anchorLevel - level
        val totalHours = current.activePlaybackMs / 3_600_000.0
        if (totalDrop < 5 || totalHours < (3.0 / 60.0)) {
            return null to null
        }
        val sessionRate = (totalDrop / totalHours).toFloat()
        // Reject impossible glitch spikes (> 250%/h)
        if (sessionRate <= 0.1f || sessionRate > 250f) {
            return null to null
        }

        // Incremental delta since last committed drop for persistence
        var delta: Pair<Float, Float>? = null
        val stepDrop = current.lastCommittedLevel - level
        val stepHours = (current.activePlaybackMs - current.committedActiveMs) / 3_600_000.0
        if (stepDrop >= 5 && stepHours >= (3.0 / 60.0)) {
            val stepRate = stepDrop / stepHours
            if (stepRate in 0.5..250.0) {
                delta = stepDrop.toFloat() to stepHours.toFloat()
                current.lastCommittedLevel = level
                current.committedActiveMs = current.activePlaybackMs
                current.lastCommittedWallMs = nowMs
            }
        }
        return sessionRate to delta
    }

    private fun applyRollingCap(dropPct: Float, hours: Float): Pair<Float, Float> {
        val maxHours = 12f
        return if (hours > maxHours && hours > 0f) {
            val scale = maxHours / hours
            (dropPct * scale) to maxHours
        } else {
            dropPct to hours
        }
    }

    private fun historyRate(dropPct: Float, hours: Float): Float? {
        if (dropPct < 5f || hours < 0.05f) return null
        val rate = dropPct / hours
        return rate.takeIf { it in 0.5f..250f }
    }

    companion object {
        private const val BRIEF_RECONNECT_GRACE_MS = 5 * 60_000L

        fun factoryRatedHours(brand: EarbudBrand, noiseMode: NoiseMode): Float {
            return when (brand) {
                EarbudBrand.SONY -> if (noiseMode == NoiseMode.OFF) 8.0f else 6.0f
                EarbudBrand.VIVO -> if (noiseMode == NoiseMode.OFF) 11.0f else 6.8f
                EarbudBrand.GENERIC -> 6.0f
            }
        }

        fun computeEstimate(
            brand: EarbudBrand,
            noiseMode: NoiseMode,
            elapsedMinutes: Int,
            totalMeasuredMinutes: Int = elapsedMinutes,
            leftDrainPctPerHour: Float?,
            rightDrainPctPerHour: Float?,
            isFromHistory: Boolean = false,
            maxObservedDropPct: Float = 100f
        ): BatteryHealthEstimate {
            val rated = factoryRatedHours(brand, noiseMode)
            val leftHours = leftDrainPctPerHour?.takeIf { it > 0.1f }?.let { (100f / it).coerceIn(0.3f, 15f) }
            val rightHours = rightDrainPctPerHour?.takeIf { it > 0.1f }?.let { (100f / it).coerceIn(0.3f, 15f) }
            val leftHealth = leftHours?.let { ((it / rated) * 100f).roundToInt().coerceIn(10, 100) }
            val rightHealth = rightHours?.let { ((it / rated) * 100f).roundToInt().coerceIn(10, 100) }

            val worstDrain = listOfNotNull(leftDrainPctPerHour, rightDrainPctPerHour).maxOrNull()
            if (worstDrain == null || worstDrain <= 0.1f) {
                val hint = if (elapsedMinutes > 0) {
                    "已累计有效播放 ${elapsedMinutes} 分钟（静置待机不计入），待电量下降 ≥5% 自动生成评估"
                } else {
                    "协议不直接上报电池健康度 · 佩戴播放 15～20 分钟后将自动记录左右耳各自续航（仅计有效播放时长）"
                }
                return BatteryHealthEstimate(
                    sampleDurationMinutes = elapsedMinutes,
                    totalMeasuredMinutes = totalMeasuredMinutes,
                    summaryText = hint
                )
            }

            val estHours = (100f / worstDrain).coerceIn(0.3f, 15f)
            val healthPct = ((estHours / rated) * 100f).roundToInt().coerceIn(10, 100)
            // Sony MDR v1 quantizes battery in coarse 100->70->50->20 steps; first 30% drop alone tends to read optimistic.
            val isPreliminaryCoarse = brand == EarbudBrand.SONY && maxObservedDropPct <= 31f

            var asymmetric = false
            var fasterEar: String? = null
            if (leftDrainPctPerHour != null && rightDrainPctPerHour != null) {
                val hi = max(leftDrainPctPerHour, rightDrainPctPerHour)
                val lo = min(leftDrainPctPerHour, rightDrainPctPerHour).coerceAtLeast(1f)
                if ((hi / lo) >= 1.4f) {
                    asymmetric = true
                    fasterEar = if (rightDrainPctPerHour > leftDrainPctPerHour) "右耳" else "左耳"
                }
            }

            val summary = buildString {
                if (isFromHistory) {
                    append("历史累计播放 ${totalMeasuredMinutes} 分钟 · ")
                } else {
                    append("本次有效播放 ${elapsedMinutes} 分钟 · ")
                }
                append("短板满电约 ")
                append("%.1f".format(estHours))
                append("h（标称 ")
                append("%.0f".format(rated))
                append("h）")
                if (isPreliminaryCoarse) {
                    append(" · 首段初估（掉至 50% 后更准）")
                }
                if (asymmetric && fasterEar != null) {
                    append(" · ${fasterEar}掉电明显偏快")
                }
            }

            return BatteryHealthEstimate(
                sampleDurationMinutes = elapsedMinutes,
                totalMeasuredMinutes = totalMeasuredMinutes,
                leftDrainPctPerHour = leftDrainPctPerHour,
                rightDrainPctPerHour = rightDrainPctPerHour,
                leftEstimatedHours = leftHours,
                rightEstimatedHours = rightHours,
                leftHealthPercent = leftHealth,
                rightHealthPercent = rightHealth,
                estimatedFullHours = estHours,
                estimatedHealthPercent = healthPct,
                asymmetricWarning = asymmetric,
                fasterDrainEarLabel = fasterEar,
                isFromHistory = isFromHistory,
                isPreliminaryCoarseEstimate = isPreliminaryCoarse,
                summaryText = summary
            )
        }
    }
}
