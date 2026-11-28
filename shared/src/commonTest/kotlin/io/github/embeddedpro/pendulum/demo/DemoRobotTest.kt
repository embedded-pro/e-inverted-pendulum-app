package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.Connection
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.CalibrationReply
import io.github.embeddedpro.pendulum.protocol.CalibrationRequest
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
import io.github.embeddedpro.pendulum.protocol.CodecResult
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.CommandOutcome
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.ModeState
import io.github.embeddedpro.pendulum.protocol.MotionCommand
import io.github.embeddedpro.pendulum.protocol.ParameterRange
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.TelemetrySample
import io.github.embeddedpro.pendulum.protocol.TuningBody
import io.github.embeddedpro.pendulum.protocol.TuningReply
import io.github.embeddedpro.pendulum.protocol.TuningRequest
import io.github.embeddedpro.pendulum.protocol.TuningStatus
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val MODE = CharacteristicId(RobotService.service, RobotService.mode)
private val MOTION = CharacteristicId(RobotService.service, RobotService.motion)
private val TELEMETRY = CharacteristicId(RobotService.service, RobotService.telemetry)
private val TUNING = CharacteristicId(RobotService.service, RobotService.tuning)
private val CALIBRATION = CharacteristicId(RobotService.service, RobotService.calibration)
private const val PAST_TICK_MS = 41L
private const val MOTION_PERIOD_MS = 100L
private const val PAST_FALL_MS = 5_200L

@OptIn(ExperimentalCoroutinesApi::class)
class DemoRobotTest {
    private suspend fun TestScope.connected(): Connection =
        assertIs<TransportResult.Success<Connection>>(
            DemoTransport(backgroundScope).connect(DemoTransport.ADDRESS),
        ).value

    private fun <T> success(result: CodecResult<T>): T = assertIs<CodecResult.Success<T>>(result).value

    private suspend fun Connection.mode(): ModeState = success(ModeState.decode(checkNotNull(read(MODE).valueOrNull())))

    private suspend fun Connection.modeAndCause() = mode().let { it.mode to it.cause }

    private suspend fun TestScope.command(
        connection: Connection,
        command: ModeCommand,
    ) {
        connection.write(MODE, command.encode())
        advanceTimeBy(PAST_TICK_MS)
    }

    private suspend fun Connection.notifications(id: CharacteristicId): Flow<ByteArray> =
        checkNotNull(subscribe(id).valueOrNull())

    private suspend fun TestScope.armed(): Connection = connected().also { command(it, ModeCommand.ARM) }

    private suspend fun Connection.drive(
        velocity: Float,
        yawRate: Float = 0.0f,
    ) {
        writeWithoutResponse(MOTION, checkNotNull(MotionCommand(velocity, yawRate).encode().valueOrNull()))
    }

    /** Writes the setpoints every 100 ms for [durationMs], as an operator holding the controls. */
    private suspend fun TestScope.hold(
        connection: Connection,
        velocity: Float,
        yawRate: Float,
        durationMs: Long,
    ) {
        repeat((durationMs / MOTION_PERIOD_MS).toInt()) {
            connection.drive(velocity, yawRate)
            advanceTimeBy(MOTION_PERIOD_MS)
        }
    }

    private suspend fun TestScope.fallen(): Connection =
        armed().also { hold(it, MotionCommand.VELOCITY_LIMIT, 0.0f, PAST_FALL_MS) }

    private suspend fun TestScope.nextTelemetry(connection: Connection): TelemetrySample {
        val frames = connection.notifications(TELEMETRY)
        val frame = async(start = CoroutineStart.UNDISPATCHED) { frames.first() }
        advanceTimeBy(51)
        return success(TelemetrySample.decode(frame.await()))
    }

    private suspend fun Connection.tuning(request: TuningRequest): TuningReply =
        exchange(TUNING, request.encode().valueOrNull()) { TuningReply.decode(request, it) }

    private suspend fun Connection.calibration(request: CalibrationRequest): CalibrationReply =
        exchange(CALIBRATION, request.encode().valueOrNull()) { CalibrationReply.decode(request, it) }

    private suspend fun <R> Connection.exchange(
        id: CharacteristicId,
        bytes: ByteArray?,
        decode: (ByteArray) -> CodecResult<R>,
    ): R {
        val replies = notifications(id)
        var reply: ByteArray? = null
        coroutineScope {
            launch(start = CoroutineStart.UNDISPATCHED) { reply = replies.first() }
            write(id, checkNotNull(bytes))
        }
        return success(decode(checkNotNull(reply)))
    }

    private suspend fun Connection.firstParameter(): TuningBody.Parameter =
        assertIs<TuningBody.Parameter>(tuning(TuningRequest.DescribeParameter(0)).body)

    @Test
    fun demoStartsIdle() =
        runTest {
            assertEquals(Coded.Known(RobotMode.IDLE), connected().mode().mode)
        }

    @Test
    fun armInIdleIsAccepted() =
        runTest {
            val mode = armed().mode()

            assertEquals(
                Coded.Known(RobotMode.ARMED) to Coded.Known(CommandOutcome.ACCEPTED),
                mode.mode to mode.outcome,
            )
        }

    @Test
    fun acceptedCommandIsTheLastCommand() =
        runTest {
            assertEquals(Coded.Known(ModeCommand.ARM), armed().mode().lastCommand)
        }

    @Test
    fun readableModeChangesOnTheNextTick() =
        runTest {
            val connection = connected()

            connection.write(MODE, ModeCommand.ARM.encode())

            assertEquals(Coded.Known(RobotMode.IDLE), connection.mode().mode)
        }

    @Test
    fun disarmInIdleIsRefused() =
        runTest {
            val connection = connected()

            command(connection, ModeCommand.DISARM)

            assertEquals(Coded.Known(CommandOutcome.REFUSED), connection.mode().outcome)
        }

    @Test
    fun refusedCommandKeepsTheMode() =
        runTest {
            val connection = connected()

            command(connection, ModeCommand.DISARM)

            assertEquals(Coded.Known(RobotMode.IDLE), connection.mode().mode)
        }

    @Test
    fun disarmWhileArmedIsAccepted() =
        runTest {
            val connection = armed()

            command(connection, ModeCommand.DISARM)

            assertEquals(Coded.Known(RobotMode.IDLE), connection.mode().mode)
        }

    @Test
    fun calibrateInIdleCalibrates() =
        runTest {
            val connection = connected()

            command(connection, ModeCommand.CALIBRATE)

            assertEquals(Coded.Known(RobotMode.CALIBRATING), connection.mode().mode)
        }

    @Test
    fun calibrationEndsAfterTwoSeconds() =
        runTest {
            val connection = connected()
            command(connection, ModeCommand.CALIBRATE)

            advanceTimeBy(2_100)

            assertEquals(Coded.Known(RobotMode.IDLE), connection.mode().mode)
        }

    @Test
    fun calibrateWhileArmedIsRefused() =
        runTest {
            val connection = armed()

            command(connection, ModeCommand.CALIBRATE)

            assertEquals(Coded.Known(CommandOutcome.REFUSED), connection.mode().outcome)
        }

    @Test
    fun armWhileCalibratingIsRefused() =
        runTest {
            val connection = connected()
            command(connection, ModeCommand.CALIBRATE)

            command(connection, ModeCommand.ARM)

            assertEquals(Coded.Known(RobotMode.CALIBRATING), connection.mode().mode)
        }

    @Test
    fun clearFaultOutsideAFaultIsRefused() =
        runTest {
            val connection = connected()

            command(connection, ModeCommand.CLEAR_FAULT)

            assertEquals(Coded.Known(CommandOutcome.REFUSED), connection.mode().outcome)
        }

    @Test
    fun fullVelocityForFiveSecondsMakesTheDemoFall() =
        runTest {
            assertEquals(Coded.Known(RobotMode.FAULT) to Coded.Known(FaultCause.FALL), fallen().modeAndCause())
        }

    @Test
    fun armAfterAFallIsRefused() =
        runTest {
            val connection = fallen()

            command(connection, ModeCommand.ARM)

            assertEquals(Coded.Known(RobotMode.FAULT), connection.mode().mode)
        }

    @Test
    fun clearFaultAfterAFallReturnsToIdle() =
        runTest {
            val connection = fallen()

            command(connection, ModeCommand.CLEAR_FAULT)

            assertEquals(Coded.Known(RobotMode.IDLE) to Coded.Known(FaultCause.NONE), connection.modeAndCause())
        }

    @Test
    fun modeChangeIsNotified() =
        runTest {
            val connection = connected()
            val frames = connection.notifications(MODE)
            val first = async(start = CoroutineStart.UNDISPATCHED) { frames.first() }

            command(connection, ModeCommand.ARM)

            assertEquals(Coded.Known(RobotMode.ARMED), success(ModeState.decode(first.await())).mode)
        }

    @Test
    fun telemetryIsSentTwentyTimesPerSecond() =
        runTest {
            val connection = connected()
            val frames = connection.notifications(TELEMETRY)
            val received = async(start = CoroutineStart.UNDISPATCHED) { frames.take(20).toList() }

            advanceTimeBy(1_001)

            assertEquals(20, received.await().size)
        }

    @Test
    fun telemetryEndsOnDisconnect() =
        runTest {
            val connection = connected()
            val frames = connection.notifications(TELEMETRY)
            val received = async(start = CoroutineStart.UNDISPATCHED) { frames.toList() }
            advanceTimeBy(101)

            connection.disconnect()

            assertEquals(2, received.await().size)
        }

    @Test
    fun idleDemoHasNoVelocity() =
        runTest {
            val connection = connected()
            connection.drive(0.5f)

            assertEquals(0.0f, nextTelemetry(connection).velocity)
        }

    @Test
    fun armedDemoFollowsTheVelocitySetpoint() =
        runTest {
            val connection = armed()
            hold(connection, 0.5f, 0.0f, 3_000)

            assertEquals(0.5f, nextTelemetry(connection).velocity, absoluteTolerance = 0.02f)
        }

    @Test
    fun velocityDecaysAfterTheCommandTimeout() =
        runTest {
            val connection = armed()
            connection.drive(0.5f)

            advanceTimeBy(3_000)

            assertEquals(0.0f, nextTelemetry(connection).velocity, absoluteTolerance = 0.05f)
        }

    @Test
    fun yawRateDecaysAfterTheCommandTimeout() =
        runTest {
            val connection = armed()
            connection.drive(0.0f, 1.6f)

            advanceTimeBy(3_000)

            assertEquals(0.0f, nextTelemetry(connection).yawRate, absoluteTolerance = 0.05f)
        }

    @Test
    fun effortsStayInsideTheirRange() =
        runTest {
            val connection = armed()
            connection.drive(MotionCommand.VELOCITY_LIMIT, MotionCommand.YAW_RATE_LIMIT)
            advanceTimeBy(100)

            val sample = nextTelemetry(connection)

            assertTrue(sample.effortLeft in -1.0f..1.0f && sample.effortRight in -1.0f..1.0f)
        }

    @Test
    fun firstStrategyIsCascadedPid() =
        runTest {
            val body = connected().tuning(TuningRequest.DescribeStrategy(0)).body

            assertEquals(TuningBody.Strategy(count = 2, active = 0, name = "Cascaded PID"), body)
        }

    @Test
    fun strategyOutsideTheListIsInvalid() =
        runTest {
            val status = connected().tuning(TuningRequest.DescribeStrategy(2)).status

            assertEquals(Coded.Known(TuningStatus.INVALID_REQUEST), status)
        }

    @Test
    fun strategyHasThreeParameters() =
        runTest {
            assertEquals(3, connected().firstParameter().count)
        }

    @Test
    fun writeInsideTheRangeIsKept() =
        runTest {
            val connection = connected()
            val parameter = connection.firstParameter()

            connection.tuning(TuningRequest.WriteParameter(0, parameter.range.maximum, parameter.range))

            assertEquals(parameter.range.maximum, connection.firstParameter().value)
        }

    @Test
    fun writeWhileArmedIsRefusedWithTheHeldValue() =
        runTest {
            val connection = armed()
            val parameter = connection.firstParameter()

            val reply = connection.tuning(TuningRequest.WriteParameter(0, parameter.range.maximum, parameter.range))

            assertEquals(TuningReply(Coded.Known(TuningStatus.REFUSED), TuningBody.StoredValue(parameter.value)), reply)
        }

    @Test
    fun writeOutsideTheDemoRangeIsInvalid() =
        runTest {
            val connection = connected()
            val parameter = connection.firstParameter()
            val wider = ParameterRange(parameter.range.minimum, parameter.range.maximum + 10.0f)

            val reply = connection.tuning(TuningRequest.WriteParameter(0, wider.maximum, wider))

            assertEquals(Coded.Known(TuningStatus.INVALID_REQUEST), reply.status)
        }

    @Test
    fun selectChangesTheActiveStrategy() =
        runTest {
            val connection = connected()

            connection.tuning(TuningRequest.SelectStrategy(1))

            assertEquals(
                1,
                assertIs<TuningBody.Strategy>(connection.tuning(TuningRequest.DescribeStrategy(0)).body).active,
            )
        }

    @Test
    fun selectWhileArmedIsRefused() =
        runTest {
            val status = armed().tuning(TuningRequest.SelectStrategy(1)).status

            assertEquals(Coded.Known(TuningStatus.REFUSED), status)
        }

    @Test
    fun readAllIsAccepted() =
        runTest {
            val reply = connected().calibration(CalibrationRequest.ReadAll)

            assertEquals(Coded.Known(CalibrationStatus.ACCEPTED), reply.status)
        }

    @Test
    fun acceptedChangeIsKept() =
        runTest {
            val connection = connected()

            connection.calibration(CalibrationRequest.SetUpright(0.05f))

            assertEquals(0.05f, checkNotNull(connection.calibration(CalibrationRequest.ReadAll).values).uprightOffset)
        }

    @Test
    fun changeWhileArmedIsRefusedWithTheArmedStatus() =
        runTest {
            val status = armed().calibration(CalibrationRequest.SetUpright(0.05f)).status

            assertEquals(Coded.Known(CalibrationStatus.ARMED), status)
        }

    @Test
    fun captureUprightRightAfterAChangeKeepsTheNewOffset() =
        runTest {
            val connection = connected()
            connection.calibration(CalibrationRequest.SetUpright(0.05f))

            connection.calibration(CalibrationRequest.CaptureUpright)

            assertEquals(0.05f, checkNotNull(connection.calibration(CalibrationRequest.ReadAll).values).uprightOffset)
        }

    @Test
    fun idlePitchRestsAtTheUprightOffset() =
        runTest {
            val connection = connected()
            connection.calibration(CalibrationRequest.SetUpright(0.05f))

            assertEquals(0.05f, nextTelemetry(connection).pitch)
        }
}
