package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.protocol.AxisMap
import io.github.embeddedpro.pendulum.protocol.ByteReader
import io.github.embeddedpro.pendulum.protocol.ByteWriter
import io.github.embeddedpro.pendulum.protocol.CalibrationOperation
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
import io.github.embeddedpro.pendulum.protocol.CalibrationValues
import io.github.embeddedpro.pendulum.protocol.SidePair
import io.github.embeddedpro.pendulum.protocol.SignedAxis
import io.github.embeddedpro.pendulum.protocol.WheelGeometry
import io.github.embeddedpro.pendulum.protocol.WheelSide
import io.github.embeddedpro.pendulum.protocol.WheelSign
import io.github.embeddedpro.pendulum.protocol.WheelValues

private const val REPLY_CAPACITY = 32

/** The demo's calibration values for one link; see the demo transport design, Part E. Not thread-safe. */
internal class DemoCalibration(
    private val armed: () -> Boolean,
    private val pitch: () -> Float,
) {
    private var values =
        CalibrationValues(
            axes = AxisMap(SignedAxis.PLUS_X, SignedAxis.PLUS_Y, SignedAxis.PLUS_Z),
            stillnessLimit = 0.05f,
            uprightOffset = 0.0f,
            wheels =
                WheelValues(
                    motorSign = SidePair(WheelSign.NORMAL, WheelSign.NORMAL),
                    encoderSign = SidePair(WheelSign.NORMAL, WheelSign.NORMAL),
                    geometry = WheelGeometry(radius = 0.04f, track = 0.16f, gearRatio = 30.0f),
                ),
        )

    val uprightOffset: Float get() = values.uprightOffset

    /** The reply to [request], as the robot would send it. */
    fun answer(request: ByteArray): ByteArray {
        val reader = ByteReader(request)
        val operation = reader.uint8() ?: 0
        val side = reader.uint8() ?: 0
        val reply = ByteWriter(REPLY_CAPACITY).uint8(operation).uint8(side)
        if (operation ==
            CalibrationOperation.READ_ALL.code
        ) {
            return reply.status(CalibrationStatus.ACCEPTED).values().toByteArray()
        }
        if (armed()) return reply.status(CalibrationStatus.ARMED).toByteArray()
        val changed = changed(operation, side, reader)?.takeIf { reader.isExhausted }
        changed?.let { values = it }
        return reply
            .status(
                if (changed ==
                    null
                ) {
                    CalibrationStatus.INVALID_REQUEST
                } else {
                    CalibrationStatus.ACCEPTED
                },
            ).toByteArray()
    }

    /** The values after the change, or null when the request is not valid. */
    private fun changed(
        operation: Int,
        side: Int,
        reader: ByteReader,
    ): CalibrationValues? =
        when (operation) {
            CalibrationOperation.SET_AXIS_MAP.code -> axisMap(reader)?.let { values.copy(axes = it) }
            CalibrationOperation.SET_STILLNESS.code -> reader.positive()?.let { values.copy(stillnessLimit = it) }
            CalibrationOperation.SET_UPRIGHT.code -> reader.finite()?.let { values.copy(uprightOffset = it) }
            CalibrationOperation.CAPTURE_UPRIGHT.code -> values.copy(uprightOffset = pitch())
            CalibrationOperation.SET_MOTOR_SIGN.code ->
                sign(
                    side,
                    reader,
                )?.let { values.withMotorSign(it.first, it.second) }
            CalibrationOperation.SET_ENCODER_SIGN.code ->
                sign(
                    side,
                    reader,
                )?.let { values.withEncoderSign(it.first, it.second) }
            CalibrationOperation.SET_GEOMETRY.code ->
                geometry(reader)?.let {
                    values.copy(wheels = values.wheels.copy(geometry = it))
                }
            else -> null
        }

    private fun axisMap(reader: ByteReader): AxisMap? {
        val axes =
            List(3) {
                reader.int8()?.let { code -> SignedAxis.entries.firstOrNull { it.code == code } }
                    ?: return null
            }
        val map = AxisMap(axes[0], axes[1], axes[2])
        return map.takeIf { axes.map { it.code * it.code }.toSet().size == axes.size }
    }

    private fun sign(
        side: Int,
        reader: ByteReader,
    ): Pair<WheelSide, WheelSign>? {
        val wheel = WheelSide.entries.firstOrNull { it.code == side } ?: return null
        val code = reader.int8() ?: return null
        return WheelSign.entries.firstOrNull { it.code == code }?.let { wheel to it }
    }

    private fun geometry(reader: ByteReader): WheelGeometry? =
        WheelGeometry(
            radius = reader.positive() ?: return null,
            track = reader.positive() ?: return null,
            gearRatio = reader.positive() ?: return null,
        )

    private fun ByteWriter.values(): ByteWriter =
        int8(values.axes.x.code)
            .int8(values.axes.y.code)
            .int8(values.axes.z.code)
            .float32(values.stillnessLimit)
            .float32(values.uprightOffset)
            .int8(values.wheels.motorSign.left.code)
            .int8(values.wheels.motorSign.right.code)
            .int8(values.wheels.encoderSign.left.code)
            .int8(values.wheels.encoderSign.right.code)
            .float32(values.wheels.geometry.radius)
            .float32(values.wheels.geometry.track)
            .float32(values.wheels.geometry.gearRatio)

    private fun ByteWriter.status(status: CalibrationStatus): ByteWriter = uint8(status.code)

    private fun ByteReader.finite(): Float? = float32()?.takeIf { it.isFinite() }

    private fun ByteReader.positive(): Float? = finite()?.takeIf { it > 0.0f }
}

private fun CalibrationValues.withMotorSign(
    wheel: WheelSide,
    sign: WheelSign,
) = copy(wheels = wheels.copy(motorSign = wheels.motorSign.with(wheel, sign)))

private fun CalibrationValues.withEncoderSign(
    wheel: WheelSide,
    sign: WheelSign,
) = copy(wheels = wheels.copy(encoderSign = wheels.encoderSign.with(wheel, sign)))

private fun SidePair<WheelSign>.with(
    wheel: WheelSide,
    sign: WheelSign,
) = if (wheel == WheelSide.LEFT) copy(left = sign) else copy(right = sign)
