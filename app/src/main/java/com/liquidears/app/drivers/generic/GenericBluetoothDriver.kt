package com.liquidears.app.drivers.generic

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.util.Log
import com.liquidears.app.core.driver.EarbudDriver
import com.liquidears.app.core.driver.EarbudDriverFactory
import com.liquidears.app.core.model.BatteryTopology
import com.liquidears.app.core.model.ConnectionState
import com.liquidears.app.core.model.DiscoveredEarbud
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.EarbudCapabilities
import com.liquidears.app.core.model.EarbudProfileType
import com.liquidears.app.core.model.EarbudState
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.ProtocolLogDirection
import com.liquidears.app.core.model.ProtocolLogEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Fallback driver for any standard Bluetooth headphones / earbuds without a dedicated vendor protocol.
 * Reads standard Android HFP/BAS system battery level via BluetoothDevice.getBatteryLevel()
 * so any future Bluetooth headset gets instant battery monitoring + per-device 10-band EQ.
 */
class GenericBluetoothDriverFactory : EarbudDriverFactory {
    override val brand: EarbudBrand = EarbudBrand.GENERIC

    // Generic driver is selected explicitly via BluetoothClass fallback in BluetoothEarbudManager,
    // never stealing name matches from dedicated vendor drivers.
    override fun matchProfile(deviceName: String?): EarbudProfileType? = null

    override fun createDriver(): EarbudDriver = GenericBluetoothDriver()
}

class GenericBluetoothDriver : EarbudDriver {
    override val brand: EarbudBrand = EarbudBrand.GENERIC

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private var btDevice: BluetoothDevice? = null

    private val _state = MutableStateFlow(
        EarbudState(capabilities = EarbudCapabilities())
    )
    override val state: StateFlow<EarbudState> = _state.asStateFlow()

    @SuppressLint("MissingPermission")
    override suspend fun connect(device: DiscoveredEarbud, bluetoothDevice: BluetoothDevice?) {
        disconnect()
        btDevice = bluetoothDevice
        _state.update {
            it.copy(
                device = device,
                connectionState = ConnectionState.CONNECTING,
                protocolVerified = false,
                settingsSynced = false,
                transportLabel = "正在连接通用蓝牙协议…",
                capabilities = EarbudCapabilities(),
                lastError = null
            )
        }

        if (bluetoothDevice == null) {
            _state.update {
                it.copy(
                    connectionState = ConnectionState.DISCONNECTED,
                    transportLabel = "未连接",
                    lastError = "缺少底层蓝牙设备句柄"
                )
            }
            return
        }

        val connected = readIsConnected(bluetoothDevice)
        if (!connected) {
            _state.update {
                it.copy(
                    connectionState = ConnectionState.DISCONNECTED,
                    transportLabel = "未连接 · 耳机未在线",
                    lastError = null
                )
            }
            return
        }

        _state.update {
            it.copy(
                connectionState = ConnectionState.CONNECTED,
                protocolVerified = true,
                settingsSynced = true,
                transportLabel = "已连接 · 标准蓝牙 (HFP 电量 + 独立 EQ)",
                lastError = null
            )
        }
        log(ProtocolLogDirection.INFO, "已接入通用蓝牙模式: ${device.name} (${device.macAddress})")
        refreshStatus()

        pollJob = scope.launch {
            while (isActive) {
                delay(30_000L)
                val dev = btDevice ?: break
                if (!readIsConnected(dev)) {
                    _state.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            transportLabel = "蓝牙已断开",
                            battery = it.battery.markAllStale()
                        )
                    }
                    break
                }
                readAndApplyBattery(dev)
            }
        }
    }

    override suspend fun disconnect() {
        pollJob?.cancel()
        pollJob = null
        btDevice = null
        _state.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTED,
                protocolVerified = false,
                settingsSynced = false,
                transportLabel = "未连接",
                battery = it.battery.markAllStale()
            )
        }
    }

    override suspend fun refreshStatus() {
        val dev = btDevice ?: return
        readAndApplyBattery(dev)
    }

    override suspend fun setNoiseMode(mode: NoiseMode) {
        log(ProtocolLogDirection.INFO, "通用蓝牙设备不支持厂商私有降噪协议，请在耳机本体按键切换")
    }

    override suspend fun sendRawHex(hex: String): Boolean {
        log(ProtocolLogDirection.INFO, "通用蓝牙模式无私有 RFCOMM 通道")
        return false
    }

    override fun clearLogs() {
        _state.update { it.copy(protocolLogs = emptyList()) }
    }

    private fun readAndApplyBattery(device: BluetoothDevice) {
        val level = readStandardBatteryLevel(device)
        if (level != null && level in 0..100) {
            log(ProtocolLogDirection.RX, "系统标准 HFP/BAS 电量 -> $level%")
            _state.update { st ->
                st.copy(
                    battery = BatteryTopology(
                        left = st.battery.left.merge(level, newCharging = false),
                        right = st.battery.right.merge(level, newCharging = false),
                        case = st.battery.case.markStale()
                    )
                )
            }
        } else {
            log(ProtocolLogDirection.INFO, "当前耳机暂未通过系统 HFP 上报电量")
        }
    }

    private fun readIsConnected(device: BluetoothDevice): Boolean {
        return runCatching {
            val m = device.javaClass.getMethod("isConnected")
            m.invoke(device) as? Boolean ?: false
        }.getOrDefault(false)
    }

    private fun readStandardBatteryLevel(device: BluetoothDevice): Int? {
        return runCatching {
            val m = device.javaClass.getMethod("getBatteryLevel")
            (m.invoke(device) as? Int)?.takeIf { it in 0..100 }
        }.getOrNull()
    }

    private fun log(dir: ProtocolLogDirection, summary: String) {
        Log.d("LiquidEars", "[GENERIC][${dir.name}] $summary")
        _state.update { st ->
            st.copy(
                protocolLogs = (st.protocolLogs + ProtocolLogEntry(direction = dir, summary = summary))
                    .takeLast(80)
            )
        }
    }
}
