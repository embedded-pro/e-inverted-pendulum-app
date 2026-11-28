package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.RobotService
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ModeCommandTest {
    private val link = FakeRobotLink()
    private val mode = CharacteristicId(RobotService.service, RobotService.mode)

    private fun frame(vararg bytes: Int) = ByteArray(bytes.size) { bytes[it].toByte() }

    private fun robotMode(vararg bytes: Int) {
        link.values[mode] = frame(*bytes)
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
    fun commandLeavesTheShownModeToNotifications() =
        runTest {
            val session = readySession()
            robotMode(3, 0, 1, 1)

            session.command(ModeCommand.ARM)

            assertNull(session.state.value.mode)
        }

    @Test
    fun firstReadWaitsOneRobotTick() =
        runTest {
            val session = readySession()
            robotMode(3, 0, 1, 1)
            link.log.clear()
            async(start = CoroutineStart.UNDISPATCHED) { session.command(ModeCommand.ARM) }

            advanceTimeBy(49)

            assertEquals(emptyList(), link.log)
        }

    @Test
    fun staleReadIsReadAgain() =
        runTest {
            val session = readySession()
            link.scriptedReads[mode] = ArrayDeque(listOf(frame(2, 0, 0, 0)))
            robotMode(3, 0, 1, 1)

            assertEquals(CommandResult.Accepted, session.command(ModeCommand.ARM))
        }

    @Test
    fun fourStaleReadsGiveUnknown() =
        runTest {
            val session = readySession()
            robotMode(2, 0, 0, 0)

            assertEquals(CommandResult.Unknown, session.command(ModeCommand.ARM))
        }

    @Test
    fun staleReadsNeverWriteTheCommandAgain() =
        runTest {
            val session = readySession()
            robotMode(2, 0, 0, 0)

            session.command(ModeCommand.ARM)

            assertEquals(1, link.writes.size)
        }

    @Test
    fun malformedReadBackIsCounted() =
        runTest {
            val session = readySession()
            link.scriptedReads[mode] = ArrayDeque(listOf(frame(3, 0)))
            robotMode(3, 0, 1, 1)

            session.command(ModeCommand.ARM)

            assertEquals(1, session.state.value.droppedFrames)
        }

    @Test
    fun missingOutcomeGivesUnknown() =
        runTest {
            val session = readySession()
            robotMode(3, 0, 1, 0)

            assertEquals(CommandResult.Unknown, session.command(ModeCommand.ARM))
        }

    @Test
    fun secondCommandWaitsForTheFirst() =
        runTest {
            val session = readySession()
            robotMode(3, 0, 1, 1)

            async(start = CoroutineStart.UNDISPATCHED) { session.command(ModeCommand.ARM) }
            async(start = CoroutineStart.UNDISPATCHED) { session.command(ModeCommand.DISARM) }
            runCurrent()

            assertEquals(1, link.writes.size)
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
