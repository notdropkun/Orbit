package com.pieceofsheit.watchremote.wear

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.pieceofsheit.watchremote.shared.DeviceNames
import com.pieceofsheit.watchremote.shared.DiscoveredTv
import com.pieceofsheit.watchremote.shared.LanSecurity
import com.pieceofsheit.watchremote.shared.OrbitAccent
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.OrbitThemeStore
import com.pieceofsheit.watchremote.shared.PowerPolicy
import com.pieceofsheit.watchremote.shared.TvAppInfo
import com.pieceofsheit.watchremote.shared.TvAppsAssembler
import com.pieceofsheit.watchremote.shared.TvCrypto
import com.pieceofsheit.watchremote.shared.TvNames
import com.pieceofsheit.watchremote.shared.TvNetworkConfig
import com.pieceofsheit.watchremote.shared.TvOpcode
import com.pieceofsheit.watchremote.shared.TvProtocol
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import javax.net.SocketFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class TvClientState(
    val link: LinkState = LinkState.NotPaired,
    val paired: Boolean = false,
    val tvName: String? = null,
    val host: String? = null,
    val pairing: PairingUi = PairingUi.None,
    val availableTvs: List<DiscoveredTv> = emptyList(),
    val wifiReady: Boolean = true,
    val error: String? = null,
)

class TvWatchStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val paired: Boolean
        get() = !prefs.getString(KEY_TV_ID, null).isNullOrBlank() &&
            !prefs.getString(KEY_SHARED_KEY, null).isNullOrBlank()

    val tvId: String? get() = prefs.getString(KEY_TV_ID, null)
    val tvName: String? get() = prefs.getString(KEY_TV_NAME, null)
    val host: String? get() = prefs.getString(KEY_HOST, null)
    val tcpPort: Int get() = prefs.getInt(KEY_TCP_PORT, TvNetworkConfig.DEFAULT_TCP_PORT)
    val udpPort: Int get() = prefs.getInt(KEY_UDP_PORT, TvNetworkConfig.DEFAULT_UDP_PORT)
    val sharedKeyHex: String? get() = prefs.getString(KEY_SHARED_KEY, null)

    fun watchId(): String {
        val existing = prefs.getString(KEY_WATCH_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val bytes = ByteArray(4).also { SecureRandom().nextBytes(it) }
        val id = TvProtocol.bytesToHex(bytes)
        prefs.edit().putString(KEY_WATCH_ID, id).apply()
        return id
    }

    fun watchName(): String = WatchIdentity.name(appContext)

    fun updateName(name: String?) {
        val normalized = DeviceNames.normalize(name) ?: return
        if (normalized == tvName) return
        prefs.edit().putString(KEY_TV_NAME, normalized).apply()
    }

    fun save(tv: DiscoveredTv, sharedKeyHex: String) {
        prefs.edit()
            .putString(KEY_TV_ID, tv.id)
            .putString(KEY_TV_NAME, DeviceNames.display(tv.name, "TV"))
            .putString(KEY_HOST, tv.host)
            .putInt(KEY_TCP_PORT, tv.tcpPort)
            .putInt(KEY_UDP_PORT, tv.udpPort)
            .putString(KEY_SHARED_KEY, sharedKeyHex)
            .apply()
    }

    fun updateEndpoint(host: String, tcpPort: Int, udpPort: Int) {
        prefs.edit()
            .putString(KEY_HOST, host)
            .putInt(KEY_TCP_PORT, tcpPort)
            .putInt(KEY_UDP_PORT, udpPort)
            .apply()
    }

    fun loadShortcuts(): List<TvAppInfo> {
        val raw = prefs.getString(KEY_SHORTCUTS, null) ?: return emptyList()
        return TvAppInfo.listFromJson(raw)
    }

    fun saveShortcuts(apps: List<TvAppInfo>) {
        prefs.edit().putString(KEY_SHORTCUTS, TvAppInfo.listToJson(apps)).apply()
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_TV_ID)
            .remove(KEY_TV_NAME)
            .remove(KEY_HOST)
            .remove(KEY_TCP_PORT)
            .remove(KEY_UDP_PORT)
            .remove(KEY_SHARED_KEY)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "orbit_tv_watch_store"
        const val KEY_WATCH_ID = "watch_id"
        const val KEY_TV_ID = "tv_id"
        const val KEY_TV_NAME = "tv_name"
        const val KEY_HOST = "tv_host"
        const val KEY_TCP_PORT = "tv_tcp_port"
        const val KEY_UDP_PORT = "tv_udp_port"
        const val KEY_SHARED_KEY = "tv_shared_key"
        const val KEY_SHORTCUTS = "tv_pinned_shortcuts"
    }
}

/**
 * Watch-side Wi-Fi client for Android TV: discovers pairing TVs on the local LAN
 * (NSD mDNS + UDP pairing beacon), verifies private RFC1918 addresses, performs
 * ECDH + watch-side Approve pairing, streams authenticated UDP air-mouse/bezel
 * scroll packets, and sends reliable TCP clicks/nav/UTF-8 keyboard text.
 */
object WifiTvClient {
    private val _state = MutableStateFlow(TvClientState())
    val state: StateFlow<TvClientState> = _state.asStateFlow()

    private val _textStatus = MutableStateFlow<Int?>(null)
    val textStatus: StateFlow<Int?> = _textStatus.asStateFlow()

    private val _tvApps = MutableStateFlow<List<TvAppInfo>>(emptyList())
    val tvApps: StateFlow<List<TvAppInfo>> = _tvApps.asStateFlow()

    private val _pinnedShortcuts = MutableStateFlow<List<TvAppInfo>>(emptyList())
    val pinnedShortcuts: StateFlow<List<TvAppInfo>> = _pinnedShortcuts.asStateFlow()

    private val appsAssembler = TvAppsAssembler()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tcpOutQueue = Channel<Pair<Int, ByteArray>>(64)
    private val udpOutQueue = Channel<Triple<Int, Int, Int>>(Channel.CONFLATED)
    private val udpSeq = AtomicInteger(0)

    private var appContext: Context? = null
    private var store: TvWatchStore? = null

    private var discoveryJob: Job? = null
    private var connectJob: Job? = null
    private var pairJob: Job? = null
    private var pairingApproval: CompletableDeferred<Boolean>? = null

    private var nsdManager: NsdManager? = null
    private var nsdDiscovery: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var wifiNetwork: Network? = null

    @Volatile
    private var activeSessionKey: ByteArray? = null

    @Volatile
    private var activeUdpAddress: InetAddress? = null

    @Volatile
    private var activeUdpPort: Int = TvNetworkConfig.DEFAULT_UDP_PORT

    private val discoveredMap = LinkedHashMap<String, DiscoveredTv>()
    private val discoveredTimes = HashMap<String, Long>()
    private val seenPairingIds = HashSet<String>()

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val st = store ?: TvWatchStore(app).also { store = it }
        _pinnedShortcuts.value = st.loadShortcuts()
        _state.update {
            it.copy(
                link = if (st.paired) {
                    if (activeSessionKey != null) LinkState.Connected else LinkState.Disconnected
                } else {
                    LinkState.NotPaired
                },
                paired = st.paired,
                tvName = st.tvName,
                host = st.host,
            )
        }
    }

    fun startDiscovery(context: Context) {
        init(context)
        val app = appContext ?: return
        if (discoveryJob?.isActive == true) return
        requestWifiNetwork(app)
        acquireMulticastLock(app)
        startNsdDiscovery(app)
        discoveryJob = scope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(TvNetworkConfig.BEACON_PORT))
                    soTimeout = 1_500
                }
                val buf = ByteArray(256)
                while (isActive) {
                    val pkt = DatagramPacket(buf, buf.size)
                    val ok = runCatching { socket.receive(pkt) }.isSuccess
                    if (ok) {
                        val addr = pkt.address
                        val host = addr?.hostAddress
                        if (addr != null && host != null && LanSecurity.isPrivateLanAddress(addr)) {
                            TvProtocol.parsePairingBeacon(pkt.data, pkt.length, host)?.let { tv ->
                                handleDiscovered(tv)
                            }
                        }
                    }
                    pruneStaleDiscovered()
                }
            } catch (_: Exception) {
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        nsdDiscovery?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        nsdDiscovery = null
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        if (activeSessionKey == null && connectJob?.isActive != true) {
            releaseWifiNetwork()
        }
    }

    fun connectIfPaired(context: Context) {
        init(context)
        val app = appContext ?: return
        val st = store ?: return
        if (!st.paired) return
        if (activeSessionKey != null || connectJob?.isActive == true) return
        requestWifiNetwork(app)
        connectJob = scope.launch { runReconnectLoop(app, st) }
    }

    fun disconnectSession() {
        connectJob?.cancel()
        connectJob = null
        activeSessionKey = null
        activeUdpAddress = null
        releaseWifiNetwork()
        val st = store
        _state.update {
            it.copy(
                link = if (st?.paired == true) LinkState.Disconnected else LinkState.NotPaired,
            )
        }
    }

    fun startPairing(context: Context, tv: DiscoveredTv) {
        init(context)
        val app = appContext ?: return
        val st = store ?: return
        val inet = runCatching { InetAddress.getByName(tv.host) }.getOrNull()
        if (inet == null || !LanSecurity.isPrivateLanAddress(inet)) {
            _state.update { it.copy(error = "Only local Wi-Fi addresses are allowed") }
            return
        }
        connectJob?.cancel()
        pairJob?.cancel()
        pairingApproval?.cancel()
        requestWifiNetwork(app)
        OrbitSoundEngine.play(app, OrbitCue.CONNECTING)

        pairJob = scope.launch {
            var socket: Socket? = null
            try {
                _state.update { it.copy(link = LinkState.Connecting, error = null) }
                socket = createLanSocket(tv.host, tv.tcpPort, 10_000)
                socket.soTimeout = 10_000
                socket.tcpNoDelay = true
                val input = DataInputStream(socket.getInputStream())
                val output = DataOutputStream(socket.getOutputStream())

                val kp = TvCrypto.generateEcdhKeyPair()
                val watchPub = kp.public.encoded
                val watchIdBytes = st.watchId().toByteArray(Charsets.UTF_8)
                val watchNameBytes = st.watchName().toByteArray(Charsets.UTF_8)
                val hello = ByteBuffer.allocate(6 + watchIdBytes.size + watchNameBytes.size + watchPub.size)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putShort(watchIdBytes.size.toShort()).put(watchIdBytes)
                    .putShort(watchNameBytes.size.toShort()).put(watchNameBytes)
                    .putShort(watchPub.size.toShort()).put(watchPub)
                    .array()
                TvProtocol.writeTcpFrame(output, TvOpcode.PAIR_HELLO, hello, null)

                val ch = TvProtocol.readTcpFrame(input) ?: error("TV closed connection")
                if (ch.opcode != TvOpcode.PAIR_CHALLENGE || ch.payload.size < 6) {
                    error("Unexpected pairing reply")
                }
                val buf = ByteBuffer.wrap(ch.payload).order(ByteOrder.BIG_ENDIAN)
                val tvIdLen = buf.getShort().toInt() and 0xFFFF
                val tvId = String(ByteArray(tvIdLen).also { buf.get(it) }, Charsets.UTF_8)
                val tvNameLen = buf.getShort().toInt() and 0xFFFF
                val tvNameRaw = String(ByteArray(tvNameLen).also { buf.get(it) }, Charsets.UTF_8)
                val tvName = DeviceNames.display(tvNameRaw, tv.name)
                val tvPubLen = buf.getShort().toInt() and 0xFFFF
                val tvPub = ByteArray(tvPubLen).also { buf.get(it) }

                val sharedKey = TvCrypto.deriveSharedKey(kp.private, tvPub)
                val code = TvCrypto.sasCode(sharedKey, watchPub, tvPub)

                val approval = CompletableDeferred<Boolean>()
                pairingApproval = approval
                _state.update {
                    it.copy(pairing = PairingUi.Confirm(code, tvName))
                }
                val approved = approval.await()
                pairingApproval = null
                if (!approved) {
                    _state.update {
                        it.copy(
                            pairing = PairingUi.None,
                            link = if (st.paired) LinkState.Disconnected else LinkState.NotPaired,
                        )
                    }
                    return@launch
                }

                TvProtocol.writeTcpFrame(output, TvOpcode.PAIR_APPROVE, ByteArray(0), sharedKey)
                val result = TvProtocol.readTcpFrame(input)
                if (result == null ||
                    result.opcode != TvOpcode.PAIR_RESULT ||
                    !TvProtocol.verifyTcpMac(result, sharedKey) ||
                    result.payload.firstOrNull()?.toInt() != 1
                ) {
                    error("TV rejected pairing")
                }

                val pairedTv = tv.copy(id = tvId, name = tvName)
                st.save(pairedTv, TvProtocol.bytesToHex(sharedKey))
                synchronized(discoveredMap) {
                    discoveredMap.remove(tv.id)
                    discoveredMap.remove(tvId)
                }
                refreshAvailableTvs()
                _state.update {
                    it.copy(
                        paired = true,
                        tvName = tvName,
                        host = tv.host,
                        pairing = PairingUi.None,
                        error = null,
                    )
                }
                OrbitTiles.requestUpdate(app)
                runSessionLoop(app, socket, input, output, sharedKey, tv.host, tv.udpPort, st)
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        pairing = PairingUi.None,
                        link = if (st.paired) LinkState.Disconnected else LinkState.NotPaired,
                        error = e.message ?: "TV pairing failed",
                    )
                }
            } finally {
                runCatching { socket?.close() }
                pairingApproval = null
            }
        }
    }

    fun approvePairing() {
        pairingApproval?.complete(true)
    }

    fun cancelPairing() {
        pairingApproval?.complete(false)
        pairJob?.cancel()
        pairJob = null
        val st = store
        _state.update {
            it.copy(
                pairing = PairingUi.None,
                link = if (st?.paired == true) LinkState.Disconnected else LinkState.NotPaired,
            )
        }
    }

    fun dismissDiscovered(id: String) {
        synchronized(discoveredMap) {
            discoveredMap.remove(id)
            discoveredTimes.remove(id)
        }
        refreshAvailableTvs()
    }

    fun forgetTv() {
        val app = appContext
        queueReliable(TvOpcode.UNPAIR, ByteArray(0))
        store?.clear()
        disconnectSession()
        seenPairingIds.clear()
        _state.update {
            it.copy(
                link = LinkState.NotPaired,
                paired = false,
                tvName = null,
                host = null,
                pairing = PairingUi.None,
                error = null,
            )
        }
        if (app != null) {
            OrbitSoundEngine.play(app, OrbitCue.DISCONNECTED)
            OrbitTiles.requestUpdate(app)
        }
    }

    fun sendMouseDelta(dx: Int, dy: Int): Boolean {
        if (activeSessionKey == null) return false
        return udpOutQueue.trySend(Triple(TvOpcode.MOUSE_REL, dx, dy)).isSuccess
    }

    fun sendScroll(dx: Int, dy: Int): Boolean {
        if (activeSessionKey == null) return false
        return udpOutQueue.trySend(Triple(TvOpcode.SCROLL, dx, dy)).isSuccess
    }

    fun sendMouseAbsolute(u: Int, v: Int): Boolean {
        if (activeSessionKey == null) return false
        return udpOutQueue.trySend(
            Triple(TvOpcode.MOUSE_ABS, u.coerceIn(0, 65535), v.coerceIn(0, 65535)),
        ).isSuccess
    }

    fun sendClick(right: Boolean): Boolean =
        queueReliable(TvOpcode.CLICK, TvProtocol.encodeClick(right))

    fun sendButton(right: Boolean, down: Boolean): Boolean =
        queueReliable(TvOpcode.MOUSE_BUTTON, TvProtocol.encodeButton(right, down))

    fun sendNav(key: String): Boolean =
        queueReliable(TvOpcode.NAV, key.toByteArray(Charsets.UTF_8))

    fun sendTextChunks(session: Int, text: String): Boolean {
        val chunks = TvProtocol.buildTextChunks(session, text, chunkSize = 480)
        if (chunks.isEmpty()) return false
        return chunks.all { queueReliable(TvOpcode.TEXT_CHUNK, it) }
    }

    fun clearTextStatus() {
        _textStatus.value = null
    }

    fun sendGetApps(): Boolean =
        queueReliable(TvOpcode.GET_TV_APPS, ByteArray(0))

    fun sendOpenApp(packageName: String): Boolean =
        queueReliable(TvOpcode.OPEN_TV_APP, packageName.toByteArray(Charsets.UTF_8))

    fun sendAccent(accent: OrbitAccent): Boolean =
        queueReliable(TvOpcode.SET_ACCENT, accent.name.toByteArray(Charsets.UTF_8))

    fun togglePinnedShortcut(app: TvAppInfo): Boolean {
        val current = _pinnedShortcuts.value.toMutableList()
        val existingIndex = current.indexOfFirst { it.packageName == app.packageName }
        val added = if (existingIndex >= 0) {
            current.removeAt(existingIndex)
            false
        } else {
            current.add(app)
            true
        }
        store?.saveShortcuts(current)
        _pinnedShortcuts.value = current
        appContext?.let { OrbitTiles.requestUpdate(it) }
        return added
    }

    private fun queueReliable(opcode: Int, payload: ByteArray): Boolean {
        if (activeSessionKey == null) return false
        return tcpOutQueue.trySend(opcode to payload).isSuccess
    }

    private suspend fun runReconnectLoop(app: Context, st: TvWatchStore) {
        var attempt = 0
        while (scope.isActive && st.paired) {
            var reachedSession = false
            val host = synchronized(discoveredMap) {
                discoveredMap[st.tvId]?.host
            } ?: st.host
            val keyHex = st.sharedKeyHex
            val key = keyHex?.let(TvProtocol::hexToBytesOrNull)
            if (host != null && key != null && key.size == 32) {
                var socket: Socket? = null
                try {
                    val inet = InetAddress.getByName(host)
                    if (LanSecurity.isPrivateLanAddress(inet)) {
                        _state.update { it.copy(link = LinkState.Connecting, error = null) }
                        socket = createLanSocket(host, st.tcpPort, 4_000)
                        socket.soTimeout = 10_000
                        socket.tcpNoDelay = true
                        val input = DataInputStream(socket.getInputStream())
                        val output = DataOutputStream(socket.getOutputStream())
                        TvProtocol.writeTcpFrame(
                            output,
                            TvOpcode.AUTH_HELLO,
                            st.watchId().toByteArray(Charsets.UTF_8),
                            null,
                        )
                        val challenge = TvProtocol.readTcpFrame(input)
                        if (challenge != null && challenge.opcode == TvOpcode.AUTH_CHALLENGE) {
                            TvProtocol.writeTcpFrame(output, TvOpcode.AUTH_PROOF, challenge.payload, key)
                            val ack = TvProtocol.readTcpFrame(input)
                            if (ack != null && ack.opcode == TvOpcode.AUTH_OK &&
                                TvProtocol.verifyTcpMac(ack, key)
                            ) {
                                reachedSession = true
                                runSessionLoop(app, socket, input, output, key, host, st.udpPort, st)
                            }
                        }
                    }
                } catch (_: Exception) {
                } finally {
                    runCatching { socket?.close() }
                }
            }
            _state.update {
                it.copy(link = if (st.paired) LinkState.Disconnected else LinkState.NotPaired)
            }
            if (reachedSession) attempt = 0
            delay(PowerPolicy.reconnectDelayMs(attempt))
            attempt++
        }
    }

    private suspend fun runSessionLoop(
        app: Context,
        socket: Socket,
        input: DataInputStream,
        output: DataOutputStream,
        sessionKey: ByteArray,
        host: String,
        udpPort: Int,
        st: TvWatchStore,
    ) {
        val targetAddr = InetAddress.getByName(host)
        activeSessionKey = sessionKey
        activeUdpAddress = targetAddr
        activeUdpPort = udpPort
        udpSeq.set(0)
        appsAssembler.reset()
        while (tcpOutQueue.tryReceive().isSuccess) Unit
        _state.update { it.copy(link = LinkState.Connected, host = host, error = null) }
        OrbitSoundEngine.play(app, OrbitCue.CONNECTED)
        OrbitTiles.requestUpdate(app)
        queueReliable(TvOpcode.SET_ACCENT, OrbitThemeStore.load(app).name.toByteArray(Charsets.UTF_8))

        socket.soTimeout = 16_000
        val udpSock = DatagramSocket().also { sock ->
            runCatching { wifiNetwork?.bindSocket(sock) }
        }
        val writerJob = scope.launch {
            while (isActive && !socket.isClosed) {
                val item = tcpOutQueue.receive()
                runCatching {
                    TvProtocol.writeTcpFrame(output, item.first, item.second, sessionKey)
                }.onFailure { return@launch }
            }
        }
        val udpJob = scope.launch {
            while (isActive && activeSessionKey != null) {
                val (opcode, dx, dy) = udpOutQueue.receive()
                val pkt = if (opcode == TvOpcode.MOUSE_ABS) {
                    TvProtocol.encodeUdpAbsolute(
                        sequence = udpSeq.incrementAndGet(),
                        u = dx,
                        v = dy,
                        hmacKey = sessionKey,
                    )
                } else {
                    TvProtocol.encodeUdpMotion(
                        opcode = opcode,
                        sequence = udpSeq.incrementAndGet(),
                        dx = dx,
                        dy = dy,
                        hmacKey = sessionKey,
                    )
                }
                runCatching {
                    udpSock.send(DatagramPacket(pkt, pkt.size, targetAddr, udpPort))
                }
            }
        }
        val hbJob = scope.launch {
            while (isActive && !socket.isClosed) {
                tcpOutQueue.trySend(
                    TvOpcode.HEARTBEAT to
                        TvNames.encodeHeartbeat(WatchIdentity.name(app)),
                )
                delay(PowerPolicy.HEARTBEAT_INTERVAL_MS)
            }
        }

        try {
            while (scope.isActive && !socket.isClosed) {
                val frame = TvProtocol.readTcpFrame(input) ?: break
                if (!TvProtocol.verifyTcpMac(frame, sessionKey)) break
                when (frame.opcode) {
                    TvOpcode.HEARTBEAT_ACK -> {
                        val name = TvNames.decodeHeartbeat(frame.payload)
                        if (name != null && name != st.tvName) {
                            st.updateName(name)
                            _state.update { it.copy(tvName = name) }
                            scope.launch { WatchEcosystemPublisher.publish(app) }
                        }
                    }
                    TvOpcode.TEXT_STATUS -> {
                        _textStatus.value = frame.payload.firstOrNull()?.toInt()?.and(0xFF)
                    }
                    TvOpcode.TV_APPS_CHUNK -> {
                        val list = appsAssembler.add(frame.payload)
                        if (list != null) {
                            _tvApps.value = list
                        }
                    }
                    TvOpcode.UNPAIR -> {
                        st.clear()
                        break
                    }
                }
            }
        } finally {
            writerJob.cancel()
            udpJob.cancel()
            hbJob.cancel()
            runCatching { udpSock.close() }
            activeSessionKey = null
            activeUdpAddress = null
            OrbitSoundEngine.play(app, OrbitCue.DISCONNECTED)
            OrbitTiles.requestUpdate(app)
        }
    }

    private fun handleDiscovered(tv: DiscoveredTv) {
        val st = store
        if (st?.paired == true && st.tvId == tv.id) {
            st.updateEndpoint(tv.host, tv.tcpPort, tv.udpPort)
            _state.update { it.copy(host = tv.host) }
        }
        if (!tv.pairingActive) return
        val isNew: Boolean
        synchronized(discoveredMap) {
            discoveredMap[tv.id] = tv
            discoveredTimes[tv.id] = System.currentTimeMillis()
            isNew = seenPairingIds.add(tv.id)
        }
        refreshAvailableTvs()
        if (isNew && appContext != null && st?.tvId != tv.id) {
            OrbitSoundEngine.play(appContext!!, OrbitCue.DISCOVERED)
        }
    }

    private fun pruneStaleDiscovered() {
        val now = System.currentTimeMillis()
        var changed = false
        synchronized(discoveredMap) {
            val it = discoveredTimes.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (now - entry.value > 10_000L) {
                    it.remove()
                    discoveredMap.remove(entry.key)
                    changed = true
                }
            }
        }
        if (changed) refreshAvailableTvs()
    }

    private fun refreshAvailableTvs() {
        val list = synchronized(discoveredMap) { discoveredMap.values.toList() }
        _state.update { it.copy(availableTvs = list) }
    }

    private fun startNsdDiscovery(app: Context) {
        val mgr = nsdManager ?: (app.getSystemService(Context.NSD_SERVICE) as? NsdManager)?.also {
            nsdManager = it
        } ?: return
        if (nsdDiscovery != null) return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val hostAddr = info.host ?: return
                        val host = hostAddr.hostAddress ?: return
                        if (!LanSecurity.isPrivateLanAddress(hostAddr)) return
                        val attrs = info.attributes
                        val id = attrs["id"]?.toString(Charsets.UTF_8) ?: info.serviceName
                        val name = attrs["name"]?.toString(Charsets.UTF_8) ?: info.serviceName
                        val udp = attrs["udp"]?.toString(Charsets.UTF_8)?.toIntOrNull()
                            ?: TvNetworkConfig.DEFAULT_UDP_PORT
                        val pair = attrs["pair"]?.toString(Charsets.UTF_8) == "1"
                        handleDiscovered(
                            DiscoveredTv(
                                id = id,
                                name = name,
                                host = host,
                                tcpPort = info.port,
                                udpPort = udp,
                                pairingActive = pair,
                            ),
                        )
                    }
                })
            }
        }
        nsdDiscovery = listener
        runCatching { mgr.discoverServices(TvNetworkConfig.NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun createLanSocket(host: String, port: Int, timeoutMs: Int): Socket {
        val factory = wifiNetwork?.socketFactory ?: SocketFactory.getDefault()
        val sock = factory.createSocket()
        sock.connect(InetSocketAddress(InetAddress.getByName(host), port), timeoutMs)
        return sock
    }

    private fun acquireMulticastLock(app: Context) {
        val wm = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        val lock = multicastLock ?: wm.createMulticastLock("orbit_tv_mdns").apply {
            setReferenceCounted(false)
            multicastLock = this
        }
        runCatching { if (!lock.isHeld) lock.acquire() }
    }

    private fun requestWifiNetwork(app: Context) {
        if (wifiCallback != null) return
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                wifiNetwork = network
                _state.update { it.copy(wifiReady = true) }
            }

            override fun onLost(network: Network) {
                if (wifiNetwork == network) wifiNetwork = null
            }
        }
        wifiCallback = cb
        runCatching { cm.requestNetwork(req, cb) }
    }

    private fun releaseWifiNetwork() {
        val cb = wifiCallback ?: return
        wifiCallback = null
        wifiNetwork = null
        val cm = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { cm?.unregisterNetworkCallback(cb) }
    }
}
