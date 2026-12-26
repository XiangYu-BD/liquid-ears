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
 * Ultra-low-power BLE proximity scanner for AirPods-style "open lid near phone -> popup to connect".
 * Uses hardware ScanFilters (vivo 0x0837 / 0x8486 Manufacturer Data + Google Fast Pair 0xFE2C)
 * and only runs while the screen is ON to avoid standby battery drain.
 */
class BleProximityScanner(
    private val context: Context,
    private val bondedProvider: () -> List<DiscoveredEarbud>,
    private val isAlreadyConnectedProvider: (String) -> Boolean,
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
            // vivo TWS FastPair new & legacy manufacturer IDs
            add(ScanFilter.Builder().setManufacturerData(VivoGaiaProtocol.FASTPAIR_UUID_NEW, byteArrayOf()).build())
            add(ScanFilter.Builder().setManufacturerData(VivoGaiaProtocol.FASTPAIR_UUID_LEGACY, byteArrayOf()).build())
            // Google Fast Pair service UUID (Sony WF-1000XM3 & modern TWS buds)
            add(ScanFilter.Builder().setServiceData(FAST_PAIR_SERVICE_UUID, byteArrayOf()).build())
            // Direct MAC match for user's already-bonded supported earbuds
            for (bud in bondedProvider()) {
                runCatching {
                    add(ScanFilter.Builder().setDeviceAddress(bud.macAddress).build())
                }
            }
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
            val name = bonded?.name ?: "vivo TWS 耳机"
            val profile = bonded?.profileType ?: EarbudProfileType.VIVO_TWS_3_PRO
            emitIfCooledDown(
                ProximityDiscovery(
                    macAddress = mac,
                    displayName = name,
                    profileType = profile,
                    rssi = rssi,
                    isBonded = bonded != null
                )
            )
            return
        }

        // 2. Check bonded Sony/vivo BLE adv or Google Fast Pair 0xFE2C with recognizable name/MAC
        val addr = result.device?.address?.uppercase() ?: return
        val advName = record.deviceName ?: runCatching { result.device?.name }.getOrNull()
        val bonded = bondedByMac[addr]
        if (bonded != null) {
            emitIfCooledDown(
                ProximityDiscovery(
                    macAddress = addr,
                    displayName = bonded.name,
                    profileType = bonded.profileType,
                    rssi = rssi,
                    isBonded = true
                )
            )
            return
        }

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
        if (isAlreadyConnectedProvider(discovery.macAddress)) return
        val now = System.currentTimeMillis()
        val last = lastAlertByMac[discovery.macAddress] ?: 0L
        if (now - last < COOLDOWN_MS) return
        lastAlertByMac[discovery.macAddress] = now
        Log.d(TAG, "Proximity discovered: ${discovery.displayName} (${discovery.macAddress}) RSSI=${discovery.rssi}dBm bonded=${discovery.isBonded}")
        onProximityDiscovered(discovery)
    }

    companion object {
        private const val TAG = "LiquidEarsBLE"
        private const val PROXIMITY_RSSI_THRESHOLD_DBM = -66
        private const val COOLDOWN_MS = 45_000L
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
