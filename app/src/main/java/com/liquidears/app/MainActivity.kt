package com.liquidears.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.liquidears.app.core.bluetooth.BluetoothEarbudManager
import com.liquidears.app.ui.screens.MainDashboardScreen
import com.liquidears.app.ui.theme.LiquidEarsTheme

class MainActivity : ComponentActivity() {

    private var hasPermissionState by mutableStateOf(false)
    private var hasOverlayPermissionState by mutableStateOf(false)
    private var notificationPromptedThisSession = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val manager = (application as LiquidEarsApp).earbudManager
        hasPermissionState = manager.hasBluetoothPermission()
        hasOverlayPermissionState = Settings.canDrawOverlays(this)
        handleDiagnosticIntent(intent, manager)
        if (hasPermissionState) {
            manager.ensureActiveDeviceConnected()
            manager.syncCompanionService()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        val manager = (application as LiquidEarsApp).earbudManager
        hasPermissionState = manager.hasBluetoothPermission()
        hasOverlayPermissionState = Settings.canDrawOverlays(this)
        handleDiagnosticIntent(intent, manager)

        setContent {
            LiquidEarsTheme {
                val state by manager.activeState.collectAsState()
                val eqState by manager.eqState.collectAsState()
                val bonded by manager.bondedEarbuds.collectAsState()
                val connectedIds by manager.connectedDeviceIds.collectAsState()
                val autoPopup by manager.autoPopupEnabled.collectAsState()
                val companionEnabled by manager.companionServiceEnabled.collectAsState()
                val proximityEnabled by manager.proximityScanEnabled.collectAsState()

                MainDashboardScreen(
                    state = state,
                    eqState = eqState,
                    bondedEarbuds = bonded,
                    connectedDeviceIds = connectedIds,
                    demoEarbuds = manager.demoEarbuds,
                    hasBluetoothPermission = hasPermissionState,
                    hasOverlayPermission = hasOverlayPermissionState,
                    autoPopupEnabled = autoPopup,
                    companionServiceEnabled = companionEnabled,
                    proximityScanEnabled = proximityEnabled,
                    onRequestPermission = { requestBluetoothPermissions() },
                    onRefreshBonded = {
                        hasPermissionState = manager.hasBluetoothPermission()
                        manager.refreshBondedDevices()
                    },
                    onSelectDevice = { manager.selectDevice(it) },
                    onRefreshActive = { manager.refreshActive() },
                    onSetNoiseMode = { manager.setNoiseMode(it) },
                    onSetVivoAncDepth = { manager.setVivoAncDepth(it) },
                    onSetVivoTransparencyMode = { manager.setVivoTransparencyMode(it) },
                    onSetVivoWireProfile = { manager.setVivoWireProfile(it) },
                    onSetSpatialAudio = { manager.setSpatialAudio(it) },
                    onSetLowLatency = { manager.setLowLatency(it) },
                    onSetVivoDeepX = { manager.setVivoDeepX(it) },
                    onSetVivoDoubleTap = { isLeft, action -> manager.setVivoDoubleTap(isLeft, action) },
                    onSetVivoLongPress = { manager.setVivoLongPress(it) },
                    onSetFindEarbuds = { manager.setFindEarbuds(it) },
                    onSetSonyAmbient = { mode, wind, level, voice ->
                        manager.setSonyAmbient(mode, wind, level, voice)
                    },
                    onSetSonyDseeHx = { manager.setSonyDseeHx(it) },
                    onSetSonyLinkPriority = { manager.setSonyLinkPriority(it) },
                    onSetSonyEqPreset = { manager.setSonyEqPreset(it) },
                    onSetSonyAutoPowerOff = { manager.setSonyAutoPowerOff(it) },
                    onSetSonyTouchAssign = { left, right -> manager.setSonyTouchAssign(left, right) },
                    onSetSonyPauseWhenTakenOff = { manager.setSonyPauseWhenTakenOff(it) },
                    onSetEqEnabled = { manager.setEqEnabled(it) },
                    onSelectEqPreset = { manager.selectEqPreset(it) },
                    onSetEqBandGain = { idx, gain -> manager.setEqBandGain(idx, gain) },
                    onSetEqAutoPreAmp = { manager.setEqAutoPreAmp(it) },
                    onResetEqFlat = { manager.resetEqFlat() },
                    onSetAutoPopupEnabled = { manager.setAutoPopupEnabled(it) },
                    onSetCompanionServiceEnabled = { manager.setCompanionServiceEnabled(it) },
                    onSetProximityScanEnabled = { manager.setProximityScanEnabled(it) },
                    onOpenOverlayPermissionSettings = { openOverlayPermissionSettings() },
                    onOpenAppPermissionSettings = { openSystemAppPermissionSettings() },
                    onPreviewPopup = {
                        startActivity(Intent(this, PopupActivity::class.java))
                    },
                    onResetBatteryHealth = { manager.resetBatteryHealthHistory() },
                    onSendRawHex = { manager.sendRawHex(it) },
                    onClearLogs = { manager.clearLogs() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val manager = (application as LiquidEarsApp).earbudManager
        handleDiagnosticIntent(intent, manager)
    }

    private fun handleDiagnosticIntent(intent: Intent?, manager: BluetoothEarbudManager) {
        if (intent?.getBooleanExtra("run_vivo_anc_sweep", false) == true) {
            manager.runVivoAncDiagnosticSweep()
        }
    }

    override fun onResume() {
        super.onResume()
        val manager = (application as LiquidEarsApp).earbudManager
        hasPermissionState = manager.hasBluetoothPermission()
        hasOverlayPermissionState = Settings.canDrawOverlays(this)
        handleDiagnosticIntent(intent, manager)
        if (hasPermissionState) {
            manager.ensureActiveDeviceConnected()
            manager.syncCompanionService()
            requestNotificationPermissionIfNeeded(manager)
        }
    }

    private fun requestNotificationPermissionIfNeeded(manager: BluetoothEarbudManager) {
        if (notificationPromptedThisSession) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (!manager.companionServiceEnabled.value) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPromptedThisSession = true
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }

    private fun requestBluetoothPermissions() {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_SCAN)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (perms.isNotEmpty()) {
            permissionLauncher.launch(perms.toTypedArray())
        }
    }

    private fun openOverlayPermissionSettings() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure { openSystemAppPermissionSettings() }
    }

    private fun openSystemAppPermissionSettings() {
        // Prefer Xiaomi HyperOS/MIUI permission editor (direct access to "后台弹出界面")
        val miuiIntent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            putExtra("extra_pkgname", packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchedMiui = runCatching { startActivity(miuiIntent) }.isSuccess
        if (!launchedMiui) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }
}
