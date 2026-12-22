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
import com.pieceofsheit.watchremote.shared.BeamMeta
import com.pieceofsheit.watchremote.shared.DeviceNames
import com.pieceofsheit.watchremote.shared.DiscoveredPc
import com.pieceofsheit.watchremote.shared.LanSecurity
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.Paths
import com.pieceofsheit.watchremote.shared.PcLanCrypto
import com.pieceofsheit.watchremote.shared.PcLanFileAck
import com.pieceofsheit.watchremote.shared.PcLanFileMeta
import com.pieceofsheit.watchremote.shared.PcLanFileRules
import com.pieceofsheit.watchremote.shared.PcLanNames
import com.pieceofsheit.watchremote.shared.PcLanNetworkConfig
import com.pieceofsheit.watchremote.shared.PcLanOpcode
import com.pieceofsheit.watchremote.shared.PcLanProtocol
import com.pieceofsheit.watchremote.shared.PcLanTextAssembler
import com.pieceofsheit.watchremote.shared.PowerPolicy
import com.pieceofsheit.watchremote.shared.RelayRequest
import com.pieceofsheit.watchremote.shared.RelayRules
import com.pieceofsheit.watchremote.shared.WatchActionRequest
import com.pieceofsheit.watchremote.shared.WatchActionResponse
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

enum class PcFileSendState { SENDING, SENT, FAILED }

data class PcFileSend(
    val id: String,
    val sourceId: String,
    val name: String,
    val state: PcFileSendState,
    val bytes: Long = 0L,
    val size: Long = 0L,
    val error: String? = null,
)

private data class IncomingLanFile(
    val meta: PcLanFileMeta,
    val temp: File,
    val output: java.io.OutputStream,
    var received: Long = 0L,
)

data class PcLanState(
    val link: LinkState = LinkState.NotPaired,
    val paired: Boolean = false,
    val pcName: String? = null,
    val host: String? = null,
    val pairing: PairingUi = PairingUi.None,
    val availablePcs: List<DiscoveredPc> = emptyList(),
    val wifiReady: Boolean = true,
    val error: String? = null,
)

class PcLanWatchStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val paired: Boolean
        get() = !prefs.getString(KEY_PC_ID, null).isNullOrBlank() &&
            !prefs.getString(KEY_SHARED_KEY, null).isNullOrBlank()

    val pcId: String? get() = prefs.getString(KEY_PC_ID, null)
    val pcName: String? get() = prefs.getString(KEY_PC_NAME, null)
    val host: String? get() = prefs.getString(KEY_HOST, null)
    val tcpPort: Int get() = prefs.getInt(KEY_TCP_PORT, PcLanNetworkConfig.DEFAULT_TCP_PORT)
    val sharedKeyHex: String? get() = prefs.getString(KEY_SHARED_KEY, null)

    fun watchId(): String {
        val existing = prefs.getString(KEY_WATCH_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val bytes = ByteArray(4).also { SecureRandom().nextBytes(it) }
        val id = PcLanCrypto.bytesToHex(bytes)
        prefs.edit().putString(KEY_WATCH_ID, id).apply()
        return id
    }

    fun watchName(): String = WatchIdentity.name(appContext)

    fun updateName(name: String?) {
        val normalized = DeviceNames.normalize(name) ?: return
        if (normalized == pcName) return
        prefs.edit().putString(KEY_PC_NAME, normalized).apply()
    }

    fun save(pc: DiscoveredPc, sharedKeyHex: String) {
        prefs.edit()
            .putString(KEY_PC_ID, pc.id)
            .putString(KEY_PC_NAME, DeviceNames.display(pc.name, "PC"))
            .putString(KEY_HOST, pc.host)
            .putInt(KEY_TCP_PORT, pc.tcpPort)
            .putString(KEY_SHARED_KEY, sharedKeyHex)
            .apply()
    }

    fun updateEndpoint(host: String, tcpPort: Int) {
        prefs.edit().putString(KEY_HOST, host).putInt(KEY_TCP_PORT, tcpPort).apply()
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_PC_ID)
            .remove(KEY_PC_NAME)
            .remove(KEY_HOST)
            .remove(KEY_TCP_PORT)
            .remove(KEY_SHARED_KEY)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "orbit_pc_lan_store"
        const val KEY_WATCH_ID = "watch_id"
        const val KEY_PC_ID = "pc_id"
        const val KEY_PC_NAME = "pc_name"
        const val KEY_HOST = "pc_host"
        const val KEY_TCP_PORT = "pc_tcp_port"
        const val KEY_SHARED_KEY = "pc_shared_key"
    }
}

/**
 * Watch-side Wi-Fi control for Windows. Ordinary commands and keyboard text are
 * AES-GCM sealed over the local network; the touchpad keeps using BLE.
 */
object WifiPcClient {
    private val _state = MutableStateFlow(PcLanState())
    val state: StateFlow<PcLanState> = _state.asStateFlow()

    private val _textStatus = MutableStateFlow<Int?>(null)
    val textStatus: StateFlow<Int?> = _textStatus.asStateFlow()

    private val _pcApps = MutableStateFlow<List<PcApp>>(emptyList())
    val pcApps: StateFlow<List<PcApp>> = _pcApps.asStateFlow()

    private val _fileSends = MutableStateFlow<List<PcFileSend>>(emptyList())
    val fileSends: StateFlow<List<PcFileSend>> = _fileSends.asStateFlow()

    private val fileSendMutex = Mutex()
    private val fileAcks = ConcurrentHashMap<String, CompletableDeferred<PcLanFileAck>>()

    private const val FILE_FRAME_TIMEOUT_MS = 10_000L
    private const val FILE_ACK_TIMEOUT_MS = 20_000L

    private val appsAssembler = PcLanTextAssembler()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val outQueue = Channel<Pair<Int, ByteArray>>(64)

    private var appContext: Context? = null
    private var store: PcLanWatchStore? = null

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
    private var activeHost: String? = null

    private val discoveredMap = LinkedHashMap<String, DiscoveredPc>()
    private val discoveredTimes = HashMap<String, Long>()

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val st = store ?: PcLanWatchStore(app).also { store = it }
        _state.update {
            it.copy(
                link = if (st.paired) {
                    if (activeSessionKey != null) LinkState.Connected else LinkState.Disconnected
                } else {
                    LinkState.NotPaired
                },
                paired = st.paired,
                pcName = st.pcName,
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
                    bind(InetSocketAddress(PcLanNetworkConfig.BEACON_PORT))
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
                            PcLanProtocol.parseBeacon(pkt.data, pkt.length, host)?.let { pc ->
                                handleDiscovered(pc)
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

    fun startPairing(context: Context, pc: DiscoveredPc) {
        init(context)
        val app = appContext ?: return
        val st = store ?: return
        val inet = runCatching { InetAddress.getByName(pc.host) }.getOrNull()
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
                socket = createLanSocket(pc.host, pc.tcpPort, 10_000)
                socket.soTimeout = 10_000
                socket.tcpNoDelay = true
                val input = DataInputStream(socket.getInputStream())
                val output = DataOutputStream(socket.getOutputStream())

                val kp = PcLanCrypto.generateEcdhKeyPair()
                val watchPub = kp.public.encoded
                val watchIdBytes = st.watchId().toByteArray(Charsets.UTF_8)
                val watchNameBytes = st.watchName().toByteArray(Charsets.UTF_8)
                val hello = ByteBuffer.allocate(6 + watchIdBytes.size + watchNameBytes.size + watchPub.size)
                    .order(ByteOrder.BIG_ENDIAN)
                    .putShort(watchIdBytes.size.toShort()).put(watchIdBytes)
                    .putShort(watchNameBytes.size.toShort()).put(watchNameBytes)
                    .putShort(watchPub.size.toShort()).put(watchPub)
                    .array()
                PcLanProtocol.writePlain(output, PcLanOpcode.PAIR_HELLO, hello)

                val challenge = PcLanProtocol.readFrame(input) ?: error("PC closed pairing")
                if (challenge.opcode != PcLanOpcode.PAIR_CHALLENGE || challenge.payload.size < 6) {
                    error("Unexpected pairing reply")
                }
                val buf = ByteBuffer.wrap(challenge.payload).order(ByteOrder.BIG_ENDIAN)
                val pcIdLen = buf.getShort().toInt() and 0xFFFF
                val pcId = String(ByteArray(pcIdLen).also { buf.get(it) }, Charsets.UTF_8)
                val pcNameLen = buf.getShort().toInt() and 0xFFFF
                val pcNameRaw = String(ByteArray(pcNameLen).also { buf.get(it) }, Charsets.UTF_8)
                val pcName = DeviceNames.display(pcNameRaw, pc.name)
                val pcPubLen = buf.getShort().toInt() and 0xFFFF
                val pcPub = ByteArray(pcPubLen).also { buf.get(it) }

                val sharedKey = PcLanCrypto.deriveSharedKey(kp.private, pcPub)
                val code = PcLanCrypto.sasCode(sharedKey, watchPub, pcPub)

                val approval = CompletableDeferred<Boolean>()
                pairingApproval = approval
                _state.update { it.copy(pairing = PairingUi.Confirm(code, pcName)) }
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

                PcLanProtocol.writeMac(output, PcLanOpcode.PAIR_APPROVE, ByteArray(0), sharedKey)
                val result = PcLanProtocol.readFrame(input)
                if (result == null ||
                    result.opcode != PcLanOpcode.PAIR_RESULT ||
                    !PcLanProtocol.verifyMac(result, sharedKey) ||
                    result.payload.firstOrNull()?.toInt() != 1
                ) {
                    error("PC rejected pairing")
                }

                val pairedPc = pc.copy(id = pcId, name = pcName)
                st.save(pairedPc, PcLanCrypto.bytesToHex(sharedKey))
                synchronized(discoveredMap) {
                    discoveredMap.remove(pc.id)
                    discoveredMap.remove(pcId)
                }
                refreshAvailablePcs()
                _state.update {
                    it.copy(
                        paired = true,
                        pcName = pcName,
                        host = pc.host,
                        pairing = PairingUi.None,
                        error = null,
                    )
                }
                runSessionLoop(app, socket, input, output, sharedKey, pc.host, st)
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        pairing = PairingUi.None,
                        link = if (st.paired) LinkState.Disconnected else LinkState.NotPaired,
                        error = e.message ?: "Windows pairing failed",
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

    fun forgetPc() {
        val app = appContext
        queueReliable(PcLanOpcode.UNPAIR, ByteArray(0))
        store?.clear()
        connectJob?.cancel()
        connectJob = null
        activeSessionKey = null
        _state.update {
            it.copy(
                link = LinkState.NotPaired,
                paired = false,
                pcName = null,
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

    fun dismissDiscovered(id: String) {
        synchronized(discoveredMap) {
            discoveredMap.remove(id)
            discoveredTimes.remove(id)
        }
        refreshAvailablePcs()
    }

    fun sendCommand(command: String): Boolean =
        queueReliable(PcLanOpcode.COMMAND, command.toByteArray(Charsets.UTF_8))

    fun sendTextChunks(session: Int, text: String): Boolean {
        val chunks = PcLanProtocol.buildTextChunks(session, text)
        if (chunks.isEmpty()) return false
        return chunks.all { queueReliable(PcLanOpcode.TEXT_CHUNK, it) }
    }

    fun clearTextStatus() {
        _textStatus.value = null
    }

    /** Sends the outcome of a PC-requested watch action back over the LAN session. */
    fun sendWatchActionAck(response: WatchActionResponse): Boolean =
        queueReliable(PcLanOpcode.WATCH_ACTION_ACK, response.toJson().toByteArray(Charsets.UTF_8))

    /** Sends a watch-stored file to the paired Windows PC over the encrypted LAN session. */
    fun sendFile(context: Context, item: StoredBeam): Boolean {
        val app = context.applicationContext
        init(app)
        BeamRepository.ensureLoaded(app)
        if (!BeamRepository.exists(app, item)) {
            BeamRepository.setNotice("File is missing")
            return false
        }
        if (activeSessionKey == null) {
            BeamRepository.setNotice("Connect Windows over Wi-Fi first")
            return false
        }
        val meta = PcLanFileMeta.newFor(item.name, item.mime, item.sizeBytes)
        if (meta == null) {
            BeamRepository.setNotice("Can't send this file")
            return false
        }
        _fileSends.update { list ->
            (listOf(
                PcFileSend(
                    id = meta.id,
                    sourceId = item.id,
                    name = meta.name,
                    state = PcFileSendState.SENDING,
                    size = meta.size,
                ),
            ) + list).take(8)
        }
        BeamRepository.setNotice("Sending ${meta.name} to PC...")
        scope.launch { sendFileInternal(app, item, meta) }
        return true
    }

    private suspend fun sendFileInternal(app: Context, item: StoredBeam, meta: PcLanFileMeta) {
        fileSendMutex.withLock {
            val ackDeferred = CompletableDeferred<PcLanFileAck>()
            fileAcks[meta.id] = ackDeferred
            try {
                val key = activeSessionKey ?: throw IOException("PC not connected over Wi-Fi")
                enqueueFileFrame(key, PcLanOpcode.FILE_META, meta.toJson().toByteArray(Charsets.UTF_8))
                var sent = 0L
                val opened = BeamRepository.openInput(app, item) ?: throw IOException("File is missing")
                opened.use { input ->
                    val buffer = ByteArray(PcLanFileRules.CHUNK_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        sent += read
                        if (sent > meta.size) throw IOException("File changed while sending")
                        val chunk = if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)
                        enqueueFileFrame(key, PcLanOpcode.FILE_CHUNK, chunk)
                        updateFileSend(meta.id) { it.copy(bytes = sent) }
                    }
                }
                if (sent != meta.size) throw IOException("File changed while sending")
                enqueueFileFrame(key, PcLanOpcode.FILE_END, meta.id.toByteArray(Charsets.UTF_8))
                val ack = withTimeoutOrNull(FILE_ACK_TIMEOUT_MS) { ackDeferred.await() }
                    ?: throw IOException("PC did not confirm the file")
                if (!ack.ok) throw IOException(ack.message ?: "PC could not save the file")
                updateFileSend(meta.id) {
                    it.copy(state = PcFileSendState.SENT, bytes = meta.size, error = null)
                }
                BeamRepository.setNotice("Sent ${meta.name} to PC")
                scope.launch { WatchEcosystemPublisher.publish(app) }
            } catch (e: Exception) {
                val message = e.message?.takeIf { it.isNotBlank() }?.take(120) ?: "Could not send to PC"
                updateFileSend(meta.id) { it.copy(state = PcFileSendState.FAILED, error = message) }
                BeamRepository.setNotice(message)
            } finally {
                fileAcks.remove(meta.id)
            }
        }
    }

    private suspend fun enqueueFileFrame(key: ByteArray, opcode: Int, payload: ByteArray) {
        val sent = withTimeoutOrNull(FILE_FRAME_TIMEOUT_MS) { outQueue.send(opcode to payload) }
        if (sent == null) throw IOException("PC connection is busy")
        val current = activeSessionKey
        if (current == null || !current.contentEquals(key)) throw IOException("PC disconnected")
    }

    private fun updateFileSend(id: String, transform: (PcFileSend) -> PcFileSend) {
        _fileSends.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    private fun closeIncoming(file: IncomingLanFile?, delete: Boolean = true) {
        if (file == null) return
        runCatching { file.output.close() }
        if (delete) runCatching { file.temp.delete() }
    }

    private fun queueReliable(opcode: Int, payload: ByteArray): Boolean {
        if (activeSessionKey == null) return false
        return outQueue.trySend(opcode to payload).isSuccess
    }

    private suspend fun runReconnectLoop(app: Context, st: PcLanWatchStore) {
        // Out of range this loop used to retry every three seconds forever, which is the
        // largest avoidable battery cost on the Wi-Fi path. Back off to 30 s, and snap
        // straight back the moment a session actually opens.
        var attempt = 0
        while (scope.isActive && st.paired) {
            var reachedSession = false
            val host = synchronized(discoveredMap) {
                discoveredMap[st.pcId]?.host
            } ?: st.host
            val keyHex = st.sharedKeyHex
            val key = keyHex?.let(PcLanCrypto::hexToBytesOrNull)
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
                        PcLanProtocol.writePlain(
                            output,
                            PcLanOpcode.AUTH_HELLO,
                            st.watchId().toByteArray(Charsets.UTF_8),
                        )
                        val challenge = PcLanProtocol.readFrame(input)
                        if (challenge != null && challenge.opcode == PcLanOpcode.AUTH_CHALLENGE) {
                            PcLanProtocol.writeMac(
                                output,
                                PcLanOpcode.AUTH_PROOF,
                                challenge.payload,
                                key,
                            )
                            val ack = PcLanProtocol.readFrame(input)
                            if (ack != null && ack.opcode == PcLanOpcode.AUTH_OK &&
                                PcLanProtocol.verifyMac(ack, key)
                            ) {
                                reachedSession = true
                                runSessionLoop(app, socket, input, output, key, host, st)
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
        st: PcLanWatchStore,
    ) {
        activeSessionKey = sessionKey
        activeHost = host
        while (outQueue.tryReceive().isSuccess) Unit
        _state.update { it.copy(link = LinkState.Connected, host = host, error = null) }
        OrbitSoundEngine.play(app, OrbitCue.CONNECTED)
        OrbitTiles.requestUpdate(app)

        socket.soTimeout = 16_000
        val writerJob = scope.launch {
            while (isActive && !socket.isClosed) {
                val (opcode, payload) = outQueue.receive()
                runCatching {
                    PcLanProtocol.writeEncrypted(output, opcode, payload, sessionKey)
                }.onFailure {
                    runCatching { socket.close() }
                    return@launch
                }
            }
        }
        val hbJob = scope.launch {
            while (isActive && !socket.isClosed) {
                outQueue.trySend(
                    PcLanOpcode.HEARTBEAT to
                        PcLanNames.encodeHeartbeat(WatchIdentity.name(app)),
                )
                delay(PowerPolicy.HEARTBEAT_INTERVAL_MS)
            }
        }

        var incoming: IncomingLanFile? = null
        try {
            while (scope.isActive && !socket.isClosed) {
                val frame = PcLanProtocol.readFrame(input, sessionKey) ?: break
                when (frame.opcode) {
                    PcLanOpcode.HEARTBEAT_ACK -> {
                        val name = PcLanNames.decodeHeartbeat(frame.payload)
                        if (name != null && name != st.pcName) {
                            st.updateName(name)
                            _state.update { it.copy(pcName = name) }
                            scope.launch { WatchEcosystemPublisher.publish(app) }
                        }
                    }
                    PcLanOpcode.TEXT_STATUS -> {
                        _textStatus.value = frame.payload.firstOrNull()?.toInt()?.and(0xFF)
                    }
                    PcLanOpcode.PC_APPS_CHUNK -> {
                        val json = appsAssembler.add(frame.payload)
                        if (json != null) _pcApps.value = PcApp.listFromJson(json)
                    }
                    PcLanOpcode.PC_NOW_PLAYING -> {
                        PcMediaState.update(String(frame.payload, Charsets.UTF_8))
                        scope.launch { WatchEcosystemPublisher.publish(app) }
                    }
                    PcLanOpcode.WATCH_ACTION -> {
                        val request = WatchActionRequest.fromJson(String(frame.payload, Charsets.UTF_8))
                        if (request != null) {
                            val response = WatchActionController.handle(
                                app,
                                request,
                                WatchActionController.PC_LAN_NODE,
                            )
                            queueReliable(
                                PcLanOpcode.WATCH_ACTION_ACK,
                                response.toJson().toByteArray(Charsets.UTF_8),
                            )
                        }
                    }
                    PcLanOpcode.WATCH_ACTION_ACK -> Unit
                    PcLanOpcode.RELAY_TO_PHONE -> {
                        val raw = String(frame.payload, Charsets.UTF_8)
                        val relay = RelayRequest.fromJson(raw)
                        if (relay != null && relay.source == "pc" &&
                            relay.command.uppercase() in RelayRules.TO_PHONE
                        ) {
                            scope.launch {
                                WatchRemoteClient.sendRelayToPhone(app, Paths.RELAY_PHONE, raw)
                            }
                        }
                    }
                    PcLanOpcode.FILE_META -> {
                        closeIncoming(incoming)
                        incoming = null
                        val meta = PcLanFileMeta.fromJson(String(frame.payload, Charsets.UTF_8))
                        if (meta != null) {
                            runCatching {
                                val temp = File(app.cacheDir, "lan-in-${meta.id}.part")
                                temp.parentFile?.mkdirs()
                                incoming = IncomingLanFile(meta, temp, temp.outputStream())
                            }
                        }
                    }
                    PcLanOpcode.FILE_CHUNK -> {
                        val active = incoming ?: continue
                        val ok = try {
                            if (frame.payload.isEmpty() ||
                                frame.payload.size > PcLanFileRules.CHUNK_BYTES
                            ) {
                                false
                            } else {
                                active.received += frame.payload.size
                                if (active.received > active.meta.size) {
                                    false
                                } else {
                                    active.output.write(frame.payload)
                                    true
                                }
                            }
                        } catch (_: Exception) {
                            false
                        }
                        if (!ok) {
                            val id = active.meta.id
                            closeIncoming(active)
                            incoming = null
                            queueReliable(
                                PcLanOpcode.FILE_ACK,
                                PcLanFileAck(id, ok = false, message = "Transfer failed")
                                    .toJson().toByteArray(Charsets.UTF_8),
                            )
                        }
                    }
                    PcLanOpcode.FILE_END -> {
                        val active = incoming
                        incoming = null
                        if (active != null) {
                            val id = active.meta.id
                            val expectedId = String(frame.payload, Charsets.UTF_8)
                            runCatching {
                                active.output.flush()
                                active.output.close()
                            }
                            val ack = if (expectedId != id || active.received != active.meta.size ||
                                !active.temp.isFile || active.temp.length() != active.meta.size
                            ) {
                                PcLanFileAck(id, ok = false, message = "Transfer ended early")
                            } else {
                                val beamMeta = BeamMeta.create(id, active.meta.name, active.meta.mime, active.meta.size)
                                if (beamMeta == null) {
                                    PcLanFileAck(id, ok = false, message = "Can't save this file")
                                } else {
                                    try {
                                        val saved = active.temp.inputStream().use { stream ->
                                            BeamRepository.receive(app, beamMeta, stream)
                                        }
                                        BeamRepository.setNotice("Saved ${saved.name} from PC")
                                        scope.launch { WatchEcosystemPublisher.publish(app) }
                                        PcLanFileAck(id, ok = true)
                                    } catch (e: Exception) {
                                        PcLanFileAck(
                                            id,
                                            ok = false,
                                            message = e.message?.takeIf { it.isNotBlank() }
                                                ?: "Watch could not save the file",
                                        )
                                    }
                                }
                            }
                            runCatching { active.temp.delete() }
                            queueReliable(
                                PcLanOpcode.FILE_ACK,
                                ack.toJson().toByteArray(Charsets.UTF_8),
                            )
                        }
                    }
                    PcLanOpcode.FILE_ACK -> {
                        val ack = PcLanFileAck.fromJson(String(frame.payload, Charsets.UTF_8))
                        if (ack != null) fileAcks.remove(ack.id)?.complete(ack)
                    }
                    PcLanOpcode.UNPAIR -> {
                        st.clear()
                        break
                    }
                }
            }
        } finally {
            closeIncoming(incoming)
            incoming = null
            writerJob.cancel()
            hbJob.cancel()
            activeSessionKey = null
            activeHost = null
            OrbitSoundEngine.play(app, OrbitCue.DISCONNECTED)
            OrbitTiles.requestUpdate(app)
        }
    }

    private fun handleDiscovered(pc: DiscoveredPc) {
        val st = store
        if (st?.paired == true && st.pcId == pc.id) {
            st.updateEndpoint(pc.host, pc.tcpPort)
            _state.update { it.copy(host = pc.host) }
        }
        if (!pc.pairingActive) return
        synchronized(discoveredMap) {
            discoveredMap[pc.id] = pc
            discoveredTimes[pc.id] = System.currentTimeMillis()
        }
        refreshAvailablePcs()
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
        if (changed) refreshAvailablePcs()
    }

    private fun refreshAvailablePcs() {
        val list = synchronized(discoveredMap) { discoveredMap.values.toList() }
        _state.update { it.copy(availablePcs = list) }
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
                        val pair = attrs["pair"]?.toString(Charsets.UTF_8) == "1"
                        handleDiscovered(
                            DiscoveredPc(
                                id = id,
                                name = name,
                                host = host,
                                tcpPort = info.port,
                                pairingActive = pair,
                            ),
                        )
                    }
                })
            }
        }
        nsdDiscovery = listener
        runCatching {
            mgr.discoverServices(
                PcLanNetworkConfig.NSD_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                listener,
            )
        }
    }

    private fun createLanSocket(host: String, port: Int, timeoutMs: Int): Socket {
        val factory = wifiNetwork?.socketFactory ?: SocketFactory.getDefault()
        val sock = factory.createSocket()
        sock.connect(InetSocketAddress(InetAddress.getByName(host), port), timeoutMs)
        return sock
    }

    private fun acquireMulticastLock(app: Context) {
        val wm = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        val lock = multicastLock ?: wm.createMulticastLock("orbit_pc_mdns").apply {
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
