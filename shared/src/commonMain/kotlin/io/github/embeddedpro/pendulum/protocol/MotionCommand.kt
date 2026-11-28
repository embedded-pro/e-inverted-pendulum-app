package io.github.embeddedpro.pendulum.protocol

import kotlin.math.abs

/** Setpoints written to the motion characteristic: [velocity] in m/s, [yawRate] in rad/s. */
data class MotionCommand(
    val velocity: Float,
    val yawRate: Float,
) {
    /** Wire bytes, or a failure when a setpoint is outside the robot's range or not finite. */
    fun encode(): CodecResult<ByteArray> {
        if (!velocity.isFinite() || !yawRate.isFinite()) return CodecResult.Failure(CodecError.NOT_A_NUMBER)
        if (abs(velocity) > VELOCITY_LIMIT || abs(yawRate) > YAW_RATE_LIMIT) {
            return CodecResult.Failure(CodecError.OUT_OF_RANGE)
        }
        return CodecResult.Success(ByteWriter(SIZE).float32(velocity).float32(yawRate).toByteArray())
    }

    companion object {
        /** Largest forward or reverse velocity the robot accepts, in m/s. */
        const val VELOCITY_LIMIT = 1.0f

        /** Largest yaw rate the robot accepts in either direction, in rad/s. */
        const val YAW_RATE_LIMIT = 1.6f

        private const val SIZE = 8
    }
}
