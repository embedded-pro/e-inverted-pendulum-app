package io.github.embeddedpro.pendulum.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.embeddedpro.pendulum.link.Advertisement
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.session.SessionState
import io.github.embeddedpro.pendulum.shell.PermissionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** What the connect screen does next after the operator taps Scan. */
enum class ScanStep {
    ASK_PERMISSION,
    ASK_RADIO,
    STARTED,
    NONE,
}

/** Why the connect screen cannot scan, if it cannot. */
enum class Notice {
    NONE,
    PERMISSION_DENIED,
    PERMISSION_BLOCKED,
    RADIO_OFF,
    UNSUPPORTED,
}

/** What the connect screen needs from the link: its state, the robots found and the link actions. */
interface ConnectLink {
    val session: StateFlow<SessionState>
    val scanResults: StateFlow<List<Advertisement>>

    fun scan()

    fun connect(address: String)

    fun disconnect()
}

data class ConnectState(
    val permission: PermissionState,
    val radio: RadioAvailability,
    val phase: ConnectPhase,
) {
    val notice: Notice
        get() =
            when {
                permission == PermissionState.DENIED -> Notice.PERMISSION_DENIED
                permission == PermissionState.BLOCKED -> Notice.PERMISSION_BLOCKED
                radio == RadioAvailability.RADIO_OFF -> Notice.RADIO_OFF
                radio == RadioAvailability.UNSUPPORTED -> Notice.UNSUPPORTED
                else -> Notice.NONE
            }
}

/** The connect screen's state and actions; see the connect screen design and the app shell design, Parts D and E. */
class ConnectViewModel(
    private val radio: StateFlow<RadioAvailability>,
    permissionGranted: Boolean,
    private val link: ConnectLink,
) : ViewModel() {
    private val permission =
        MutableStateFlow(if (permissionGranted) PermissionState.GRANTED else PermissionState.UNKNOWN)

    val state: StateFlow<ConnectState> =
        combine(permission, radio, link.session, link.scanResults) { permission, radio, session, robots ->
            ConnectState(permission, radio, connectPhaseOf(session, robots))
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            ConnectState(permission.value, radio.value, connectPhaseOf(link.session.value, link.scanResults.value)),
        )

    fun onScan(): ScanStep =
        when {
            permission.value != PermissionState.GRANTED -> ScanStep.ASK_PERMISSION
            radio.value == RadioAvailability.RADIO_OFF -> ScanStep.ASK_RADIO
            radio.value != RadioAvailability.AVAILABLE -> ScanStep.NONE
            else -> ScanStep.STARTED.also { link.scan() }
        }

    /** The platform's answer; a grant goes on to the scan. */
    fun onPermissionResult(
        granted: Boolean,
        rationale: Boolean,
    ): ScanStep {
        permission.value = permission.value.afterRequest(granted, rationale)
        return if (granted) onScan() else ScanStep.NONE
    }

    /** The platform's permission state when the app returns, which settings may have changed. */
    fun onPermissionRefreshed(granted: Boolean) {
        permission.value = permission.value.refreshed(granted)
    }

    fun onRobot(address: String) = link.connect(address)

    /** Stop, Cancel and Disconnect: each ends the scan or the link and returns to idle. */
    fun onEnd() = link.disconnect()
}
