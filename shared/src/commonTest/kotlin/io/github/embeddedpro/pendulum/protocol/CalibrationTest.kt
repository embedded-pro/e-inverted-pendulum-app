package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class CalibrationTest {
    private val defaultAxes = AxisMap(SignedAxis.PLUS_X, SignedAxis.PLUS_Y, SignedAxis.PLUS_Z)
    private val readAll = CalibrationRequest.ReadAll
    private val readAllFrame =
        bytes(1, 0, 0) +
            bytes(0x01, 0xFE, 0x03) +
            bytes(0xEC, 0x51, 0xB8, 0x3D, 0x56, 0x7D, 0xAE, 0x3C) +
            bytes(0x01, 0xFF, 0x01, 0x01) +
            bytes(0x96, 0x43, 0x0B, 0x3D, 0xE1, 0x7A, 0x14, 0x3E, 0x00, 0x00, 0x80, 0x3F)

    @Test
    fun encodesReadAll() {
        assertContentEquals(bytes(1, 0), readAll.encode().valueOrNull())
    }

    @Test
    fun encodesAxisMapAsSignedBytes() {
        val request = CalibrationRequest.SetAxisMap(AxisMap(SignedAxis.MINUS_Y, SignedAxis.PLUS_X, SignedAxis.MINUS_Z))

        assertContentEquals(bytes(2, 0, 0xFE, 0x01, 0xFD), request.encode().valueOrNull())
    }

    @Test
    fun refusesAxisMapWithRepeatedSensorAxis() {
        val request = CalibrationRequest.SetAxisMap(AxisMap(SignedAxis.PLUS_X, SignedAxis.MINUS_X, SignedAxis.PLUS_Z))

        assertEquals(CodecResult.Failure(CodecError.OUT_OF_RANGE), request.encode())
    }

    @Test
    fun encodesStillnessLimit() {
        assertContentEquals(
            bytes(3, 0, 0xEC, 0x51, 0xB8, 0x3D),
            CalibrationRequest.SetStillness(0.09f).encode().valueOrNull(),
        )
    }

    @Test
    fun encodesUprightOffset() {
        assertContentEquals(
            bytes(4, 0, 0x56, 0x7D, 0xAE, 0x3C),
            CalibrationRequest.SetUpright(0.0213f).encode().valueOrNull(),
        )
    }

    @Test
    fun refusesUprightOffsetThatIsNotANumber() {
        assertEquals(CodecResult.Failure(CodecError.NOT_A_NUMBER), CalibrationRequest.SetUpright(Float.NaN).encode())
    }

    @Test
    fun encodesCaptureUpright() {
        assertContentEquals(bytes(5, 0), CalibrationRequest.CaptureUpright.encode().valueOrNull())
    }

    @Test
    fun encodesMotorSignWithSide() {
        val request = CalibrationRequest.SetMotorSign(WheelSide.RIGHT, WheelSign.INVERTED)

        assertContentEquals(bytes(6, 1, 0xFF), request.encode().valueOrNull())
    }

    @Test
    fun encodesEncoderSignWithSide() {
        val request = CalibrationRequest.SetEncoderSign(WheelSide.LEFT, WheelSign.NORMAL)

        assertContentEquals(bytes(7, 0, 0x01), request.encode().valueOrNull())
    }

    @Test
    fun encodesGeometry() {
        val request = CalibrationRequest.SetGeometry(WheelGeometry(radius = 0.034f, track = 0.145f, gearRatio = 1.0f))

        assertContentEquals(
            bytes(8, 0, 0x96, 0x43, 0x0B, 0x3D, 0xE1, 0x7A, 0x14, 0x3E, 0x00, 0x00, 0x80, 0x3F),
            request.encode().valueOrNull(),
        )
    }

    @Test
    fun refusesGeometryWithInfiniteValue() {
        val request = CalibrationRequest.SetGeometry(WheelGeometry(0.034f, Float.POSITIVE_INFINITY, 1.0f))

        assertEquals(CodecResult.Failure(CodecError.NOT_A_NUMBER), request.encode())
    }

    @Test
    fun decodesEveryValueOfReadAll() {
        val expected =
            CalibrationValues(
                axes = AxisMap(SignedAxis.PLUS_X, SignedAxis.MINUS_Y, SignedAxis.PLUS_Z),
                stillnessLimit = 0.09f,
                uprightOffset = 0.0213f,
                wheels =
                    WheelValues(
                        motorSign = SidePair(WheelSign.NORMAL, WheelSign.INVERTED),
                        encoderSign = SidePair(WheelSign.NORMAL, WheelSign.NORMAL),
                        geometry = WheelGeometry(radius = 0.034f, track = 0.145f, gearRatio = 1.0f),
                    ),
            )

        assertEquals(
            CodecResult.Success(CalibrationReply(Coded.Known(CalibrationStatus.ACCEPTED), expected)),
            CalibrationReply.decode(readAll, readAllFrame),
        )
    }

    @Test
    fun decodesChangeRefusedWhileArmed() {
        val request = CalibrationRequest.SetAxisMap(defaultAxes)

        assertEquals(
            CodecResult.Success(CalibrationReply(Coded.Known(CalibrationStatus.ARMED), null)),
            CalibrationReply.decode(request, bytes(2, 0, 1)),
        )
    }

    @Test
    fun decodesChangeRefusedWhileLoading() {
        assertEquals(
            CodecResult.Success(CalibrationReply(Coded.Known(CalibrationStatus.LOADING), null)),
            CalibrationReply.decode(CalibrationRequest.CaptureUpright, bytes(5, 0, 2)),
        )
    }

    @Test
    fun decodesInvalidRequest() {
        val request = CalibrationRequest.SetStillness(0.09f)

        assertEquals(
            CodecResult.Success(CalibrationReply(Coded.Known(CalibrationStatus.INVALID_REQUEST), null)),
            CalibrationReply.decode(request, bytes(3, 0, 3)),
        )
    }

    @Test
    fun decodesReadAllRefusedForMtu() {
        assertEquals(
            CodecResult.Success(CalibrationReply(Coded.Known(CalibrationStatus.MTU_TOO_SMALL), null)),
            CalibrationReply.decode(readAll, bytes(1, 0, 4)),
        )
    }

    @Test
    fun keepsRawValueOfUnknownStatus() {
        assertEquals(
            CodecResult.Success(CalibrationReply(Coded.Unknown(9), null)),
            CalibrationReply.decode(readAll, bytes(1, 0, 9, 0xAA)),
        )
    }

    @Test
    fun reportsReplyForAnotherSide() {
        val request = CalibrationRequest.SetMotorSign(WheelSide.RIGHT, WheelSign.NORMAL)

        assertEquals(CodecResult.Failure(CodecError.MISMATCHED_REPLY), CalibrationReply.decode(request, bytes(6, 0, 0)))
    }

    @Test
    fun reportsReplyToAnotherOperation() {
        assertEquals(CodecResult.Failure(CodecError.MISMATCHED_REPLY), CalibrationReply.decode(readAll, bytes(2, 0, 0)))
    }

    @Test
    fun reportsShortReadAll() {
        assertEquals(
            CodecResult.Failure(CodecError.TOO_SHORT),
            CalibrationReply.decode(readAll, readAllFrame.copyOf(readAllFrame.size - 1)),
        )
    }

    @Test
    fun reportsLongReadAll() {
        assertEquals(
            CodecResult.Failure(CodecError.TOO_LONG),
            CalibrationReply.decode(readAll, readAllFrame + bytes(0)),
        )
    }

    @Test
    fun reportsAxisOutsideTheSignedAxisSet() {
        val frame = readAllFrame.copyOf().also { it[3] = 4 }

        assertEquals(CodecResult.Failure(CodecError.BAD_VALUE), CalibrationReply.decode(readAll, frame))
    }

    @Test
    fun reportsAxisMapThatRepeatsASensorAxis() {
        val frame = readAllFrame.copyOf().also { it[5] = 0x01 }

        assertEquals(CodecResult.Failure(CodecError.BAD_VALUE), CalibrationReply.decode(readAll, frame))
    }

    @Test
    fun reportsSignOutsideTheWheelSignSet() {
        val frame = readAllFrame.copyOf().also { it[14] = 0 }

        assertEquals(CodecResult.Failure(CodecError.BAD_VALUE), CalibrationReply.decode(readAll, frame))
    }
}
