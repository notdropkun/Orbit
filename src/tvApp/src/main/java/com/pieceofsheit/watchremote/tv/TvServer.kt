package com.pieceofsheit.watchremote.tv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.pieceofsheit.watchremote.shared.LanSecurity
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.OrbitThemeStore
import com.pieceofsheit.watchremote.shared.TvAppInfo
import com.pieceofsheit.watchremote.shared.TvAppsAssembler
import com.pieceofsheit.watchremote.shared.TvCrypto
import com.pieceofsheit.watchremote.shared.TvNames
import com.pieceofsheit.watchremote.shared.TvNavKey
import com.pieceofsheit.watchremote.shared.TvNetworkConfig
import com.pieceofsheit.watchremote.shared.TvOpcode
import com.pieceofsheit.watchremote.shared.TvProtocol
import com.pieceofsheit.watchremote.shared.TvTextAssembler
import com.pieceofsheit.watchremote.shared.TvTextStatus
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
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

data class TvServerState(
    val paired: Boolean = false,
    val watchName: String? = null,
    val tvName: String = "Android TV",
    val connected: Boolean = false,
    val pairingMode: Boolean = false,
    val pairingCode: String? = null,
    val localIp: String? = null,
    val tcpPort: Int = TvNetworkConfig.DEFAULT_TCP_PORT,
    val udpPort: Int = TvNetworkConfig.DEFAULT_UDP_PORT,
    val statusText: String = "Waiting on Wi-Fi",
)

/**
 * Local-network-only Orbit TV server (TCP control/pairing + UDP low-latency
 * pointer/bezel stream + NSD/UDP discovery beacon). Never listens on or accepts
 * non-private LAN addresses.
 */
object TvServer {
    private val _state = MutableStateFlow(TvServerState())
    val state: StateFlow<TvServerState> = _state.asStateFlow()

    private val _accent = MutableStateFlow(OrbitAccent.BLUE)
    val accent: StateFlow<OrbitAccent> = _accent.asStateFlow()

    private val lock = Any()
    private val outputLock = Any()
    private val textAssembler = TvTextAssembler()
    private var appContext: Context? = null
    private var store: TvStore? = null
    private var scope: CoroutineScope? = null
    private var tcpSocket: ServerSocket? = null
    private var udpSocket: DatagramSocket? = null
    private var activeClient: Socket? = null
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null
    private var beaconJob: Job? = null
    private var pairingTimerJob: Job? = null

    @Volatile
    private var started = false

    @Volatile
    private var activeSessionKey: ByteArray? = null

    @Volatile
    private var lastUdpSeq = -1
    private var appsSeq = 1

    fun start(context: Context) {
        synchronized(lock) {
            val app = context.applicationContext
            appContext = app
            val tvStore = store ?: TvStore(app).also { store = it }
            if (started) {
                refreshLocalIp()
                return
            }
            started = true
            OrbitSoundEngine.warmUp(app)
            _accent.value = OrbitThemeStore.load(app)
            val paired = tvStore.loadPairing()
            _state.value = TvServerState(
                paired = paired != null,
                watchName = paired?.watchName,
                tvName = tvStore.tvName(),
                localIp = findLanIpv4(),
                statusText = if (paired != null) {
                    "Ready for ${paired.watchName}"
                } else {
                    "Tap Pair New Device to broadcast on Wi-Fi"
                },
            )
            val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = newScope
            startSockets(newScope)
            registerNsd(pairingActive = false)
        }
    }

    fun setAccent(accent: OrbitAccent) {
        val app = appContext ?: return
        OrbitThemeStore.save(app, accent)
        _accent.value = accent
        TvAccessibilityService.instance?.applyCursorAccent(accent.primaryArgb.toInt())
    }

    fun renameTv(raw: String?): Boolean {
        val tvStore = store ?: return false
        if (!tvStore.setTvName(raw)) return false
        val name = tvStore.tvName()
        _state.update { it.copy(tvName = name) }
        if (started) registerNsd(pairingActive = _state.value.pairingMode)
        return true
    }

    fun startPairingMode() {
        val app = appContext ?: return
        if (!started) start(app)
        synchronized(lock) {
            pairingTimerJob?.cancel()
            beaconJob?.cancel()
            _state.update {
                it.copy(
                    pairingMode = true,
                    pairingCode = null,
                    localIp = findLanIpv4(),
                    statusText = "Broadcasting to nearby watches on Wi-Fi…",
                )
            }
            OrbitSoundEngine.play(app, OrbitCue.CONNECTING)
            registerNsd(pairingActive = true)
            val s = scope ?: return
            beaconJob = s.launch {
                val tvId = store?.tvId() ?: return@launch
                DatagramSocket().use { sock ->
                    sock.broadcast = true
                    while (isActive && _state.value.pairingMode) {
                        val payload = TvProtocol.encodePairingBeacon(
                            id = tvId,
                            name = store?.tvName() ?: "Android TV",
                            tcpPort = _state.value.tcpPort,
                            udpPort = _state.value.udpPort,
                            pairingActive = true,
                        )
                        broadcastTargets().forEach { addr ->
                            runCatching {
                                sock.send(DatagramPacket(payload, payload.size, addr, TvNetworkConfig.BEACON_PORT))
                            }
                        }
                        delay(1_200)
                    }
                }
            }
            pairingTimerJob = s.launch {
                delay(60_000)
                stopPairingMode("Pairing window timed out")
            }
        }
    }

    fun stopPairingMode(statusOverride: String? = null) {
        synchronized(lock) {
            pairingTimerJob?.cancel()
            pairingTimerJob = null
            beaconJob?.cancel()
            beaconJob = null
            val paired = store?.loadPairing()
            _state.update {
                it.copy(
                    pairingMode = false,
                    pairingCode = null,
                    statusText = statusOverride ?: if (it.connected) {
                        "Connected to ${paired?.watchName ?: "Watch"}"
                    } else if (paired != null) {
                        "Ready for ${paired.watchName}"
                    } else {
                        "Tap Pair New Device to broadcast on Wi-Fi"
                    },
                )
            }
            if (started) registerNsd(pairingActive = false)
        }
    }

    fun forgetWatch() {
        val app = appContext
        synchronized(lock) {
            store?.clearPairing()
            activeSessionKey = null
            lastUdpSeq = -1
            runCatching { activeClient?.close() }
            activeClient = null
            _state.update {
                it.copy(
                    paired = false,
                    watchName = null,
                    connected = false,
                    pairingCode = null,
                    statusText = "Watch forgotten. Tap Pair New Device to pair.",
                )
            }
            if (app != null) OrbitSoundEngine.play(app, OrbitCue.DISCONNECTED)
        }
    }

    private fun refreshLocalIp() {
        _state.update { it.copy(localIp = findLanIpv4()) }
    }

    private fun startSockets(s: CoroutineScope) {
        val server = runCatching { ServerSocket(TvNetworkConfig.DEFAULT_TCP_PORT) }.getOrElse {
            ServerSocket(0)
        }
        val dgram = runCatching { DatagramSocket(TvNetworkConfig.DEFAULT_UDP_PORT) }.getOrElse {
            DatagramSocket(0)
        }
        tcpSocket = server
        udpSocket = dgram
        _state.update { it.copy(tcpPort = server.localPort, udpPort = dgram.localPort) }

        s.launch { runTcpAcceptLoop(server) }
        s.launch { runUdpLoop(dgram) }
    }

    private suspend fun runTcpAcceptLoop(server: ServerSocket) {
        while (scope?.isActive == true && !server.isClosed) {
            val client = runCatching { server.accept() }.getOrNull() ?: break
            val remoteAddr = client.inetAddress
            if (remoteAddr == null || !LanSecurity.isPrivateLanAddress(remoteAddr)) {
                runCatching { client.close() }
                continue
            }
            scope?.launch { handleClient(client) }
        }
    }

    private suspend fun handleClient(socket: Socket) {
        val app = appContext ?: return
        val tvStore = store ?: return
        var wasConnected = false
        try {
            socket.soTimeout = 10_000
            socket.tcpNoDelay = true
            val input = DataInputStream(socket.getInputStream())
            val output = DataOutputStream(socket.getOutputStream())

            val first = TvProtocol.readTcpFrame(input) ?: return
            when (first.opcode) {
                TvOpcode.PAIR_HELLO -> {
                    if (!_state.value.pairingMode) return
                    val buf = ByteBuffer.wrap(first.payload).order(ByteOrder.BIG_ENDIAN)
                    if (first.payload.size < 4) return
                    val watchIdLen = buf.getShort().toInt() and 0xFFFF
                    if (watchIdLen !in 1..64 || first.payload.size < 4 + watchIdLen) return
                    val watchIdBytes = ByteArray(watchIdLen).also { buf.get(it) }
                    val nameLen = buf.getShort().toInt() and 0xFFFF
                    if (nameLen !in 1..64 || first.payload.size < 4 + watchIdLen + 2 + nameLen) return
                    val nameBytes = ByteArray(nameLen).also { buf.get(it) }
                    val pubLen = buf.getShort().toInt() and 0xFFFF
                    if (pubLen !in 32..256 || first.payload.size != 6 + watchIdLen + nameLen + pubLen) return
                    val watchPub = ByteArray(pubLen).also { buf.get(it) }

                    val watchId = String(watchIdBytes, Charsets.UTF_8)
                    val watchName = String(nameBytes, Charsets.UTF_8)

                    val tvKeyPair = TvCrypto.generateEcdhKeyPair()
                    val tvPub = tvKeyPair.public.encoded
                    val sharedKey = TvCrypto.deriveSharedKey(tvKeyPair.private, watchPub)
                    val code = TvCrypto.sasCode(sharedKey, watchPub, tvPub)

                    val tvIdBytes = tvStore.tvId().toByteArray(Charsets.UTF_8)
                    val tvNameBytes = tvStore.tvName().toByteArray(Charsets.UTF_8)
                    val resp = ByteBuffer.allocate(6 + tvIdBytes.size + tvNameBytes.size + tvPub.size)
                        .order(ByteOrder.BIG_ENDIAN)
                        .putShort(tvIdBytes.size.toShort()).put(tvIdBytes)
                        .putShort(tvNameBytes.size.toShort()).put(tvNameBytes)
                        .putShort(tvPub.size.toShort()).put(tvPub)
                        .array()

                    TvProtocol.writeTcpFrame(output, TvOpcode.PAIR_CHALLENGE, resp, null)
                    _state.update {
                        it.copy(
                            pairingCode = code,
                            statusText = "Confirm $code on $watchName",
                        )
                    }
                    OrbitSoundEngine.play(app, OrbitCue.DISCOVERED, 0.45f)

                    socket.soTimeout = 60_000
                    val approveFrame = TvProtocol.readTcpFrame(input) ?: return
                    if (approveFrame.opcode != TvOpcode.PAIR_APPROVE ||
                        !TvProtocol.verifyTcpMac(approveFrame, sharedKey)
                    ) {
                        TvProtocol.writeTcpFrame(output, TvOpcode.PAIR_RESULT, byteArrayOf(0), null)
                        return
                    }

                    val keyHex = TvProtocol.bytesToHex(sharedKey)
                    tvStore.savePairing(watchId = watchId, watchName = watchName, sharedKeyHex = keyHex)
                    TvProtocol.writeTcpFrame(output, TvOpcode.PAIR_RESULT, byteArrayOf(1), sharedKey)
                    stopPairingMode("Paired with $watchName")
                    runAuthenticatedSession(socket, input, output, sharedKey, watchName) { wasConnected = true }
                }

                TvOpcode.AUTH_HELLO -> {
                    val record = tvStore.loadPairing() ?: run {
                        TvProtocol.writeTcpFrame(output, TvOpcode.AUTH_FAIL, byteArrayOf(1), null)
                        return
                    }
                    val watchId = String(first.payload, Charsets.UTF_8)
                    if (watchId != record.watchId) {
                        TvProtocol.writeTcpFrame(output, TvOpcode.AUTH_FAIL, byteArrayOf(2), null)
                        return
                    }
                    val key = TvProtocol.hexToBytesOrNull(record.sharedKeyHex) ?: return
                    val nonce = TvCrypto.randomNonce(16)
                    TvProtocol.writeTcpFrame(output, TvOpcode.AUTH_CHALLENGE, nonce, null)

                    val proof = TvProtocol.readTcpFrame(input) ?: return
                    if (proof.opcode != TvOpcode.AUTH_PROOF ||
                        !proof.payload.contentEquals(nonce) ||
                        !TvProtocol.verifyTcpMac(proof, key)
                    ) {
                        TvProtocol.writeTcpFrame(output, TvOpcode.AUTH_FAIL, byteArrayOf(3), null)
                        return
                    }
                    TvProtocol.writeTcpFrame(output, TvOpcode.AUTH_OK, ByteArray(0), key)
                    runAuthenticatedSession(socket, input, output, key, record.watchName) {
                        wasConnected = true
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { socket.close() }
            if (activeClient === socket) {
                activeClient = null
                activeSessionKey = null
                lastUdpSeq = -1
                if (wasConnected) {
                    OrbitSoundEngine.play(app, OrbitCue.DISCONNECTED)
                }
                val paired = tvStore.loadPairing()
                _state.update {
                    it.copy(
                        connected = false,
                        statusText = if (paired != null) {
                            "Ready for ${paired.watchName}"
                        } else {
                            "Tap Pair New Device to broadcast on Wi-Fi"
                        },
                    )
                }
            }
        }
    }

    private fun runAuthenticatedSession(
        socket: Socket,
        input: DataInputStream,
        output: DataOutputStream,
        sessionKey: ByteArray,
        watchName: String,
        onActivated: () -> Unit,
    ) {
        val app = appContext ?: return
        val tvStore = store ?: return
        synchronized(lock) {
            val prev = activeClient
            if (prev != null && prev !== socket) runCatching { prev.close() }
            activeClient = socket
            activeSessionKey = sessionKey
            lastUdpSeq = -1
            textAssembler.reset()
        }
        onActivated()
        socket.soTimeout = 16_000
        _state.update {
            it.copy(
                paired = true,
                watchName = watchName,
                connected = true,
                pairingMode = false,
                pairingCode = null,
                statusText = "Connected to $watchName",
            )
        }
        OrbitSoundEngine.play(app, OrbitCue.CONNECTED)
        runCatching { sendTvAppsList(output, sessionKey, app) }

        while (scope?.isActive == true && !socket.isClosed) {
            val frame = TvProtocol.readTcpFrame(input) ?: break
            if (!TvProtocol.verifyTcpMac(frame, sessionKey)) break
            val accessibility = TvAccessibilityService.instance
            when (frame.opcode) {
                TvOpcode.HEARTBEAT -> {
                    val incoming = TvNames.decodeHeartbeat(frame.payload)
                    if (incoming != null && tvStore.updateWatchName(incoming)) {
                        _state.update {
                            it.copy(
                                watchName = incoming,
                                statusText = if (it.connected) "Connected to $incoming" else it.statusText,
                            )
                        }
                    }
                    synchronized(outputLock) {
                        TvProtocol.writeTcpFrame(
                            output,
                            TvOpcode.HEARTBEAT_ACK,
                            TvNames.encodeHeartbeat(tvStore.tvName()),
                            sessionKey,
                        )
                    }
                }
                TvOpcode.CLICK -> {
                    val right = frame.payload.firstOrNull()?.toInt() == 2
                    accessibility?.click(right)
                    OrbitSoundEngine.play(app, OrbitCue.TAP, 0.20f)
                }
                TvOpcode.MOUSE_ABS -> if (frame.payload.size >= 4) {
                    val buf = ByteBuffer.wrap(frame.payload).order(ByteOrder.BIG_ENDIAN)
                    val u = buf.getShort().toInt() and 0xFFFF
                    val v = buf.getShort().toInt() and 0xFFFF
                    accessibility?.moveAbsolute(u, v)
                }
                TvOpcode.MOUSE_BUTTON -> if (frame.payload.size >= 2) {
                    val right = frame.payload[0].toInt() == 2
                    val down = frame.payload[1].toInt() == 1
                    accessibility?.setButton(right, down)
                }
                TvOpcode.NAV -> {
                    val key = String(frame.payload, Charsets.UTF_8)
                    if (key in TvNavKey.ALL) {
                        accessibility?.handleNav(key)
                        OrbitSoundEngine.play(app, OrbitCue.TAP, 0.22f)
                    }
                }
                TvOpcode.TEXT_CHUNK -> {
                    val assembled = textAssembler.add(frame.payload)
                    if (assembled != null) {
                        if (accessibility == null) {
                            sendTextStatus(output, sessionKey, TvTextStatus.ERROR)
                        } else {
                            accessibility.insertText(assembled) { status ->
                                sendTextStatus(output, sessionKey, status)
                                if (status == TvTextStatus.INSERTED) {
                                    OrbitSoundEngine.play(app, OrbitCue.TOGGLE, 0.30f)
                                }
                            }
                        }
                    }
                }
                TvOpcode.GET_TV_APPS -> {
                    runCatching { sendTvAppsList(output, sessionKey, app) }
                }
                TvOpcode.OPEN_TV_APP -> {
                    val pkg = String(frame.payload, Charsets.UTF_8).trim()
                    val opened = TvAppRegistry.launch(app, pkg)
                    OrbitSoundEngine.play(app, if (opened) OrbitCue.TOGGLE else OrbitCue.DISCONNECTED, 0.30f)
                }
                TvOpcode.SET_ACCENT -> {
                    val accentName = String(frame.payload, Charsets.UTF_8).trim()
                    OrbitAccent.entries.firstOrNull { it.name == accentName }?.let { chosen ->
                        setAccent(chosen)
                        OrbitSoundEngine.play(app, OrbitCue.TOGGLE, 0.28f)
                    }
                }
                TvOpcode.UNPAIR -> {
                    forgetWatch()
                    break
                }
            }
        }
    }

    private fun sendTextStatus(output: DataOutputStream, sessionKey: ByteArray, status: Int) {
        runCatching {
            synchronized(outputLock) {
                TvProtocol.writeTcpFrame(
                    output,
                    TvOpcode.TEXT_STATUS,
                    byteArrayOf(status.toByte()),
                    sessionKey,
                )
            }
        }
    }

    private fun sendTvAppsList(output: DataOutputStream, sessionKey: ByteArray, app: Context) {
        val apps = TvAppRegistry.discover(app)
        val chunks = TvAppsAssembler.encodeChunks(appsSeq++, apps)
        synchronized(outputLock) {
            for (chunk in chunks) {
                TvProtocol.writeTcpFrame(output, TvOpcode.TV_APPS_CHUNK, chunk, sessionKey)
            }
        }
    }

    private fun runUdpLoop(socket: DatagramSocket) {
        val buf = ByteArray(128)
        while (scope?.isActive == true && !socket.isClosed) {
            val pkt = DatagramPacket(buf, buf.size)
            runCatching { socket.receive(pkt) }.getOrNull() ?: break
            val addr = pkt.address ?: continue
            if (!LanSecurity.isPrivateLanAddress(addr)) continue
            val key = activeSessionKey ?: continue
            val decoded = TvProtocol.decodeUdpMotion(pkt.data, pkt.length, key) ?: continue
            if (decoded.sequence <= lastUdpSeq) continue
            lastUdpSeq = decoded.sequence
            val accessibility = TvAccessibilityService.instance ?: continue
            when (decoded.opcode) {
                TvOpcode.MOUSE_REL -> accessibility.moveRelative(decoded.dx, decoded.dy)
                TvOpcode.MOUSE_ABS -> accessibility.moveAbsolute(decoded.u, decoded.v)
                TvOpcode.SCROLL -> accessibility.scroll(decoded.dx, decoded.dy)
            }
        }
    }

    private fun registerNsd(pairingActive: Boolean) {
        val app = appContext ?: return
        val mgr = nsdManager ?: (app.getSystemService(Context.NSD_SERVICE) as? NsdManager)?.also {
            nsdManager = it
        } ?: return
        nsdListener?.let { old -> runCatching { mgr.unregisterService(old) } }
        val tvStore = store ?: return
        val info = NsdServiceInfo().apply {
            serviceName = "Orbit-${tvStore.tvId()}"
            serviceType = TvNetworkConfig.NSD_SERVICE_TYPE
            port = _state.value.tcpPort
            setAttribute("id", tvStore.tvId())
            setAttribute("name", tvStore.tvName())
            setAttribute("udp", _state.value.udpPort.toString())
            setAttribute("pair", if (pairingActive) "1" else "0")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        nsdListener = listener
        runCatching { mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun findLanIpv4(): String? = runCatching {
        val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
        while (ifaces.hasMoreElements()) {
            val nif = ifaces.nextElement()
            if (!nif.isUp || nif.isLoopback) continue
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && LanSecurity.isPrivateLanAddress(addr)) {
                    return@runCatching addr.hostAddress
                }
            }
        }
        null
    }.getOrNull()

    private fun broadcastTargets(): List<InetAddress> {
        val out = LinkedHashSet<InetAddress>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                for (ia in nif.interfaceAddresses) {
                    val b = ia.broadcast ?: continue
                    if (b is Inet4Address) out.add(b)
                }
            }
        }
        runCatching { out.add(InetAddress.getByName("255.255.255.255")) }
        return out.toList()
    }
}
