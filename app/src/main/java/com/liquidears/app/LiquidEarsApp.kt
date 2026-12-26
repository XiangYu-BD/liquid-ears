package com.liquidears.app

import android.app.Application
import com.liquidears.app.core.bluetooth.BluetoothEarbudManager

class LiquidEarsApp : Application() {
    lateinit var earbudManager: BluetoothEarbudManager
        private set

    override fun onCreate() {
        super.onCreate()
        earbudManager = BluetoothEarbudManager(this)
    }
}
