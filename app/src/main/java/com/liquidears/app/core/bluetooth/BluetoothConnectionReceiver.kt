package com.liquidears.app.core.bluetooth

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.liquidears.app.LiquidEarsApp
import com.liquidears.app.PopupActivity

class BluetoothConnectionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? LiquidEarsApp ?: return
        val manager = app.earbudManager
        val btDevice: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                manager.refreshBondedDevices()
                manager.syncCompanionService()
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                val matched = btDevice?.let { manager.onBluetoothDeviceConnected(it) }
                if (matched != null) {
                    manager.syncCompanionService()
                    // When Companion Service is active, it launches the connected popup cleanly
                    // once RFCOMM handshake completes (avoiding duplicate popups with empty "--" battery).
                    if (manager.autoPopupEnabled.value && !manager.companionServiceEnabled.value) {
                        val popupIntent = Intent(context, PopupActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        runCatching { context.startActivity(popupIntent) }
                    }
                }
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                if (btDevice != null) {
                    manager.onBluetoothDeviceDisconnected(btDevice)
                }
            }
        }
    }
}
