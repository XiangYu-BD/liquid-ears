package com.liquidears.app.core.driver

import android.bluetooth.BluetoothDevice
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
import kotlinx.coroutines.flow.StateFlow

/**
 * Plugin interface for any earbud brand / protocol.
 * Adding a new brand (Huawei, Xiaomi, OPPO, AirPods, Moondrop, etc.) only requires
 * implementing this interface and registering its matcher in [DriverRegistry].
 */
interface EarbudDriver {
    val brand: EarbudBrand
    val state: StateFlow<EarbudState>

    suspend fun connect(device: DiscoveredEarbud, bluetoothDevice: BluetoothDevice?)
    suspend fun disconnect()
    suspend fun refreshStatus()

    // Universal controls
    suspend fun setNoiseMode(mode: NoiseMode)

    // vivo TWS extensions
    suspend fun setVivoAncDepth(depth: VivoAncDepth) {}
    suspend fun setVivoTransparencyMode(mode: VivoTransparencyMode) {}
    suspend fun setVivoWireProfile(profile: VivoWireProfile) {}
    suspend fun setSpatialAudio(enabled: Boolean) {}
    suspend fun setLowLatency(enabled: Boolean) {}
    suspend fun setVivoDeepX(mode: VivoDeepXMode) {}
    suspend fun setVivoDoubleTap(isLeft: Boolean, action: VivoTapAction) {}
    suspend fun setVivoLongPress(action: VivoLongPressAction) {}
    suspend fun setFindEarbuds(ringing: Boolean) {}

    // Sony MDR extensions
    suspend fun setSonyAmbient(
        mode: NoiseMode,
        windReduction: Boolean,
        ambientLevel: Int,
        focusOnVoice: Boolean
    ) {}
    suspend fun setSonyDseeHx(enabled: Boolean) {}
    suspend fun setSonyLinkPriority(priority: SonyLinkPriority) {}
    suspend fun setSonyEqPreset(preset: SonyEqPreset) {}
    suspend fun setSonyAutoPowerOff(setting: SonyAutoPowerOff) {}
    suspend fun setSonyTouchAssign(left: SonyTouchPreset, right: SonyTouchPreset) {}
    suspend fun setSonyPauseWhenTakenOff(enabled: Boolean) {}

    // Protocol Lab raw command injection (for reverse-engineering & live ADB tuning)
    suspend fun sendRawHex(hex: String): Boolean = false
    fun clearLogs() {}
}

interface EarbudDriverFactory {
    val brand: EarbudBrand
    fun matchProfile(deviceName: String?): EarbudProfileType?
    fun createDriver(): EarbudDriver
}
