package com.liquidears.app.core.driver

import android.bluetooth.BluetoothClass
import com.liquidears.app.core.model.EarbudProfileType
import com.liquidears.app.drivers.generic.GenericBluetoothDriver
import com.liquidears.app.drivers.sony.SonyEarbudDriverFactory
import com.liquidears.app.drivers.vivo.VivoEarbudDriverFactory

/**
 * Central plugin registry for all supported headphone brands.
 * Future brands only need a new [EarbudDriverFactory] appended here;
 * unrecognized Bluetooth headphones gracefully fall back to [GenericBluetoothDriver].
 */
object DriverRegistry {
    private val factories: List<EarbudDriverFactory> = listOf(
        VivoEarbudDriverFactory(),
        SonyEarbudDriverFactory()
    )

    private val genericHeadsetClasses: Set<Int> = setOf(
        BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
        BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
        BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
        BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO
    )

    fun matchFactory(deviceName: String?): Pair<EarbudDriverFactory, EarbudProfileType>? {
        for (factory in factories) {
            val matched = factory.matchProfile(deviceName)
            if (matched != null) {
                return factory to matched
            }
        }
        return null
    }

    fun isGenericHeadphoneClass(btClass: BluetoothClass?): Boolean {
        if (btClass == null) return false
        return btClass.deviceClass in genericHeadsetClasses
    }

    fun createGenericDriver(): EarbudDriver = GenericBluetoothDriver()

    fun supportedBrandsSummary(): String =
        factories.joinToString(" · ") { it.brand.displayName } + " · 通用蓝牙耳机"
}
