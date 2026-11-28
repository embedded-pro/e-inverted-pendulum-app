package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.DeviceInformationService
import io.github.embeddedpro.pendulum.protocol.RobotService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FakeTransportTest {
    private val transport = FakeTransport()
    private val robot = transport.robot
    private val telemetry = CharacteristicId(RobotService.service, RobotService.telemetry)
    private val mode = CharacteristicId(RobotService.service, RobotService.mode)
    private val motion = CharacteristicId(RobotService.service, RobotService.motion)
    private val softwareRevision =
        CharacteristicId(DeviceInformationService.service, DeviceInformationService.softwareRevision)

    @Test
    fun scanReplaysScriptedAdvertisements() =
        runTest {
            val found = Advertisement(address = robot.address, name = "Pendulum", rssi = -52)
            transport.advertisements += found

            assertEquals(listOf(found), transport.scan(RobotService.service).toList())
        }

    @Test
    fun connectReplaysScriptedFailuresThenSucceeds() =
        runTest {
            transport.connectFailures += listOf(TransportError.TIMEOUT, TransportError.OPERATION_FAILED)

            val results = List(3) { transport.connect(robot.address) }

            assertEquals(
                listOf(
                    TransportResult.Failure(TransportError.TIMEOUT),
                    TransportResult.Failure(TransportError.OPERATION_FAILED),
                    TransportResult.Success(robot),
                ),
                results,
            )
        }

    @Test
    fun connectMarksTheRobotConnected() =
        runTest {
            transport.connect(robot.address)

            assertTrue(robot.isConnected.value)
        }

    @Test
    fun readReturnsScriptedValue() =
        runTest {
            robot.values[softwareRevision] = "1.0".encodeToByteArray()
            transport.connect(robot.address)

            assertContentEquals("1.0".encodeToByteArray(), robot.read(softwareRevision).valueOrNull())
        }

    @Test
    fun readOfAbsentCharacteristicIsNotFound() =
        runTest {
            transport.connect(robot.address)

            assertEquals(TransportResult.Failure(TransportError.NOT_FOUND), robot.read(softwareRevision))
        }

    @Test
    fun operationAfterLinkLossIsDisconnected() =
        runTest {
            transport.connect(robot.address)
            robot.drop()

            assertEquals(TransportResult.Failure(TransportError.DISCONNECTED), robot.read(softwareRevision))
        }

    @Test
    fun linkLossClearsConnectedState() =
        runTest {
            transport.connect(robot.address)
            robot.drop()

            assertFalse(robot.isConnected.value)
        }

    @Test
    fun notificationsArriveInOrderForTheirCharacteristicOnly() =
        runTest {
            transport.connect(robot.address)
            val values = robot.subscribe(telemetry).valueOrNull() ?: error("subscribe failed")
            val received = async(start = CoroutineStart.UNDISPATCHED) { values.take(2).toList() }

            robot.notify(telemetry, byteArrayOf(1))
            robot.notify(mode, byteArrayOf(9))
            robot.notify(telemetry, byteArrayOf(2))

            assertEquals(listOf(listOf<Byte>(1), listOf<Byte>(2)), received.await().map { it.toList() })
        }

    @Test
    fun notificationsCompleteOnLinkLoss() =
        runTest {
            transport.connect(robot.address)
            val values = robot.subscribe(telemetry).valueOrNull() ?: error("subscribe failed")
            val received = async(start = CoroutineStart.UNDISPATCHED) { values.toList() }

            robot.notify(telemetry, byteArrayOf(1))
            robot.drop()

            assertEquals(listOf(listOf<Byte>(1)), received.await().map { it.toList() })
        }

    @Test
    fun subscribeReplaysScriptedFailure() =
        runTest {
            transport.connect(robot.address)
            robot.fail(FakeConnection.Operation.SUBSCRIBE, TransportError.OPERATION_FAILED)

            assertEquals(TransportResult.Failure(TransportError.OPERATION_FAILED), robot.subscribe(telemetry))
        }

    @Test
    fun encryptFailsOnceWhenScripted() =
        runTest {
            robot.fail(FakeConnection.Operation.ENCRYPT, TransportError.ENCRYPTION_FAILED)
            transport.connect(robot.address)

            val results = List(2) { robot.encrypt() }

            assertEquals(
                listOf(TransportResult.Failure(TransportError.ENCRYPTION_FAILED), TransportResult.Success(Unit)),
                results,
            )
        }

    @Test
    fun readReplaysScriptedFailure() =
        runTest {
            robot.values[softwareRevision] = "1.0".encodeToByteArray()
            robot.fail(FakeConnection.Operation.READ, TransportError.TIMEOUT)
            transport.connect(robot.address)

            assertEquals(TransportResult.Failure(TransportError.TIMEOUT), robot.read(softwareRevision))
        }

    @Test
    fun gateHoldsWriteWithoutResponseInFlight() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            robot.unacknowledgedWriteGate = gate
            transport.connect(robot.address)

            val write =
                async(start = CoroutineStart.UNDISPATCHED) { robot.writeWithoutResponse(motion, byteArrayOf(0)) }

            assertFalse(write.isCompleted)
            gate.complete(Unit)
            assertEquals(TransportResult.Success(Unit), write.await())
        }

    @Test
    fun removeBondIsCounted() =
        runTest {
            transport.connect(robot.address)

            robot.removeBond()

            assertEquals(1, robot.bondRemovals)
        }

    @Test
    fun writesAreRecordedWithTheirKind() =
        runTest {
            transport.connect(robot.address)

            robot.write(mode, byteArrayOf(1))
            robot.writeWithoutResponse(motion, byteArrayOf(0))

            assertEquals(listOf(mode to true, motion to false), robot.writes.map { it.id to it.withResponse })
        }

    @Test
    fun mtuIsTheSmallerOfRequestAndRobotLimit() =
        runTest {
            robot.mtuLimit = 185
            transport.connect(robot.address)

            assertEquals(TransportResult.Success(185), robot.requestMtu(517))
        }
}
