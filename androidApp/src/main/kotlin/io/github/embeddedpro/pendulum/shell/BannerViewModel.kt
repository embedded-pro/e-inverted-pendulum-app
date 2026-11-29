package io.github.embeddedpro.pendulum.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.embeddedpro.pendulum.link.LinkFailure
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the banners need from the robot session and the link. */
interface BannerPort {
    val state: StateFlow<SessionState>

    /** Sends the clear-fault mode command. */
    suspend fun clearFault(): CommandResult

    fun stopReconnecting()
}

/** The robot's latched fault; [result] is the outcome of the last clear when the robot did not accept it. */
data class FaultBanner(
    val cause: Coded<FaultCause>,
    val clearing: Boolean,
    val result: CommandResult?,
)

sealed interface LinkBanner {
    data class Reconnecting(
        val attempt: Int,
    ) : LinkBanner

    /** A link that was ready ended in [failure]. */
    data class Ended(
        val failure: LinkFailure,
    ) : LinkBanner
}

data class BannerState(
    val fault: FaultBanner?,
    val link: LinkBanner?,
)

private data class Local(
    val link: LinkBanner? = null,
    val hadReady: Boolean = false,
    val clearing: Boolean = false,
    val clearResult: CommandResult? = null,
)

/** The fault and link-loss banners of every screen; see the fault and link states design. */
class BannerViewModel(
    private val port: BannerPort,
) : ViewModel() {
    private val local = MutableStateFlow(Local())
    private var clear: Job? = null

    val state: StateFlow<BannerState> =
        combine(
            port.state,
            local,
            ::bannerStateOf,
        ).stateIn(viewModelScope, SharingStarted.Eagerly, BannerState(null, null))

    init {
        viewModelScope.launch { port.state.collect { session -> local.update { it.after(session) } } }
    }

    /** Sends clear fault once; ignored without a fault or while one is in flight. */
    fun onClearFault() {
        if (!isFault(port.state.value) || clear?.isActive == true) return
        local.update { it.copy(clearing = true, clearResult = null) }
        clear =
            viewModelScope.launch {
                val result = port.clearFault()
                local.update { it.copy(clearing = false, clearResult = result.takeIf { it != CommandResult.Accepted }) }
            }
    }

    fun onStopReconnecting() = port.stopReconnecting()
}

private fun Local.after(session: SessionState): Local {
    val faultCleared = if (isFault(session)) this else copy(clearResult = null)
    return when (val link = session.link) {
        is LinkState.Ready -> faultCleared.copy(link = null, hadReady = true)
        is LinkState.Reconnecting -> faultCleared.copy(link = LinkBanner.Reconnecting(link.attempt))
        LinkState.Scanning -> faultCleared.copy(link = null, hadReady = false)
        is LinkState.Idle -> faultCleared.copy(link = endedBanner(link.failure), hadReady = false)
        is LinkState.Unavailable -> faultCleared.copy(link = null, hadReady = false)
        is LinkState.Connecting, is LinkState.Checking, is LinkState.Pairing, is LinkState.Negotiating -> faultCleared
    }
}

private fun Local.endedBanner(failure: LinkFailure?): LinkBanner? =
    when {
        failure == null || !hadReady -> null
        else -> LinkBanner.Ended(failure)
    }

private fun bannerStateOf(
    session: SessionState,
    local: Local,
): BannerState {
    val mode = session.mode
    val fault =
        if (mode != null &&
            isFault(session)
        ) {
            FaultBanner(mode.cause, local.clearing, local.clearResult)
        } else {
            null
        }
    return BannerState(fault, local.link)
}

private fun isFault(session: SessionState): Boolean = session.mode?.mode == Coded.Known(RobotMode.FAULT)
