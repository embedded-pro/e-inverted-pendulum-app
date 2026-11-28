package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.protocol.AxisMap
import io.github.embeddedpro.pendulum.protocol.ByteWriter
import io.github.embeddedpro.pendulum.protocol.CalibrationReply
import io.github.embeddedpro.pendulum.protocol.CalibrationRequest
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
import io.github.embeddedpro.pendulum.protocol.CalibrationValues
import io.github.embeddedpro.pendulum.protocol.CodecResult
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.SignedAxis
import io.github.embeddedpro.pendulum.protocol.WheelGeometry
import io.github.embeddedpro.pendulum.protocol.WheelSide
import io.github.embeddedpro.pendulum.protocol.WheelSign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DemoCalibrationTest {
    private val calibration = DemoCalibration(armed = { false }, pitch = { 0.02f })

    private fun status(bytes: ByteArray): Int = calibration.answer(bytes)[2].toInt()

    private fun change(request: CalibrationRequest): Coded<CalibrationStatus> =
        assertIs<CodecResult.Success<CalibrationReply>>(
            CalibrationReply.decode(request, calibration.answer(checkNotNull(request.encode().valueOrNull()))),
        ).value.status

    private fun values(): CalibrationValues {
        val reply = calibration.answer(checkNotNull(CalibrationRequest.ReadAll.encode().valueOrNull()))
        return checkNotNull(
            assertIs<CodecResult.Success<CalibrationReply>>(
                CalibrationReply.decode(CalibrationRequest.ReadAll, reply),
            ).value.values,
        )
    }

    @Test
    fun axisMapIsKept() {
        val axes = AxisMap(SignedAxis.MINUS_Y, SignedAxis.PLUS_X, SignedAxis.PLUS_Z)

        change(CalibrationRequest.SetAxisMap(axes))

        assertEquals(axes, values().axes)
    }

    @Test
    fun axisMapThatRepeatsAnAxisIsInvalid() {
        assertEquals(
            CalibrationStatus.INVALID_REQUEST.code,
            status(
                ByteWriter(5)
                    .uint8(2)
                    .uint8(0)
                    .int8(1)
                    .int8(-1)
                    .int8(3)
                    .toByteArray(),
            ),
        )
    }

    @Test
    fun axisCodeOutsideTheMapIsInvalid() {
        assertEquals(
            CalibrationStatus.INVALID_REQUEST.code,
            status(
                ByteWriter(5)
                    .uint8(2)
                    .uint8(0)
                    .int8(1)
                    .int8(2)
                    .int8(7)
                    .toByteArray(),
            ),
        )
    }

    @Test
    fun stillnessLimitIsKept() {
        change(CalibrationRequest.SetStillness(0.1f))

        assertEquals(0.1f, values().stillnessLimit)
    }

    @Test
    fun captureUprightTakesThePresentPitch() {
        change(CalibrationRequest.CaptureUpright)

        assertEquals(0.02f, values().uprightOffset)
    }

    @Test
    fun motorSignChangesOneWheel() {
        change(CalibrationRequest.SetMotorSign(WheelSide.RIGHT, WheelSign.INVERTED))

        assertEquals(WheelSign.NORMAL to WheelSign.INVERTED, values().wheels.motorSign.let { it.left to it.right })
    }

    @Test
    fun encoderSignChangesOneWheel() {
        change(CalibrationRequest.SetEncoderSign(WheelSide.LEFT, WheelSign.INVERTED))

        assertEquals(WheelSign.INVERTED to WheelSign.NORMAL, values().wheels.encoderSign.let { it.left to it.right })
    }

    @Test
    fun signForAnUnknownWheelIsInvalid() {
        assertEquals(
            CalibrationStatus.INVALID_REQUEST.code,
            status(
                ByteWriter(3)
                    .uint8(6)
                    .uint8(2)
                    .int8(-1)
                    .toByteArray(),
            ),
        )
    }

    @Test
    fun signOtherThanPlusOrMinusOneIsInvalid() {
        assertEquals(
            CalibrationStatus.INVALID_REQUEST.code,
            status(
                ByteWriter(3)
                    .uint8(7)
                    .uint8(0)
                    .int8(2)
                    .toByteArray(),
            ),
        )
    }

    @Test
    fun geometryIsKept() {
        val geometry = WheelGeometry(radius = 0.05f, track = 0.2f, gearRatio = 20.0f)

        change(CalibrationRequest.SetGeometry(geometry))

        assertEquals(geometry, values().wheels.geometry)
    }

    @Test
    fun geometryThatIsNotANumberIsInvalid() {
        val bytes =
            ByteWriter(14)
                .uint8(8)
                .uint8(0)
                .float32(0.05f)
                .float32(Float.NaN)
                .float32(20.0f)
                .toByteArray()

        assertEquals(CalibrationStatus.INVALID_REQUEST.code, status(bytes))
    }

    @Test
    fun requestWithExtraBytesIsInvalid() {
        assertEquals(
            CalibrationStatus.INVALID_REQUEST.code,
            status(
                ByteWriter(7)
                    .uint8(4)
                    .uint8(0)
                    .float32(0.1f)
                    .uint8(0)
                    .toByteArray(),
            ),
        )
    }

    @Test
    fun shortRequestIsInvalid() {
        assertEquals(
            CalibrationStatus.INVALID_REQUEST.code,
            status(
                ByteWriter(4)
                    .uint8(4)
                    .uint8(0)
                    .uint8(0)
                    .toByteArray(),
            ),
        )
    }

    @Test
    fun unknownOperationIsInvalid() {
        assertEquals(CalibrationStatus.INVALID_REQUEST.code, status(ByteWriter(2).uint8(9).uint8(0).toByteArray()))
    }

    @Test
    fun emptyRequestIsAnsweredAsInvalid() {
        assertEquals(CalibrationStatus.INVALID_REQUEST.code, status(ByteArray(0)))
    }
}
