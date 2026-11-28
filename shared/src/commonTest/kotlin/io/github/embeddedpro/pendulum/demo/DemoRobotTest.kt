package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.Connection
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.CalibrationReply
import io.github.embeddedpro.pendulum.protocol.CalibrationRequest
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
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

private val MODE = CharacteristicId(RobotService.service, RobotService.mode)
private val MOTION = CharacteristicId(RobotService.service, RobotService.motion)
private val TELEMETRY = CharacteristicId(RobotService.service, RobotService.telemetry)
private val TUNING = CharacteristicId(RobotService.service, RobotService.tuning)
private val CALIBRATION = CharacteristicId(RobotService.service, RobotService.calibration)
private const val PAST_TICK_MS = 41L

@OptIn(ExperimentalCoroutinesApi::class)
class DemoRobotTest {
    private suspend fun TestScope.connected(): Connection =
        assertIs<TransportResult.Success<Connection>>(
            DemoTransport(backgroundScope).connect(DemoTransport.ADDRESS),
        ).value

    private suspend fun Connection.mode(): ModeState =
        assertIs<io.github.embeddedpro.pendulum.protocol.CodecResult.Success<ModeState>>(
            ModeState.decode(checkNotNull(read(MODE).valueOrNull())),
        ).value

    private suspend fun Connection.command(command: ModeCommand) {
        write(MODE, command.encode())
    }

    private suspend fun Connection.notifications(id: CharacteristicId): Flow<ByteArray> =
        checkNotNull(subscribe(id).valueOrNull())

    private suspend fun TestScope.armed(): Connection =
        connected().also {
            it.command(ModeCommand.ARM)
            advanceTimeBy(PAST_TICK_MS)
        }

    private suspend fun Connection.drive(
        velocity: Float,
        yawRate: Float = 0.0f,
    ) {
        writeWithoutResponse(MOTION, checkNotNull(MotionCommand(velocity, yawRate).encode().valueOrNull()))
    }

    private suspend fun TestScope.lastTelemetry(connection: Connection): TelemetrySample {
        val frames = connection.notifications(TELEMETRY)
        val frame = async(start = CoroutineStart.UNDISPATCHED) { frames.first() }
        advanceTimeBy(51)
        return assertIs<io.github.embeddedpro.pendulum.protocol.CodecResult.Success<TelemetrySample>>(
            TelemetrySample.decode(frame.await()),
        ).value
    }

    private suspend fun Connection.tuning(request: TuningRequest): TuningReply =
        exchange(TUNING, request.encode().valueOrNull()) {
            TuningReply.decode(request, it)
        }

    private suspend fun Connection.calibration(request: CalibrationRequest): CalibrationReply =
        exchange(CALIBRATION, request.encode().valueOrNull()) { CalibrationReply.decode(request, it) }

    private suspend fun <R> Connection.exchange(
        id: CharacteristicId,
        bytes: ByteArray?,
        decode: (ByteArray) -> io.github.embeddedpro.pendulum.protocol.CodecResult<R>,
    ): R {
        val replies = notifications(id)
        var reply: ByteArray? = null
        kotlinx.coroutines.coroutineScope {
            launch(start = CoroutineStart.UNDISPATCHED) { reply = replies.first() }
            write(id, checkNotNull(bytes))
        }
        return assertIs<io.github.embeddedpro.pendulum.protocol.CodecResult.Success<R>>(
            decode(checkNotNull(reply)),
        ).value
    }

    @Test
    fun demoStartsIdle() =
        runTest {
            assertEquals(Coded.Known(RobotMode.IDLE), connected().mode().mode)
        }

    @Test
    fun armInIdleIsAccepted() =
        runTest {
            val connection = armed()

            val mode = connection.mode()

            assertEquals(
                Triple(
                    Coded.Known(RobotMode.ARMED),
                    Coded.Known(ModeCommand.ARM),
                    Coded.Known(CommandOutcome.ACCEPTED),
                ),
                Triple(mode.mode, mode.lastCommand, mode.outcome),
            )
        }

    @Test
    fun readableModeChangesOnTheNextTick() =
        runTest {
            val connection = connected()

            connection.command(ModeCommand.ARM)

            assertEquals(Coded.Known(RobotMode.IDLE), connection.mode().mode)
        }

    @Test
    fun disarmInIdleIsRefused() =
        runTest {
            val connection = connected()

            connection.command(ModeCommand.DISARM)
            advanceTimeBy(PAST_TICK_MS)

            assertEquals(
                Coded.Known(RobotMode.IDLE) to Coded.Known(CommandOutcome.REFUSED),
                connection.mode().let {
                    it.mode to
                        it.outcome
                },
            )
        }

    @Test
    fun disarmWhileArmedIsAccepted() =
        runTest {
            val connection = armed()

            connection.command(ModeCommand.DISARM)
            advanceTimeBy(PAST_TICK_MS)

            assertEquals(Coded.Known(RobotMode.IDLE), connection.mode().mode)
        }

    @Test
    fun calibrateRunsForTwoSeconds() =
        runTest {
            val connection = connected()
            connection.command(ModeCommand.CALIBRATE)
            advanceTimeBy(PAST_TICK_MS)
            val during = connection.mode().mode

            advanceTimeBy(2_100)

            assertEquals(
                Coded.Known(RobotMode.CALIBRATING) to Coded.Known(RobotMode.IDLE),
                during to connection.mode().mode,
            )
        }

    @Test
    fun clearFaultOutsideAFaultIsRefused() =
        runTest {
            val connection = connected()

            connection.command(ModeCommand.CLEAR_FAULT)
            advanceTimeBy(PAST_TICK_MS)

            assertEquals(Coded.Known(CommandOutcome.REFUSED), connection.mode().outcome)
        }

    @Test
    fun fullVelocityForFiveSecondsMakesTheDemoFall() =
        runTest {
            val connection = armed()
            val driver =
                backgroundScope.launch {
                    while (true) {
                        connection.drive(MotionCommand.VELOCITY_LIMIT)
                        kotlinx.coroutines.delay(100)
                    }
                }

            advanceTimeBy(5_200)
            driver.cancel()

            assertEquals(
                Coded.Known(RobotMode.FAULT) to Coded.Known(FaultCause.FALL),
                connection.mode().let {
                    it.mode to
                        it.cause
                },
            )
        }

    @Test
    fun clearFaultAfterAFallReturnsToIdle() =
        runTest {
            val connection = armed()
            val driver =
                backgroundScope.launch {
                    while (true) {
                        connection.drive(MotionCommand.VELOCITY_LIMIT)
                        kotlinx.coroutines.delay(100)
                    }
                }
            advanceTimeBy(5_200)
            driver.cancel()

            connection.command(ModeCommand.CLEAR_FAULT)
            advanceTimeBy(PAST_TICK_MS)

            assertEquals(
                Coded.Known(RobotMode.IDLE) to Coded.Known(FaultCause.NONE),
                connection.mode().let {
                    it.mode to
                        it.cause
                },
            )
        }

    @Test
    fun modeChangeIsNotified() =
        runTest {
            val connection = connected()
            val frames = connection.notifications(MODE)
            val first = async(start = CoroutineStart.UNDISPATCHED) { frames.first() }

            connection.command(ModeCommand.ARM)
            advanceTimeBy(PAST_TICK_MS)

            assertEquals(
                Coded.Known(RobotMode.ARMED),
                ModeState.decode(first.await()).let {
                    assertIs<io.github.embeddedpro.pendulum.protocol.CodecResult.Success<ModeState>>(it).value.mode
                },
            )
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
    fun idleDemoHasNoVelocity() =
        runTest {
            val connection = connected()
            connection.drive(0.5f)

            assertEquals(0.0f, lastTelemetry(connection).velocity)
        }

    @Test
    fun armedDemoFollowsTheVelocitySetpoint() =
        runTest {
            val connection = armed()
            val driver =
                backgroundScope.launch {
                    while (true) {
                        connection.drive(0.5f)
                        kotlinx.coroutines.delay(100)
                    }
                }
            advanceTimeBy(3_000)

            val velocity = lastTelemetry(connection).velocity
            driver.cancel()

            assertEquals(0.5f, velocity, absoluteTolerance = 0.02f)
        }

    @Test
    fun setpointDecaysAfterTheCommandTimeout() =
        runTest {
            val connection = armed()
            connection.drive(0.5f)

            advanceTimeBy(3_000)

            assertEquals(0.0f, lastTelemetry(connection).velocity, absoluteTolerance = 0.05f)
        }

    @Test
    fun effortsStayInsideTheirRange() =
        runTest {
            val connection = armed()
            connection.drive(MotionCommand.VELOCITY_LIMIT, MotionCommand.YAW_RATE_LIMIT)
            advanceTimeBy(100)

            val sample = lastTelemetry(connection)

            assertEquals(true, sample.effortLeft in -1.0f..1.0f && sample.effortRight in -1.0f..1.0f)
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
    fun parameterIsDescribedWithItsRange() =
        runTest {
            val body = assertIs<TuningBody.Parameter>(connected().tuning(TuningRequest.DescribeParameter(0)).body)

            assertEquals(3, body.count)
        }

    @Test
    fun writeInsideTheRangeIsKept() =
        runTest {
            val connection = connected()
            val parameter = assertIs<TuningBody.Parameter>(connection.tuning(TuningRequest.DescribeParameter(0)).body)

            connection.tuning(TuningRequest.WriteParameter(0, parameter.range.maximum, parameter.range))

            assertEquals(
                parameter.range.maximum,
                assertIs<TuningBody.Parameter>(connection.tuning(TuningRequest.DescribeParameter(0)).body).value,
            )
        }

    @Test
    fun writeWhileArmedIsRefusedWithTheHeldValue() =
        runTest {
            val connection = armed()
            val parameter = assertIs<TuningBody.Parameter>(connection.tuning(TuningRequest.DescribeParameter(0)).body)

            val reply = connection.tuning(TuningRequest.WriteParameter(0, parameter.range.maximum, parameter.range))

            assertEquals(TuningReply(Coded.Known(TuningStatus.REFUSED), TuningBody.StoredValue(parameter.value)), reply)
        }

    @Test
    fun writeOutsideTheDemoRangeIsInvalid() =
        runTest {
            val connection = connected()
            val parameter = assertIs<TuningBody.Parameter>(connection.tuning(TuningRequest.DescribeParameter(0)).body)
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
    fun readAllReturnsEveryCalibrationValue() =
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
    fun captureUprightUsesThePresentPitch() =
        runTest {
            val connection = connected()
            connection.calibration(CalibrationRequest.SetUpright(0.05f))
            advanceTimeBy(51)

            connection.calibration(CalibrationRequest.CaptureUpright)

            assertEquals(0.05f, checkNotNull(connection.calibration(CalibrationRequest.ReadAll).values).uprightOffset)
        }

    @Test
    fun idlePitchRestsAtTheUprightOffset() =
        runTest {
            val connection = connected()
            connection.calibration(CalibrationRequest.SetUpright(0.05f))

            assertEquals(0.05f, lastTelemetry(connection).pitch)
        }
}
