package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.Compatibility
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.DeviceInformationService
import io.github.embeddedpro.pendulum.protocol.ProtocolVersion
import io.github.embeddedpro.pendulum.protocol.VersionCheck
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class LinkManagerTest {
    private val transport = FakeTransport()
    private val robot = transport.robot
    private val address = robot.address
    private val identity = DeviceInformation("1.0", "0.4.0", "embedded-pro", "e-inverted-pendulum")
    private val ready = LinkState.Ready(address, identity, mtu = 247)
    private val newer = identity.copy(softwareRevision = "2.0")
    private val otherMajor = Compatibility.OtherMajor(ProtocolVersion(2, 0), ProtocolVersion(1, 0))

    private fun TestScope.linkManager(): LinkManager {
        publish(identity)
        return LinkManager(transport, VersionCheck(), backgroundScope).also { runCurrent() }
    }

    private fun publish(information: DeviceInformation) {
        robot.values.clear()
        mapOf(
            DeviceInformationService.softwareRevision to information.softwareRevision,
            DeviceInformationService.firmwareRevision to information.firmwareRevision,
            DeviceInformationService.manufacturerName to information.manufacturer,
            DeviceInformationService.modelNumber to information.model,
        ).forEach { (uuid, value) ->
            value?.let {
                robot.values[
                    CharacteristicId(
                        DeviceInformationService.service,
                        uuid,
                    ),
                ] = it.encodeToByteArray()
            }
        }
    }

    private fun TestScope.connected(): LinkManager =
        linkManager().also {
            it.connect(address)
            runCurrent()
        }

    private fun TestScope.reconnecting(): LinkManager =
        connected().also {
            robot.drop()
            runCurrent()
        }

    private fun TestScope.history(manager: LinkManager): List<LinkState> {
        val states = mutableListOf<LinkState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { manager.state.collect { states += it } }
        return states
    }

    @Test
    fun startsIdleWhenTheRadioIsAvailable() = runTest { assertEquals(LinkState.Idle(), linkManager().state.value) }

    @Test
    fun startsUnavailableWhenTheRadioIsOff() =
        runTest {
            transport.availability.value = RadioAvailability.RADIO_OFF

            assertEquals(LinkState.Unavailable(RadioAvailability.RADIO_OFF), linkManager().state.value)
        }

    @Test
    fun returnsToIdleWhenTheRadioComesBack() =
        runTest {
            transport.availability.value = RadioAvailability.RADIO_OFF
            val manager = linkManager()

            transport.availability.value = RadioAvailability.AVAILABLE
            runCurrent()

            assertEquals(LinkState.Idle(), manager.state.value)
        }

    @Test
    fun connectIsIgnoredWhileUnavailable() =
        runTest {
            transport.availability.value = RadioAvailability.UNSUPPORTED
            val manager = linkManager()

            manager.connect(address)
            runCurrent()

            assertEquals(0, transport.connectRequests.size)
        }

    @Test
    fun scanListsEachRobotOnceWithItsLatestSignal() =
        runTest {
            transport.advertisements += Advertisement(address, "Pendulum", -70)
            transport.advertisements += Advertisement(address, "Pendulum", -52)
            val manager = linkManager()

            manager.scan()
            runCurrent()

            assertEquals(listOf(Advertisement(address, "Pendulum", -52)), manager.scanResults.value)
        }

    @Test
    fun stopScanReturnsToIdle() =
        runTest {
            val manager = linkManager()
            manager.scan()
            runCurrent()

            manager.stopScan()
            runCurrent()

            assertEquals(LinkState.Idle(), manager.state.value)
        }

    @Test
    fun connectFromScanLinksTheChosenRobot() =
        runTest {
            val manager = linkManager()
            manager.scan()
            runCurrent()

            manager.connect(address)
            runCurrent()

            assertEquals(ready, manager.state.value)
        }

    @Test
    fun connectPassesThroughCheckingPairingAndNegotiatingInOrder() =
        runTest {
            val manager = linkManager()
            val states = history(manager)

            manager.connect(address)
            runCurrent()

            assertEquals(
                listOf(
                    LinkState.Idle(),
                    LinkState.Connecting(address),
                    LinkState.Checking(address),
                    LinkState.Pairing(address, identity),
                    LinkState.Negotiating(address, identity),
                    ready,
                ),
                states,
            )
        }

    @Test
    fun readyCarriesTheAgreedMtu() =
        runTest {
            robot.mtuLimit = 185

            assertEquals(ready.copy(mtu = 185), connected().state.value)
        }

    @Test
    fun failedMtuRequestFallsBackToTheDefault() =
        runTest {
            robot.fail(FakeConnection.Operation.REQUEST_MTU, TransportError.OPERATION_FAILED)

            assertEquals(ready.copy(mtu = 23), connected().state.value)
        }

    @Test
    fun linkLostDuringMtuRequestIsNotReady() =
        runTest {
            robot.fail(FakeConnection.Operation.REQUEST_MTU, TransportError.DISCONNECTED)

            assertEquals(
                LinkState.Idle(LinkFailure.ConnectFailed(TransportError.DISCONNECTED)),
                connected().state.value,
            )
        }

    @Test
    fun connectFailureIsReported() =
        runTest {
            transport.connectFailures += TransportError.OPERATION_FAILED

            assertEquals(
                LinkState.Idle(LinkFailure.ConnectFailed(TransportError.OPERATION_FAILED)),
                connected().state.value,
            )
        }

    @Test
    fun connectFailureIsNotRetried() =
        runTest {
            transport.connectFailures += TransportError.OPERATION_FAILED
            connected()

            advanceTimeBy(60_000)

            assertEquals(1, transport.connectRequests.size)
        }

    @Test
    fun connectTimesOutAfterTenSeconds() =
        runTest {
            transport.connectGate = CompletableDeferred()
            val manager = connected()

            advanceTimeBy(10_001)

            assertEquals(LinkState.Idle(LinkFailure.ConnectFailed(TransportError.TIMEOUT)), manager.state.value)
        }

    @Test
    fun failedDeviceInformationReadEndsTheLink() =
        runTest {
            robot.fail(FakeConnection.Operation.READ, TransportError.TIMEOUT)

            assertEquals(LinkState.Idle(LinkFailure.ConnectFailed(TransportError.TIMEOUT)), connected().state.value)
        }

    @Test
    fun robotWithoutDeviceInformationIsRefused() =
        runTest {
            val manager = linkManager()
            robot.values.clear()

            manager.connect(address)
            runCurrent()

            assertEquals(
                LinkState.Idle(LinkFailure.Incompatible(Compatibility.MissingService, null)),
                manager.state.value,
            )
        }

    @Test
    fun robotWithoutDeviceInformationIsNeverEncrypted() =
        runTest {
            val manager = linkManager()
            robot.values.clear()

            manager.connect(address)
            runCurrent()

            assertEquals(0, robot.encryptions)
        }

    @Test
    fun robotWithOtherMajorVersionIsRefusedWithItsIdentity() =
        runTest {
            val manager = linkManager()
            publish(newer)

            manager.connect(address)
            runCurrent()

            assertEquals(LinkState.Idle(LinkFailure.Incompatible(otherMajor, newer)), manager.state.value)
        }

    @Test
    fun robotWithUnreadableVersionIsRefused() =
        runTest {
            val manager = linkManager()
            val unreadable = identity.copy(softwareRevision = "1.0.3")
            publish(unreadable)

            manager.connect(address)
            runCurrent()

            val reason = Compatibility.UnreadableVersion("1.0.3")
            assertEquals(LinkState.Idle(LinkFailure.Incompatible(reason, unreadable)), manager.state.value)
        }

    @Test
    fun incompatibleRobotIsDisconnected() =
        runTest {
            val manager = linkManager()
            publish(newer)

            manager.connect(address)
            runCurrent()

            assertFalse(robot.isConnected.value)
        }

    @Test
    fun staleBondIsRemovedAndPairedOnce() =
        runTest {
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.ENCRYPTION_FAILED)

            assertEquals(ready, connected().state.value)
        }

    @Test
    fun staleBondRemovalIsCounted() =
        runTest {
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.ENCRYPTION_FAILED)
            connected()

            assertEquals(1, robot.bondRemovals)
        }

    @Test
    fun secondEncryptionFailureEndsTheLink() =
        runTest {
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.ENCRYPTION_FAILED)
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.ENCRYPTION_FAILED)

            assertEquals(LinkState.Idle(LinkFailure.PairingFailed), connected().state.value)
        }

    @Test
    fun rejectedPairingRemovesNoBond() =
        runTest {
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.PAIRING_FAILED)
            connected()

            assertEquals(0, robot.bondRemovals)
        }

    @Test
    fun pairingTimesOutAfterThirtySeconds() =
        runTest {
            robot.encryptGate = CompletableDeferred()
            val manager = connected()

            advanceTimeBy(30_001)

            assertEquals(LinkState.Idle(LinkFailure.PairingFailed), manager.state.value)
        }

    @Test
    fun linkLossStartsReconnecting() =
        runTest {
            assertEquals(LinkState.Reconnecting(address, attempt = 1), reconnecting().state.value)
        }

    @Test
    fun reconnectionReachesReadyAfterOneSecond() =
        runTest {
            val manager = reconnecting()

            advanceTimeBy(1_001)

            assertEquals(ready, manager.state.value)
        }

    @Test
    fun reconnectionDelaysGrowToTenSeconds() =
        runTest {
            val manager = connected()
            transport.connectFailures += List(6) { TransportError.OPERATION_FAILED }
            robot.drop()
            runCurrent()

            advanceTimeBy(1_000 + 2_000 + 4_000 + 8_000 + 10_000 + 1)

            assertEquals(LinkState.Reconnecting(address, attempt = 6), manager.state.value)
        }

    @Test
    fun linkLostDuringTheReconnectionCheckKeepsReconnecting() =
        runTest {
            val manager = reconnecting()
            robot.fail(FakeConnection.Operation.READ, TransportError.DISCONNECTED)

            advanceTimeBy(1_001 + 2_001)

            assertEquals(ready, manager.state.value)
        }

    @Test
    fun incompatibleRobotStopsReconnection() =
        runTest {
            val manager = reconnecting()
            publish(newer)

            advanceTimeBy(60_000)

            assertEquals(LinkState.Idle(LinkFailure.Incompatible(otherMajor, newer)), manager.state.value)
        }

    @Test
    fun connectWhileReadyEndsTheOldLinkFirst() =
        runTest {
            val manager = connected()

            manager.connect(address)
            runCurrent()

            assertEquals(listOf("connect", "disconnect", "connect"), transport.log)
        }

    @Test
    fun connectRightAfterDisconnectWaitsForTheSlowDisconnect() =
        runTest {
            val manager = connected()
            val gate = CompletableDeferred<Unit>()
            robot.disconnectGate = gate

            manager.disconnect()
            runCurrent()
            manager.connect(address)
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            assertEquals(listOf("connect", "disconnect", "connect"), transport.log)
        }

    @Test
    fun connectWhileReadyLinksAgain() =
        runTest {
            val manager = connected()

            manager.connect(address)
            runCurrent()

            assertEquals(ready, manager.state.value)
        }

    @Test
    fun disconnectFromReadyEndsInIdle() =
        runTest {
            val manager = connected()

            manager.disconnect()
            runCurrent()

            assertEquals(LinkState.Idle(), manager.state.value)
        }

    @Test
    fun disconnectFromReadyDoesNotReconnect() =
        runTest {
            val manager = connected()

            manager.disconnect()
            runCurrent()
            advanceTimeBy(60_000)

            assertEquals(1, transport.connectRequests.size)
        }

    @Test
    fun disconnectWhileConnectingStopsTheLink() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            transport.connectGate = gate
            val manager = connected()

            manager.disconnect()
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            assertEquals(LinkState.Idle(), manager.state.value)
        }

    @Test
    fun disconnectWhilePairingStopsTheLink() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            robot.encryptGate = gate
            val manager = connected()

            manager.disconnect()
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            assertEquals(LinkState.Idle(), manager.state.value)
        }

    @Test
    fun disconnectStopsReconnecting() =
        runTest {
            val manager = reconnecting()

            manager.disconnect()
            runCurrent()
            advanceTimeBy(60_000)

            assertEquals(1, transport.connectRequests.size)
        }

    @Test
    fun radioLossWhileScanningMakesTheLinkUnavailable() =
        runTest {
            val manager = linkManager()
            manager.scan()
            runCurrent()

            transport.availability.value = RadioAvailability.RADIO_OFF
            runCurrent()

            assertEquals(LinkState.Unavailable(RadioAvailability.RADIO_OFF), manager.state.value)
        }

    @Test
    fun radioLossWhileConnectingMakesTheLinkUnavailable() =
        runTest {
            transport.connectGate = CompletableDeferred()
            val manager = connected()

            transport.availability.value = RadioAvailability.RADIO_OFF
            runCurrent()

            assertEquals(LinkState.Unavailable(RadioAvailability.RADIO_OFF), manager.state.value)
        }

    @Test
    fun radioLossWhileReadyMakesTheLinkUnavailable() =
        runTest {
            val manager = connected()

            transport.availability.value = RadioAvailability.PERMISSION_MISSING
            runCurrent()

            assertEquals(LinkState.Unavailable(RadioAvailability.PERMISSION_MISSING), manager.state.value)
        }

    @Test
    fun radioLossWhileReadyDisconnectsTheRobot() =
        runTest {
            connected()

            transport.availability.value = RadioAvailability.PERMISSION_MISSING
            runCurrent()

            assertEquals(1, robot.disconnects)
        }

    @Test
    fun radioLossWhileReconnectingStopsReconnection() =
        runTest {
            reconnecting()

            transport.availability.value = RadioAvailability.RADIO_OFF
            runCurrent()
            advanceTimeBy(60_000)

            assertEquals(1, transport.connectRequests.size)
        }
}
