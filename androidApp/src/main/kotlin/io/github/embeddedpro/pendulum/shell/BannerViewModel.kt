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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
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
    /** [balancing]: the robot last reported *armed*, so it keeps balancing in place. */
    data class Reconnecting(
        val attempt: Int,
        val balancing: Boolean,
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

/**
 * Everything the banners show, folded from the session states in order. [inReconnect] holds from
 * *reconnecting* until the link is ready or ends, so the rebuild steps keep the banner. [faultEpoch]
 * counts faults, so a clear reply for an earlier fault is dropped.
 */
private data class Local(
    val fault: Coded<FaultCause>? = null,
    val faultEpoch: Int = 0,
    val clearing: Boolean = false,
    val clearResult: CommandResult? = null,
    val link: LinkBanner? = null,
    val hadReady: Boolean = false,
    val inReconnect: Boolean = false,
)

/** The fault and link-loss banners of every screen; see the fault and link states design. */
class BannerViewModel(
    private val port: BannerPort,
) : ViewModel() {
    private val local = MutableStateFlow(Local().after(port.state.value))

    val state: StateFlow<BannerState> =
        local.map(::bannerStateOf).stateIn(viewModelScope, SharingStarted.Eagerly, bannerStateOf(local.value))

    init {
        viewModelScope.launch { port.state.collect { session -> local.update { it.after(session) } } }
    }

    /** Sends clear fault once; ignored without a fault or while one is in flight. */
    fun onClearFault() {
        val current = local.value
        if (current.fault == null || current.clearing) return
        val epoch = current.faultEpoch
        local.update { it.copy(clearing = true, clearResult = null) }
        viewModelScope.launch {
            val result = port.clearFault()
            local.update { now ->
                if (now.faultEpoch != epoch || now.fault == null) return@update now
                now.copy(clearing = false, clearResult = result.takeIf { it != CommandResult.Accepted })
            }
        }
    }

    fun onStopReconnecting() = port.stopReconnecting()
}

private fun Local.after(session: SessionState): Local = withFault(session).withLink(session)

private fun Local.withFault(session: SessionState): Local {
    val mode = session.mode
    val cause = if (mode?.mode == Coded.Known(RobotMode.FAULT)) mode.cause else null
    return when {
        cause != null && fault == null ->
            copy(
                fault = cause,
                faultEpoch = faultEpoch + 1,
                clearing = false,
                clearResult = null,
            )
        cause != null -> copy(fault = cause)
        else -> copy(fault = null, clearing = false, clearResult = null)
    }
}

private fun Local.withLink(session: SessionState): Local =
    when (val link = session.link) {
        is LinkState.Ready -> copy(link = null, hadReady = true, inReconnect = false)
        is LinkState.Reconnecting -> copy(link = reconnecting(link.attempt, session), inReconnect = true)
        is LinkState.Idle -> copy(link = endedBanner(link.failure), hadReady = false, inReconnect = false)
        LinkState.Scanning, is LinkState.Unavailable -> copy(link = null, hadReady = false, inReconnect = false)
        is LinkState.Connecting, is LinkState.Checking, is LinkState.Pairing, is LinkState.Negotiating ->
            if (inReconnect) this else copy(link = null, hadReady = false)
    }

private fun reconnecting(
    attempt: Int,
    session: SessionState,
): LinkBanner = LinkBanner.Reconnecting(attempt, session.mode?.mode == Coded.Known(RobotMode.ARMED))

/** A failure counts only for a link that was ready, the one the operator was using. */
private fun Local.endedBanner(failure: LinkFailure?): LinkBanner? =
    if (failure != null &&
        hadReady
    ) {
        LinkBanner.Ended(failure)
    } else {
        null
    }

private fun bannerStateOf(local: Local): BannerState =
    BannerState(local.fault?.let { FaultBanner(it, local.clearing, local.clearResult) }, local.link)
