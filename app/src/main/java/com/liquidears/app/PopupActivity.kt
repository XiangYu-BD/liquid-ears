package com.liquidears.app

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.liquidears.app.ui.screens.ConnectionPopupScreen
import com.liquidears.app.ui.theme.LiquidEarsTheme

class PopupActivity : ComponentActivity() {

    private var proximityMode by mutableStateOf(false)
    private var proximityMac by mutableStateOf<String?>(null)
    private var proximityName by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply {
                blurBehindRadius = 48
            }
        }
        parseIntent(intent)

        val manager = (application as LiquidEarsApp).earbudManager

        setContent {
            LiquidEarsTheme {
                val state by manager.activeState.collectAsState()
                val pendingProximity by manager.pendingProximity.collectAsState()
                ConnectionPopupScreen(
                    state = state,
                    proximityDiscovery = if (proximityMode) pendingProximity else null,
                    proximityFallbackName = proximityName,
                    onConnectProximity = {
                        val mac = pendingProximity?.macAddress ?: proximityMac
                        val name = pendingProximity?.displayName ?: proximityName
                        if (!mac.isNullOrBlank()) {
                            proximityMode = false
                            manager.connectProximityDevice(mac, name)
                        }
                    },
                    onRefreshActive = { manager.refreshActive() },
                    onSetNoiseMode = { manager.setNoiseMode(it) },
                    onOpenFullApp = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                            }
                        )
                        finish()
                    },
                    onDismiss = {
                        manager.clearPendingProximity()
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        parseIntent(intent)
    }

    private fun parseIntent(intent: Intent?) {
        proximityMode = intent?.getBooleanExtra(EXTRA_PROXIMITY_MODE, false) == true
        proximityMac = intent?.getStringExtra(EXTRA_PROXIMITY_MAC)
        proximityName = intent?.getStringExtra(EXTRA_PROXIMITY_NAME)
    }

    companion object {
        const val EXTRA_PROXIMITY_MODE = "extra_proximity_mode"
        const val EXTRA_PROXIMITY_MAC = "extra_proximity_mac"
        const val EXTRA_PROXIMITY_NAME = "extra_proximity_name"
    }
}
