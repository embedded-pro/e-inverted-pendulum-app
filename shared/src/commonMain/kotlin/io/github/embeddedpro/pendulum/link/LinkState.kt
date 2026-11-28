package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.Compatibility
import io.github.embeddedpro.pendulum.protocol.DeviceInformation

/** Why the last link ended before or without reaching [LinkState.Ready]. */
sealed interface LinkFailure {
    data class ConnectFailed(
        val error: TransportError,
    ) : LinkFailure

    /** [identity] is what the robot published, for naming the update that is needed. */
    data class Incompatible(
        val reason: Compatibility.Incompatible,
        val identity: DeviceInformation?,
    ) : LinkFailure

    data object PairingFailed : LinkFailure
}

/** Phase of the link to the robot, as in the link manager design's state machine. */
sealed interface LinkState {
    data class Unavailable(
        val availability: RadioAvailability,
    ) : LinkState

    /** No link. [failure] says why the last one ended, if it failed. */
    data class Idle(
        val failure: LinkFailure? = null,
    ) : LinkState

    data object Scanning : LinkState

    data class Connecting(
        val address: String,
    ) : LinkState

    data class Checking(
        val address: String,
    ) : LinkState

    data class Pairing(
        val address: String,
        val identity: DeviceInformation,
    ) : LinkState

    data class Negotiating(
        val address: String,
        val identity: DeviceInformation,
    ) : LinkState

    /**
     * Link usable; [mtu] in bytes decides which features fit. While the link is being released,
     * a data call can still return DISCONNECTED before the state changes.
     */
    data class Ready(
        val address: String,
        val identity: DeviceInformation,
        val mtu: Int,
    ) : LinkState

    /** Link lost from [Ready]; [attempt] counts reconnection attempts from 1. */
    data class Reconnecting(
        val address: String,
        val attempt: Int,
    ) : LinkState
}
