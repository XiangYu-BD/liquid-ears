package com.liquidears.app.drivers.sony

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
import com.liquidears.app.core.model.SonyAutoPowerOff
import com.liquidears.app.core.model.SonyEqPreset
import com.liquidears.app.core.model.SonyLinkPriority
import com.liquidears.app.core.model.SonyTouchPreset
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

class SonyEarbudDriverFactory : EarbudDriverFactory {
    override val brand: EarbudBrand = EarbudBrand.SONY

    override fun matchProfile(deviceName: String?): EarbudProfileType? {
        if (deviceName.isNullOrBlank()) return null
        val n = deviceName.lowercase().filter { it.isLetterOrDigit() }
        return when {
            n.contains("wf1000xm3") -> EarbudProfileType.SONY_WF_1000XM3
            n.contains("wh1000xm3") || n.contains("wh1000xm4") -> EarbudProfileType.SONY_WH_1000XM3
            else -> null
        }
    }

    override fun createDriver(): EarbudDriver = SonyEarbudDriver()
}

/**
 * Hardware-accurate Sony MDR v1 driver with strict one-command-in-flight ACK flow control.
 */
class SonyEarbudDriver : EarbudDriver {
    override val brand: EarbudBrand = EarbudBrand.SONY

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commandMutex = Mutex()
    private val writeMutex = Mutex()
    private val decoder = SonyMdrV1Protocol.StreamDecoder()

    private var socket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null
    private var readerJob: Job? = null

    @Volatile
    private var nextSeq: Int = 0
    @Volatile
    private var pendingAck: CompletableDeferred<Int>? = null

    private val _state = MutableStateFlow(
        EarbudState(capabilities = sonyCapabilities())
    )
    override val state: StateFlow<EarbudState> = _state.asStateFlow()

    @SuppressLint("MissingPermission")
    override suspend fun connect(device: DiscoveredEarbud, bluetoothDevice: BluetoothDevice?) {
        disconnect()
        _state.update {
            it.copy(
                device = device,
                connectionState = ConnectionState.CONNECTING,
                protocolVerified = false,
                settingsSynced = false,
                transportLabel = "正在建立 Sony MDR v1 通道…",
                capabilities = sonyCapabilities(),
                lastError = null
            )
        }
        log(ProtocolLogDirection.INFO, "连接 ${device.name} (${device.macAddress})")

        if (bluetoothDevice == null) {
            setError("缺少底层 BluetoothDevice 对象")
            return
        }

        val btSocket = withContext(Dispatchers.IO) {
            try {
                bluetoothDevice.createRfcommSocketToServiceRecord(SonyMdrV1Protocol.RFCOMM_UUID)
                    .apply { connect() }
            } catch (e: Exception) {
                log(ProtocolLogDirection.INFO, "安全 RFCOMM 失败，尝试非加密通道: ${e.message}")
                try {
                    bluetoothDevice.createInsecureRfcommSocketToServiceRecord(SonyMdrV1Protocol.RFCOMM_UUID)
                        .apply { connect() }
                } catch (e2: Exception) {
                    log(ProtocolLogDirection.ERR, "Sony RFCOMM 建立失败: ${e2.message}")
                    setError("未能连上 Sony 控制通道；若官方 Sound Connect 在后台运行，请先强行停止后刷新")
                    null
                }
            }
        } ?: return

        socket = btSocket
        outputStream = btSocket.outputStream
        decoder.reset()
        nextSeq = 0

        _state.update {
            it.copy(
                connectionState = ConnectionState.HANDSHAKING,
                transportLabel = "Sony MDR 握手中…"
            )
        }
        startReaderLoop(btSocket, btSocket.inputStream)

        // Let XM3 settle its RFCOMM link before bursting handshake commands
        delay(220)

        // Required 3-step XM3 session handshake
        val ok1 = sendMdrCommand(SonyMdrV1Protocol.payloadProtocolInfo(), "握手 1/3 PROTOCOL_INFO")
        delay(50)
        val ok2 = sendMdrCommand(SonyMdrV1Protocol.payloadCapabilityInfo(), "握手 2/3 CAPABILITY_INFO")
        delay(50)
        val ok3 = sendMdrCommand(SonyMdrV1Protocol.payloadSupportFunction(), "握手 3/3 SUPPORT_FUNCTION")
        val verified = ok1 && ok2 && ok3

        if (socket !== btSocket) return

        _state.update {
            it.copy(
                connectionState = ConnectionState.CONNECTED,
                protocolVerified = verified,
                transportLabel = if (verified) "已连接 · Sony MDR 协议就绪" else "已连接 · 协议部分响应",
                lastError = null
            )
        }

        // Prioritize battery & firmware first so UI populates immediately
        delay(60)
        sendMdrCommand(
            SonyMdrV1Protocol.payloadGetBattery(SonyMdrV1Protocol.BATTERY_INQUIRED_LEFT_RIGHT),
            "查询左右耳电量 (0x10 0x01)"
        )
        delay(60)
        sendMdrCommand(
            SonyMdrV1Protocol.payloadGetBattery(SonyMdrV1Protocol.BATTERY_INQUIRED_CRADLE),
            "查询充电盒电量 (0x10 0x02)"
        )
        delay(60)
        sendMdrCommand(SonyMdrV1Protocol.payloadDeviceFirmware(), "查询固件版本")
        delay(60)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetNcAsmCapability(), "查询降噪/环境音步进上限")
        delay(60)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetAssignableCapability(), "查询触控板可分配能力 (0xF0 0x06)")
        delay(60)
        refreshStatus()
    }

    override suspend fun disconnect() {
        readerJob?.cancel()
        readerJob = null
        pendingAck?.cancel()
        pendingAck = null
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
                battery = it.battery.markAllStale()
            )
        }
    }

    override suspend fun refreshStatus() {
        sendMdrCommand(
            SonyMdrV1Protocol.payloadGetBattery(SonyMdrV1Protocol.BATTERY_INQUIRED_LEFT_RIGHT),
            "查询左右耳电量 (0x10 0x01)"
        )
        delay(55)
        sendMdrCommand(
            SonyMdrV1Protocol.payloadGetBattery(SonyMdrV1Protocol.BATTERY_INQUIRED_CRADLE),
            "查询充电盒电量 (0x10 0x02)"
        )
        delay(55)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetNcAsm(), "查询降噪/环境音 (0x66 0x02)")
        delay(55)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetDseeHx(), "查询 DSEE HX 开关 (0xE6 0x02)")
        delay(55)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetLinkPriority(), "查询连接优先级 (0xE6 0x01)")
        delay(55)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetAudioCodec(), "查询当前编解码 (0x18 0x00)")
        delay(55)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetEqPreset(), "查询 EQ 预设 (0x56 0x01)")
        delay(55)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetAutoPowerOff(), "查询自动关机 (0xF6 0x04)")
        delay(55)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetAssignableSettings(), "查询左右耳触摸板分配 (0xF6 0x06)")
        delay(55)
        sendMdrCommand(SonyMdrV1Protocol.payloadGetPauseWhenTakenOff(), "查询摘下自动暂停 (0xF6 0x03)")
        delay(220)
        if (_state.value.connectionState == ConnectionState.CONNECTED) {
            _state.update { it.copy(settingsSynced = true) }
        }
    }

    override suspend fun setNoiseMode(mode: NoiseMode) {
        val st = _state.value
        setSonyAmbient(
            mode = mode,
            windReduction = if (mode == NoiseMode.ANC) st.sonyWindNoiseReduction else false,
            ambientLevel = st.sonyAmbientLevel,
            focusOnVoice = st.sonyFocusOnVoice
        )
    }

    override suspend fun setSonyAmbient(
        mode: NoiseMode,
        windReduction: Boolean,
        ambientLevel: Int,
        focusOnVoice: Boolean
    ) {
        val maxStep = _state.value.sonyMaxAmbientLevel
        val clamped = ambientLevel.coerceIn(2, maxStep)
        _state.update {
            it.copy(
                noiseMode = mode,
                sonyWindNoiseReduction = windReduction,
                sonyAmbientLevel = clamped,
                sonyFocusOnVoice = focusOnVoice
            )
        }
        val payload = SonyMdrV1Protocol.payloadSetNcAsm(
            mode = mode,
            windReduction = windReduction,
            ambientLevel = clamped,
            focusOnVoice = focusOnVoice,
            maxStep = maxStep
        )
        val desc = when (mode) {
            NoiseMode.OFF -> "关闭降噪"
            NoiseMode.ANC -> if (windReduction) "风噪抑制" else "强力降噪"
            NoiseMode.TRANSPARENCY -> "环境音 Lv.$clamped" + if (focusOnVoice) " (专注人声)" else ""
        }
        sendMdrCommand(payload, "设置 NCASM -> $desc")
    }

    override suspend fun setSonyDseeHx(enabled: Boolean) {
        _state.update { it.copy(sonyDseeHxEnabled = enabled) }
        sendMdrCommand(
            SonyMdrV1Protocol.payloadSetDseeHx(enabled),
            "设置 DSEE HX -> ${if (enabled) "自动 (较耗电)" else "关闭 (省电)"}"
        )
    }

    override suspend fun setSonyLinkPriority(priority: SonyLinkPriority) {
        _state.update { it.copy(sonyLinkPriority = priority) }
        sendMdrCommand(SonyMdrV1Protocol.payloadSetLinkPriority(priority), "连接优先级 -> ${priority.label}")
    }

    override suspend fun setSonyEqPreset(preset: SonyEqPreset) {
        _state.update { it.copy(sonyEqPreset = preset) }
        sendMdrCommand(SonyMdrV1Protocol.payloadSetEqPreset(preset), "EQ 预设 -> ${preset.label}")
    }

    override suspend fun setSonyAutoPowerOff(setting: SonyAutoPowerOff) {
        _state.update { it.copy(sonyAutoPowerOff = setting) }
        sendMdrCommand(SonyMdrV1Protocol.payloadSetAutoPowerOff(setting), "自动关机 -> ${setting.label}")
    }

    override suspend fun setSonyTouchAssign(left: SonyTouchPreset, right: SonyTouchPreset) {
        _state.update { it.copy(sonyLeftTouchPreset = left, sonyRightTouchPreset = right) }
        sendMdrCommand(
            SonyMdrV1Protocol.payloadSetAssignableSettings(left, right),
            "左右触摸板 -> 左:${left.label} / 右:${right.label}"
        )
    }

    override suspend fun setSonyPauseWhenTakenOff(enabled: Boolean) {
        _state.update { it.copy(sonyPauseWhenTakenOff = enabled) }
        sendMdrCommand(
            SonyMdrV1Protocol.payloadSetPauseWhenTakenOff(enabled),
            "摘下自动暂停 -> ${if (enabled) "开启" else "关闭"}"
        )
    }

    override suspend fun sendRawHex(hex: String): Boolean {
        val payload = hex.parseHexBytes() ?: run {
            log(ProtocolLogDirection.ERR, "无效 Hex 输入: $hex")
            return false
        }
        // Protect XM3 v1 from accidental v2 0x22 POWER_OFF opcode
        if (payload.isNotEmpty() && payload[0] == 0x22.toByte()) {
            log(ProtocolLogDirection.ERR, "已拦截危险指令 0x22：在 Sony MDR v1 上会直接关机！")
            return false
        }
        return sendMdrCommand(payload, "手动注入 MDR payload (${payload.size}B)")
    }

    override fun clearLogs() {
        _state.update { it.copy(protocolLogs = emptyList()) }
    }

    private suspend fun sendMdrCommand(payload: ByteArray, summary: String): Boolean {
        if (outputStream == null) {
            log(ProtocolLogDirection.ERR, "发送失败（未连接）: $summary")
            return false
        }
        return commandMutex.withLock {
            var attempt = 0
            while (attempt < 2) {
                val seq = nextSeq
                val framed = SonyMdrV1Protocol.encodePacket(SonyMdrV1Protocol.DATA_TYPE_MDR, seq, payload)
                val ackWaiter = CompletableDeferred<Int>()
                pendingAck = ackWaiter

                val wrote = writeRaw(framed, "$summary (seq=$seq)")
                if (!wrote) {
                    pendingAck = null
                    return@withLock false
                }

                val ackSeq = withTimeoutOrNull(1000L) { ackWaiter.await() }
                pendingAck = null
                if (ackSeq != null) {
                    nextSeq = ackSeq and 0x01
                    return@withLock true
                }
                // Flip sequence bit and retry once on ACK timeout (Sony client recovery rule)
                nextSeq = (seq xor 1) and 0x01
                attempt++
                if (attempt < 2) {
                    log(ProtocolLogDirection.INFO, "ACK 超时，翻转 seq=$nextSeq 重试: $summary")
                }
            }
            log(ProtocolLogDirection.ERR, "命令未收到 ACK: $summary")
            false
        }
    }

    private suspend fun writeRaw(bytes: ByteArray, summary: String): Boolean {
        val out = outputStream ?: return false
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

    private fun startReaderLoop(activeSocket: BluetoothSocket, input: InputStream) {
        readerJob?.cancel()
        readerJob = scope.launch {
            val buf = ByteArray(1024)
            try {
                while (isActive && socket === activeSocket) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    val packets = decoder.offer(buf.copyOf(read))
                    for (packet in packets) {
                        handlePacket(packet)
                    }
                }
            } catch (e: IOException) {
                if (isActive && socket === activeSocket) {
                    log(ProtocolLogDirection.ERR, "Sony 链路断开: ${e.message}")
                    _state.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            transportLabel = "控制通道已断开",
                            battery = it.battery.markAllStale()
                        )
                    }
                }
            } finally {
                if (socket === activeSocket && _state.value.connectionState == ConnectionState.CONNECTED) {
                    _state.update {
                        it.copy(
                            connectionState = ConnectionState.DISCONNECTED,
                            transportLabel = "控制通道已断开",
                            battery = it.battery.markAllStale()
                        )
                    }
                }
            }
        }
    }

    private suspend fun handlePacket(packet: SonyMdrV1Protocol.Packet) {
        if (packet.dataType == SonyMdrV1Protocol.DATA_TYPE_ACK) {
            pendingAck?.complete(packet.seqNumber)
            return
        }

        // Immediately ACK inbound DATA_MDR packets with flipped sequence number
        if (packet.dataType == SonyMdrV1Protocol.DATA_TYPE_MDR) {
            val ackFrame = SonyMdrV1Protocol.encodeAck(packet.seqNumber)
            writeRaw(ackFrame, "ACK (replySeq=${(packet.seqNumber xor 1) and 1})")
        }

        val payload = packet.payload
        if (payload.isEmpty()) return
        val cmd = payload[0]

        when (cmd) {
            SonyMdrV1Protocol.CMD_COMMON_RET_BATTERY_LEVEL,
            SonyMdrV1Protocol.CMD_COMMON_NTFY_BATTERY_LEVEL -> {
                when (val b = SonyMdrV1Protocol.parseBattery(payload)) {
                    is SonyMdrV1Protocol.ParsedBattery.LeftRight -> {
                        // Sony MDR v1 reports 0% (not charging) for an earbud that is resting in the case / offline
                        val leftOffline = b.leftLevel == 0 && !b.leftCharging && b.rightLevel > 0
                        val rightOffline = b.rightLevel == 0 && !b.rightCharging && b.leftLevel > 0
                        val leftLabel = if (leftOffline) "在盒/未连" else "${b.leftLevel}%"
                        val rightLabel = if (rightOffline) "在盒/未连" else "${b.rightLevel}%"
                        log(ProtocolLogDirection.RX, "电量 L=$leftLabel R=$rightLabel", payload.toHexString())
                        _state.update { st ->
                            st.copy(
                                battery = st.battery.copy(
                                    left = if (leftOffline) {
                                        st.battery.left.copy(level = null, charging = false, stale = true)
                                    } else {
                                        st.battery.left.merge(b.leftLevel, b.leftCharging)
                                    },
                                    right = if (rightOffline) {
                                        st.battery.right.copy(level = null, charging = false, stale = true)
                                    } else {
                                        st.battery.right.merge(b.rightLevel, b.rightCharging)
                                    }
                                )
                            )
                        }
                    }
                    is SonyMdrV1Protocol.ParsedBattery.Cradle -> {
                        log(ProtocolLogDirection.RX, "充电盒电量 ${b.level}%", payload.toHexString())
                        _state.update { st ->
                            st.copy(
                                battery = st.battery.copy(
                                    case = st.battery.case.merge(b.level, b.charging)
                                )
                            )
                        }
                    }
                    is SonyMdrV1Protocol.ParsedBattery.Single -> {
                        log(ProtocolLogDirection.RX, "整机电量 ${b.level}%", payload.toHexString())
                        _state.update { st ->
                            st.copy(
                                battery = st.battery.copy(
                                    left = st.battery.left.merge(b.level, b.charging),
                                    right = st.battery.right.merge(b.level, b.charging)
                                )
                            )
                        }
                    }
                    null -> log(ProtocolLogDirection.RX, "未识别电量包", payload.toHexString())
                }
            }
            SonyMdrV1Protocol.CMD_NCASM_RET_CAPABILITY -> {
                if (payload.size >= 7) {
                    val count = payload[5].toInt() and 0xFF
                    var maxStep = 19
                    var offset = 6
                    for (i in 0 until count) {
                        if (offset + 1 < payload.size) {
                            val asmId = payload[offset].toInt() and 0xFF
                            val steps = payload[offset + 1].toInt() and 0xFF
                            if (asmId == 0x00 && steps > 2) {
                                maxStep = steps - 1
                            }
                            offset += 2
                        }
                    }
                    log(ProtocolLogDirection.RX, "NCASM 步进上限 maxStep=$maxStep", payload.toHexString())
                    _state.update { it.copy(sonyMaxAmbientLevel = maxStep) }
                }
            }
            SonyMdrV1Protocol.CMD_NCASM_RET_PARAM,
            SonyMdrV1Protocol.CMD_NCASM_NTFY_PARAM -> {
                SonyMdrV1Protocol.parseNcAsm(payload)?.let { parsed ->
                    log(ProtocolLogDirection.RX, "NCASM 状态 -> ${parsed.mode.label} Lv.${parsed.ambientLevel}", payload.toHexString())
                    _state.update { st ->
                        st.copy(
                            noiseMode = parsed.mode,
                            sonyWindNoiseReduction = parsed.windReduction,
                            sonyAmbientLevel = if (parsed.mode == NoiseMode.TRANSPARENCY) parsed.ambientLevel else st.sonyAmbientLevel,
                            sonyFocusOnVoice = parsed.focusOnVoice
                        )
                    }
                }
            }
            SonyMdrV1Protocol.CMD_COMMON_RET_AUDIO_CODEC,
            SonyMdrV1Protocol.CMD_COMMON_NTFY_AUDIO_CODEC -> {
                SonyMdrV1Protocol.parseCodec(payload)?.let { codec ->
                    log(ProtocolLogDirection.RX, "音频编码 -> $codec", payload.toHexString())
                    _state.update { it.copy(audioCodec = codec) }
                }
            }
            SonyMdrV1Protocol.CMD_AUDIO_RET_PARAM,
            SonyMdrV1Protocol.CMD_AUDIO_NTFY_PARAM -> {
                if (payload.size >= 4) {
                    when (payload[1]) {
                        0x02.toByte() -> {
                            val dseeOn = payload[3] == 0x01.toByte()
                            log(ProtocolLogDirection.RX, "DSEE HX 设置 -> ${if (dseeOn) "开" else "关"}", payload.toHexString())
                            _state.update { it.copy(sonyDseeHxEnabled = dseeOn) }
                        }
                        0x01.toByte() -> {
                            val priority = if (payload[3] == 0x00.toByte()) {
                                SonyLinkPriority.SOUND_QUALITY
                            } else {
                                SonyLinkPriority.STABLE_CONNECTION
                            }
                            log(ProtocolLogDirection.RX, "连接优先级 -> ${priority.label}", payload.toHexString())
                            _state.update { it.copy(sonyLinkPriority = priority) }
                        }
                    }
                }
            }
            SonyMdrV1Protocol.CMD_COMMON_RET_UPSCALING_EFFECT,
            SonyMdrV1Protocol.CMD_COMMON_NTFY_UPSCALING_EFFECT -> {
                if (payload.size >= 4) {
                    val active = payload[3] == 0x01.toByte()
                    _state.update { it.copy(sonyDseeActiveHint = active) }
                }
            }
            SonyMdrV1Protocol.CMD_EQEBB_RET_PARAM,
            SonyMdrV1Protocol.CMD_EQEBB_NTFY_PARAM -> {
                if (payload.size >= 3 && payload[1] == 0x01.toByte()) {
                    val preset = SonyEqPreset.entries.firstOrNull { it.code == payload[2] } ?: SonyEqPreset.OFF
                    log(ProtocolLogDirection.RX, "EQ 预设 -> ${preset.label}", payload.toHexString())
                    _state.update { it.copy(sonyEqPreset = preset) }
                }
            }
            SonyMdrV1Protocol.CMD_SYSTEM_RET_PARAM,
            SonyMdrV1Protocol.CMD_SYSTEM_NTFY_PARAM -> {
                when (payload.getOrNull(1)) {
                    SonyMdrV1Protocol.SYSTEM_INQUIRED_AUTO_POWER_OFF -> {
                        if (payload.size >= 4) {
                            val setting = SonyAutoPowerOff.entries.firstOrNull { it.code == payload[3] }
                            if (setting != null) {
                                log(ProtocolLogDirection.RX, "自动关机 -> ${setting.label}", payload.toHexString())
                                _state.update { it.copy(sonyAutoPowerOff = setting) }
                            }
                        }
                    }
                    SonyMdrV1Protocol.SYSTEM_INQUIRED_ASSIGNABLE_SETTINGS -> {
                        SonyMdrV1Protocol.parseAssignableSettings(payload)?.let { (left, right) ->
                            log(ProtocolLogDirection.RX, "左右触摸板 -> 左:${left.label} / 右:${right.label}", payload.toHexString())
                            _state.update { it.copy(sonyLeftTouchPreset = left, sonyRightTouchPreset = right) }
                        }
                    }
                    SonyMdrV1Protocol.SYSTEM_INQUIRED_PAUSE_WHEN_OFF -> {
                        SonyMdrV1Protocol.parsePauseWhenTakenOff(payload)?.let { enabled ->
                            log(ProtocolLogDirection.RX, "摘下自动暂停 -> ${if (enabled) "开" else "关"}", payload.toHexString())
                            _state.update { it.copy(sonyPauseWhenTakenOff = enabled, settingsSynced = true) }
                        }
                    }
                    else -> {
                        log(ProtocolLogDirection.RX, "系统参数包", payload.toHexString())
                    }
                }
            }
            SonyMdrV1Protocol.CMD_SYSTEM_RET_CAPABILITY -> {
                log(ProtocolLogDirection.RX, "系统能力回报 (${payload.size}B)", payload.toHexString())
            }
            SonyMdrV1Protocol.CMD_CONNECT_RET_DEVICE_INFO -> {
                SonyMdrV1Protocol.parseDeviceInfoText(payload)?.let { (type, text) ->
                    if (type == 0x02.toByte()) {
                        log(ProtocolLogDirection.RX, "固件版本 -> $text", payload.toHexString())
                        _state.update { it.copy(firmwareVersion = text) }
                    } else {
                        log(ProtocolLogDirection.RX, "设备信息[$type] -> $text", payload.toHexString())
                    }
                }
            }
            0xA5.toByte() -> {
                val playState = when (payload.getOrNull(3)?.toInt()?.and(0xFF)) {
                    0x01 -> "播放中"
                    0x02 -> "已暂停"
                    else -> "状态变更"
                }
                log(ProtocolLogDirection.RX, "媒体播放通知 -> $playState", payload.toHexString())
            }
            0xA9.toByte() -> {
                val vol = payload.getOrNull(3)?.toInt()?.and(0xFF)
                log(ProtocolLogDirection.RX, "耳机音量同步 -> ${vol ?: "--"}", payload.toHexString())
            }
            else -> {
                log(ProtocolLogDirection.RX, "MDR 包 cmd=0x%02X".format(cmd.toInt() and 0xFF), payload.toHexString())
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
        Log.d("LiquidEars", "[SONY][${dir.name}] $summary" + if (hex.isNotBlank()) " | $hex" else "")
        _state.update { st ->
            val updated = (st.protocolLogs + ProtocolLogEntry(direction = dir, summary = summary, hex = hex))
                .takeLast(120)
            st.copy(protocolLogs = updated)
        }
    }

    companion object {
        fun sonyCapabilities() = EarbudCapabilities(
            supportsAnc = true,
            supportsSonyAmbientSlider = true,
            supportsDseeHx = true,
            supportsLinkPriority = true,
            supportsSonyEq = true,
            supportsAutoPowerOff = true,
            supportsSonyTouchAssign = true
        )
    }
}
