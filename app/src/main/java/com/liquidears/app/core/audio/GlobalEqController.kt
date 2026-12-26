package com.liquidears.app.core.audio

import android.content.Context
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

enum class GlobalEqPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val bandsDb: List<Float>
) {
    FLAT(
        id = "flat",
        label = "原声平坦",
        subtitle = "零染色基准",
        bandsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    ),
    HARMAN(
        id = "harman",
        label = "哈曼均衡",
        subtitle = "清透耐听 · 经典目标曲线",
        bandsDb = listOf(1.0f, 1.5f, -1.0f, -1.5f, -0.5f, 0.5f, 1.5f, 2.0f, 1.0f, 0.5f)
    ),
    CLEAR_VOCAL(
        id = "vocal",
        label = "清澈人声",
        subtitle = "人声贴耳 · 播客流行",
        bandsDb = listOf(-1.5f, -2.0f, -1.5f, -0.5f, 1.0f, 2.0f, 2.5f, 1.5f, 0.5f, 0.0f)
    ),
    POP_WARM(
        id = "pop",
        label = "流行氛围",
        subtitle = "低频弹性 · 轻微微笑",
        bandsDb = listOf(2.5f, 2.5f, 0.5f, -1.0f, -0.5f, 0.0f, 1.0f, 1.5f, 2.0f, 1.5f)
    ),
    LATE_NIGHT(
        id = "night",
        label = "深夜耐听",
        subtitle = "柔化齿音 · 久听不累",
        bandsDb = listOf(0.5f, 0.5f, 0.0f, 0.0f, 0.0f, -0.5f, -1.0f, -1.5f, -1.5f, -1.0f)
    ),
    CUSTOM(
        id = "custom",
        label = "自定义",
        subtitle = "手动精调 10 频段",
        bandsDb = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    );

    companion object {
        val selectablePresets: List<GlobalEqPreset> = listOf(
            FLAT, HARMAN, CLEAR_VOCAL, POP_WARM, LATE_NIGHT
        )

        fun fromId(id: String?): GlobalEqPreset =
            entries.firstOrNull { it.id == id } ?: FLAT
    }
}

enum class EqEngineMode(val label: String) {
    BYPASSED("已关闭 · 原声直通"),
    SPEAKER_BYPASSED("外放自动直通 · 连上耳机恢复"),
    DYNAMICS_PROCESSING("10 段全局 DSP 生效中"),
    LEGACY_EQUALIZER("系统均衡器兼容模式"),
    UNAVAILABLE("系统拦截全局音效（仅预览曲线）")
}

data class GlobalEqState(
    val deviceKey: String = "default",
    val enabled: Boolean = false,
    val outputBypassed: Boolean = false,
    val preset: GlobalEqPreset = GlobalEqPreset.HARMAN,
    val bandsDb: List<Float> = GlobalEqPreset.HARMAN.bandsDb,
    val autoPreAmp: Boolean = true,
    val preAmpDb: Float = -2.0f,
    val engineMode: EqEngineMode = EqEngineMode.BYPASSED,
    val lastError: String? = null
)

object GlobalEqMath {
    val BAND_FREQUENCIES_HZ: List<Int> = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    val BAND_LABELS: List<String> = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    // Upper cutoff frequencies in Hz for Android DynamicsProcessing 10-band Eq
    val CUTOFF_FREQUENCIES_HZ: List<Float> = listOf(
        45f, 90f, 180f, 360f, 720f, 1450f, 2900f, 5800f, 11500f, 20000f
    )

    const val MIN_DB = -6.0f
    const val MAX_DB = 6.0f

    fun clampGain(db: Float): Float {
        val clamped = db.coerceIn(MIN_DB, MAX_DB)
        // Quantize to 0.5 dB steps for crisp tactile tuning
        return (clamped * 2f).roundToInt() / 2f
    }

    fun normalizeBands(raw: List<Float>): List<Float> {
        return List(BAND_FREQUENCIES_HZ.size) { idx ->
            clampGain(raw.getOrElse(idx) { 0f })
        }
    }

    /** Prevents digital clipping when positive EQ boost is applied. */
    fun computeAutoPreAmpDb(bandsDb: List<Float>, autoPreAmp: Boolean): Float {
        if (!autoPreAmp) return 0f
        val peak = bandsDb.maxOrNull() ?: 0f
        return if (peak > 0f) -peak else 0f
    }

    fun serializeBands(bandsDb: List<Float>): String =
        normalizeBands(bandsDb).joinToString(",") { "%.1f".format(it) }

    fun deserializeBands(serialized: String?): List<Float>? {
        if (serialized.isNullOrBlank()) return null
        val parts = serialized.split(",").mapNotNull { it.trim().toFloatOrNull() }
        if (parts.size != BAND_FREQUENCIES_HZ.size) return null
        return normalizeBands(parts)
    }

    /** Maps a 10-band target gain array to arbitrary hardware Equalizer band center frequencies. */
    fun interpolateGainForHz(centerHz: Int, bandsDb: List<Float>): Float {
        val norm = normalizeBands(bandsDb)
        if (centerHz <= BAND_FREQUENCIES_HZ.first()) return norm.first()
        if (centerHz >= BAND_FREQUENCIES_HZ.last()) return norm.last()
        var bestIdx = 0
        var bestDiff = Int.MAX_VALUE
        for (i in BAND_FREQUENCIES_HZ.indices) {
            val diff = abs(BAND_FREQUENCIES_HZ[i] - centerHz)
            if (diff < bestDiff) {
                bestDiff = diff
                bestIdx = i
            }
        }
        return norm[bestIdx]
    }
}

/**
 * Android 10+ global output-mix 10-band parametric/graphic EQ powered by DynamicsProcessing,
 * with automatic fallback to standard Equalizer and per-earbud preference persistence.
 */
class GlobalEqController(context: Context) {

    private val prefs = context.getSharedPreferences("liquid_ears_eq", Context.MODE_PRIVATE)
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var legacyEqualizer: Equalizer? = null

    private val _state = MutableStateFlow(loadDeviceProfile("default"))
    val state: StateFlow<GlobalEqState> = _state.asStateFlow()

    @Synchronized
    fun bindDevice(deviceKey: String) {
        val key = deviceKey.ifBlank { "default" }
        if (_state.value.deviceKey == key) return
        val bypassed = _state.value.outputBypassed
        val loaded = loadDeviceProfile(key).copy(outputBypassed = bypassed)
        _state.value = loaded
        applyToAudioEngine(loaded)
    }

    /**
     * Temporarily bypasses session-0 DSP when no Bluetooth earbud is connected so phone speakers
     * play pure uncolored audio, without clearing the user's saved per-earbud [GlobalEqState.enabled].
     */
    @Synchronized
    fun setOutputBypassed(bypassed: Boolean) {
        if (_state.value.outputBypassed == bypassed) return
        val next = _state.value.copy(outputBypassed = bypassed, lastError = null)
        applyToAudioEngine(next)
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        val next = _state.value.copy(enabled = enabled, lastError = null)
        commitState(next)
    }

    @Synchronized
    fun selectPreset(preset: GlobalEqPreset) {
        val bands = if (preset == GlobalEqPreset.CUSTOM) {
            _state.value.bandsDb
        } else {
            GlobalEqMath.normalizeBands(preset.bandsDb)
        }
        val shouldEnable = if (preset == GlobalEqPreset.FLAT) _state.value.enabled else true
        val next = _state.value.copy(
            enabled = shouldEnable,
            preset = preset,
            bandsDb = bands,
            preAmpDb = GlobalEqMath.computeAutoPreAmpDb(bands, _state.value.autoPreAmp),
            lastError = null
        )
        commitState(next)
    }

    @Synchronized
    fun setBandGain(bandIndex: Int, gainDb: Float) {
        if (bandIndex !in GlobalEqMath.BAND_FREQUENCIES_HZ.indices) return
        val updated = _state.value.bandsDb.toMutableList()
        updated[bandIndex] = GlobalEqMath.clampGain(gainDb)
        val normalized = GlobalEqMath.normalizeBands(updated)
        val next = _state.value.copy(
            enabled = true,
            preset = GlobalEqPreset.CUSTOM,
            bandsDb = normalized,
            preAmpDb = GlobalEqMath.computeAutoPreAmpDb(normalized, _state.value.autoPreAmp),
            lastError = null
        )
        commitState(next)
    }

    @Synchronized
    fun setAutoPreAmp(enabled: Boolean) {
        val next = _state.value.copy(
            autoPreAmp = enabled,
            preAmpDb = GlobalEqMath.computeAutoPreAmpDb(_state.value.bandsDb, enabled),
            lastError = null
        )
        commitState(next)
    }

    @Synchronized
    fun resetFlat() {
        val flat = GlobalEqPreset.FLAT.bandsDb
        val next = _state.value.copy(
            preset = GlobalEqPreset.FLAT,
            bandsDb = flat,
            preAmpDb = 0f,
            lastError = null
        )
        commitState(next)
    }

    @Synchronized
    fun release() {
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null
        runCatching { legacyEqualizer?.release() }
        legacyEqualizer = null
    }

    private fun commitState(state: GlobalEqState) {
        saveDeviceProfile(state)
        applyToAudioEngine(state)
    }

    private fun applyToAudioEngine(target: GlobalEqState) {
        if (!target.enabled) {
            runCatching { dynamicsProcessing?.enabled = false }
            runCatching { legacyEqualizer?.enabled = false }
            _state.value = target.copy(engineMode = EqEngineMode.BYPASSED, lastError = null)
            return
        }

        if (target.outputBypassed) {
            runCatching { dynamicsProcessing?.enabled = false }
            runCatching { legacyEqualizer?.enabled = false }
            _state.value = target.copy(engineMode = EqEngineMode.SPEAKER_BYPASSED, lastError = null)
            Log.d(TAG, "Output bypassed (no Bluetooth earbud connected; speaker plays raw audio)")
            return
        }

        // Primary: Android 10+ 10-band DynamicsProcessing on global audio mix (session 0)
        val dpResult = runCatching {
            val dp = dynamicsProcessing ?: createDynamicsProcessing().also { dynamicsProcessing = it }
            val eq = DynamicsProcessing.Eq(true, true, GlobalEqMath.BAND_FREQUENCIES_HZ.size)
            for (i in GlobalEqMath.BAND_FREQUENCIES_HZ.indices) {
                eq.setBand(
                    i,
                    DynamicsProcessing.EqBand(
                        true,
                        GlobalEqMath.CUTOFF_FREQUENCIES_HZ[i],
                        target.bandsDb[i]
                    )
                )
            }
            dp.setPreEqAllChannelsTo(eq)
            dp.setInputGainAllChannelsTo(target.preAmpDb)
            dp.enabled = true
        }

        if (dpResult.isSuccess) {
            runCatching { legacyEqualizer?.enabled = false }
            _state.value = target.copy(engineMode = EqEngineMode.DYNAMICS_PROCESSING, lastError = null)
            Log.d(TAG, "DynamicsProcessing applied (${target.preset.label}, preAmp=${target.preAmpDb}dB)")
            return
        }

        val dpErr = dpResult.exceptionOrNull()?.message
        Log.w(TAG, "DynamicsProcessing failed ($dpErr), trying legacy Equalizer fallback")
        runCatching { dynamicsProcessing?.release() }
        dynamicsProcessing = null

        // Fallback: Standard hardware Equalizer on session 0
        val eqResult = runCatching {
            val eq = legacyEqualizer ?: Equalizer(0, 0).also { legacyEqualizer = it }
            val bandCount = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range.getOrElse(0) { (-1500).toShort() }.toInt()
            val maxMb = range.getOrElse(1) { 1500.toShort() }.toInt()
            for (b in 0 until bandCount) {
                val centerHz = eq.getCenterFreq(b.toShort()) / 1000
                val gainDb = GlobalEqMath.interpolateGainForHz(centerHz, target.bandsDb)
                val millibels = (gainDb * 100f).roundToInt().coerceIn(minMb, maxMb).toShort()
                eq.setBandLevel(b.toShort(), millibels)
            }
            eq.enabled = true
        }

        if (eqResult.isSuccess) {
            _state.value = target.copy(engineMode = EqEngineMode.LEGACY_EQUALIZER, lastError = null)
            Log.d(TAG, "Legacy Equalizer fallback applied (${target.preset.label})")
        } else {
            val errMsg = eqResult.exceptionOrNull()?.message ?: dpErr ?: "全局音效被系统策略拒绝"
            Log.e(TAG, "Both global EQ engines unavailable: $errMsg")
            _state.value = target.copy(
                engineMode = EqEngineMode.UNAVAILABLE,
                lastError = "当前系统音频策略限制了全局均衡器 ($errMsg)"
            )
        }
    }

    private fun createDynamicsProcessing(): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2,
            true,
            GlobalEqMath.BAND_FREQUENCIES_HZ.size,
            false,
            0,
            false,
            0,
            false
        ).build()
        return DynamicsProcessing(0, 0, config)
    }

    private fun loadDeviceProfile(deviceKey: String): GlobalEqState {
        val prefix = "eq_${deviceKey}_"
        val enabled = prefs.getBoolean("${prefix}enabled", false)
        val preset = GlobalEqPreset.fromId(prefs.getString("${prefix}preset", GlobalEqPreset.HARMAN.id))
        val autoPreAmp = prefs.getBoolean("${prefix}preamp", true)
        val savedBands = GlobalEqMath.deserializeBands(prefs.getString("${prefix}bands", null))
        val bands = savedBands ?: if (preset == GlobalEqPreset.CUSTOM) {
            GlobalEqPreset.HARMAN.bandsDb
        } else {
            preset.bandsDb
        }
        return GlobalEqState(
            deviceKey = deviceKey,
            enabled = enabled,
            preset = preset,
            bandsDb = bands,
            autoPreAmp = autoPreAmp,
            preAmpDb = GlobalEqMath.computeAutoPreAmpDb(bands, autoPreAmp),
            engineMode = if (enabled) EqEngineMode.DYNAMICS_PROCESSING else EqEngineMode.BYPASSED
        )
    }

    private fun saveDeviceProfile(state: GlobalEqState) {
        val prefix = "eq_${state.deviceKey}_"
        prefs.edit()
            .putBoolean("${prefix}enabled", state.enabled)
            .putString("${prefix}preset", state.preset.id)
            .putBoolean("${prefix}preamp", state.autoPreAmp)
            .putString("${prefix}bands", GlobalEqMath.serializeBands(state.bandsDb))
            .apply()
    }

    companion object {
        private const val TAG = "LiquidEarsEQ"
    }
}
