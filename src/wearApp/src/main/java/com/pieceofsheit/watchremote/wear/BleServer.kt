package com.pieceofsheit.watchremote.wear

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import com.pieceofsheit.watchremote.shared.DeviceNames
import com.pieceofsheit.watchremote.shared.OrbitCue
import com.pieceofsheit.watchremote.shared.OrbitSoundEngine
import com.pieceofsheit.watchremote.shared.PowerPolicy
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

sealed interface PairingUi {
    data object None : PairingUi
    data class Code(val code: String) : PairingUi
    data class Confirm(val code: String, val name: String) : PairingUi
}

data class BleState(
    val link: LinkState = LinkState.NotPaired,
    val paired: Boolean = false,
    val pcName: String? = null,
    val pairing: PairingUi = PairingUi.None,
    val mtu: Int = 23,
    val bluetoothEnabled: Boolean = true,
    val error: String? = null,
)

private sealed interface WriterItem {
    data class Reliable(val packet: ByteArray) : WriterItem
    data object Mouse : WriterItem
}

object BleServer {
    private const val TAG = "OrbitBle"
    private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private const val AUTH_TIMEOUT_MS = 15_000L
    private const val CONNECT_GUARD_MS = 30_000L

    private val _state = MutableStateFlow(BleState())
    val state: StateFlow<BleState> = _state.asStateFlow()

    private val _textStatus = MutableStateFlow<Int?>(null)
    val textStatus: StateFlow<Int?> = _textStatus.asStateFlow()

    private val _pcApps = MutableStateFlow<List<PcApp>>(emptyList())
    val pcApps: StateFlow<List<PcApp>> = _pcApps.asStateFlow()

    private val lock = Any()
    private val notifyLock = Any()
    private val appsAssembler = PcAppsAssembler()
    private var context: Context? = null
    private var store: PcStore? = null
    private var sensitivityStore: SensitivityStore? = null
    private var server: BluetoothGattServer? = null
    private var characteristic: BluetoothGattCharacteristic? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private var bluetoothReceiver: BroadcastReceiver? = null
    private var advertising = false
    private var activeOwners = 0
    private var connectedDevice: BluetoothDevice? = null
    private var notificationsEnabled = false
    private var pairing = PairingState()
    private var pendingAddress: String? = null
    private var scope: CoroutineScope? = null
    private var mouseSignal: Channel<Unit>? = null
    private var reliableChannel: Channel<ByteArray>? = null
    private var notifyAck: Channel<Unit>? = null
    private var authJob: Job? = null
    private var linkGuardJob: Job? = null
    private var pairingJob: Job? = null
    private var heartbeatJob: Job? = null
    private var writerJob: Job? = null
    private var pendingMouseX = 0
    private var pendingMouseY = 0
    private var pendingAbsMouse: ByteArray? = null
    private var notifyFailures = 0

    fun start(context: Context) {
        synchronized(lock) {
            activeOwners += 1
            if (activeOwners == 1) open(context.applicationContext)
        }
    }

    fun stop() {
        synchronized(lock) {
            if (activeOwners == 0) return
            activeOwners -= 1
            if (activeOwners == 0) close()
        }
    }

    fun startPairing() {
        synchronized(lock) {
            if (store?.paired == true) return
            if (pairing.phase == PairPhase.Advertising || pairing.phase == PairPhase.AwaitingApproval) return
            pairing = PairingLogic.start(System.currentTimeMillis())
            pendingAddress = null
            _state.value = _state.value.copy(
                pairing = PairingUi.Code(pairing.code),
                error = null,
            )
            pairingJob?.cancel()
            pairingJob = scope?.launch {
                delay(PairingLogic.TIMEOUT_MS)
                val stillPairing = synchronized(lock) {
                    pairing.phase == PairPhase.Advertising ||
                        pairing.phase == PairPhase.AwaitingApproval
                }
                if (stillPairing) cancelPairing(error = "Pairing timed out")
            }
            val device = connectedDevice
            if (device != null) {
                if (_state.value.mtu >= PcPacket.PAIRING_MTU) {
                    sendPairCode()
                } else {
                    _state.value = _state.value.copy(error = MTU_ERROR)
                }
            }
            startAdvertising()
        }
    }

    fun approvePairing() {
        synchronized(lock) {
            if (pairing.phase != PairPhase.AwaitingApproval) return
            val name = pairing.pendingName
            store?.save(name, pairing.tokenHex, pendingAddress)
            pairing = PairingLogic.approve(pairing)
            pendingAddress = null
            pairingJob?.cancel()
            pairingJob = null
            _state.value = _state.value.copy(
                link = LinkState.Connected,
                paired = true,
                pcName = name,
                pairing = PairingUi.None,
                error = null,
            )
            notifyNow(PcPacket.approved())
            stopAdvertising()
            context?.let { OrbitSoundEngine.play(it, OrbitCue.CONNECTED) }
        }
    }

    fun cancelPairing(error: String? = null) {
        synchronized(lock) {
            if (pairing.phase == PairPhase.Paired) return
            if (pairing.phase == PairPhase.Idle) {
                if (error != null) _state.value = _state.value.copy(error = error)
                return
            }
            pairingJob?.cancel()
            pairingJob = null
            notifyNow(PcPacket.cancelled())
            pairing = PairingState()
            pendingAddress = null
            val paired = store?.paired == true
            _state.value = _state.value.copy(
                link = if (paired) LinkState.Disconnected else LinkState.NotPaired,
                paired = paired,
                pcName = store?.name,
                pairing = PairingUi.None,
                error = error,
            )
            if (!paired) {
                val device = connectedDevice
                connectedDevice = null
                notificationsEnabled = false
                disconnect(device)
                startAdvertising()
            }
        }
    }

    fun forgetPc() {
        synchronized(lock) {
            if (_state.value.link == LinkState.Connected) notifyNow(PcPacket.unpair())
            store?.clear()
            pairingJob?.cancel()
            pairingJob = null
            authJob?.cancel()
            authJob = null
            pairing = PairingState()
            pendingAddress = null
            notificationsEnabled = false
            val device = connectedDevice
            connectedDevice = null
            _state.value = BleState(link = LinkState.NotPaired)
            disconnect(device)
            startAdvertising()
        }
    }

    fun reconnect() {
        synchronized(lock) {
            if (_state.value.link == LinkState.Connected) return
            _state.value = _state.value.copy(error = null)
            val ctx = context
            if (server == null && ctx != null) {
                openGatt(ctx)
            } else {
                startAdvertising()
            }
        }
    }

    fun send(packet: ByteArray): Boolean {
        synchronized(lock) {
            if (_state.value.link != LinkState.Connected) return false
            return enqueue(packet)
        }
    }

    fun clearTextStatus() {
        _textStatus.value = null
    }

    fun sendHeartbeatNow() {
        val ctx = context ?: return
        val battery = WatchBatteryReader.read(ctx)
        val level = sensitivityStore?.level ?: Sensitivity.NORMAL
        val packet = PcPacket.heartbeat(
            sensitivity = level,
            batteryPercent = battery?.percent ?: 0,
            charging = battery?.charging ?: false,
            name = WatchIdentity.name(ctx),
        )
        synchronized(lock) { enqueue(packet) }
    }

    private fun enqueue(packet: ByteArray): Boolean {
        val opcode = if (packet.size >= 2) packet[1].toInt() and 0xFF else -1
        if (opcode == PcOpcode.MOUSE) {
            if (packet.size < 6) return false
            // Coalesce accumulated deltas rather than dropping relative movement.
            val dx = readShort(packet, 2)
            val dy = readShort(packet, 4)
            synchronized(lock) {
                pendingMouseX = (pendingMouseX + dx)
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                pendingMouseY = (pendingMouseY + dy)
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            }
            return mouseSignal?.trySend(Unit)?.isSuccess == true
        }
        if (opcode == PcOpcode.MOUSE_ABS) {
            if (packet.size < 6) return false
            // Absolute cursor coordinates are latest-wins; never queue stale frames behind clicks.
            synchronized(lock) {
                pendingAbsMouse = packet
            }
            return mouseSignal?.trySend(Unit)?.isSuccess == true
        }
        // Clicks, commands, text and heartbeats must never be replaced by mouse data.
        return reliableChannel?.trySend(packet)?.isSuccess == true
    }

    private fun readShort(bytes: ByteArray, offset: Int): Int {
        val value = ((bytes[offset].toInt() and 0xFF) shl 8) or
            (bytes[offset + 1].toInt() and 0xFF)
        return if (value >= 0x8000) value - 0x10000 else value
    }

    @SuppressLint("MissingPermission")
    private fun open(ctx: Context) {
        context = ctx
        val pcStore = PcStore(ctx)
        store = pcStore
        sensitivityStore = SensitivityStore(ctx)
        registerBluetoothReceiver(ctx)
        openGatt(ctx)
    }

    private fun registerBluetoothReceiver(ctx: Context) {
        if (bluetoothReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
                val btState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                synchronized(lock) {
                    val activeCtx = this@BleServer.context ?: return
                    when (btState) {
                        BluetoothAdapter.STATE_TURNING_OFF,
                        BluetoothAdapter.STATE_OFF -> closeGatt(bluetoothEnabled = false)
                        BluetoothAdapter.STATE_ON -> if (server == null) openGatt(activeCtx)
                    }
                }
            }
        }
        bluetoothReceiver = receiver
        ctx.registerReceiver(receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    @SuppressLint("MissingPermission")
    private fun openGatt(ctx: Context) {
        val pcStore = store ?: PcStore(ctx).also { store = it }
        val paired = pcStore.paired
        pairing = PairingState(phase = if (paired) PairPhase.Paired else PairPhase.Idle)

        val manager = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (manager == null || adapter == null || !adapter.isEnabled) {
            _state.value = BleState(
                link = if (paired) LinkState.Disconnected else LinkState.NotPaired,
                paired = paired,
                pcName = pcStore.name,
                bluetoothEnabled = false,
                error = "Bluetooth is required for Air Mouse and Windows control",
            )
            return
        }
        _state.value = BleState(
            link = if (paired) LinkState.Disconnected else LinkState.NotPaired,
            paired = paired,
            pcName = pcStore.name,
            bluetoothEnabled = true,
        )
        advertiser = adapter.bluetoothLeAdvertiser
        val gattServer = manager.openGattServer(ctx, callback)
        if (gattServer == null) {
            _state.value = _state.value.copy(
                bluetoothEnabled = false,
                error = "Bluetooth is unavailable",
            )
            return
        }
        server = gattServer
        val service = BluetoothGattService(PcUuid.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val control = BluetoothGattCharacteristic(
            PcUuid.CONTROL,
            BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        control.addDescriptor(
            BluetoothGattDescriptor(
                CCCD,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
            ),
        )
        service.addCharacteristic(control)
        gattServer.addService(service)
        characteristic = control

        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope = newScope
        val mouseSignals = Channel<Unit>(Channel.CONFLATED)
        val reliablePackets = Channel<ByteArray>(128)
        val acks = Channel<Unit>(1, BufferOverflow.DROP_OLDEST)
        mouseSignal = mouseSignals
        reliableChannel = reliablePackets
        notifyAck = acks
        writerJob = newScope.launch {
            val gatt = server ?: return@launch
            suspend fun flushMouse() {
                val (absPacket, dx, dy) = synchronized(lock) {
                    val abs = pendingAbsMouse
                    pendingAbsMouse = null
                    val x = pendingMouseX
                    val y = pendingMouseY
                    pendingMouseX = 0
                    pendingMouseY = 0
                    Triple(abs, x, y)
                }
                if (absPacket != null) {
                    writePacket(gatt, absPacket)
                }
                if (dx == 0 && dy == 0) return
                if (!writePacket(gatt, PcPacket.mouse(dx, dy))) {
                    // Keep the movement for the next attempt instead of losing it.
                    synchronized(lock) {
                        pendingMouseX = (pendingMouseX + dx)
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        pendingMouseY = (pendingMouseY + dy)
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    }
                }
            }

            while (isActive) {
                // One writer keeps GATT notify calls serialized. Check reliable
                // packets before mouse signals so clicks/text/heartbeats are prompt.
                val reliable = reliablePackets.tryReceive().getOrNull()
                if (reliable != null) {
                    writePacket(gatt, reliable)
                    continue
                }
                if (mouseSignals.tryReceive().isSuccess) {
                    flushMouse()
                    continue
                }
                if (reliablePackets.isClosedForReceive) break
                if (!isActive) break

                var next: WriterItem? = null
                select<Unit> {
                    reliablePackets.onReceiveCatching {
                        next = it.getOrNull()?.let(WriterItem::Reliable)
                    }
                    mouseSignals.onReceiveCatching {
                        next = if (it.isSuccess) WriterItem.Mouse else null
                    }
                }
                when (val item = next) {
                    is WriterItem.Reliable -> writePacket(gatt, item.packet)
                    WriterItem.Mouse -> flushMouse()
                    null -> Unit
                }
            }
        }
        heartbeatJob = newScope.launch {
            while (isActive) {
                delay(PowerPolicy.HEARTBEAT_INTERVAL_MS)
                if (synchronized(lock) { _state.value.link == LinkState.Connected }) {
                    sendHeartbeatNow()
                }
            }
        }
        newScope.launch {
            _state.map { it.link to it.paired }
                .distinctUntilChanged()
                .collect { OrbitTiles.requestUpdate(ctx) }
        }
        startAdvertising()
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt(bluetoothEnabled: Boolean) {
        authJob?.cancel()
        authJob = null
        linkGuardJob?.cancel()
        linkGuardJob = null
        pairingJob?.cancel()
        pairingJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        writerJob?.cancel()
        writerJob = null
        scope?.cancel()
        scope = null
        mouseSignal?.close()
        mouseSignal = null
        reliableChannel?.close()
        reliableChannel = null
        notifyAck?.close()
        notifyAck = null
        pendingMouseX = 0
        pendingMouseY = 0
        pendingAbsMouse = null
        notifyFailures = 0
        appsAssembler.reset()
        _textStatus.value = null
        stopAdvertising()
        val device = connectedDevice
        connectedDevice = null
        notificationsEnabled = false
        disconnect(device)
        try {
            server?.close()
        } catch (_: SecurityException) {
        }
        server = null
        characteristic = null
        advertiser = null
        pendingAddress = null
        pairing = PairingState()
        val paired = store?.paired == true
        _state.value = BleState(
            link = if (paired) LinkState.Disconnected else LinkState.NotPaired,
            paired = paired,
            pcName = store?.name,
            bluetoothEnabled = bluetoothEnabled,
            error = if (bluetoothEnabled) null else "Bluetooth is required for Air Mouse and Windows control",
        )
        context?.let { OrbitTiles.requestUpdate(it) }
    }

    @SuppressLint("MissingPermission")
    private fun close() {
        bluetoothReceiver?.let { receiver ->
            context?.let { ctx -> runCatching { ctx.unregisterReceiver(receiver) } }
        }
        bluetoothReceiver = null
        closeGatt(bluetoothEnabled = true)
        context = null
        store = null
        sensitivityStore = null
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising() {
        if (advertising || connectedDevice != null) return
        val adv = advertiser ?: return
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setConnectable(true)
            .setTimeout(0)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(PcUuid.SERVICE))
            .build()
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()
        val callback = object : AdvertiseCallback() {}
        try {
            adv.startAdvertising(settings, data, scanResponse, callback)
            advertiseCallback = callback
            advertising = true
        } catch (_: SecurityException) {
            _state.value = _state.value.copy(error = "Bluetooth permission is missing")
        } catch (_: IllegalArgumentException) {
            // Advertising is already active.
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopAdvertising() {
        val adv = advertiser
        val callback = advertiseCallback
        if (advertising && adv != null && callback != null) {
            try {
                adv.stopAdvertising(callback)
            } catch (_: SecurityException) {
            }
        }
        advertising = false
        advertiseCallback = null
    }

    @SuppressLint("MissingPermission")
    private fun disconnect(device: BluetoothDevice?) {
        if (device == null) return
        try {
            server?.cancelConnection(device)
        } catch (_: SecurityException) {
        }
    }

    private fun sendPairCode() {
        val current = pairing
        if (current.phase != PairPhase.Advertising) return
        val code = current.code.toIntOrNull() ?: 0
        if (notifyNow(PcPacket.pairCode(code, current.tokenHex))) {
            _state.value = _state.value.copy(error = null)
        }
    }

    private fun notifyNow(packet: ByteArray): Boolean {
        val device = connectedDevice ?: return false
        val gatt = server ?: return false
        val target = characteristic ?: return false
        if (!notificationsEnabled) return false
        return notify(gatt, device, target, packet)
    }

    @SuppressLint("MissingPermission")
    private fun notify(
        gatt: BluetoothGattServer,
        device: BluetoothDevice,
        target: BluetoothGattCharacteristic,
        packet: ByteArray,
    ): Boolean {
        synchronized(notifyLock) {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.notifyCharacteristicChanged(device, target, false, packet) ==
                        BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    target.value = packet
                    @Suppress("DEPRECATION")
                    gatt.notifyCharacteristicChanged(device, target, false)
                    true
                }
            } catch (_: SecurityException) {
                false
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun writePacket(gatt: BluetoothGattServer, packet: ByteArray): Boolean {
        val device = synchronized(lock) { connectedDevice } ?: return false
        val target = characteristic ?: return false
        if (!synchronized(lock) { notificationsEnabled }) return false
        val acks = notifyAck
        while (acks?.tryReceive()?.isSuccess == true) Unit
        if (notify(gatt, device, target, packet)) {
            if (acks != null) withTimeoutOrNull(120) { acks.receive() }
            return true
        }
        delay(8)
        if (!synchronized(lock) { notificationsEnabled }) return false
        if (notify(gatt, device, target, packet)) {
            if (acks != null) withTimeoutOrNull(120) { acks.receive() }
            return true
        }
        val failures = synchronized(lock) {
            notifyFailures += 1
            notifyFailures
        }
        if (failures == 1 || failures % 50 == 0) {
            Log.w(TAG, "BLE notify failed ($failures)")
        }
        return false
    }

    private fun onConnected(device: BluetoothDevice) {
        synchronized(lock) {
            val current = connectedDevice
            if (current != null && current.address == device.address &&
                _state.value.link == LinkState.Connected
            ) {
                return
            }
            if (current != null && current.address != device.address) {
                disconnect(device)
                return
            }
            connectedDevice = device
            notificationsEnabled = false
            pendingAddress = null
            pendingMouseX = 0
            pendingMouseY = 0
            pendingAbsMouse = null
            notifyFailures = 0
            appsAssembler.reset()
            stopAdvertising()
            authJob?.cancel()
            authJob = null
            // Guard a connection that never subscribes. The real authentication
            // timer starts only when the PC enables notifications, so slow
            // Windows service discovery cannot race it.
            linkGuardJob?.cancel()
            linkGuardJob = scope?.launch {
                delay(CONNECT_GUARD_MS)
                synchronized(lock) {
                    if (!isActive) return@launch
                    if (_state.value.link != LinkState.Connecting) return@launch
                    failConnection("BLE connection guard expired")
                }
            }
            _state.value = _state.value.copy(
                link = LinkState.Connecting,
                mtu = 23,
                error = null,
            )
            Log.i(TAG, "BLE connected ${device.address}; waiting for notifications")
        }
    }

    @SuppressLint("MissingPermission")
    private fun failConnection(reason: String) {
        val target = connectedDevice ?: return
        connectedDevice = null
        notificationsEnabled = false
        pendingAddress = null
        pendingMouseX = 0
        pendingMouseY = 0
        pendingAbsMouse = null
        while (reliableChannel?.tryReceive()?.isSuccess == true) Unit
        appsAssembler.reset()
        if (pairing.phase == PairPhase.AwaitingApproval) {
            pairing = pairing.copy(phase = PairPhase.Advertising, pendingName = "")
        }
        val pairingUi = if (pairing.phase == PairPhase.Advertising) {
            PairingUi.Code(pairing.code)
        } else {
            _state.value.pairing
        }
        val paired = store?.paired == true
        _state.value = _state.value.copy(
            link = if (paired) LinkState.Disconnected else LinkState.NotPaired,
            mtu = 23,
            pairing = pairingUi,
        )
        Log.w(TAG, reason)
        disconnect(target)
        startAdvertising()
    }

    private fun startAuthTimeout() {
        authJob?.cancel()
        authJob = scope?.launch {
            delay(AUTH_TIMEOUT_MS)
            synchronized(lock) {
                if (!isActive) return@launch
                if (_state.value.link == LinkState.Connected) return@launch
                failConnection("BLE authentication timed out")
            }
        }
    }

    private fun onDisconnected(device: BluetoothDevice) {
        synchronized(lock) {
            if (connectedDevice?.address != device.address) return
            connectedDevice = null
            notificationsEnabled = false
            pendingAddress = null
            pendingMouseX = 0
            pendingMouseY = 0
            pendingAbsMouse = null
            while (reliableChannel?.tryReceive()?.isSuccess == true) Unit
            appsAssembler.reset()
            authJob?.cancel()
            authJob = null
            linkGuardJob?.cancel()
            linkGuardJob = null
            Log.i(TAG, "BLE disconnected ${device.address}")
            context?.let { OrbitSoundEngine.play(it, OrbitCue.DISCONNECTED) }
            if (pairing.phase == PairPhase.AwaitingApproval) {
                pairing = pairing.copy(phase = PairPhase.Advertising, pendingName = "")
            }
            val paired = store?.paired == true
            _state.value = _state.value.copy(
                link = if (paired) LinkState.Disconnected else LinkState.NotPaired,
                paired = paired,
                pcName = store?.name,
                pairing = when (pairing.phase) {
                    PairPhase.Advertising -> PairingUi.Code(pairing.code)
                    PairPhase.Paired -> PairingUi.None
                    else -> PairingUi.None
                },
                mtu = 23,
            )
            startAdvertising()
        }
    }

    private fun onPairRequest(device: BluetoothDevice, request: PcIncoming.PairRequest) {
        synchronized(lock) {
            // A valid write proves the link is alive; the stale-connection guard
            // must not fire during a pairing confirmation.
            linkGuardJob?.cancel()
            linkGuardJob = null
            val (next, outcome) = PairingLogic.onPairRequest(
                state = pairing,
                tokenHex = request.tokenHex,
                name = DeviceNames.display(request.name, "PC"),
                nowMs = System.currentTimeMillis(),
                storedTokenHex = store?.tokenHex,
            )
            pairing = next
            when (outcome) {
                is PairOutcome.AwaitApproval -> {
                    cancelAuthTimeout()
                    pendingAddress = device.address
                    _state.value = _state.value.copy(
                        pairing = PairingUi.Confirm(next.code, outcome.name),
                        error = null,
                    )
                }
                PairOutcome.Authenticated -> {
                    cancelAuthTimeout()
                    pendingAddress = null
                    pairingJob?.cancel()
                    pairingJob = null
                    _state.value = _state.value.copy(
                        link = LinkState.Connected,
                        paired = true,
                        pcName = store?.name ?: request.name,
                        pairing = PairingUi.None,
                        error = null,
                    )
                    notifyNow(PcPacket.approved())
                    stopAdvertising()
                    context?.let { OrbitSoundEngine.play(it, OrbitCue.CONNECTED) }
                }
                is PairOutcome.Rejected -> {
                    notifyNow(PcPacket.rejected())
                    if (outcome.forget) {
                        cancelAuthTimeout()
                        store?.clear()
                        pendingAddress = null
                        pairing = PairingState()
                        pairingJob?.cancel()
                        pairingJob = null
                        notificationsEnabled = false
                        connectedDevice = null
                        _state.value = BleState(link = LinkState.NotPaired)
                        disconnect(device)
                        startAdvertising()
                    } else {
                        // Keep the attempt and its timers so the 3-strike rule can fire.
                        _state.value = _state.value.copy(
                            pairing = when (next.phase) {
                                PairPhase.Advertising -> PairingUi.Code(next.code)
                                PairPhase.AwaitingApproval ->
                                    PairingUi.Confirm(next.code, next.pendingName)
                                else -> PairingUi.None
                            },
                        )
                    }
                }
                PairOutcome.Expired -> {
                    cancelAuthTimeout()
                    pairing = PairingState()
                    pairingJob?.cancel()
                    pairingJob = null
                    _state.value = _state.value.copy(
                        pairing = PairingUi.None,
                        error = "Pairing timed out",
                    )
                    if (store?.paired != true) {
                        notificationsEnabled = false
                        connectedDevice = null
                        _state.value = _state.value.copy(link = LinkState.NotPaired)
                        disconnect(device)
                        startAdvertising()
                    }
                }
                PairOutcome.Ignored -> Unit
            }
        }
    }

    private fun cancelAuthTimeout() {
        authJob?.cancel()
        authJob = null
    }

    private fun handleIncoming(device: BluetoothDevice, incoming: PcIncoming) {
        when (incoming) {
            is PcIncoming.PairRequest -> onPairRequest(device, incoming)
            PcIncoming.PairCancelled -> cancelPairing()
            PcIncoming.Unpair -> forgetPc()
            is PcIncoming.HeartbeatAck -> {
                val name = DeviceNames.normalize(incoming.pcName) ?: return
                val pcStore = store ?: return
                if (name == pcStore.name) return
                val ctx = context ?: return
                synchronized(lock) {
                    pcStore.updateName(name)
                    _state.value = _state.value.copy(pcName = name)
                }
                scope?.launch { WatchEcosystemPublisher.publish(ctx) }
            }
            is PcIncoming.TextStatus -> _textStatus.value = incoming.code
            is PcIncoming.PcAppsChunk -> {
                val list = appsAssembler.add(incoming)
                if (list != null) _pcApps.value = list
            }
            is PcIncoming.NowPlaying -> {
                PcMediaState.update(incoming.raw)
                val ctx = context ?: return
                scope?.launch { WatchEcosystemPublisher.publish(ctx) }
            }
            is PcIncoming.Unknown -> Unit
        }
    }

    @SuppressLint("MissingPermission")
    private val callback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.w(TAG, "BLE state $newState status $status")
            }
            when (newState) {
                BluetoothGatt.STATE_CONNECTED -> onConnected(device)
                BluetoothGatt.STATE_DISCONNECTED -> onDisconnected(device)
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (descriptor.uuid == CCCD) {
                val enabled = value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ||
                    value.contentEquals(BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)
                synchronized(lock) {
                    notificationsEnabled = enabled
                    if (enabled) {
                        linkGuardJob?.cancel()
                        linkGuardJob = null
                        if (_state.value.link != LinkState.Connected) startAuthTimeout()
                    } else {
                        cancelAuthTimeout()
                    }
                }
                Log.i(TAG, "BLE notifications ${if (enabled) "enabled" else "disabled"}")
            }
            if (responseNeeded) {
                server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
            if (descriptor.uuid == CCCD && synchronized(lock) { notificationsEnabled }) {
                synchronized(lock) {
                    if (pairing.phase == PairPhase.Advertising) {
                        if (_state.value.mtu >= PcPacket.PAIRING_MTU) {
                            sendPairCode()
                        } else {
                            _state.value = _state.value.copy(error = MTU_ERROR)
                        }
                    }
                }
                sendHeartbeatNow()
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            synchronized(lock) {
                if (connectedDevice?.address != device.address) return
                Log.i(TAG, "BLE MTU $mtu")
                _state.value = _state.value.copy(mtu = mtu)
                if (pairing.phase == PairPhase.Advertising) {
                    if (mtu >= PcPacket.PAIRING_MTU) {
                        sendPairCode()
                    } else {
                        _state.value = _state.value.copy(error = MTU_ERROR)
                    }
                }
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (responseNeeded) {
                server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
            if (preparedWrite || characteristic.uuid != PcUuid.CONTROL) return
            val incoming = PcPacket.parse(value) ?: return
            handleIncoming(device, incoming)
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            notifyAck?.trySend(Unit)
        }
    }

    private const val MTU_ERROR =
        "Bluetooth MTU is too small. Move the watch and PC closer and retry."
}
