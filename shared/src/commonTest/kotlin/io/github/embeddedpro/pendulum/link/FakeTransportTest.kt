package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.DeviceInformationService
import io.github.embeddedpro.pendulum.protocol.RobotService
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
    fun connectReplaysScriptedFailure() =
        runTest {
            transport.connectFailure = TransportError.TIMEOUT

            assertEquals(TransportResult.Failure(TransportError.TIMEOUT), transport.connect(robot.address))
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
            val received =
                async(start = CoroutineStart.UNDISPATCHED) { robot.notifications(telemetry).take(2).toList() }

            robot.notify(telemetry, byteArrayOf(1))
            robot.notify(mode, byteArrayOf(9))
            robot.notify(telemetry, byteArrayOf(2))

            assertEquals(listOf(listOf<Byte>(1), listOf<Byte>(2)), received.await().map { it.toList() })
        }

    @Test
    fun encryptReplaysScriptedResultsInOrder() =
        runTest {
            robot.encryptResults += TransportResult.Failure(TransportError.ENCRYPTION_FAILED)
            transport.connect(robot.address)

            assertEquals(TransportResult.Failure(TransportError.ENCRYPTION_FAILED), robot.encrypt())
            assertEquals(TransportResult.Success(Unit), robot.encrypt())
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
