package io.github.embeddedpro.pendulum.shell

import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import kotlin.test.Test
import kotlin.test.assertEquals

private const val ADDRESS = "00:80:E1:26:4A:1C"

class LinkIndicatorTest {
    private val identity = DeviceInformation("1.0", null, null, null)

    @Test
    fun unavailableRadioIsNotConnected() {
        assertEquals(LinkIndicator.NOT_CONNECTED, linkIndicatorOf(LinkState.Unavailable(RadioAvailability.RADIO_OFF)))
    }

    @Test
    fun idleIsNotConnected() {
        assertEquals(LinkIndicator.NOT_CONNECTED, linkIndicatorOf(LinkState.Idle()))
    }

    @Test
    fun scanningIsNotConnected() {
        assertEquals(LinkIndicator.NOT_CONNECTED, linkIndicatorOf(LinkState.Scanning))
    }

    @Test
    fun connectingIsConnecting() {
        assertEquals(LinkIndicator.CONNECTING, linkIndicatorOf(LinkState.Connecting(ADDRESS)))
    }

    @Test
    fun checkingIsConnecting() {
        assertEquals(LinkIndicator.CONNECTING, linkIndicatorOf(LinkState.Checking(ADDRESS)))
    }

    @Test
    fun pairingIsConnecting() {
        assertEquals(LinkIndicator.CONNECTING, linkIndicatorOf(LinkState.Pairing(ADDRESS, identity)))
    }

    @Test
    fun negotiatingIsConnecting() {
        assertEquals(LinkIndicator.CONNECTING, linkIndicatorOf(LinkState.Negotiating(ADDRESS, identity)))
    }

    @Test
    fun readyIsReady() {
        assertEquals(LinkIndicator.READY, linkIndicatorOf(LinkState.Ready(ADDRESS, identity, mtu = 247)))
    }

    @Test
    fun reconnectingIsReconnecting() {
        assertEquals(LinkIndicator.RECONNECTING, linkIndicatorOf(LinkState.Reconnecting(ADDRESS, attempt = 1)))
    }
}
