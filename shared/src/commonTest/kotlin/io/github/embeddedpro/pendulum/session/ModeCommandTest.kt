package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.protocol.RobotService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ModeCommandTest {
    private val link = FakeRobotLink()
    private val mode = CharacteristicId(RobotService.service, RobotService.mode)

    private fun robotMode(vararg bytes: Int) {
        link.values[mode] = ByteArray(bytes.size) { bytes[it].toByte() }
    }

    private fun TestScope.readySession(): RobotSession =
        RobotSession(link, backgroundScope).also {
            runCurrent()
            link.ready()
            runCurrent()
        }

    @Test
    fun commandIsWrittenAsOneAcknowledgedByte() =
        runTest {
            val session = readySession()

            session.command(ModeCommand.ARM)

            assertEquals(listOf(mode to listOf<Byte>(1)), link.writes)
        }

    @Test
    fun acceptedCommandReportsAccepted() =
        runTest {
            val session = readySession()
            robotMode(3, 0, 1, 1)

            assertEquals(CommandResult.Accepted, session.command(ModeCommand.ARM))
        }

    @Test
    fun refusedCommandReportsRefused() =
        runTest {
            val session = readySession()
            robotMode(4, 1, 3, 2)

            assertEquals(CommandResult.Refused, session.command(ModeCommand.CLEAR_FAULT))
        }

    @Test
    fun outcomeOfAnotherCommandIsUnknown() =
        runTest {
            val session = readySession()
            robotMode(2, 0, 2, 1)

            assertEquals(CommandResult.Unknown, session.command(ModeCommand.ARM))
        }

    @Test
    fun refusedCommandIsNotRetried() =
        runTest {
            val session = readySession()
            robotMode(2, 0, 1, 2)

            session.command(ModeCommand.ARM)

            assertEquals(1, link.writes.size)
        }

    @Test
    fun commandShowsTheModeItReadBack() =
        runTest {
            val session = readySession()
            robotMode(3, 0, 1, 1)

            session.command(ModeCommand.ARM)

            assertEquals(
                Coded.Known(RobotMode.ARMED),
                session.state.value.mode
                    ?.mode,
            )
        }

    @Test
    fun commandBeforeReadyIsNotUsable() =
        runTest {
            val session = RobotSession(link, backgroundScope).also { runCurrent() }

            assertEquals(CommandResult.NotUsable, session.command(ModeCommand.ARM))
        }

    @Test
    fun failedWriteIsReported() =
        runTest {
            val session = readySession()
            link.writeFailure = TransportError.DISCONNECTED

            assertEquals(CommandResult.Failed(TransportError.DISCONNECTED), session.command(ModeCommand.ARM))
        }

    @Test
    fun failedReadBackIsReported() =
        runTest {
            val session = readySession()
            link.readFailure = TransportError.TIMEOUT

            assertEquals(CommandResult.Failed(TransportError.TIMEOUT), session.command(ModeCommand.DISARM))
        }
}
