package com.pieceofsheit.watchremote.wear

import com.pieceofsheit.watchremote.shared.CommandAck
import com.pieceofsheit.watchremote.shared.ControllerGrant
import com.pieceofsheit.watchremote.shared.InstalledApp
import com.pieceofsheit.watchremote.shared.PhoneStatus
import com.pieceofsheit.watchremote.shared.Routine
import com.pieceofsheit.watchremote.shared.WatchActionRequest
import com.pieceofsheit.watchremote.shared.WatchBattery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class LinkState(val canControl: Boolean) {
    NotPaired(false),
    Disconnected(false),
    Connecting(false),
    Connected(true),
}

data class DeviceState(
    val paired: Boolean = false,
    val name: String? = null,
    val link: LinkState = LinkState.NotPaired,
)

/**
 * Process-wide state filled by WatchMessageService and read by the Compose UI.
 */
object WatchRepository {
    private val _status = MutableStateFlow<PhoneStatus?>(null)
    val status: StateFlow<PhoneStatus?> = _status.asStateFlow()

    private val _routines = MutableStateFlow<List<Routine>>(emptyList())
    val routines: StateFlow<List<Routine>> = _routines.asStateFlow()

    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps: StateFlow<List<InstalledApp>> = _apps.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _phone = MutableStateFlow(DeviceState())
    val phone: StateFlow<DeviceState> = _phone.asStateFlow()

    private val _lastAck = MutableStateFlow<CommandAck?>(null)
    val lastAck: StateFlow<CommandAck?> = _lastAck.asStateFlow()

    private val _pendingActions = MutableStateFlow<List<WatchActionRequest>>(emptyList())
    val pendingActions: StateFlow<List<WatchActionRequest>> = _pendingActions.asStateFlow()

    private val _grants = MutableStateFlow<List<ControllerGrant>>(emptyList())
    val grants: StateFlow<List<ControllerGrant>> = _grants.asStateFlow()

    private val _ringing = MutableStateFlow(false)
    val ringing: StateFlow<Boolean> = _ringing.asStateFlow()

    private val _timerEndsAt = MutableStateFlow<Long?>(null)
    val timerEndsAt: StateFlow<Long?> = _timerEndsAt.asStateFlow()

    private val _timerLabel = MutableStateFlow<String?>(null)
    val timerLabel: StateFlow<String?> = _timerLabel.asStateFlow()

    fun onStatus(raw: String) {
        val parsed = PhoneStatus.fromJson(raw) ?: return
        _status.value = parsed
        _notice.value = null
        val current = _phone.value
        val reportedName = parsed.name?.let { com.pieceofsheit.watchremote.shared.DeviceNames.normalize(it) }
        if (reportedName != null && reportedName != current.name) {
            _phone.update { it.copy(name = reportedName) }
        }
        setPhoneLink(
            when {
                current.paired && parsed.connected -> LinkState.Connected
                current.paired -> LinkState.Disconnected
                else -> LinkState.NotPaired
            },
        )
    }

    fun onCommandAck(ack: CommandAck) {
        _lastAck.value = ack
        if (ack.ok) _notice.value = null
    }

    fun setPendingActions(requests: List<WatchActionRequest>) {
        _pendingActions.value = requests
    }

    fun setGrants(grants: List<ControllerGrant>) {
        _grants.value = grants
    }

    fun setRinging(ringing: Boolean) {
        _ringing.value = ringing
    }

    fun setTimer(endsAt: Long?, label: String?) {
        _timerEndsAt.value = endsAt
        _timerLabel.value = label
    }

    fun setPhone(paired: Boolean, name: String?) {
        _phone.update {
            it.copy(
                paired = paired,
                name = name,
                link = when {
                    !paired -> LinkState.NotPaired
                    it.paired && it.link == LinkState.Connected -> LinkState.Connected
                    else -> LinkState.Disconnected
                },
            )
        }
    }

    fun setPhoneLink(link: LinkState) {
        _phone.update { it.copy(link = link) }
    }

    fun onRoutines(raw: String) {
        _routines.value = Routine.listFromJson(raw)
    }

    fun onApps(raw: String) {
        _apps.value = InstalledApp.listFromJson(raw)
    }

    fun setNotice(text: String?) {
        _notice.value = text
    }

    /** Background reachability messages must not clobber an active action notice. */
    fun setNoticeIfIdle(text: String) {
        if (_notice.value == null || _notice.value == text) _notice.value = text
    }
}
