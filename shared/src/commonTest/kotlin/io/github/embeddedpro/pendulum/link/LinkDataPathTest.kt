package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.DeviceInformationService
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.VersionCheck
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class LinkDataPathTest {
    private val transport = FakeTransport()
    private val robot = transport.robot
    private val mode = CharacteristicId(RobotService.service, RobotService.mode)
    private val telemetry = CharacteristicId(RobotService.service, RobotService.telemetry)
    private val motion = CharacteristicId(RobotService.service, RobotService.motion)

    private fun TestScope.linkManager(): LinkManager {
        val identity = DeviceInformation("1.0", "0.4.0", "embedded-pro", "e-inverted-pendulum")
        robot.values[CharacteristicId(DeviceInformationService.service, DeviceInformationService.softwareRevision)] =
            identity.softwareRevision.orEmpty().encodeToByteArray()
        return LinkManager(transport, VersionCheck(), backgroundScope).also { runCurrent() }
    }

    private fun TestScope.ready(): LinkManager =
        linkManager().also {
            it.connect(robot.address)
            runCurrent()
        }

    private fun motionWrites(): List<List<Byte>> =
        robot.writes.filter { it.id == motion && !it.withResponse }.map { it.value.toList() }

    @Test
    fun readReturnsTheRobotValueWhileReady() =
        runTest {
            val manager = ready()
            robot.values[mode] = byteArrayOf(3, 0, 1, 1)

            assertContentEquals(byteArrayOf(3, 0, 1, 1), manager.read(mode).valueOrNull())
        }

    @Test
    fun readBeforeReadyIsDisconnected() =
        runTest {
            assertEquals(TransportResult.Failure(TransportError.DISCONNECTED), linkManager().read(mode))
        }

    @Test
    fun writeIsAcknowledged() =
        runTest {
            val manager = ready()

            manager.write(mode, byteArrayOf(1))

            assertEquals(listOf(mode to true), robot.writes.map { it.id to it.withResponse })
        }

    @Test
    fun writeBeforeReadyIsDisconnected() =
        runTest {
            assertEquals(
                TransportResult.Failure(TransportError.DISCONNECTED),
                linkManager().write(mode, byteArrayOf(1)),
            )
        }

    @Test
    fun notificationsPassThroughInArrivalOrder() =
        runTest {
            val manager = ready()
            val values = manager.subscribe(telemetry).valueOrNull() ?: error("subscribe failed")
            val received = async(start = CoroutineStart.UNDISPATCHED) { values.take(2).toList() }

            robot.notify(telemetry, byteArrayOf(1))
            robot.notify(telemetry, byteArrayOf(2))

            assertEquals(listOf(listOf<Byte>(1), listOf<Byte>(2)), received.await().map { it.toList() })
        }

    @Test
    fun subscribeBeforeReadyIsDisconnected() =
        runTest {
            assertEquals(TransportResult.Failure(TransportError.DISCONNECTED), linkManager().subscribe(telemetry))
        }

    @Test
    fun motionIsWrittenWithoutResponse() =
        runTest {
            val manager = ready()

            manager.sendMotion(byteArrayOf(7))
            runCurrent()

            assertEquals(listOf(listOf<Byte>(7)), motionWrites())
        }

    @Test
    fun newerMotionReplacesTheWaitingOne() =
        runTest {
            val manager = ready()
            val gate = CompletableDeferred<Unit>()
            robot.unacknowledgedWriteGate = gate

            manager.sendMotion(byteArrayOf(1))
            runCurrent()
            manager.sendMotion(byteArrayOf(2))
            manager.sendMotion(byteArrayOf(3))
            robot.unacknowledgedWriteGate = null
            gate.complete(Unit)
            runCurrent()

            assertEquals(listOf(listOf<Byte>(1), listOf<Byte>(3)), motionWrites())
        }

    @Test
    fun motionBeforeReadyIsDropped() =
        runTest {
            val manager = linkManager()

            manager.sendMotion(byteArrayOf(1))
            runCurrent()
            manager.connect(robot.address)
            runCurrent()

            assertEquals(emptyList(), motionWrites())
        }

    @Test
    fun motionWaitingAtLinkLossIsNeverSentOnTheNextLink() =
        runTest {
            val manager = ready()
            val gate = CompletableDeferred<Unit>()
            robot.unacknowledgedWriteGate = gate
            manager.sendMotion(byteArrayOf(1))
            runCurrent()
            manager.sendMotion(byteArrayOf(2))

            robot.drop()
            robot.unacknowledgedWriteGate = null
            gate.complete(Unit)
            runCurrent()
            advanceTimeBy(1_001)

            assertEquals(listOf(listOf<Byte>(1)), motionWrites())
        }

    @Test
    fun motionWhileReconnectingIsNeverSentOnTheNextLink() =
        runTest {
            val manager = ready()
            robot.drop()
            runCurrent()

            manager.sendMotion(byteArrayOf(5))
            advanceTimeBy(1_001)

            assertEquals(emptyList(), motionWrites())
        }

    @Test
    fun motionWaitingWhenSwitchingRobotIsNeverSentOnTheNewLink() =
        runTest {
            val manager = ready()
            val gate = CompletableDeferred<Unit>()
            robot.unacknowledgedWriteGate = gate
            manager.sendMotion(byteArrayOf(1))
            runCurrent()
            manager.sendMotion(byteArrayOf(2))

            manager.connect(robot.address)
            runCurrent()
            robot.unacknowledgedWriteGate = null
            gate.complete(Unit)
            runCurrent()

            assertEquals(listOf(listOf<Byte>(1)), motionWrites())
        }

    @Test
    fun motionValueIsCopiedWhenQueued() =
        runTest {
            val manager = ready()
            val gate = CompletableDeferred<Unit>()
            robot.unacknowledgedWriteGate = gate
            manager.sendMotion(byteArrayOf(1))
            runCurrent()
            val reused = byteArrayOf(2)

            manager.sendMotion(reused)
            reused[0] = 9
            robot.unacknowledgedWriteGate = null
            gate.complete(Unit)
            runCurrent()

            assertEquals(listOf(listOf<Byte>(1), listOf<Byte>(2)), motionWrites())
        }

    @Test
    fun readWhileReconnectingIsDisconnected() =
        runTest {
            val manager = ready()
            robot.drop()
            runCurrent()

            assertEquals(TransportResult.Failure(TransportError.DISCONNECTED), manager.read(mode))
        }

    @Test
    fun readWhilePairingIsDisconnected() =
        runTest {
            robot.encryptGate = CompletableDeferred()
            val manager = ready()

            assertEquals(TransportResult.Failure(TransportError.DISCONNECTED), manager.read(mode))
        }

    @Test
    fun failedWritePassesItsErrorToTheCaller() =
        runTest {
            val manager = ready()
            robot.fail(FakeConnection.Operation.WRITE, TransportError.OPERATION_FAILED)

            assertEquals(TransportResult.Failure(TransportError.OPERATION_FAILED), manager.write(mode, byteArrayOf(1)))
        }
}
