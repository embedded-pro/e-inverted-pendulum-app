package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.AxisMap
import io.github.embeddedpro.pendulum.protocol.ByteWriter
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
import io.github.embeddedpro.pendulum.protocol.CalibrationValues
import io.github.embeddedpro.pendulum.protocol.CodecError
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.SidePair
import io.github.embeddedpro.pendulum.protocol.SignedAxis
import io.github.embeddedpro.pendulum.protocol.WheelGeometry
import io.github.embeddedpro.pendulum.protocol.WheelSide
import io.github.embeddedpro.pendulum.protocol.WheelSign
import io.github.embeddedpro.pendulum.protocol.WheelValues
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val CALIBRATION = CharacteristicId(RobotService.service, RobotService.calibration)
private const val PAST_REPLY_TIMEOUT_MS = 2_001L
private const val READ_ALL = 1
private const val SET_UPRIGHT = 4
private const val CAPTURE_UPRIGHT = 5
private const val SET_MOTOR_SIGN = 6
private const val SET_AXIS_MAP = 2
private const val SET_STILLNESS = 3
private const val SET_ENCODER_SIGN = 7
private const val SET_GEOMETRY = 8

@OptIn(ExperimentalCoroutinesApi::class)
class CalibrationServiceTest {
    private val link = FakeRobotLink()
    private val values =
        CalibrationValues(
            axes = AxisMap(SignedAxis.PLUS_X, SignedAxis.MINUS_Y, SignedAxis.PLUS_Z),
            stillnessLimit = 0.05f,
            uprightOffset = 0.01f,
            wheels =
                WheelValues(
                    motorSign = SidePair(WheelSign.NORMAL, WheelSign.INVERTED),
                    encoderSign = SidePair(WheelSign.INVERTED, WheelSign.NORMAL),
                    geometry = WheelGeometry(radius = 0.04f, track = 0.16f, gearRatio = 30.0f),
                ),
        )

    private fun TestScope.readySession(mtu: Int = 247): RobotSession =
        RobotSession(link, backgroundScope).also {
            runCurrent()
            link.ready(mtu = mtu)
            runCurrent()
        }

    private fun reply(bytes: ByteArray) {
        link.scriptedReplies.getOrPut(CALIBRATION) { ArrayDeque() } += bytes
    }

    private fun header(
        operation: Int,
        side: Int,
        status: Int,
    ) = ByteWriter(64).uint8(operation).uint8(side).uint8(status)

    private fun readAllFrame(uprightOffset: Float = values.uprightOffset): ByteArray {
        val wheels = values.wheels
        return header(READ_ALL, 0, 0)
            .int8(values.axes.x.code)
            .int8(values.axes.y.code)
            .int8(values.axes.z.code)
            .float32(values.stillnessLimit)
            .float32(uprightOffset)
            .int8(wheels.motorSign.left.code)
            .int8(wheels.motorSign.right.code)
            .int8(wheels.encoderSign.left.code)
            .int8(wheels.encoderSign.right.code)
            .float32(wheels.geometry.radius)
            .float32(wheels.geometry.track)
            .float32(wheels.geometry.gearRatio)
            .toByteArray()
    }

    private fun acceptChange(
        operation: Int,
        side: Int = 0,
    ) {
        reply(header(operation, side, 0).toByteArray())
        reply(readAllFrame())
    }

    private fun bytes(writer: ByteWriter) = writer.toByteArray().toList()

    private fun calibrationWrites() = link.writes.filter { it.first == CALIBRATION }.map { it.second }

    private fun operations() = calibrationWrites().map { it.first().toInt() }

    @Test
    fun readAllReturnsEveryValue() =
        runTest {
            val session = readySession()
            reply(readAllFrame())

            assertEquals(CalibrationResult.Done(values), session.calibration.readAll())
        }

    @Test
    fun readAllRefusedWhileLoadingReportsTheStatus() =
        runTest {
            val session = readySession()
            reply(header(READ_ALL, 0, 2).toByteArray())

            assertEquals(
                CalibrationResult.Refused(Coded.Known(CalibrationStatus.LOADING)),
                session.calibration.readAll(),
            )
        }

    @Test
    fun acceptedChangeIsFollowedByAReadAll() =
        runTest {
            val session = readySession()
            reply(header(SET_UPRIGHT, 0, 0).toByteArray())
            reply(readAllFrame(uprightOffset = 0.02f))

            session.calibration.setUpright(0.02f)

            assertEquals(listOf(SET_UPRIGHT, READ_ALL), operations())
        }

    @Test
    fun acceptedChangeReturnsTheValuesReadAfterIt() =
        runTest {
            val session = readySession()
            reply(header(SET_UPRIGHT, 0, 0).toByteArray())
            reply(readAllFrame(uprightOffset = 0.02f))

            val result = session.calibration.setUpright(0.02f)

            assertEquals(CalibrationResult.Done(values.copy(uprightOffset = 0.02f)), result)
        }

    @Test
    fun changeRefusedWhileArmedReportsTheStatus() =
        runTest {
            val session = readySession()
            reply(header(SET_UPRIGHT, 0, 1).toByteArray())

            val result = session.calibration.setUpright(0.02f)

            assertEquals(CalibrationResult.Refused(Coded.Known(CalibrationStatus.ARMED)), result)
        }

    @Test
    fun refusedChangeIsNotFollowedByARead() =
        runTest {
            val session = readySession()
            reply(header(SET_UPRIGHT, 0, 1).toByteArray())

            session.calibration.setUpright(0.02f)

            assertEquals(listOf(SET_UPRIGHT), operations())
        }

    @Test
    fun unknownStatusIsReportedAsRefused() =
        runTest {
            val session = readySession()
            reply(header(CAPTURE_UPRIGHT, 0, 9).toByteArray())

            assertEquals(CalibrationResult.Refused(Coded.Unknown(9)), session.calibration.captureUpright())
        }

    @Test
    fun captureUprightSendsTheCaptureRequest() =
        runTest {
            val session = readySession()
            reply(header(CAPTURE_UPRIGHT, 0, 0).toByteArray())
            reply(readAllFrame())

            session.calibration.captureUpright()

            assertEquals(listOf<Byte>(CAPTURE_UPRIGHT.toByte(), 0), calibrationWrites().first())
        }

    @Test
    fun wheelSignChangeNamesTheWheel() =
        runTest {
            val session = readySession()
            reply(header(SET_MOTOR_SIGN, 1, 0).toByteArray())
            reply(readAllFrame())

            session.calibration.setMotorSign(WheelSide.RIGHT, WheelSign.INVERTED)

            assertEquals(listOf<Byte>(SET_MOTOR_SIGN.toByte(), 1, -1), calibrationWrites().first())
        }

    @Test
    fun axisMapThatRepeatsASensorAxisIsRejected() =
        runTest {
            val session = readySession()

            val result =
                session.calibration.setAxisMap(
                    AxisMap(SignedAxis.PLUS_X, SignedAxis.MINUS_X, SignedAxis.PLUS_Z),
                )

            assertEquals(CalibrationResult.Rejected(CodecError.OUT_OF_RANGE), result)
        }

    @Test
    fun rejectedChangeIsNotSent() =
        runTest {
            val session = readySession()

            session.calibration.setStillness(Float.NaN)

            assertEquals(emptyList(), calibrationWrites())
        }

    @Test
    fun geometryThatIsNotANumberIsRejected() =
        runTest {
            val session = readySession()

            val result =
                session.calibration.setGeometry(
                    WheelGeometry(radius = Float.NaN, track = 0.16f, gearRatio = 30.0f),
                )

            assertEquals(CalibrationResult.Rejected(CodecError.NOT_A_NUMBER), result)
        }

    @Test
    fun failedReadAfterAnAcceptedChangeSaysTheChangeWasAccepted() =
        runTest {
            val session = readySession()
            reply(header(SET_UPRIGHT, 0, 0).toByteArray())
            val result = async(start = CoroutineStart.UNDISPATCHED) { session.calibration.setUpright(0.02f) }

            advanceTimeBy(PAST_REPLY_TIMEOUT_MS)

            assertEquals(
                CalibrationResult.AcceptedUnread(CalibrationResult.Failed(TransportError.TIMEOUT)),
                result.await(),
            )
        }

    @Test
    fun calibrationIsNotUsableWithASmallMtu() =
        runTest {
            val session = readySession(mtu = 32)

            assertEquals(CalibrationResult.NotUsable, session.calibration.readAll())
        }

    @Test
    fun unusableCalibrationSendsNothing() =
        runTest {
            val session = readySession(mtu = 32)

            session.calibration.captureUpright()

            assertEquals(emptyList(), calibrationWrites())
        }

    @Test
    fun malformedReplyIsReported() =
        runTest {
            val session = readySession()
            reply(header(READ_ALL, 0, 0).int8(1).toByteArray())

            assertEquals(CalibrationResult.Malformed(CodecError.TOO_SHORT), session.calibration.readAll())
        }

    @Test
    fun failedWriteIsReported() =
        runTest {
            val session = readySession()
            link.writeFailure = TransportError.DISCONNECTED

            assertEquals(CalibrationResult.Failed(TransportError.DISCONNECTED), session.calibration.readAll())
        }

    @Test
    fun noOtherRequestGoesBetweenAChangeAndItsRead() =
        runTest {
            val session = readySession()
            reply(header(SET_UPRIGHT, 0, 0).toByteArray())
            val change = async(start = CoroutineStart.UNDISPATCHED) { session.calibration.setUpright(0.02f) }
            async(start = CoroutineStart.UNDISPATCHED) { session.calibration.readAll() }
            runCurrent()

            link.notify(CALIBRATION, *readAllFrame().map { it.toInt() }.toIntArray())
            runCurrent()

            assertTrue(change.isCompleted)
        }

    @Test
    fun requestWaitingBehindAChangeRunsAfterItsRead() =
        runTest {
            val session = readySession()
            reply(header(SET_UPRIGHT, 0, 0).toByteArray())
            async(start = CoroutineStart.UNDISPATCHED) { session.calibration.setUpright(0.02f) }
            val queued = async(start = CoroutineStart.UNDISPATCHED) { session.calibration.readAll() }
            runCurrent()
            link.notify(CALIBRATION, *readAllFrame().map { it.toInt() }.toIntArray())
            runCurrent()

            link.notify(CALIBRATION, *readAllFrame().map { it.toInt() }.toIntArray())

            assertEquals(CalibrationResult.Done(values), queued.await())
        }

    @Test
    fun changeThatTimesOutIsReported() =
        runTest {
            val session = readySession()
            val result = async(start = CoroutineStart.UNDISPATCHED) { session.calibration.setUpright(0.02f) }

            advanceTimeBy(PAST_REPLY_TIMEOUT_MS)

            assertEquals(CalibrationResult.Failed(TransportError.TIMEOUT), result.await())
        }

    @Test
    fun changeThatTimesOutIsNotFollowedByARead() =
        runTest {
            val session = readySession()
            async(start = CoroutineStart.UNDISPATCHED) { session.calibration.setUpright(0.02f) }

            advanceTimeBy(PAST_REPLY_TIMEOUT_MS)

            assertEquals(listOf(SET_UPRIGHT), operations())
        }

    @Test
    fun malformedReplyToAChangeIsReported() =
        runTest {
            val session = readySession()
            reply(header(SET_UPRIGHT, 0, 0).uint8(7).toByteArray())

            assertEquals(CalibrationResult.Malformed(CodecError.TOO_LONG), session.calibration.setUpright(0.02f))
        }

    @Test
    fun refusedReadAfterAnAcceptedChangeSaysTheChangeWasAccepted() =
        runTest {
            val session = readySession()
            reply(header(SET_UPRIGHT, 0, 0).toByteArray())
            reply(header(READ_ALL, 0, 2).toByteArray())

            val result = session.calibration.setUpright(0.02f)

            assertEquals(
                CalibrationResult.AcceptedUnread(CalibrationResult.Refused(Coded.Known(CalibrationStatus.LOADING))),
                result,
            )
        }

    @Test
    fun axisMapChangeSendsTheMap() =
        runTest {
            val session = readySession()
            acceptChange(SET_AXIS_MAP)

            session.calibration.setAxisMap(values.axes)

            assertEquals(
                bytes(
                    ByteWriter(5)
                        .uint8(SET_AXIS_MAP)
                        .uint8(0)
                        .int8(1)
                        .int8(-2)
                        .int8(3),
                ),
                calibrationWrites().first(),
            )
        }

    @Test
    fun stillnessChangeSendsTheLimit() =
        runTest {
            val session = readySession()
            acceptChange(SET_STILLNESS)

            session.calibration.setStillness(0.05f)

            assertEquals(bytes(ByteWriter(6).uint8(SET_STILLNESS).uint8(0).float32(0.05f)), calibrationWrites().first())
        }

    @Test
    fun encoderSignChangeNamesTheWheel() =
        runTest {
            val session = readySession()
            acceptChange(SET_ENCODER_SIGN, side = 0)

            session.calibration.setEncoderSign(WheelSide.LEFT, WheelSign.INVERTED)

            assertEquals(listOf<Byte>(SET_ENCODER_SIGN.toByte(), 0, -1), calibrationWrites().first())
        }

    @Test
    fun geometryChangeSendsEveryValue() =
        runTest {
            val session = readySession()
            acceptChange(SET_GEOMETRY)

            session.calibration.setGeometry(values.wheels.geometry)

            assertEquals(
                bytes(
                    ByteWriter(14)
                        .uint8(SET_GEOMETRY)
                        .uint8(0)
                        .float32(0.04f)
                        .float32(0.16f)
                        .float32(30.0f),
                ),
                calibrationWrites().first(),
            )
        }
}
