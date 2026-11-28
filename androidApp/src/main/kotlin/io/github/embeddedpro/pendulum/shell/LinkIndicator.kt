package io.github.embeddedpro.pendulum.shell

import io.github.embeddedpro.pendulum.link.LinkState

/** Link phase shown in the top bar of every screen. */
enum class LinkIndicator {
    NOT_CONNECTED,
    CONNECTING,
    READY,
    RECONNECTING,
}

fun linkIndicatorOf(state: LinkState): LinkIndicator =
    when (state) {
        is LinkState.Unavailable, is LinkState.Idle, LinkState.Scanning -> LinkIndicator.NOT_CONNECTED
        is LinkState.Connecting, is LinkState.Checking, is LinkState.Pairing, is LinkState.Negotiating ->
            LinkIndicator.CONNECTING
        is LinkState.Ready -> LinkIndicator.READY
        is LinkState.Reconnecting -> LinkIndicator.RECONNECTING
    }
