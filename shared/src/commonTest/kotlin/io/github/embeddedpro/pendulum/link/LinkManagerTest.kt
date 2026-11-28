package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.Compatibility
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.DeviceInformationService
import io.github.embeddedpro.pendulum.protocol.ProtocolVersion
import io.github.embeddedpro.pendulum.protocol.VersionCheck
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class LinkManagerTest {
    private val transport = FakeTransport()
    private val robot = transport.robot
    private val address = robot.address
    private val identity = DeviceInformation("1.0", "0.4.0", "embedded-pro", "e-inverted-pendulum")

    private fun TestScope.linkManager(): LinkManager {
        publishDeviceInformation(identity)
        return LinkManager(transport, VersionCheck(), backgroundScope).also { runCurrent() }
    }

    private fun publishDeviceInformation(information: DeviceInformation) {
        val text =
            mapOf(
                DeviceInformationService.softwareRevision to information.softwareRevision,
                DeviceInformationService.firmwareRevision to information.firmwareRevision,
                DeviceInformationService.manufacturerName to information.manufacturer,
                DeviceInformationService.modelNumber to information.model,
            )
        robot.values.clear()
        text.forEach { (uuid, value) ->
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

    private fun TestScope.connectAndRun(manager: LinkManager) {
        manager.connect(address)
        runCurrent()
    }

    @Test
    fun startsIdleWhenTheRadioIsAvailable() =
        runTest {
            assertEquals(LinkState.Idle(), linkManager().state.value)
        }

    @Test
    fun startsUnavailableWhenTheRadioIsOff() =
        runTest {
            transport.availability.value = RadioAvailability.RADIO_OFF

            assertEquals(LinkState.Unavailable(RadioAvailability.RADIO_OFF), linkManager().state.value)
        }

    @Test
    fun becomesUnavailableWhenPermissionIsRevoked() =
        runTest {
            val manager = linkManager()

            transport.availability.value = RadioAvailability.PERMISSION_MISSING
            runCurrent()

            assertEquals(LinkState.Unavailable(RadioAvailability.PERMISSION_MISSING), manager.state.value)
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
    fun scanListsEachRobotOnceWithItsLatestSignal() =
        runTest {
            transport.advertisements += Advertisement(address, "Pendulum", -70)
            transport.advertisements += Advertisement(address, "Pendulum", -52)
            val manager = linkManager()

            manager.scan()
            runCurrent()

            assertEquals(LinkState.Scanning, manager.state.value)
            assertEquals(listOf(Advertisement(address, "Pendulum", -52)), manager.scanResults.value)
        }

    @Test
    fun stopScanReturnsToIdle() =
        runTest {
            val manager = linkManager()
            manager.scan()
            runCurrent()

            manager.stopScan()

            assertEquals(LinkState.Idle(), manager.state.value)
        }

    @Test
    fun connectReachesReadyWithTheAgreedMtu() =
        runTest {
            robot.mtuLimit = 185
            val manager = linkManager()

            connectAndRun(manager)

            assertEquals(LinkState.Ready(address, identity, mtu = 185), manager.state.value)
        }

    @Test
    fun connectFailureIsReportedAndNotRetried() =
        runTest {
            transport.connectFailures += TransportError.OPERATION_FAILED
            val manager = linkManager()

            connectAndRun(manager)
            advanceTimeBy(60_000)

            assertEquals(
                LinkState.Idle(LinkFailure.ConnectFailed(TransportError.OPERATION_FAILED)),
                manager.state.value,
            )
            assertEquals(1, transport.connectRequests.size)
        }

    @Test
    fun connectTimesOutAfterTenSeconds() =
        runTest {
            transport.connectGate = CompletableDeferred()
            val manager = linkManager()

            connectAndRun(manager)
            advanceTimeBy(10_001)

            assertEquals(LinkState.Idle(LinkFailure.ConnectFailed(TransportError.TIMEOUT)), manager.state.value)
        }

    @Test
    fun robotWithoutDeviceInformationIsRefusedBeforePairing() =
        runTest {
            val manager = linkManager()
            robot.values.clear()

            connectAndRun(manager)

            assertEquals(LinkState.Idle(LinkFailure.Incompatible(Compatibility.MissingService)), manager.state.value)
            assertEquals(0, robot.encryptions)
        }

    @Test
    fun robotWithOtherMajorVersionIsRefusedAndDisconnected() =
        runTest {
            val manager = linkManager()
            publishDeviceInformation(identity.copy(softwareRevision = "2.0"))

            connectAndRun(manager)

            assertEquals(
                LinkState.Idle(
                    LinkFailure.Incompatible(Compatibility.OtherMajor(ProtocolVersion(2, 0), ProtocolVersion(1, 0))),
                ),
                manager.state.value,
            )
            assertEquals(false, robot.isConnected.value)
        }

    @Test
    fun staleBondIsRemovedAndPairedOnce() =
        runTest {
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.ENCRYPTION_FAILED)
            val manager = linkManager()

            connectAndRun(manager)

            assertEquals(LinkState.Ready(address, identity, mtu = 247), manager.state.value)
            assertEquals(1, robot.bondRemovals)
        }

    @Test
    fun secondEncryptionFailureEndsTheLink() =
        runTest {
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.ENCRYPTION_FAILED)
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.ENCRYPTION_FAILED)
            val manager = linkManager()

            connectAndRun(manager)

            assertEquals(LinkState.Idle(LinkFailure.PairingFailed), manager.state.value)
        }

    @Test
    fun rejectedPairingEndsTheLinkWithoutRemovingABond() =
        runTest {
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.PAIRING_FAILED)
            val manager = linkManager()

            connectAndRun(manager)

            assertEquals(LinkState.Idle(LinkFailure.PairingFailed), manager.state.value)
            assertEquals(0, robot.bondRemovals)
        }

    @Test
    fun linkLossStartsReconnecting() =
        runTest {
            val manager = linkManager()
            connectAndRun(manager)

            robot.drop()
            runCurrent()

            assertEquals(LinkState.Reconnecting(address, attempt = 1), manager.state.value)
        }

    @Test
    fun reconnectionReachesReadyAfterOneSecond() =
        runTest {
            val manager = linkManager()
            connectAndRun(manager)
            robot.drop()
            runCurrent()

            advanceTimeBy(1_001)

            assertEquals(LinkState.Ready(address, identity, mtu = 247), manager.state.value)
            assertEquals(2, transport.connectRequests.size)
        }

    @Test
    fun reconnectionDelaysGrowToTenSeconds() =
        runTest {
            val manager = linkManager()
            connectAndRun(manager)
            transport.connectFailures += List(6) { TransportError.OPERATION_FAILED }
            robot.drop()
            runCurrent()

            advanceTimeBy(1_000 + 2_000 + 4_000 + 8_000 + 10_000 + 1)

            assertEquals(6, transport.connectRequests.size)
            assertEquals(LinkState.Reconnecting(address, attempt = 6), manager.state.value)
        }

    @Test
    fun incompatibleRobotStopsReconnection() =
        runTest {
            val manager = linkManager()
            connectAndRun(manager)
            publishDeviceInformation(identity.copy(softwareRevision = "2.0"))
            robot.drop()
            runCurrent()

            advanceTimeBy(60_000)

            assertEquals(2, transport.connectRequests.size)
        }

    @Test
    fun disconnectFromReadyEndsInIdleWithoutReconnecting() =
        runTest {
            val manager = linkManager()
            connectAndRun(manager)

            manager.disconnect()
            runCurrent()
            advanceTimeBy(60_000)

            assertEquals(LinkState.Idle(), manager.state.value)
            assertEquals(1, transport.connectRequests.size)
        }

    @Test
    fun disconnectStopsReconnecting() =
        runTest {
            val manager = linkManager()
            connectAndRun(manager)
            robot.drop()
            runCurrent()

            manager.disconnect()
            advanceTimeBy(60_000)

            assertEquals(1, transport.connectRequests.size)
        }
}
