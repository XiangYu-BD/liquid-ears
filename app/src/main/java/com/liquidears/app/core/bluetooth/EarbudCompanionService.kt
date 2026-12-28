package com.liquidears.app.core.bluetooth

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import com.liquidears.app.LiquidEarsApp
import com.liquidears.app.MainActivity
import com.liquidears.app.PopupActivity
import com.liquidears.app.R
import com.liquidears.app.core.audio.GlobalEqState
import com.liquidears.app.core.model.ConnectionState
import com.liquidears.app.core.model.EarbudState
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.ProximityDiscovery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Lightweight connectedDevice Foreground Service that:
 *  1) Displays silent real-time L/R/Case battery & quick ANC buttons in the notification shade
 *  2) Protects LiquidEars from HyperOS SmartPower background freeze so the 10-band global EQ stays active
 *  3) Runs screen-on-only low-power BLE proximity scanning for AirPods-style "open lid -> popup to connect"
 */
class EarbudCompanionService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null
    private var bleScanner: BleProximityScanner? = null
    private var lastConnectedMac: String? = null
    private var lastConnectedPopupMs: Long = 0L
    private var lastStatusNotifKey: StatusNotifKey? = null

    private data class StatusNotifKey(
        val deviceName: String?,
        val isMock: Boolean,
        val isGeneric: Boolean,
        val connectionState: ConnectionState,
        val noiseMode: NoiseMode,
        val audioCodec: String?,
        val supportsAnc: Boolean,
        val leftLevel: Int?,
        val rightLevel: Int?,
        val caseLevel: Int?,
        val eqEnabled: Boolean,
        val eqOutputBypassed: Boolean,
        val eqPresetLabel: String
    )

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> syncBleScanState()
                Intent.ACTION_SCREEN_OFF -> bleScanner?.stop()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
        val manager = (application as LiquidEarsApp).earbudManager

        bleScanner = BleProximityScanner(
            context = this,
            bondedProvider = { manager.bondedEarbuds.value },
            isAlreadyConnectedProvider = { mac -> manager.isMacActivelyConnected(mac) },
            isAnyEarbudConnectedProvider = { manager.hasAnyRealEarbudConnected() },
            wasRecentlyDisconnectedProvider = { mac -> manager.wasRecentlyDisconnected(mac) },
            onProximityDiscovered = { discovery -> onProximityDetected(discovery) }
        )

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }

        val initialNotification = buildStatusNotification(manager.activeState.value, manager.eqState.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID_STATUS,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID_STATUS, initialNotification)
        }

        collectorJob = serviceScope.launch {
            combine(
                manager.activeState,
                manager.eqState,
                manager.proximityScanEnabled
            ) { state, eq, _ ->
                state to eq
            }.collect { (state, eq) ->
                val notifKey = StatusNotifKey(
                    deviceName = state.device?.name,
                    isMock = state.device?.isMock == true,
                    isGeneric = state.device?.profileType?.brand == com.liquidears.app.core.model.EarbudBrand.GENERIC,
                    connectionState = state.connectionState,
                    noiseMode = state.noiseMode,
                    audioCodec = state.audioCodec,
                    supportsAnc = state.capabilities.supportsAnc,
                    leftLevel = state.battery.left.level,
                    rightLevel = state.battery.right.level,
                    caseLevel = state.battery.case.level,
                    eqEnabled = eq.enabled,
                    eqOutputBypassed = eq.outputBypassed,
                    eqPresetLabel = eq.preset.label
                )
                if (notifKey != lastStatusNotifKey) {
                    lastStatusNotifKey = notifKey
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.notify(NOTIFICATION_ID_STATUS, buildStatusNotification(state, eq))
                }
                maybeShowConnectedPopup(manager, state)
                syncBleScanState()
            }
        }
        syncBleScanState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = (application as LiquidEarsApp).earbudManager
        when (intent?.action) {
            ACTION_SET_ANC -> manager.setNoiseMode(NoiseMode.ANC)
            ACTION_SET_TRANSPARENCY -> manager.setNoiseMode(NoiseMode.TRANSPARENCY)
            ACTION_SET_OFF -> manager.setNoiseMode(NoiseMode.OFF)
            ACTION_CONNECT_PROXIMITY -> {
                val mac = intent.getStringExtra(EXTRA_MAC)
                val name = intent.getStringExtra(EXTRA_NAME)
                if (!mac.isNullOrBlank()) {
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.cancel(NOTIFICATION_ID_PROXIMITY)
                    manager.connectProximityDevice(mac, name)
                    launchPopup(mac = mac, name = name, isProximity = false)
                }
            }
            ACTION_STOP_SERVICE -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        syncBleScanState()
        return START_STICKY
    }

    override fun onDestroy() {
        bleScanner?.stop()
        runCatching { unregisterReceiver(screenReceiver) }
        collectorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun syncBleScanState() {
        val manager = (application as LiquidEarsApp).earbudManager
        val pm = getSystemService(PowerManager::class.java)
        val screenOn = pm?.isInteractive ?: true
        // Pause BLE discovery automatically while screen is off OR while any paired earbud is already connected
        if (manager.proximityScanEnabled.value && screenOn && !manager.hasAnyRealEarbudConnected()) {
            bleScanner?.start()
        } else {
            bleScanner?.stop()
        }
    }

    private fun onProximityDetected(discovery: ProximityDiscovery) {
        val manager = (application as LiquidEarsApp).earbudManager
        manager.setPendingProximityDiscovery(discovery)

        // 1. Always post a clean Heads-Up notification so HyperOS users get a 1-tap connect prompt
        //    even if "Background pop-up interface" permission has not been granted yet.
        val connectIntent = Intent(this, EarbudCompanionService::class.java).apply {
            action = ACTION_CONNECT_PROXIMITY
            putExtra(EXTRA_MAC, discovery.macAddress)
            putExtra(EXTRA_NAME, discovery.displayName)
        }
        val connectPi = PendingIntent.getService(
            this,
            201,
            connectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val popupIntent = buildPopupIntent(
            mac = discovery.macAddress,
            name = discovery.displayName,
            isProximity = true
        )
        val popupPi = PendingIntent.getActivity(
            this,
            202,
            popupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val proximityNote = NotificationCompat.Builder(this, CHANNEL_PROXIMITY)
            .setSmallIcon(R.drawable.ic_tile_anc)
            .setContentTitle("发现附近耳机 · ${discovery.displayName}")
            .setContentText("开盖靠近手机 (${discovery.rssi} dBm) · 点此立即连接")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setTimeoutAfter(20_000L)
            .setContentIntent(popupPi)
            .setFullScreenIntent(popupPi, false)
            .addAction(0, "立即连接", connectPi)
            .build()

        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID_PROXIMITY, proximityNote)

        // 2. Also attempt immediate floating White Liquid Glass popup (works instantly once Xiaomi
        //    "后台弹出界面" permission is enabled, or when app is foreground).
        if (manager.autoPopupEnabled.value) {
            runCatching { startActivity(popupIntent) }
                .onFailure { Log.d(TAG, "Background popup launch deferred to notification: ${it.message}") }
        }
    }

    private fun maybeShowConnectedPopup(manager: BluetoothEarbudManager, state: EarbudState) {
        val dev = state.device
        if (dev == null || dev.isMock) return
        if (state.connectionState != ConnectionState.CONNECTED) {
            if (lastConnectedMac == dev.macAddress) {
                lastConnectedMac = null
            }
            return
        }
        // Wait for first real battery frame on vendor drivers so the AirPods-style card opens with
        // real percentages on frame 1 instead of flashing "--" (generic devices proceed immediately).
        val hasBatteryReady = state.battery.left.isFresh ||
            state.battery.right.isFresh ||
            state.battery.case.isFresh ||
            dev.profileType.brand == com.liquidears.app.core.model.EarbudBrand.GENERIC
        if (!hasBatteryReady) return

        val now = System.currentTimeMillis()
        val isFreshConnect = lastConnectedMac != dev.macAddress && (now - lastConnectedPopupMs > 15_000L)
        lastConnectedMac = dev.macAddress
        if (!isFreshConnect || !manager.autoPopupEnabled.value) return

        // Do not launch floating popup over a dark/locked pocket screen
        val pm = getSystemService(PowerManager::class.java)
        if (pm?.isInteractive == false) return
        lastConnectedPopupMs = now

        val popupIntent = buildPopupIntent(mac = dev.macAddress, name = dev.name, isProximity = false)
        if (Settings.canDrawOverlays(this)) {
            runCatching { startActivity(popupIntent) }
                .onFailure { Log.w(TAG, "Connected popup startActivity failed: ${it.message}") }
        } else {
            // Android 14+ BAL fallback when overlay permission is not yet granted
            val popupPi = PendingIntent.getActivity(
                this,
                203,
                popupIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val l = state.battery.left.level?.let { "左 $it%" } ?: "左 --"
            val r = state.battery.right.level?.let { "右 $it%" } ?: "右 --"
            val c = state.battery.case.level?.let { "盒 $it%" } ?: "盒 --"
            val note = NotificationCompat.Builder(this, CHANNEL_PROXIMITY)
                .setSmallIcon(R.drawable.ic_tile_anc)
                .setContentTitle("已连接 · ${dev.name}")
                .setContentText("$l  $r  $c · 点此打开控制卡片（开启悬浮窗可自动弹窗）")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setTimeoutAfter(12_000L)
                .setContentIntent(popupPi)
                .build()
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID_PROXIMITY, note)
        }
    }

    private fun launchPopup(mac: String?, name: String?, isProximity: Boolean) {
        runCatching { startActivity(buildPopupIntent(mac, name, isProximity)) }
    }

    private fun buildPopupIntent(mac: String?, name: String?, isProximity: Boolean): Intent {
        return Intent(this, PopupActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(PopupActivity.EXTRA_PROXIMITY_MODE, isProximity)
            if (!mac.isNullOrBlank()) putExtra(PopupActivity.EXTRA_PROXIMITY_MAC, mac)
            if (!name.isNullOrBlank()) putExtra(PopupActivity.EXTRA_PROXIMITY_NAME, name)
        }
    }

    private fun buildStatusNotification(state: EarbudState, eq: GlobalEqState): Notification {
        val openMainPi = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isRealConnected = state.connectionState == ConnectionState.CONNECTED && state.device?.isMock != true
        val isGeneric = state.device?.profileType?.brand == com.liquidears.app.core.model.EarbudBrand.GENERIC
        val title = if (isRealConnected) {
            val modeTxt = if (state.capabilities.supportsAnc) {
                when (state.noiseMode) {
                    NoiseMode.ANC -> "降噪"
                    NoiseMode.TRANSPARENCY -> "通透"
                    NoiseMode.OFF -> "关闭"
                }
            } else {
                state.audioCodec ?: "已连接"
            }
            "${state.device?.name ?: "LiquidEars"} · $modeTxt"
        } else {
            "LiquidEars · 耳机后台守护中"
        }

        val body = if (isRealConnected) {
            val eqTag = if (eq.enabled && !eq.outputBypassed) " · EQ ${eq.preset.label}" else ""
            if (isGeneric) {
                val lvl = state.battery.left.level?.let { "整机 $it%" } ?: "电量未知"
                "$lvl$eqTag"
            } else {
                val leftOnline = state.battery.left.level != null
                val rightOnline = state.battery.right.level != null
                val l = state.battery.left.level?.let { "左 $it%" } ?: if (rightOnline) "左 在盒" else "左 --"
                val r = state.battery.right.level?.let { "右 $it%" } ?: if (leftOnline) "右 在盒" else "右 --"
                val c = state.battery.case.level?.let { "盒 $it%" } ?: "盒 --"
                "$l  $r  $c$eqTag"
            }
        } else {
            val eqTag = if (eq.enabled) "外放已直通 · " else ""
            "${eqTag}等待耳机开盖靠近或连接"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_tile_anc)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openMainPi)

        if (isRealConnected && state.capabilities.supportsAnc) {
            builder
                .addAction(0, "降噪", serviceActionPi(101, ACTION_SET_ANC))
                .addAction(0, "通透", serviceActionPi(102, ACTION_SET_TRANSPARENCY))
                .addAction(0, "关闭", serviceActionPi(103, ACTION_SET_OFF))
        }
        return builder.build()
    }

    private fun serviceActionPi(reqCode: Int, action: String): PendingIntent {
        val intent = Intent(this, EarbudCompanionService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val statusChannel = NotificationChannel(
            CHANNEL_STATUS,
            "耳机实时电量与快捷降噪",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "在通知栏静默显示左右耳/充电盒电量，同时防止系统后台冻结调音台与弹窗"
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        val proximityChannel = NotificationChannel(
            CHANNEL_PROXIMITY,
            "新耳机靠近发现提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "检测到附近未配对的 vivo/Sony 耳机时静默提醒（已配对耳机由真实蓝牙连接自动弹卡）"
            setShowBadge(false)
            setSound(null, null)
            enableLights(false)
            enableVibration(false)
        }
        nm.createNotificationChannel(statusChannel)
        nm.createNotificationChannel(proximityChannel)
    }

    companion object {
        private const val TAG = "LiquidEarsSvc"
        const val CHANNEL_STATUS = "earbud_status_channel"
        const val CHANNEL_PROXIMITY = "earbud_proximity_channel"
        const val NOTIFICATION_ID_STATUS = 1001
        const val NOTIFICATION_ID_PROXIMITY = 1002

        const val ACTION_SET_ANC = "com.liquidears.app.SVC_SET_ANC"
        const val ACTION_SET_TRANSPARENCY = "com.liquidears.app.SVC_SET_TRANSPARENCY"
        const val ACTION_SET_OFF = "com.liquidears.app.SVC_SET_OFF"
        const val ACTION_CONNECT_PROXIMITY = "com.liquidears.app.SVC_CONNECT_PROXIMITY"
        const val ACTION_STOP_SERVICE = "com.liquidears.app.SVC_STOP"

        const val EXTRA_MAC = "extra_mac"
        const val EXTRA_NAME = "extra_name"

        fun start(context: Context) {
            val intent = Intent(context, EarbudCompanionService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { err ->
                Log.w(TAG, "Unable to start foreground service right now: ${err.message}")
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, EarbudCompanionService::class.java)) }
        }
    }
}
