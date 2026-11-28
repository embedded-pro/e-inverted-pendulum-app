package io.github.embeddedpro.pendulum.connect

import io.github.embeddedpro.pendulum.link.Advertisement
import io.github.embeddedpro.pendulum.link.LinkFailure
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.Compatibility
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.ProtocolVersion
import io.github.embeddedpro.pendulum.session.SessionState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val ADDRESS = "02:00:00:00:00:01"

class ConnectPhaseTest {
    private val identity = DeviceInformation("1.0", "2.3.1", "embedded-pro", "Pendulum")

    private fun phase(
        link: LinkState,
        robots: List<Advertisement> = emptyList(),
        features: Set<ProtocolFeature> = emptySet(),
    ) = connectPhaseOf(SessionState(link = link, features = features), robots)

    @Test
    fun strongSignalHasFourBars() {
        assertEquals(4, signalBars(-60))
    }

    @Test
    fun signalJustBelowFourBarsHasThree() {
        assertEquals(3, signalBars(-61))
    }

    @Test
    fun signalOfMinusSeventyHasThreeBars() {
        assertEquals(3, signalBars(-70))
    }

    @Test
    fun signalJustBelowThreeBarsHasTwo() {
        assertEquals(2, signalBars(-71))
    }

    @Test
    fun signalOfMinusEightyHasTwoBars() {
        assertEquals(2, signalBars(-80))
    }

    @Test
    fun weakSignalHasOneBar() {
        assertEquals(1, signalBars(-81))
    }

    @Test
    fun unavailableRadioIsUnavailable() {
        assertEquals(ConnectPhase.Unavailable, phase(LinkState.Unavailable(RadioAvailability.RADIO_OFF)))
    }

    @Test
    fun scanListsTheStrongestRobotFirst() {
        val robots = listOf(Advertisement("A", "Far", -85), Advertisement("B", "Near", -50))

        val scanning = assertIs<ConnectPhase.Scanning>(phase(LinkState.Scanning, robots))

        assertEquals(listOf("B", "A"), scanning.robots.map { it.address })
    }

    @Test
    fun idleKeepsTheRobotsFound() {
        val idle = assertIs<ConnectPhase.Idle>(phase(LinkState.Idle(), listOf(Advertisement(ADDRESS, null, -55))))

        assertEquals(listOf(FoundRobot(ADDRESS, null, 4)), idle.robots)
    }

    @Test
    fun connectingIsTheFirstStep() {
        assertEquals(ConnectPhase.Linking(ADDRESS, LinkStep.CONNECTING), phase(LinkState.Connecting(ADDRESS)))
    }

    @Test
    fun checkingIsTheVersionStep() {
        assertEquals(ConnectPhase.Linking(ADDRESS, LinkStep.CHECKING_VERSION), phase(LinkState.Checking(ADDRESS)))
    }

    @Test
    fun pairingIsThePairingStep() {
        assertEquals(ConnectPhase.Linking(ADDRESS, LinkStep.PAIRING), phase(LinkState.Pairing(ADDRESS, identity)))
    }

    @Test
    fun negotiatingIsTheMtuStep() {
        assertEquals(
            ConnectPhase.Linking(ADDRESS, LinkStep.AGREEING_MTU),
            phase(LinkState.Negotiating(ADDRESS, identity)),
        )
    }

    @Test
    fun reconnectingShowsTheAttempt() {
        assertEquals(ConnectPhase.Reconnecting(ADDRESS, 2), phase(LinkState.Reconnecting(ADDRESS, attempt = 2)))
    }

    @Test
    fun readyShowsTheIdentity() {
        val ready = assertIs<ConnectPhase.Ready>(phase(LinkState.Ready(ADDRESS, identity, mtu = 247)))

        assertEquals(identity, ready.details.identity)
    }

    @Test
    fun readyShowsTheMtu() {
        val ready = assertIs<ConnectPhase.Ready>(phase(LinkState.Ready(ADDRESS, identity, mtu = 185)))

        assertEquals(185, ready.details.mtu)
    }

    @Test
    fun usableFeatureNeedsNothing() {
        val ready =
            assertIs<ConnectPhase.Ready>(
                phase(LinkState.Ready(ADDRESS, identity, mtu = 247), features = setOf(ProtocolFeature.TUNING)),
            )

        assertEquals(
            FeatureRow(ProtocolFeature.TUNING, usable = true, neededMtu = null),
            ready.details.features.single {
                it.feature ==
                    ProtocolFeature.TUNING
            },
        )
    }

    @Test
    fun featureTooLargeForTheMtuNamesTheMtuItNeeds() {
        val ready = assertIs<ConnectPhase.Ready>(phase(LinkState.Ready(ADDRESS, identity, mtu = 30)))

        assertEquals(
            36,
            ready.details.features
                .single { it.feature == ProtocolFeature.TUNING }
                .neededMtu,
        )
    }

    @Test
    fun featureMissingForAnotherReasonNamesNoMtu() {
        val ready = assertIs<ConnectPhase.Ready>(phase(LinkState.Ready(ADDRESS, identity, mtu = 247)))

        assertEquals(
            null,
            ready.details.features
                .single { it.feature == ProtocolFeature.MODE }
                .neededMtu,
        )
    }

    @Test
    fun noAnswerFailureAsksToMoveCloser() {
        val idle = assertIs<ConnectPhase.Idle>(phase(LinkState.Idle(LinkFailure.ConnectFailed(TransportError.TIMEOUT))))

        assertEquals(FailureMessage.NoAnswer, idle.failure)
    }

    @Test
    fun otherMajorFailureNamesBothVersions() {
        val reason = Compatibility.OtherMajor(ProtocolVersion(2, 0), ProtocolVersion(1, 0))

        val idle = assertIs<ConnectPhase.Idle>(phase(LinkState.Idle(LinkFailure.Incompatible(reason, identity))))

        assertEquals(FailureMessage.OtherMajor(robot = "2.0", app = "1.0", updateApp = true), idle.failure)
    }

    @Test
    fun olderRobotNeedsAFirmwareUpdate() {
        val reason = Compatibility.OtherMajor(ProtocolVersion(0, 9), ProtocolVersion(1, 0))

        val idle = assertIs<ConnectPhase.Idle>(phase(LinkState.Idle(LinkFailure.Incompatible(reason, identity))))

        assertEquals(false, assertIs<FailureMessage.OtherMajor>(idle.failure).updateApp)
    }

    @Test
    fun missingVersionAsksForAFirmwareUpdate() {
        val idle =
            assertIs<ConnectPhase.Idle>(
                phase(LinkState.Idle(LinkFailure.Incompatible(Compatibility.MissingService, null))),
            )

        assertEquals(FailureMessage.FirmwareTooOld, idle.failure)
    }

    @Test
    fun unreadableVersionShowsTheText() {
        val reason = Compatibility.UnreadableVersion("v1")

        val idle = assertIs<ConnectPhase.Idle>(phase(LinkState.Idle(LinkFailure.Incompatible(reason, identity))))

        assertEquals(FailureMessage.UnreadableVersion("v1"), idle.failure)
    }

    @Test
    fun pairingFailureAsksToTryAgain() {
        val idle = assertIs<ConnectPhase.Idle>(phase(LinkState.Idle(LinkFailure.PairingFailed)))

        assertEquals(FailureMessage.PairingFailed, idle.failure)
    }

    @Test
    fun idleWithoutAFailureShowsNone() {
        assertEquals(null, assertIs<ConnectPhase.Idle>(phase(LinkState.Idle())).failure)
    }

    @Test
    fun featureNamesNoMtuWhenTheVersionIsUnreadable() {
        val unreadable = DeviceInformation("v1", null, null, null)

        val ready = assertIs<ConnectPhase.Ready>(phase(LinkState.Ready(ADDRESS, unreadable, mtu = 30)))

        assertEquals(
            null,
            ready.details.features
                .single { it.feature == ProtocolFeature.TUNING }
                .neededMtu,
        )
    }
}
