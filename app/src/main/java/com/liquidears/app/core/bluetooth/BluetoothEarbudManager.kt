package com.liquidears.app.core.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.liquidears.app.core.audio.GlobalEqController
import com.liquidears.app.core.audio.GlobalEqPreset
import com.liquidears.app.core.audio.GlobalEqState
import com.liquidears.app.core.driver.DriverRegistry
import com.liquidears.app.core.driver.EarbudDriver
import com.liquidears.app.core.model.ConnectionState
import com.liquidears.app.core.model.DiscoveredEarbud
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.EarbudProfileType
import com.liquidears.app.core.model.EarbudState
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.ProximityDiscovery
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
import com.liquidears.app.drivers.mock.MockEarbudDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Central orchestrator managing real paired Bluetooth earbuds + interactive demo devices,
 * serialized RFCOMM lifecycle, gentle auto-recovery when audio stays alive, empirical battery
 * health tracking, and per-earbud 10-band global EQ.
 */
class BluetoothEarbudManager(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = appContext.getSharedPreferences("liquid_ears_prefs", Context.MODE_PRIVATE)
    private val lifecycleMutex = Mutex()
    private val batteryHealthTracker = BatteryHealthTracker(SharedPrefsBatteryHealthStore(appContext))
    private val eqController = GlobalEqController(appContext)

    private val _bondedEarbuds = MutableStateFlow<List<DiscoveredEarbud>>(emptyList())
    val bondedEarbuds: StateFlow<List<DiscoveredEarbud>> = _bondedEarbuds.asStateFlow()

    private val _connectedDeviceIds = MutableStateFlow<Set<String>>(emptySet())
    val connectedDeviceIds: StateFlow<Set<String>> = _connectedDeviceIds.asStateFlow()

    val demoEarbuds: List<DiscoveredEarbud> = listOf(
        MockEarbudDriver.DEMO_VIVO,
        MockEarbudDriver.DEMO_SONY
    )

    private val _activeState = MutableStateFlow(EarbudState())
    val activeState: StateFlow<EarbudState> = _activeState.asStateFlow()

    val eqState: StateFlow<GlobalEqState> = eqController.state

    private val _autoPopupEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_POPUP, true))
    val autoPopupEnabled: StateFlow<Boolean> = _autoPopupEnabled.asStateFlow()

    private val _companionServiceEnabled = MutableStateFlow(prefs.getBoolean(KEY_COMPANION_SERVICE, true))
    val companionServiceEnabled: StateFlow<Boolean> = _companionServiceEnabled.asStateFlow()

    private val _proximityScanEnabled = MutableStateFlow(prefs.getBoolean(KEY_PROXIMITY_SCAN, true))
    val proximityScanEnabled: StateFlow<Boolean> = _proximityScanEnabled.asStateFlow()

    private val _pendingProximity = MutableStateFlow<ProximityDiscovery?>(null)
    val pendingProximity: StateFlow<ProximityDiscovery?> = _pendingProximity.asStateFlow()

    private var currentDriver: EarbudDriver? = null
    private var activeDevice: DiscoveredEarbud? = null
    private var collectorJob: Job? = null
    private var connectJob: Job? = null
    private var recoveryJob: Job? = null
    private var healthPollJob: Job? = null

    @Volatile
    private var manualDisconnectRequested: Boolean = false
    @Volatile
    private var recoveryAttempts: Int = 0

    private val bondedDeviceCache = mutableMapOf<String, BluetoothDevice>()
    private val recentDisconnectMsByMac = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile
    private var a2dpProxy: BluetoothA2dp? = null

    init {
        bindA2dpProxy()
        refreshBondedDevices()
        val connectedReal = findActivelyConnectedBondedEarbud()
        val preferred = connectedReal ?: _bondedEarbuds.value.firstOrNull() ?: MockEarbudDriver.DEMO_VIVO
        selectDevice(preferred, userInitiated = false)
    }

    @SuppressLint("MissingPermission")
    private fun bindA2dpProxy() {
        val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter ?: return
        runCatching {
            adapter.getProfileProxy(
                appContext,
                object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                        if (profile == BluetoothProfile.A2DP && proxy is BluetoothA2dp) {
                            a2dpProxy = proxy
                            refreshConnectedDeviceIds()
                            refreshActiveCodecFromSystem()
                            // If a real earbud is currently playing/connected on A2DP while we are stuck
                            // connecting to an offline earbud, immediately switch over!
                            val onlineBud = findActivelyConnectedBondedEarbud()
                            val cur = activeDevice
                            val curState = _activeState.value.connectionState
                            if (onlineBud != null &&
                                cur != null &&
                                !cur.isMock &&
                                cur.id != onlineBud.id &&
                                curState != ConnectionState.CONNECTED
                            ) {
                                Log.d(TAG, "A2DP proxy ready: switching immediately to online ${onlineBud.name}")
                                selectDevice(onlineBud, resetRecoveryCount = true)
                            }
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        if (profile == BluetoothProfile.A2DP) {
                            a2dpProxy = null
                            refreshConnectedDeviceIds()
                        }
                    }
                },
                BluetoothProfile.A2DP
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun findActivelyConnectedBondedEarbud(): DiscoveredEarbud? {
        if (!hasBluetoothPermission()) return null
        val proxy = a2dpProxy
        if (proxy != null) {
            val a2dpMacs = runCatching { proxy.connectedDevices.map { it.address.uppercase() }.toSet() }
                .getOrDefault(emptySet())
            if (a2dpMacs.isNotEmpty()) {
                _bondedEarbuds.value.firstOrNull { it.macAddress.uppercase() in a2dpMacs }?.let { return it }
            }
        }
        return _bondedEarbuds.value.firstOrNull { isDeviceConnected(bondedDeviceCache[it.id]) }
    }

    @SuppressLint("MissingPermission")
    fun isMacActivelyConnected(macAddress: String): Boolean {
        val target = macAddress.uppercase()
        val cur = _activeState.value
        if (cur.device?.macAddress?.uppercase() == target && cur.connectionState == ConnectionState.CONNECTED) {
            return true
        }
        val proxy = a2dpProxy
        if (proxy != null && hasBluetoothPermission()) {
            val connected = runCatching {
                proxy.connectedDevices.any { it.address.uppercase() == target }
            }.getOrDefault(false)
            if (connected) return true
        }
        val btDev = bondedDeviceCache.values.firstOrNull { it.address.uppercase() == target }
        return isDeviceConnected(btDev)
    }

    private fun isDeviceConnected(device: BluetoothDevice?): Boolean {
        if (device == null) return false
        return runCatching {
            val method = device.javaClass.getMethod("isConnected")
            method.invoke(device) as? Boolean ?: false
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun resolveSystemA2dpCodec(device: BluetoothDevice?): String? {
        if (device == null || !hasBluetoothPermission()) return null
        val proxy = a2dpProxy ?: return null
        return runCatching {
            val getStatus = proxy.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java)
            val status = getStatus.invoke(proxy, device) ?: return@runCatching null
            val getConfig = status.javaClass.getMethod("getCodecConfig")
            val cfg = getConfig.invoke(status) as? BluetoothCodecConfig ?: return@runCatching null
            val codecName = when (cfg.codecType) {
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC -> "SBC"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC -> "AAC"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX -> "aptX"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX_HD -> "aptX HD"
                BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC -> "LDAC"
                7 -> "aptX Adaptive"
                else -> "HD Audio"
            }
            val bits = if (cfg.bitsPerSample == BluetoothCodecConfig.BITS_PER_SAMPLE_24) " 24-bit" else ""
            "$codecName$bits"
        }.getOrNull()
    }

    private fun refreshActiveCodecFromSystem() {
        val current = _activeState.value
        if (current.audioCodec != null || current.device == null || current.device.isMock) return
        val codec = resolveSystemA2dpCodec(bondedDeviceCache[current.device.id]) ?: return
        _activeState.value = current.copy(audioCodec = codec)
    }

    /** Runs a safe protocol verification sweep on the active vivo earbud (logs every chip ACK to logcat). */
    fun runVivoAncDiagnosticSweep() {
        scope.launch {
            refreshBondedDevices()
            val vivoReal = _bondedEarbuds.value.firstOrNull {
                it.profileType.brand == EarbudBrand.VIVO
            }
            if (vivoReal != null && (_activeState.value.device?.id != vivoReal.id || _activeState.value.connectionState != ConnectionState.CONNECTED)) {
                selectDevice(vivoReal)
                delay(2800)
            }
            val drv = currentDriver ?: return@launch
            drv.refreshStatus()
            delay(800)
            for (depth in listOf(VivoAncDepth.MILD, VivoAncDepth.NORMAL, VivoAncDepth.SMART, VivoAncDepth.DEEP)) {
                drv.setVivoAncDepth(depth)
                delay(650)
            }
            drv.refreshStatus()
        }
    }

    fun hasBluetoothPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        if (!hasBluetoothPermission()) {
            _bondedEarbuds.value = emptyList()
            return
        }
        val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter
        val bonded = adapter?.bondedDevices.orEmpty()

        val matched = mutableListOf<DiscoveredEarbud>()
        bondedDeviceCache.clear()
        for (dev in bonded) {
            val name = dev.name ?: continue
            val dedicated = DriverRegistry.matchFactory(name)
            val profileType = dedicated?.second
                ?: if (DriverRegistry.isGenericHeadphoneClass(dev.bluetoothClass)) {
                    EarbudProfileType.GENERIC_BT
                } else {
                    null
                }
                ?: continue
            val id = "bt-${dev.address}"
            bondedDeviceCache[id] = dev
            matched.add(
                DiscoveredEarbud(
                    id = id,
                    name = name,
                    macAddress = dev.address,
                    profileType = profileType,
                    isMock = false,
                    isBonded = true
                )
            )
        }
        // Keep dedicated vendor earbuds ahead of generic fallback headsets
        matched.sortBy { if (it.profileType == EarbudProfileType.GENERIC_BT) 1 else 0 }
        _bondedEarbuds.value = matched
        refreshConnectedDeviceIds()
    }

    @SuppressLint("MissingPermission")
    fun refreshConnectedDeviceIds() {
        if (!hasBluetoothPermission()) {
            _connectedDeviceIds.value = emptySet()
            syncEqOutputBypass()
            return
        }
        val a2dpMacs = runCatching {
            a2dpProxy?.connectedDevices?.map { it.address.uppercase() }?.toSet().orEmpty()
        }.getOrDefault(emptySet())

        val cur = _activeState.value
        val activeConnectedId = if (cur.device != null && !cur.device.isMock && cur.connectionState == ConnectionState.CONNECTED) {
            cur.device.id
        } else null

        val online = mutableSetOf<String>()
        for (bud in _bondedEarbuds.value) {
            if (bud.id == activeConnectedId ||
                bud.macAddress.uppercase() in a2dpMacs ||
                isDeviceConnected(bondedDeviceCache[bud.id])
            ) {
                online.add(bud.id)
            }
        }
        _connectedDeviceIds.value = online
        syncEqOutputBypass()
    }

    fun hasAnyRealEarbudConnected(): Boolean {
        val cur = _activeState.value
        if (cur.device != null && !cur.device.isMock && cur.connectionState == ConnectionState.CONNECTED) {
            return true
        }
        return _connectedDeviceIds.value.isNotEmpty()
    }

    fun wasRecentlyDisconnected(macAddress: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = recentDisconnectMsByMac[macAddress.uppercase()] ?: return false
        return (nowMs - last) in 0L..POST_DISCONNECT_QUIET_MS
    }

    private fun isSystemAudioActive(): Boolean {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return true
        if (am.isMusicActive ||
            am.mode == AudioManager.MODE_IN_CALL ||
            am.mode == AudioManager.MODE_IN_COMMUNICATION
        ) {
            return true
        }
        // Also count active playback on a dual-connected computer/tablet reported by vivo 0x8249 (status == 2)
        val cur = _activeState.value
        return cur.connectionState == ConnectionState.CONNECTED && cur.vivoDualDevices.any { it.status == 2 }
    }

    private fun syncEqOutputBypass() {
        val dev = activeDevice
        if (dev == null || dev.isMock) {
            eqController.setOutputBypassed(false)
            return
        }
        val hasRealOnline = _connectedDeviceIds.value.isNotEmpty() ||
            (_activeState.value.device?.isMock != true && _activeState.value.connectionState == ConnectionState.CONNECTED)
        eqController.setOutputBypassed(!hasRealOnline)
    }

    /**
     * Called when app returns to foreground (e.g. after HyperOS SmartPower froze background RFCOMM):
     * prefers any actively-connected real earbud immediately (avoiding 10s wait on an offline bud),
     * or restores the active device's control channel if BT audio is still alive.
     */
    fun ensureActiveDeviceConnected() {
        if (!hasBluetoothPermission()) return
        refreshBondedDevices()
        val current = activeDevice
        val connState = _activeState.value.connectionState

        // Auto-switch immediately to whichever paired earbud is actually connected on A2DP right now
        val onlineReal = findActivelyConnectedBondedEarbud()
        if (onlineReal != null &&
            (current == null || (!current.isMock && current.id != onlineReal.id && connState != ConnectionState.CONNECTED))
        ) {
            Log.d(TAG, "Foreground resume: auto-switching to online ${onlineReal.name}")
            recoveryAttempts = 0
            selectDevice(onlineReal, resetRecoveryCount = true)
            return
        }

        if (current == null || current.isMock) return
        if (connState == ConnectionState.CONNECTED ||
            connState == ConnectionState.CONNECTING ||
            connState == ConnectionState.HANDSHAKING
        ) {
            return
        }
        val btDev = bondedDeviceCache[current.id]
        if (isDeviceConnected(btDev)) {
            Log.d(TAG, "Foreground resume: ${current.name} BT audio alive, restoring control channel")
            recoveryAttempts = 0
            selectDevice(current, resetRecoveryCount = true)
        }
    }

    fun setPendingProximityDiscovery(discovery: ProximityDiscovery) {
        _pendingProximity.value = discovery
    }

    fun clearPendingProximity() {
        _pendingProximity.value = null
    }

    /**
     * Connects a nearby earbud discovered via BLE proximity scan:
     * - If already paired: attempts A2DP audio reconnect + immediately binds RFCOMM control driver
     * - If never paired before: opens system Bluetooth pairing settings cleanly
     */
    @SuppressLint("MissingPermission")
    fun connectProximityDevice(macAddress: String, displayName: String?) {
        _pendingProximity.value = null
        refreshBondedDevices()
        val targetMac = macAddress.uppercase()
        val bonded = _bondedEarbuds.value.firstOrNull { it.macAddress.uppercase() == targetMac }
            ?: displayName?.let { name ->
                _bondedEarbuds.value.firstOrNull { it.name.equals(name, ignoreCase = true) }
            }

        if (bonded != null) {
            val btDev = bondedDeviceCache[bonded.id]
            // Trigger A2DP audio connect via BluetoothA2dp.connect if exposed on this Android build
            val proxy = a2dpProxy
            if (proxy != null && btDev != null) {
                runCatching {
                    val connectMethod = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                    connectMethod.invoke(proxy, btDev)
                }
            }
            selectDevice(bonded, resetRecoveryCount = true)
            return
        }

        // Unpaired brand-new earbud -> guide user cleanly to system Bluetooth settings to bond
        runCatching {
            val btIntent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(btIntent)
        }
    }

    fun syncCompanionService() {
        if (hasBluetoothPermission() && _companionServiceEnabled.value) {
            EarbudCompanionService.start(appContext)
        } else {
            EarbudCompanionService.stop(appContext)
        }
    }

    fun selectDevice(
        device: DiscoveredEarbud,
        resetRecoveryCount: Boolean = true,
        userInitiated: Boolean = true
    ) {
        if (resetRecoveryCount) {
            recoveryAttempts = 0
        }
        manualDisconnectRequested = false
        recoveryJob?.cancel()
        recoveryJob = null
        connectJob?.cancel()

        activeDevice = device
        eqController.bindDevice(device.id)
        syncEqOutputBypass()

        // Immediately clear stale cross-brand fields (firmware, codec, battery, dual-devices, errors)
        // so switching vivo <-> Sony feels instantaneous and never leaks old brand telemetry.
        val initialCaps = when (device.profileType.brand) {
            EarbudBrand.VIVO -> com.liquidears.app.drivers.vivo.VivoEarbudDriver.vivoCapabilities()
            EarbudBrand.SONY -> com.liquidears.app.drivers.sony.SonyEarbudDriver.sonyCapabilities()
            EarbudBrand.GENERIC -> com.liquidears.app.core.model.EarbudCapabilities()
        }
        val initialHealth = batteryHealthTracker.peekEstimate(
            deviceKey = device.id,
            brand = device.profileType.brand,
            noiseMode = NoiseMode.ANC
        )
        _activeState.value = EarbudState(
            device = device,
            connectionState = ConnectionState.CONNECTING,
            transportLabel = if (device.isMock) "正在加载演示设备…" else "正在连接 ${device.name}…",
            batteryHealth = initialHealth,
            capabilities = initialCaps
        )

        connectJob = scope.launch {
            lifecycleMutex.withLock {
                currentDriver?.disconnect()
                collectorJob?.cancel()
                healthPollJob?.cancel()
                healthPollJob = null

                val driver: EarbudDriver = if (device.isMock) {
                    MockEarbudDriver(device.profileType.brand)
                } else {
                    val match = DriverRegistry.matchFactory(device.name)
                    if (match != null) {
                        match.first.createDriver()
                    } else if (device.profileType == EarbudProfileType.GENERIC_BT) {
                        DriverRegistry.createGenericDriver()
                    } else {
                        return@withLock
                    }
                }

                currentDriver = driver
                var hadConnectedOnce = false

                // Fast-path for offline earbuds resting in closed case:
                // Avoid blocking 10+ seconds on two doomed RFCOMM timeouts when Android BT already knows ACL is down.
                val btDevice = if (device.isMock) null else bondedDeviceCache[device.id]
                if (!device.isMock && btDevice != null && !isDeviceConnected(btDevice)) {
                    if (userInitiated) {
                        // Politely nudge A2DP reconnect in case the lid is open nearby
                        a2dpProxy?.let { proxy ->
                            runCatching {
                                val connectMethod = proxy.javaClass.getMethod("connect", BluetoothDevice::class.java)
                                connectMethod.invoke(proxy, btDevice)
                            }
                        }
                        delay(1800)
                    }
                    if (!isDeviceConnected(btDevice)) {
                        refreshConnectedDeviceIds()
                        _activeState.value = EarbudState(
                            device = device,
                            connectionState = ConnectionState.DISCONNECTED,
                            transportLabel = "未连接 · 耳机在盒或已关机",
                            batteryHealth = initialHealth,
                            capabilities = initialCaps,
                            lastError = null
                        )
                        EarbudsWidgetProvider.updateAllWidgets(appContext, _activeState.value)
                        return@withLock
                    }
                }

                collectorJob = scope.launch {
                    driver.state.collect { st ->
                        if (st.connectionState == ConnectionState.CONNECTED) {
                            hadConnectedOnce = true
                            recoveryAttempts = 0
                            recoveryJob?.cancel()
                            recoveryJob = null
                            if (!device.isMock && healthPollJob?.isActive != true) {
                                healthPollJob = scope.launch {
                                    var tickCount = 0
                                    while (true) {
                                        delay(60_000L) // 1-min audio-activity heartbeat (zero BT traffic)
                                        if (activeDevice?.id != device.id ||
                                            _activeState.value.connectionState != ConnectionState.CONNECTED
                                        ) break
                                        batteryHealthTracker.tickAudioActivity(
                                            deviceKey = device.id,
                                            isAudioActive = isSystemAudioActive()
                                        )
                                        tickCount++
                                        if (tickCount % 3 == 0) {
                                            runCatching { currentDriver?.refreshStatus() }
                                        }
                                    }
                                }
                            }
                        } else {
                            healthPollJob?.cancel()
                            healthPollJob = null
                        }
                        refreshConnectedDeviceIds()

                        val btDev = if (device.isMock) null else bondedDeviceCache[device.id]
                        val btOnline = !device.isMock && (st.connectionState == ConnectionState.CONNECTED || isDeviceConnected(btDev))
                        val codec = if (st.audioCodec == null && btOnline) {
                            resolveSystemA2dpCodec(btDev)
                        } else if (device.isMock || btOnline) {
                            st.audioCodec
                        } else {
                            null
                        }
                        val health = batteryHealthTracker.recordSample(
                            deviceKey = device.id,
                            brand = device.profileType.brand,
                            noiseMode = st.noiseMode,
                            battery = st.battery,
                            isAudioActive = device.isMock || isSystemAudioActive()
                        )
                        val enriched = st.copy(
                            audioCodec = codec,
                            batteryHealth = health
                        )
                        _activeState.value = enriched
                        EarbudsWidgetProvider.updateAllWidgets(appContext, enriched)

                        // If RFCOMM control socket dropped while system BT/A2DP audio is STILL alive,
                        // perform bounded gentle recovery instead of staying dead or flapping endlessly.
                        if (!device.isMock &&
                            !manualDisconnectRequested &&
                            activeDevice?.id == device.id &&
                            (st.connectionState == ConnectionState.DISCONNECTED ||
                                st.connectionState == ConnectionState.ERROR) &&
                            (hadConnectedOnce || st.connectionState == ConnectionState.ERROR)
                        ) {
                            maybeScheduleControlRecovery(device)
                        }
                    }
                }

                driver.connect(device, btDevice)
            }
        }
    }

    private fun maybeScheduleControlRecovery(device: DiscoveredEarbud) {
        if (recoveryJob?.isActive == true) return
        val btDev = bondedDeviceCache[device.id]
        val btStillAlive = isDeviceConnected(btDev)
        if (!btStillAlive) {
            _activeState.value = _activeState.value.copy(
                connectionState = ConnectionState.DISCONNECTED,
                transportLabel = "未连接 · 耳机在盒或已关机",
                lastError = null
            )
            refreshConnectedDeviceIds()
            return
        }
        if (recoveryAttempts >= MAX_AUTO_RETRIES) {
            val hint = if (device.profileType.brand == EarbudBrand.SONY) {
                "音频正常，但 Sony 控制通道被占用（建议强行停止官方 Sound Connect 后点右上角刷新）"
            } else {
                "音频正常，但耳机控制通道暂未响应（请点右上角刷新重试）"
            }
            _activeState.value = _activeState.value.copy(
                transportLabel = "仅音频已连 · 控制通道暂不可用",
                lastError = hint
            )
            return
        }

        val attempt = ++recoveryAttempts
        val backoffMs = when (attempt) {
            1 -> 1500L
            2 -> 3500L
            else -> 6500L
        }
        _activeState.value = _activeState.value.copy(
            transportLabel = "音频正常 · 控制通道重连中 ($attempt/$MAX_AUTO_RETRIES)…"
        )
        recoveryJob = scope.launch {
            delay(backoffMs)
            if (activeDevice?.id != device.id || manualDisconnectRequested) return@launch
            if (!isDeviceConnected(bondedDeviceCache[device.id])) {
                _activeState.value = _activeState.value.copy(
                    transportLabel = "蓝牙已断开"
                )
                return@launch
            }
            Log.d(TAG, "Auto-recovering control RFCOMM for ${device.name} (attempt $attempt/$MAX_AUTO_RETRIES)")
            selectDevice(device, resetRecoveryCount = false)
        }
    }

    @SuppressLint("MissingPermission")
    fun onBluetoothDeviceConnected(device: BluetoothDevice): DiscoveredEarbud? {
        if (!hasBluetoothPermission()) return null
        val name = device.name ?: return null
        val dedicated = DriverRegistry.matchFactory(name)
        val profileType = dedicated?.second
            ?: if (DriverRegistry.isGenericHeadphoneClass(device.bluetoothClass)) {
                EarbudProfileType.GENERIC_BT
            } else {
                null
            }
            ?: return null
        refreshBondedDevices()
        val discovered = DiscoveredEarbud(
            id = "bt-${device.address}",
            name = name,
            macAddress = device.address,
            profileType = profileType,
            isMock = false,
            isBonded = true
        )
        bondedDeviceCache[discovered.id] = device
        // Avoid redundant reconnect if this exact device is already connected or connecting
        val cur = _activeState.value
        if (cur.device?.id == discovered.id &&
            (cur.connectionState == ConnectionState.CONNECTED ||
                cur.connectionState == ConnectionState.CONNECTING ||
                cur.connectionState == ConnectionState.HANDSHAKING)
        ) {
            return discovered
        }
        selectDevice(discovered, resetRecoveryCount = true)
        return discovered
    }

    @SuppressLint("MissingPermission")
    fun onBluetoothDeviceDisconnected(device: BluetoothDevice) {
        recentDisconnectMsByMac[device.address.uppercase()] = System.currentTimeMillis()
        refreshConnectedDeviceIds()
        val activeMac = _activeState.value.device?.macAddress
        if (activeMac != null && device.address.equals(activeMac, ignoreCase = true)) {
            manualDisconnectRequested = true
            recoveryJob?.cancel()
            recoveryJob = null
            connectJob?.cancel()
            scope.launch {
                lifecycleMutex.withLock {
                    currentDriver?.disconnect()
                }
                val updated = _activeState.value.copy(
                    connectionState = ConnectionState.DISCONNECTED,
                    transportLabel = "蓝牙已断开",
                    audioCodec = null,
                    lastError = null
                )
                _activeState.value = updated
                EarbudsWidgetProvider.updateAllWidgets(appContext, updated)
                refreshConnectedDeviceIds()
            }
        }
    }

    fun disconnectActive() {
        manualDisconnectRequested = true
        recoveryJob?.cancel()
        recoveryJob = null
        connectJob?.cancel()
        scope.launch {
            lifecycleMutex.withLock {
                currentDriver?.disconnect()
            }
        }
    }

    fun refreshActive() {
        val current = activeDevice
        val st = _activeState.value
        if (current != null && !current.isMock && st.connectionState != ConnectionState.CONNECTED) {
            refreshBondedDevices()
            selectDevice(current, resetRecoveryCount = true)
            return
        }
        scope.launch { currentDriver?.refreshStatus() }
    }

    fun setNoiseMode(mode: NoiseMode) {
        scope.launch { currentDriver?.setNoiseMode(mode) }
    }

    fun cycleNoiseMode() {
        val next = when (_activeState.value.noiseMode) {
            NoiseMode.ANC -> NoiseMode.TRANSPARENCY
            NoiseMode.TRANSPARENCY -> NoiseMode.OFF
            NoiseMode.OFF -> NoiseMode.ANC
        }
        setNoiseMode(next)
    }

    fun setVivoAncDepth(depth: VivoAncDepth) {
        scope.launch { currentDriver?.setVivoAncDepth(depth) }
    }

    fun setVivoTransparencyMode(mode: VivoTransparencyMode) {
        scope.launch { currentDriver?.setVivoTransparencyMode(mode) }
    }

    fun setVivoWireProfile(profile: VivoWireProfile) {
        scope.launch { currentDriver?.setVivoWireProfile(profile) }
    }

    fun setSpatialAudio(enabled: Boolean) {
        scope.launch { currentDriver?.setSpatialAudio(enabled) }
    }

    fun setLowLatency(enabled: Boolean) {
        scope.launch { currentDriver?.setLowLatency(enabled) }
    }

    fun setVivoDeepX(mode: VivoDeepXMode) {
        scope.launch { currentDriver?.setVivoDeepX(mode) }
    }

    fun setVivoDoubleTap(isLeft: Boolean, action: VivoTapAction) {
        scope.launch { currentDriver?.setVivoDoubleTap(isLeft, action) }
    }

    fun setVivoLongPress(action: VivoLongPressAction) {
        scope.launch { currentDriver?.setVivoLongPress(action) }
    }

    fun setFindEarbuds(ringing: Boolean) {
        scope.launch { currentDriver?.setFindEarbuds(ringing) }
    }

    fun setSonyAmbient(
        mode: NoiseMode,
        windReduction: Boolean,
        ambientLevel: Int,
        focusOnVoice: Boolean
    ) {
        scope.launch {
            currentDriver?.setSonyAmbient(mode, windReduction, ambientLevel, focusOnVoice)
        }
    }

    fun setSonyDseeHx(enabled: Boolean) {
        scope.launch { currentDriver?.setSonyDseeHx(enabled) }
    }

    fun setSonyLinkPriority(priority: SonyLinkPriority) {
        scope.launch { currentDriver?.setSonyLinkPriority(priority) }
    }

    fun setSonyEqPreset(preset: SonyEqPreset) {
        scope.launch { currentDriver?.setSonyEqPreset(preset) }
    }

    fun setSonyAutoPowerOff(setting: SonyAutoPowerOff) {
        scope.launch { currentDriver?.setSonyAutoPowerOff(setting) }
    }

    fun setSonyTouchAssign(left: SonyTouchPreset, right: SonyTouchPreset) {
        scope.launch { currentDriver?.setSonyTouchAssign(left, right) }
    }

    fun setSonyPauseWhenTakenOff(enabled: Boolean) {
        scope.launch { currentDriver?.setSonyPauseWhenTakenOff(enabled) }
    }

    fun sendRawHex(hex: String) {
        scope.launch { currentDriver?.sendRawHex(hex) }
    }

    fun clearLogs() {
        currentDriver?.clearLogs()
    }

    fun resetBatteryHealthHistory() {
        val dev = activeDevice ?: return
        batteryHealthTracker.resetHistory(dev.id)
        _activeState.value = _activeState.value.copy(
            batteryHealth = batteryHealthTracker.peekEstimate(
                deviceKey = dev.id,
                brand = dev.profileType.brand,
                noiseMode = _activeState.value.noiseMode
            )
        )
    }

    // ---- 10-band Global EQ Tuner controls ----
    fun setEqEnabled(enabled: Boolean) = eqController.setEnabled(enabled)
    fun selectEqPreset(preset: GlobalEqPreset) = eqController.selectPreset(preset)
    fun setEqBandGain(bandIndex: Int, gainDb: Float) = eqController.setBandGain(bandIndex, gainDb)
    fun setEqAutoPreAmp(enabled: Boolean) = eqController.setAutoPreAmp(enabled)
    fun resetEqFlat() = eqController.resetFlat()

    fun setAutoPopupEnabled(enabled: Boolean) {
        _autoPopupEnabled.value = enabled
        prefs.edit().putBoolean(KEY_AUTO_POPUP, enabled).apply()
    }

    fun setCompanionServiceEnabled(enabled: Boolean) {
        _companionServiceEnabled.value = enabled
        prefs.edit().putBoolean(KEY_COMPANION_SERVICE, enabled).apply()
        syncCompanionService()
    }

    fun setProximityScanEnabled(enabled: Boolean) {
        _proximityScanEnabled.value = enabled
        prefs.edit().putBoolean(KEY_PROXIMITY_SCAN, enabled).apply()
        if (enabled && !_companionServiceEnabled.value) {
            setCompanionServiceEnabled(true)
        } else {
            syncCompanionService()
        }
    }

    companion object {
        private const val TAG = "LiquidEars"
        private const val KEY_AUTO_POPUP = "auto_popup_enabled"
        private const val KEY_COMPANION_SERVICE = "companion_service_enabled"
        private const val KEY_PROXIMITY_SCAN = "proximity_scan_enabled"
        private const val MAX_AUTO_RETRIES = 3
        private const val POST_DISCONNECT_QUIET_MS = 180_000L
    }
}
