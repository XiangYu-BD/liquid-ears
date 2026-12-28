package com.liquidears.app.core.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import com.liquidears.app.core.driver.DriverRegistry
import com.liquidears.app.core.model.DiscoveredEarbud
import com.liquidears.app.core.model.EarbudProfileType
import com.liquidears.app.core.model.ProximityDiscovery
import com.liquidears.app.drivers.vivo.VivoGaiaProtocol
import java.util.concurrent.ConcurrentHashMap

/**
 * Ultra-low-power BLE proximity scanner for discovering UNPAIRED nearby vivo/Sony earbuds.
 * Already-bonded earbuds rely on real Classic BT ACL connection to trigger the AirPods-style card
 * (avoiding closed-lid charging-case heartbeat beacons that caused false popups on vivo TWS 3 Pro).
 * Runs only while the screen is ON and no bonded earbud is currently connected.
 */
class BleProximityScanner(
    private val context: Context,
    private val bondedProvider: () -> List<DiscoveredEarbud>,
    private val isAlreadyConnectedProvider: (String) -> Boolean,
    private val isAnyEarbudConnectedProvider: () -> Boolean = { false },
    private val wasRecentlyDisconnectedProvider: (String) -> Boolean = { false },
    private val onProximityDiscovered: (ProximityDiscovery) -> Unit
) {

    private var scanner: BluetoothLeScanner? = null
    @Volatile
    private var scanning: Boolean = false
    private val lastAlertByMac = ConcurrentHashMap<String, Long>()

    private val callback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (r in results) handleResult(r)
        }

        override fun onScanFailed(errorCode: Int) {
            if (errorCode == SCAN_FAILED_ALREADY_STARTED) {
                scanning = true
                Log.d(TAG, "BLE proximity scan already active")
            } else {
                Log.w(TAG, "BLE proximity scan failed with errorCode=$errorCode")
                scanning = false
            }
        }
    }

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @Synchronized
    @SuppressLint("MissingPermission")
    fun start() {
        if (scanning || !hasScanPermission()) return
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = btManager.adapter ?: return
        if (!adapter.isEnabled) return
        val leScanner = adapter.bluetoothLeScanner ?: return

        val filters = buildList {
            // vivo TWS FastPair new & legacy manufacturer IDs (unpaired new-device discovery)
            add(ScanFilter.Builder().setManufacturerData(VivoGaiaProtocol.FASTPAIR_UUID_NEW, byteArrayOf()).build())
            add(ScanFilter.Builder().setManufacturerData(VivoGaiaProtocol.FASTPAIR_UUID_LEGACY, byteArrayOf()).build())
            // Google Fast Pair service UUID (Sony WF-1000XM3 & modern TWS buds)
            add(ScanFilter.Builder().setServiceData(FAST_PAIR_SERVICE_UUID, byteArrayOf()).build())
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()

        runCatching {
            leScanner.startScan(filters, settings, callback)
            scanner = leScanner
            scanning = true
            Log.d(TAG, "Started BLE proximity scan (${filters.size} hardware filters)")
        }.onFailure { err ->
            Log.w(TAG, "Failed to start BLE proximity scan: ${err.message}")
            scanning = false
        }
    }

    @Synchronized
    @SuppressLint("MissingPermission")
    fun stop() {
        if (!scanning) return
        runCatching { scanner?.stopScan(callback) }
        scanning = false
        Log.d(TAG, "Stopped BLE proximity scan")
    }

    @SuppressLint("MissingPermission")
    private fun handleResult(result: ScanResult) {
        val rssi = result.rssi
        if (rssi < PROXIMITY_RSSI_THRESHOLD_DBM) return

        val record = result.scanRecord ?: return
        val bondedList = bondedProvider()
        val bondedByMac = bondedList.associateBy { it.macAddress.uppercase() }

        // 1. Check vivo FastPair Manufacturer Data (0x0837 / 0x8486)
        // Parse raw scanRecord.bytes first (required on Android 16/17 SDK > 35, matching official vivo APK H0.a.b)
        val rawBytes = record.bytes
        val msdNew = extractManufacturerDataFromRaw(rawBytes, VivoGaiaProtocol.FASTPAIR_UUID_NEW)
            ?: record.getManufacturerSpecificData(VivoGaiaProtocol.FASTPAIR_UUID_NEW)
        val msdLegacy = extractManufacturerDataFromRaw(rawBytes, VivoGaiaProtocol.FASTPAIR_UUID_LEGACY)
            ?: record.getManufacturerSpecificData(VivoGaiaProtocol.FASTPAIR_UUID_LEGACY)
        val vivoMatch = matchVivoFastPair(msdNew, VivoGaiaProtocol.FASTPAIR_UUID_NEW)
            ?: matchVivoFastPair(msdLegacy, VivoGaiaProtocol.FASTPAIR_UUID_LEGACY)

        if (vivoMatch != null) {
            val mac = (vivoMatch.macAddress ?: result.device?.address ?: return).uppercase()
            val bonded = bondedByMac[mac]
            // Already-bonded vivo earbuds periodically emit 0x0837 beacons even with the charging case CLOSED;
            // let real Bluetooth ACL connection trigger the live-battery popup card instead of false-triggering here.
            if (bonded != null) return
            emitIfCooledDown(
                ProximityDiscovery(
                    macAddress = mac,
                    displayName = "vivo TWS 耳机",
                    profileType = EarbudProfileType.VIVO_TWS_3_PRO,
                    rssi = rssi,
                    isBonded = false
                )
            )
            return
        }

        // 2. Discover brand-new unpaired supported earbuds advertising their name over BLE
        val addr = result.device?.address?.uppercase() ?: return
        if (bondedByMac.containsKey(addr)) return
        val advName = record.deviceName ?: runCatching { result.device?.name }.getOrNull()
        val nameMatch = advName?.let { DriverRegistry.matchFactory(it) }
        if (nameMatch != null) {
            emitIfCooledDown(
                ProximityDiscovery(
                    macAddress = addr,
                    displayName = advName,
                    profileType = nameMatch.second,
                    rssi = rssi,
                    isBonded = false
                )
            )
        }
    }

    private fun emitIfCooledDown(discovery: ProximityDiscovery) {
        val now = System.currentTimeMillis()
        val last = lastAlertByMac[discovery.macAddress] ?: 0L
        if (shouldSuppressProximityAlert(
                isBonded = discovery.isBonded,
                isAnyEarbudConnected = isAnyEarbudConnectedProvider(),
                isTargetConnected = isAlreadyConnectedProvider(discovery.macAddress),
                wasRecentlyDisconnected = wasRecentlyDisconnectedProvider(discovery.macAddress),
                nowMs = now,
                lastAlertMs = last
            )
        ) {
            return
        }
        lastAlertByMac[discovery.macAddress] = now
        Log.d(TAG, "Proximity discovered: ${discovery.displayName} (${discovery.macAddress}) RSSI=${discovery.rssi}dBm bonded=${discovery.isBonded}")
        onProximityDiscovered(discovery)
    }

    companion object {
        private const val TAG = "LiquidEarsBLE"
        private const val PROXIMITY_RSSI_THRESHOLD_DBM = -62
        const val COOLDOWN_MS = 600_000L

        fun shouldSuppressProximityAlert(
            isBonded: Boolean,
            isAnyEarbudConnected: Boolean,
            isTargetConnected: Boolean,
            wasRecentlyDisconnected: Boolean,
            nowMs: Long,
            lastAlertMs: Long
        ): Boolean {
            if (isBonded) return true
            if (isAnyEarbudConnected || isTargetConnected || wasRecentlyDisconnected) return true
            if (lastAlertMs > 0L && (nowMs - lastAlertMs) < COOLDOWN_MS) return true
            return false
        }
        val FAST_PAIR_SERVICE_UUID: ParcelUuid by lazy {
            ParcelUuid.fromString("0000FE2C-0000-1000-8000-00805F9B34FB")
        }

        /**
         * Parses raw BLE advertising TLV packets directly for AD type 0xFF (Manufacturer Specific Data)
         * matching [companyId] (little-endian), matching official com.vivo.vivotws behavior on Android 16/17 (SDK > 35).
         */
        fun extractManufacturerDataFromRaw(rawBytes: ByteArray?, companyId: Int): ByteArray? {
            if (rawBytes == null || rawBytes.isEmpty()) return null
            val targetLo = (companyId and 0xFF).toByte()
            val targetHi = ((companyId shr 8) and 0xFF).toByte()
            var offset = 0
            while (offset < rawBytes.size) {
                val len = rawBytes[offset].toInt() and 0xFF
                if (len == 0) break
                val typeIdx = offset + 1
                if (typeIdx >= rawBytes.size) break
                val adType = rawBytes[typeIdx].toInt() and 0xFF
                val dataStart = offset + 2
                val dataLen = len - 1
                if (dataStart + dataLen > rawBytes.size) break
                if (adType == 0xFF && dataLen >= 2 &&
                    rawBytes[dataStart] == targetLo &&
                    rawBytes[dataStart + 1] == targetHi
                ) {
                    return rawBytes.copyOfRange(dataStart + 2, dataStart + dataLen)
                }
                offset += len + 1
            }
            return null
        }

        /**
         * Android's ScanRecord.getManufacturerSpecificData(companyId) strips the 2-byte company ID,
         * so we prepend little-endian companyId before delegating to VivoGaiaProtocol.
         */
        fun matchVivoFastPair(payload: ByteArray?, companyId: Int): VivoGaiaProtocol.FastPairIdentity? {
            if (payload == null || payload.size < 2) return null
            val withCompany = ByteArray(payload.size + 2)
            withCompany[0] = (companyId and 0xFF).toByte()
            withCompany[1] = ((companyId shr 8) and 0xFF).toByte()
            payload.copyInto(withCompany, destinationOffset = 2)
            return VivoGaiaProtocol.parseFastPairManufacturerData(withCompany)
        }
    }
}
