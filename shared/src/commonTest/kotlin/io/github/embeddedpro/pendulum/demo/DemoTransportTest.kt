package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.Connection
import io.github.embeddedpro.pendulum.link.LinkManager
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.DeviceInformationService
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.VersionCheck
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.session.RobotSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull

private val SOFTWARE_REVISION =
    CharacteristicId(DeviceInformationService.service, DeviceInformationService.softwareRevision)
private val MOTION = CharacteristicId(RobotService.service, RobotService.motion)
private val MODE = CharacteristicId(RobotService.service, RobotService.mode)

@OptIn(ExperimentalCoroutinesApi::class)
class DemoTransportTest {
    private fun TestScope.transport() = DemoTransport(backgroundScope)

    private suspend fun TestScope.connected(): Connection =
        assertIs<TransportResult.Success<Connection>>(transport().connect(DemoTransport.ADDRESS)).value

    @Test
    fun radioIsAlwaysAvailable() =
        runTest {
            assertEquals(RadioAvailability.AVAILABLE, transport().availability.value)
        }

    @Test
    fun scanAdvertisesTheDemoRobotEveryHalfSecond() =
        runTest {
            val transport = transport()

            transport.scan(RobotService.service).take(3).toList()

            assertEquals(1_000L, currentTime)
        }

    @Test
    fun advertisementNamesTheDemoRobot() =
        runTest {
            val advertisement =
                transport()
                    .scan(RobotService.service)
                    .take(1)
                    .toList()
                    .single()

            assertEquals(DemoTransport.ADDRESS to "Pendulum demo", advertisement.address to advertisement.name)
        }

    @Test
    fun scanForAnotherServiceFindsNothing() =
        runTest {
            assertEquals(emptyList(), transport().scan("0000180f-0000-1000-8000-00805f9b34fb").toList())
        }

    @Test
    fun connectSucceedsAfterThreeHundredMilliseconds() =
        runTest {
            connected()

            assertEquals(300L, currentTime)
        }

    @Test
    fun connectToAnotherAddressFails() =
        runTest {
            assertEquals(
                TransportResult.Failure(TransportError.OPERATION_FAILED),
                transport().connect("00:11:22:33:44:55"),
            )
        }

    @Test
    fun softwareRevisionIsTheSupportedProtocolVersion() =
        runTest {
            val revision = connected().read(SOFTWARE_REVISION).valueOrNull()?.decodeToString()

            assertEquals("1.0", revision)
        }

    @Test
    fun smallerMtuRequestIsAgreed() =
        runTest {
            assertEquals(185, connected().requestMtu(185).valueOrNull())
        }

    @Test
    fun largerMtuRequestIsLimitedTo247() =
        runTest {
            assertEquals(247, connected().requestMtu(517).valueOrNull())
        }

    @Test
    fun pairingSucceeds() =
        runTest {
            assertEquals(TransportResult.Success(Unit), connected().encrypt())
        }

    @Test
    fun disconnectEndsTheLink() =
        runTest {
            val connection = connected()

            connection.disconnect()

            assertFalse(connection.isConnected.value)
        }

    @Test
    fun operationsAfterDisconnectFail() =
        runTest {
            val connection = connected()
            connection.disconnect()

            assertEquals(TransportResult.Failure(TransportError.DISCONNECTED), connection.read(SOFTWARE_REVISION))
        }

    @Test
    fun notificationsEndOnDisconnect() =
        runTest {
            val connection = connected()
            val notifications = checkNotNull(connection.subscribe(MODE).valueOrNull())
            connection.disconnect()

            assertEquals(emptyList(), notifications.toList())
        }

    @Test
    fun subscriptionToAnUnknownCharacteristicIsNotFound() =
        runTest {
            assertEquals(TransportResult.Failure(TransportError.NOT_FOUND), connected().subscribe(MOTION))
        }

    @Test
    fun readOfAnUnknownCharacteristicIsNotFound() =
        runTest {
            assertEquals(TransportResult.Failure(TransportError.NOT_FOUND), connected().read(MOTION))
        }

    @Test
    fun writeToAnUnknownCharacteristicIsNotFound() =
        runTest {
            assertEquals(TransportResult.Failure(TransportError.NOT_FOUND), connected().write(MOTION, ByteArray(8)))
        }

    @Test
    fun motionToAnotherCharacteristicIsNotFound() =
        runTest {
            assertEquals(
                TransportResult.Failure(TransportError.NOT_FOUND),
                connected().writeWithoutResponse(MODE, ByteArray(1)),
            )
        }

    @Test
    fun bondRemovalSucceeds() =
        runTest {
            assertEquals(TransportResult.Success(Unit), connected().removeBond())
        }

    @Test
    fun secondDisconnectDoesNothing() =
        runTest {
            val connection = connected()
            connection.disconnect()

            connection.disconnect()

            assertFalse(connection.isConnected.value)
        }

    @Test
    fun shortMotionValueIsIgnored() =
        runTest {
            assertEquals(TransportResult.Success(Unit), connected().writeWithoutResponse(MOTION, ByteArray(3)))
        }

    @Test
    fun emptyModeCommandIsIgnored() =
        runTest {
            assertEquals(TransportResult.Success(Unit), connected().write(MODE, ByteArray(0)))
        }

    @Test
    fun motionWriteIsAccepted() =
        runTest {
            val result = connected().writeWithoutResponse(MOTION, ByteArray(8))

            assertEquals(TransportResult.Success(Unit), result)
        }

    @Test
    fun linkManagerReachesReadyOnTheDemo() =
        runTest {
            val link = LinkManager(transport(), VersionCheck(), backgroundScope)
            runCurrent()

            link.connect(DemoTransport.ADDRESS)
            advanceTimeBy(2_000)

            assertIs<LinkState.Ready>(link.state.value)
        }

    @Test
    fun sessionArmsTheDemo() =
        runTest {
            val link = LinkManager(transport(), VersionCheck(), backgroundScope)
            val session = RobotSession(link, backgroundScope)
            runCurrent()
            link.connect(DemoTransport.ADDRESS)
            advanceTimeBy(2_000)

            assertEquals(CommandResult.Accepted, session.command(ModeCommand.ARM))
        }

    @Test
    fun sessionShowsTelemetryFromTheDemo() =
        runTest {
            val link = LinkManager(transport(), VersionCheck(), backgroundScope)
            val session = RobotSession(link, backgroundScope)
            runCurrent()
            link.connect(DemoTransport.ADDRESS)

            advanceTimeBy(2_000)

            assertNotNull(session.state.value.telemetry)
        }
}
