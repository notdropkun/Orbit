package com.pieceofsheit.watchremote.wear

import com.pieceofsheit.watchremote.shared.InstalledApp
import com.pieceofsheit.watchremote.shared.PhoneStatus
import com.pieceofsheit.watchremote.shared.Routine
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

    fun onStatus(raw: String) {
        val parsed = PhoneStatus.fromJson(raw) ?: return
        _status.value = parsed
        _notice.value = null
        val current = _phone.value
        setPhoneLink(
            when {
                current.paired && parsed.connected -> LinkState.Connected
                current.paired -> LinkState.Disconnected
                else -> LinkState.NotPaired
            },
        )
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
}
