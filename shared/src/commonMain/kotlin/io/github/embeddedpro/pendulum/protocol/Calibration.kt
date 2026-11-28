package io.github.embeddedpro.pendulum.protocol

import kotlin.math.abs

private const val REQUEST_HEADER_SIZE = 2
private const val NO_SIDE = 0
internal const val AXIS_COUNT = 3
private const val AXIS_MAP_SIZE = AXIS_COUNT
private const val SIGN_SIZE = 1
private const val GEOMETRY_FLOAT_COUNT = 3

/** Status the robot returns for every calibration request. */
enum class CalibrationStatus(
    override val code: Int,
) : WireCode {
    ACCEPTED(0),
    ARMED(1),
    LOADING(2),
    INVALID_REQUEST(3),
    MTU_TOO_SMALL(4),
}

/** Wheel that a sign request changes. */
enum class WheelSide(
    override val code: Int,
) : WireCode {
    LEFT(0),
    RIGHT(1),
}

/** A sensor axis and its direction, as mapped onto one body axis. */
enum class SignedAxis(
    override val code: Int,
) : WireCode {
    PLUS_X(1),
    MINUS_X(-1),
    PLUS_Y(2),
    MINUS_Y(-2),
    PLUS_Z(3),
    MINUS_Z(-3),
    ;

    internal val sensorAxis: Int get() = abs(code)
}

/** Direction of a motor or encoder: [INVERTED] reverses it. */
enum class WheelSign(
    override val code: Int,
) : WireCode {
    NORMAL(1),
    INVERTED(-1),
}

/** Sensor axis for each body axis. A valid map uses each sensor axis once. */
data class AxisMap(
    val x: SignedAxis,
    val y: SignedAxis,
    val z: SignedAxis,
) {
    internal val usesEachSensorAxisOnce: Boolean
        get() = setOf(x.sensorAxis, y.sensorAxis, z.sensorAxis).size == AXIS_COUNT
}

/** [radius] and [track] in m; [gearRatio] without unit. */
data class WheelGeometry(
    val radius: Float,
    val track: Float,
    val gearRatio: Float,
) {
    internal val isFinite: Boolean get() = radius.isFinite() && track.isFinite() && gearRatio.isFinite()
}

/** One value for each wheel. */
data class SidePair<out T>(
    val left: T,
    val right: T,
)

/** Motor and encoder signs and the wheel geometry. */
data class WheelValues(
    val motorSign: SidePair<WheelSign>,
    val encoderSign: SidePair<WheelSign>,
    val geometry: WheelGeometry,
)

/** Every calibration value, from a read-all reply. [stillnessLimit] in rad/s, [uprightOffset] in rad. */
data class CalibrationValues(
    val axes: AxisMap,
    val stillnessLimit: Float,
    val uprightOffset: Float,
    val wheels: WheelValues,
)

internal enum class CalibrationOperation(
    override val code: Int,
) : WireCode {
    READ_ALL(1),
    SET_AXIS_MAP(2),
    SET_STILLNESS(3),
    SET_UPRIGHT(4),
    CAPTURE_UPRIGHT(5),
    SET_MOTOR_SIGN(6),
    SET_ENCODER_SIGN(7),
    SET_GEOMETRY(8),
}

/** Request written to the calibration characteristic. The robot answers each with a [CalibrationReply]. */
sealed class CalibrationRequest(
    internal val operation: CalibrationOperation,
    internal val side: Int = NO_SIDE,
) {
    internal open val payloadSize: Int get() = 0

    internal open fun refusal(): CodecError? = null

    internal open fun writePayload(writer: ByteWriter) = Unit

    fun encode(): CodecResult<ByteArray> {
        refusal()?.let { return CodecResult.Failure(it) }
        val writer = ByteWriter(REQUEST_HEADER_SIZE + payloadSize).uint8(operation.code).uint8(side)
        writePayload(writer)
        return CodecResult.Success(writer.toByteArray())
    }

    data object ReadAll : CalibrationRequest(CalibrationOperation.READ_ALL)

    data class SetAxisMap(
        val axes: AxisMap,
    ) : CalibrationRequest(CalibrationOperation.SET_AXIS_MAP) {
        override val payloadSize: Int get() = AXIS_MAP_SIZE

        override fun refusal(): CodecError? = if (axes.usesEachSensorAxisOnce) null else CodecError.OUT_OF_RANGE

        override fun writePayload(writer: ByteWriter) {
            writer.int8(axes.x.code).int8(axes.y.code).int8(axes.z.code)
        }
    }

    /** [limit] in rad/s. */
    data class SetStillness(
        val limit: Float,
    ) : CalibrationRequest(CalibrationOperation.SET_STILLNESS) {
        override val payloadSize: Int get() = FLOAT_SIZE

        override fun refusal(): CodecError? = if (limit.isFinite()) null else CodecError.NOT_A_NUMBER

        override fun writePayload(writer: ByteWriter) {
            writer.float32(limit)
        }
    }

    /** [offset] in rad. */
    data class SetUpright(
        val offset: Float,
    ) : CalibrationRequest(CalibrationOperation.SET_UPRIGHT) {
        override val payloadSize: Int get() = FLOAT_SIZE

        override fun refusal(): CodecError? = if (offset.isFinite()) null else CodecError.NOT_A_NUMBER

        override fun writePayload(writer: ByteWriter) {
            writer.float32(offset)
        }
    }

    data object CaptureUpright : CalibrationRequest(CalibrationOperation.CAPTURE_UPRIGHT)

    data class SetMotorSign(
        val wheel: WheelSide,
        val sign: WheelSign,
    ) : CalibrationRequest(CalibrationOperation.SET_MOTOR_SIGN, wheel.code) {
        override val payloadSize: Int get() = SIGN_SIZE

        override fun writePayload(writer: ByteWriter) {
            writer.int8(sign.code)
        }
    }

    data class SetEncoderSign(
        val wheel: WheelSide,
        val sign: WheelSign,
    ) : CalibrationRequest(CalibrationOperation.SET_ENCODER_SIGN, wheel.code) {
        override val payloadSize: Int get() = SIGN_SIZE

        override fun writePayload(writer: ByteWriter) {
            writer.int8(sign.code)
        }
    }

    data class SetGeometry(
        val geometry: WheelGeometry,
    ) : CalibrationRequest(CalibrationOperation.SET_GEOMETRY) {
        override val payloadSize: Int get() = GEOMETRY_FLOAT_COUNT * FLOAT_SIZE

        override fun refusal(): CodecError? = if (geometry.isFinite) null else CodecError.NOT_A_NUMBER

        override fun writePayload(writer: ByteWriter) {
            writer.float32(geometry.radius).float32(geometry.track).float32(geometry.gearRatio)
        }
    }
}

/** Response on the calibration characteristic. [values] is present only for an accepted read-all. */
data class CalibrationReply(
    val status: Coded<CalibrationStatus>,
    val values: CalibrationValues?,
) {
    companion object {
        fun decode(
            request: CalibrationRequest,
            frame: ByteArray,
        ): CodecResult<CalibrationReply> {
            val reader = ByteReader(frame)
            val operation = reader.uint8() ?: return tooShort()
            val side = reader.uint8() ?: return tooShort()
            val status = codedOf<CalibrationStatus>(reader.uint8() ?: return tooShort())
            if (operation != request.operation.code || side != request.side) {
                return CodecResult.Failure(CodecError.MISMATCHED_REPLY)
            }
            if (status !is Coded.Known) return CodecResult.Success(CalibrationReply(status, null))
            val hasValues = request is CalibrationRequest.ReadAll && status.value == CalibrationStatus.ACCEPTED
            val values = if (hasValues) readValues(reader).getOr { return it } else null
            if (!reader.isExhausted) return CodecResult.Failure(CodecError.TOO_LONG)
            return CodecResult.Success(CalibrationReply(status, values))
        }

        private fun readValues(reader: ByteReader): CodecResult<CalibrationValues> {
            val axes =
                AxisMap(
                    x = reader.member<SignedAxis>().getOr { return it },
                    y = reader.member<SignedAxis>().getOr { return it },
                    z = reader.member<SignedAxis>().getOr { return it },
                )
            if (!axes.usesEachSensorAxisOnce) return CodecResult.Failure(CodecError.BAD_VALUE)
            val stillnessLimit = reader.float32() ?: return tooShort()
            val uprightOffset = reader.float32() ?: return tooShort()
            val wheels = readWheels(reader).getOr { return it }
            return CodecResult.Success(CalibrationValues(axes, stillnessLimit, uprightOffset, wheels))
        }

        private fun readWheels(reader: ByteReader): CodecResult<WheelValues> {
            val motorSign =
                SidePair(reader.member<WheelSign>().getOr { return it }, reader.member<WheelSign>().getOr { return it })
            val encoderSign =
                SidePair(reader.member<WheelSign>().getOr { return it }, reader.member<WheelSign>().getOr { return it })
            val geometry =
                WheelGeometry(
                    radius = reader.float32() ?: return tooShort(),
                    track = reader.float32() ?: return tooShort(),
                    gearRatio = reader.float32() ?: return tooShort(),
                )
            return CodecResult.Success(WheelValues(motorSign, encoderSign, geometry))
        }
    }
}
