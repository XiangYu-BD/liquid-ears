package com.liquidears.app.drivers.vivo

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.util.Log
import com.liquidears.app.core.driver.EarbudDriver
import com.liquidears.app.core.driver.EarbudDriverFactory
import com.liquidears.app.core.model.ConnectionState
import com.liquidears.app.core.model.DiscoveredEarbud
import com.liquidears.app.core.model.EarbudBrand
import com.liquidears.app.core.model.EarbudCapabilities
import com.liquidears.app.core.model.EarbudProfileType
import com.liquidears.app.core.model.EarbudState
import com.liquidears.app.core.model.NoiseMode
import com.liquidears.app.core.model.ProtocolLogDirection
import com.liquidears.app.core.model.ProtocolLogEntry
import com.liquidears.app.core.model.VivoAncDepth
import com.liquidears.app.core.model.VivoDeepXMode
import com.liquidears.app.core.model.VivoLongPressAction
import com.liquidears.app.core.model.VivoTapAction
import com.liquidears.app.core.model.VivoTransparencyMode
import com.liquidears.app.core.model.VivoWireProfile
import com.liquidears.app.core.model.parseHexBytes
import com.liquidears.app.core.model.toHexString
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class VivoEarbudDriverFactory : EarbudDriverFactory {
    override val brand: EarbudBrand = EarbudBrand.VIVO

    override fun matchProfile(deviceName: String?): EarbudProfileType? {
        if (deviceName.isNullOrBlank()) return null
        val normalized = deviceName.lowercase().filter { it.isLetterOrDigit() }
        if (!normalized.startsWith("vivotws") && !normalized.startsWith("iqootws")) return null
        return if (normalized.contains("tws3pro")) {
            EarbudProfileType.VIVO_TWS_3_PRO
        } else {
            EarbudProfileType.VIVO_TWS_GENERIC
        }
    }

    override fun createDriver(): EarbudDriver = VivoEarbudDriver()
}

class VivoEarbudDriver : EarbudDriver {
    override val brand: EarbudBrand = EarbudBrand.VIVO

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val decoder = VivoGaiaProtocol.StreamDecoder()

    private var socket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null
    private var readerJob: Job? = null
    private var handshakeWaiter: CompletableDeferred<Boolean>? = null

    private val _state = MutableStateFlow(
        EarbudState(
            capabilities = vivoCapabilities()
        )
    )
    override val state: StateFlow<EarbudState> = _state.asStateFlow()

    @SuppressLint("MissingPermission")
    override suspend fun connect(device: DiscoveredEarbud, bluetoothDevice: BluetoothDevice?) {
        disconnect()
        val initialProfile = selectDefaultProfile(device.name)
        _state.update {
            it.copy(
                device = device,
                connectionState = ConnectionState.CONNECTING,
                protocolVerified = false,
                settingsSynced = false,
                transportLabel = "正在建立 GAIA RFCOMM 通道…",
                vivoWireProfile = initialProfile,
                capabilities = vivoCapabilities(),
                lastError = null
            )
        }
        log(ProtocolLogDirection.INFO, "连接 ${device.name} (${device.macAddress}) · Profile=${initialProfile.label}")

        if (bluetoothDevice == null) {
            setError("缺少底层 BluetoothDevice 对象")
            return
        }

        val btSocket = withContext(Dispatchers.IO) {
            try {
                bluetoothDevice.createRfcommSocketToServiceRecord(VivoGaiaProtocol.RFCOMM_UUID)
                    .apply { connect() }
            } catch (secureErr: Exception) {
                log(ProtocolLogDirection.INFO, "安全 RFCOMM 连接失败，尝试非加密 RFCOMM: ${secureErr.message}")
                try {
                    bluetoothDevice.createInsecureRfcommSocketToServiceRecord(VivoGaiaProtocol.RFCOMM_UUID)
                        .apply { connect() }
                } catch (insecureErr: Exception) {
                    log(ProtocolLogDirection.ERR, "RFCOMM 建立失败: ${insecureErr.message}")
                    setError("未能连上耳机控制通道，请确认耳机已开盖并连上手机蓝牙")
                    null
                }
            }
        } ?: return

        socket = btSocket
        outputStream = btSocket.outputStream
        decoder.reset()

        _state.update {
            it.copy(
                connectionState = ConnectionState.HANDSHAKING,
                transportLabel = "GAIA 握手中 (0x0300)…"
            )
        }

        startReaderLoop(btSocket, btSocket.inputStream)

        val deferred = CompletableDeferred<Boolean>()
        handshakeWaiter = deferred
        sendBytes(VivoGaiaProtocol.buildHandshake(), "GAIA 握手 0x0300 (v4)")
        val accepted = withTimeoutOrNull(2500L) { deferred.await() } == true
        handshakeWaiter = null

        if (socket !== btSocket) return

        if (!accepted) {
            log(ProtocolLogDirection.ERR, "握手 0x8300 超时 — 仍保持连接并尝试继续查询，可在协议实验室切换 Profile")
        }

        _state.update {
            it.copy(
                connectionState = ConnectionState.CONNECTED,
                protocolVerified = accepted,
                transportLabel = if (accepted) "已连接 · GAIA 协议就绪" else "已连接 · 协议待确认",
                lastError = null
            )
        }

        runInitSequence(_state.value.vivoWireProfile)
    }

    override suspend fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        runCatching { socket?.close() }
        socket = null
        outputStream = null
        decoder.reset()
        _state.update {
            it.copy(
                connectionState = ConnectionState.DISCONNECTED,
                protocolVerified = false,
                settingsSynced = false,
                transportLabel = "未连接",
                battery = it.battery.markAllStale(),
                findEarbudsRinging = false
            )
        }
    }

    override suspend fun refreshStatus() {
        val profile = _state.value.vivoWireProfile
        sendBytes(VivoGaiaProtocol.buildQueryBattery(), "查询电量 0x0207 (恒 v4)")
        delay(80)
        sendBytes(VivoGaiaProtocol.buildQueryNoiseMode(profile), "查询降噪 0x0230 (v${profile.gaiaVersion})")
        delay(80)
        sendBytes(VivoGaiaProtocol.buildQueryFirmware(profile), "查询固件 0x021C")
        delay(80)
        sendBytes(VivoGaiaProtocol.buildQueryModel(profile), "查询型号 0x021B")
        delay(80)
        sendBytes(
            VivoGaiaProtocol.encodeFrame(profile.gaiaVersion, VivoGaiaProtocol.VENDOR_VIVO, VivoGaiaProtocol.CMD_QUERY_EQ),
            "查询 DeepX 音效 0x0218"
        )
        delay(80)
        sendBytes(VivoGaiaProtocol.buildQueryWearing(profile), "查询佩戴状态 0x020D")
        delay(80)
        sendBytes(VivoGaiaProtocol.buildQuerySpatialAudio(profile), "查询空间音频 0x0239")
        delay(80)
        sendBytes(VivoGaiaProtocol.buildQueryLowLatency(profile), "查询低延迟 0x0251")
        delay(80)
        sendBytes(VivoGaiaProtocol.buildQueryDoubleTap(profile), "查询双击手势 0x0202")
        delay(80)
        sendBytes(VivoGaiaProtocol.buildQueryTouchButton(profile), "查询长按手势 0x0250")
        delay(80)
        sendBytes(VivoGaiaProtocol.buildQueryMultiConnect(profile), "查询双设备列表 0x0249")
        delay(220)
        if (_state.value.connectionState == ConnectionState.CONNECTED) {
            _state.update { it.copy(settingsSynced = true) }
        }
    }

    override suspend fun setNoiseMode(mode: NoiseMode) {
        val current = _state.value
        val frame = VivoGaiaProtocol.buildSetNoiseMode(
            mode = mode,
            profile = current.vivoWireProfile,
            ancDepth = current.vivoAncDepth,
            transparencyMode = current.vivoTransparencyMode
        )
        _state.update { it.copy(noiseMode = mode) }
        sendBytes(frame, "切换降噪 -> ${mode.label} (0x0130)")
    }

    override suspend fun setVivoAncDepth(depth: VivoAncDepth) {
        val current = _state.value
        _state.update { it.copy(vivoAncDepth = depth, noiseMode = NoiseMode.ANC) }
        val frame = VivoGaiaProtocol.buildSetNoiseMode(
            mode = NoiseMode.ANC,
            profile = current.vivoWireProfile,
            ancDepth = depth,
            transparencyMode = current.vivoTransparencyMode
        )
        sendBytes(frame, "设置 vivo 降噪深度 -> ${depth.label} (0x${"%02X".format(depth.wireByte)})")
    }

    override suspend fun setVivoTransparencyMode(mode: VivoTransparencyMode) {
        val current = _state.value
        _state.update { it.copy(vivoTransparencyMode = mode, noiseMode = NoiseMode.TRANSPARENCY) }
        val frame = VivoGaiaProtocol.buildSetNoiseMode(
            mode = NoiseMode.TRANSPARENCY,
            profile = current.vivoWireProfile,
            ancDepth = current.vivoAncDepth,
            transparencyMode = mode
        )
        sendBytes(frame, "设置 vivo 通透模式 -> ${mode.label} (0x${"%02X".format(mode.wireByte)})")
    }

    override suspend fun setVivoWireProfile(profile: VivoWireProfile) {
        _state.update { it.copy(vivoWireProfile = profile) }
        log(ProtocolLogDirection.INFO, "切换 vivo Wire Profile -> ${profile.label}")
        if (_state.value.connectionState == ConnectionState.CONNECTED) {
            runInitSequence(profile)
        }
    }

    override suspend fun setSpatialAudio(enabled: Boolean) {
        val profile = _state.value.vivoWireProfile
        _state.update { it.copy(spatialAudioEnabled = enabled) }
        sendBytes(VivoGaiaProtocol.buildSetSpatialAudio(enabled, profile), "空间音频 -> ${if (enabled) "开" else "关"} (0x0139)")
    }

    override suspend fun setLowLatency(enabled: Boolean) {
        val profile = _state.value.vivoWireProfile
        _state.update { it.copy(lowLatencyEnabled = enabled) }
        sendBytes(VivoGaiaProtocol.buildSetLowLatency(enabled, profile), "游戏低延迟 -> ${if (enabled) "开" else "关"} (0x0151)")
    }

    override suspend fun setVivoDeepX(mode: VivoDeepXMode) {
        val profile = _state.value.vivoWireProfile
        _state.update { it.copy(vivoDeepXMode = mode) }
        sendBytes(VivoGaiaProtocol.buildSetDeepX(mode, profile), "DeepX 音效 -> ${mode.label} (0x0118)")
    }

    override suspend fun setVivoDoubleTap(isLeft: Boolean, action: VivoTapAction) {
        val profile = _state.value.vivoWireProfile
        _state.update {
            if (isLeft) it.copy(vivoLeftDoubleTap = action) else it.copy(vivoRightDoubleTap = action)
        }
        sendBytes(
            VivoGaiaProtocol.buildSetDoubleTap(isLeft, action, profile),
            "${if (isLeft) "左耳" else "右耳"}双击 -> ${action.label} (0x0102)"
        )
    }

    override suspend fun setVivoLongPress(action: VivoLongPressAction) {
        val profile = _state.value.vivoWireProfile
        _state.update { it.copy(vivoLongPressAction = action) }
        sendBytes(
            VivoGaiaProtocol.buildSetTouchButton(action, profile),
            "长按功能 -> ${action.label} (0x0150)"
        )
    }

    override suspend fun setFindEarbuds(ringing: Boolean) {
        val profile = _state.value.vivoWireProfile
        _state.update { it.copy(findEarbudsRinging = ringing) }
        sendBytes(VivoGaiaProtocol.buildFindEarbuds(ringing, profile), "查找耳机 -> ${if (ringing) "响铃" else "停止"} (0x0120)")
    }

    override suspend fun sendRawHex(hex: String): Boolean {
        val raw = hex.parseHexBytes() ?: run {
            log(ProtocolLogDirection.ERR, "无效 Hex 输入: $hex")
            return false
        }
        return sendBytes(raw, "手动注入原始帧 (${raw.size}B)")
    }

    override fun clearLogs() {
        _state.update { it.copy(protocolLogs = emptyList()) }
    }

    private suspend fun runInitSequence(profile: VivoWireProfile) {
        if (profile.sendRegisterChain) {
            for ((idx, frame) in VivoGaiaProtocol.buildRegisterChain().withIndex()) {
                sendBytes(frame, "注册通知链 #${idx + 1} (0x%04X v4)".format(VivoGaiaProtocol.REGISTER_NOTIFY_CHAIN[idx]))
                delay(65)
            }
        }
        refreshStatus()
    }

    private fun startReaderLoop(activeSocket: BluetoothSocket, input: InputStream) {
        readerJob?.cancel()
        readerJob = scope.launch {
            val buf = ByteArray(1024)
            try {
                while (isActive && socket === activeSocket) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    val chunk = buf.copyOf(read)
                    val frames = decoder.offer(chunk)
                    if (frames.isEmpty()) {
                        log(ProtocolLogDirection.RX, "原始分片 (${chunk.size}B)", chunk.toHexString())
                    }
                    for (frame in frames) {
                        handleFrame(frame)
                    }
                }
            } catch (e: IOException) {
                if (isActive && socket === activeSocket) {
                    log(ProtocolLogDirection.ERR, "蓝牙读链路断开: ${e.message}")
                    _state.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            transportLabel = "连接已断开",
                            battery = it.battery.markAllStale()
                        )
                    }
                }
            }
        }
    }

    private fun handleFrame(frame: VivoGaiaProtocol.Frame) {
        val cmdHex = "0x%04X".format(frame.command)
        when (frame.command) {
            VivoGaiaProtocol.CMD_HANDSHAKE_ACK -> {
                log(ProtocolLogDirection.RX, "握手确认 $cmdHex (v${frame.version})", frame.raw.toHexString())
                handshakeWaiter?.complete(true)
            }
            VivoGaiaProtocol.CMD_REPORT_BATTERY -> {
                val parsed = VivoGaiaProtocol.parseBatteryReport(frame.payload)
                if (parsed != null) {
                    log(
                        ProtocolLogDirection.RX,
                        "电量上报 L=${parsed.leftPercent ?: "--"}% R=${parsed.rightPercent ?: "--"}% 盒=${parsed.casePercent ?: "--"}%",
                        frame.raw.toHexString()
                    )
                    _state.update { st ->
                        st.copy(
                            battery = st.battery.copy(
                                left = st.battery.left.merge(parsed.leftPercent, parsed.leftCharging),
                                right = st.battery.right.merge(parsed.rightPercent, parsed.rightCharging),
                                case = st.battery.case.merge(parsed.casePercent, parsed.caseCharging)
                            )
                        )
                    }
                } else {
                    log(ProtocolLogDirection.RX, "电量帧格式未知 $cmdHex", frame.raw.toHexString())
                }
            }
            VivoGaiaProtocol.CMD_ACK_NOISE_MODE, VivoGaiaProtocol.CMD_REPORT_NOISE_MODE -> {
                val parsed = VivoGaiaProtocol.parseNoiseReport(frame.command, frame.payload)
                if (parsed != null) {
                    val reduceStr = parsed.reduceByte?.let { " depth=0x%02X".format(it) } ?: ""
                    val transStr = parsed.transparentByte?.let { " trans=0x%02X".format(it) } ?: ""
                    log(ProtocolLogDirection.RX, "降噪状态 $cmdHex -> ${parsed.mode.label}$reduceStr$transStr", frame.raw.toHexString())
                    val matchedDepth = VivoAncDepth.entries.firstOrNull { it.wireByte == parsed.reduceByte }
                    val matchedTrans = VivoTransparencyMode.entries.firstOrNull { it.wireByte == parsed.transparentByte }
                    _state.update { st ->
                        st.copy(
                            noiseMode = parsed.mode,
                            vivoAncDepth = matchedDepth ?: st.vivoAncDepth,
                            vivoTransparencyMode = matchedTrans ?: st.vivoTransparencyMode
                        )
                    }
                } else {
                    log(ProtocolLogDirection.RX, "降噪帧 $cmdHex", frame.raw.toHexString())
                }
            }
            VivoGaiaProtocol.CMD_REPORT_FIRMWARE -> {
                val fw = VivoGaiaProtocol.parseAsciiReport(frame.payload)
                // Only use 0x821C if it looks like printable ASCII version (TWS 3 Pro sends binary here and ASCII in 0x8224)
                val printable = fw?.takeIf { it.all { ch -> ch in ' '..'~' } && it.any(Char::isDigit) }
                log(ProtocolLogDirection.RX, "固件帧 0x821C -> ${printable ?: "二进制"}", frame.raw.toHexString())
                if (printable != null) _state.update { it.copy(firmwareVersion = printable) }
            }
            0x8224 -> {
                // vivo QCC5171 internal JSON telemetry carries exact dual-ear firmware: "V":"3.10.15_3.10.15"
                val text = frame.payload.toString(Charsets.UTF_8)
                val fwMatch = Regex("\"V\":\"([0-9.]+)").find(text)?.groupValues?.getOrNull(1)
                if (fwMatch != null && _state.value.firmwareVersion != fwMatch) {
                    _state.update { it.copy(firmwareVersion = fwMatch) }
                    log(ProtocolLogDirection.INFO, "从芯片遥测识别双耳固件 -> $fwMatch")
                }
            }
            VivoGaiaProtocol.CMD_REPORT_MODEL -> {
                val model = VivoGaiaProtocol.parseAsciiReport(frame.payload)
                log(ProtocolLogDirection.RX, "硬件型号 -> ${model ?: "未知"}", frame.raw.toHexString())
            }
            VivoGaiaProtocol.CMD_REPORT_EQ, VivoGaiaProtocol.CMD_ACK_EQ -> {
                val code = frame.payload.getOrNull(1)
                val eq = VivoDeepXMode.entries.firstOrNull { it.code == code }
                log(ProtocolLogDirection.RX, "DeepX 音效 $cmdHex -> ${eq?.label ?: "code=$code"}", frame.raw.toHexString())
                if (eq != null) _state.update { it.copy(vivoDeepXMode = eq) }
            }
            VivoGaiaProtocol.CMD_REPORT_WEARING -> {
                if (frame.payload.size >= 3) {
                    val leftIn = frame.payload[1].toInt() == 1
                    val rightIn = frame.payload[2].toInt() == 1
                    log(ProtocolLogDirection.RX, "佩戴状态 L=$leftIn R=$rightIn", frame.raw.toHexString())
                    _state.update { it.copy(leftInEar = leftIn, rightInEar = rightIn) }
                } else {
                    log(ProtocolLogDirection.RX, "佩戴帧 $cmdHex", frame.raw.toHexString())
                }
            }
            VivoGaiaProtocol.CMD_REPORT_SPATIAL_AUDIO, VivoGaiaProtocol.CMD_ACK_SPATIAL_AUDIO -> {
                val enabled = frame.payload.getOrNull(1)?.toInt() == 1
                log(ProtocolLogDirection.RX, "空间音频 $cmdHex -> $enabled", frame.raw.toHexString())
                _state.update { it.copy(spatialAudioEnabled = enabled) }
            }
            VivoGaiaProtocol.CMD_REPORT_LOW_LATENCY, VivoGaiaProtocol.CMD_ACK_LOW_LATENCY -> {
                val enabled = frame.payload.getOrNull(1)?.toInt() == 1
                log(ProtocolLogDirection.RX, "游戏低延迟 $cmdHex -> $enabled", frame.raw.toHexString())
                _state.update { it.copy(lowLatencyEnabled = enabled) }
            }
            VivoGaiaProtocol.CMD_REPORT_DOUBLE_TAP -> {
                VivoGaiaProtocol.parseDoubleTapReport(frame.payload)?.let { (left, right) ->
                    log(ProtocolLogDirection.RX, "双击手势 -> 左:${left.label} / 右:${right.label}", frame.raw.toHexString())
                    _state.update { it.copy(vivoLeftDoubleTap = left, vivoRightDoubleTap = right, settingsSynced = true) }
                }
            }
            VivoGaiaProtocol.CMD_REPORT_TOUCH_BUTTON, VivoGaiaProtocol.CMD_ACK_TOUCH_BUTTON -> {
                VivoGaiaProtocol.parseTouchButtonReport(frame.payload)?.let { action ->
                    log(ProtocolLogDirection.RX, "长按功能 $cmdHex -> ${action.label}", frame.raw.toHexString())
                    _state.update { it.copy(vivoLongPressAction = action, settingsSynced = true) }
                }
            }
            VivoGaiaProtocol.CMD_REPORT_MULTI_CONNECT -> {
                VivoGaiaProtocol.parseMultiConnectReport(frame.payload)?.let { devices ->
                    val summary = devices.joinToString(", ") { "${it.name}(${it.statusLabel})" }
                    log(ProtocolLogDirection.RX, "双设备列表 (${devices.size}) -> $summary", frame.raw.toHexString())
                    _state.update { it.copy(vivoDualDevices = devices) }
                }
            }
            else -> {
                log(
                    ProtocolLogDirection.RX,
                    "帧 vendor=0x%04X cmd=$cmdHex v${frame.version}".format(frame.vendor),
                    frame.raw.toHexString()
                )
            }
        }
    }

    private suspend fun sendBytes(bytes: ByteArray, summary: String): Boolean {
        val out = outputStream ?: run {
            log(ProtocolLogDirection.ERR, "发送失败（未连接）: $summary")
            return false
        }
        return writeMutex.withLock {
            withContext(Dispatchers.IO) {
                try {
                    out.write(bytes)
                    out.flush()
                    log(ProtocolLogDirection.TX, summary, bytes.toHexString())
                    true
                } catch (e: IOException) {
                    log(ProtocolLogDirection.ERR, "写入异常 ($summary): ${e.message}")
                    false
                }
            }
        }
    }

    private fun setError(message: String) {
        log(ProtocolLogDirection.ERR, message)
        _state.update {
            it.copy(
                connectionState = ConnectionState.ERROR,
                transportLabel = "连接异常",
                lastError = message
            )
        }
    }

    private fun log(dir: ProtocolLogDirection, summary: String, hex: String = "") {
        Log.d("LiquidEars", "[VIVO][${dir.name}] $summary" + if (hex.isNotBlank()) " | $hex" else "")
        _state.update { st ->
            val updated = (st.protocolLogs + ProtocolLogEntry(direction = dir, summary = summary, hex = hex))
                .takeLast(120)
            st.copy(protocolLogs = updated)
        }
    }

    private fun selectDefaultProfile(deviceName: String): VivoWireProfile {
        val n = deviceName.lowercase().filter { it.isLetterOrDigit() }
        return when {
            n.contains("air3pro") -> VivoWireProfile.AIR3_PRO_V3
            n.contains("tws3") -> VivoWireProfile.TWS_3_PRO_V3
            else -> VivoWireProfile.FAMILY_V4
        }
    }

    companion object {
        fun vivoCapabilities() = EarbudCapabilities(
            supportsAnc = true,
            supportsVivoAncDepth = true,
            supportsSpatialAudio = true,
            supportsLowLatency = true,
            supportsDeepXEq = true,
            supportsFindEarbuds = true,
            supportsVivoTouchAndDualLink = true
        )
    }
}
