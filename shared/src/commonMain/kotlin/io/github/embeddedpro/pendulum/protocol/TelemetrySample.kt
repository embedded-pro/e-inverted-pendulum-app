package io.github.embeddedpro.pendulum.protocol

/**
 * One telemetry notification, captured from a single control iteration.
 * Angles in rad, rates in rad/s, [velocity] in m/s, efforts normalised to -1..1.
 * Non-finite values pass through unchanged.
 */
data class TelemetrySample(
    val pitch: Float,
    val pitchRate: Float,
    val velocity: Float,
    val yawRate: Float,
    val effortLeft: Float,
    val effortRight: Float,
    val mode: Coded<RobotMode>,
    val cause: Coded<FaultCause>,
) {
    companion object {
        private const val FLOAT_FIELDS = 6

        fun decode(frame: ByteArray): CodecResult<TelemetrySample> {
            val reader = ByteReader(frame)
            val values = List(FLOAT_FIELDS) { reader.float32() }.filterNotNull()
            val mode = reader.uint8()
            val cause = reader.uint8()
            if (values.size < FLOAT_FIELDS || mode == null || cause == null) {
                return CodecResult.Failure(CodecError.TOO_SHORT)
            }
            if (!reader.isExhausted) return CodecResult.Failure(CodecError.TOO_LONG)
            val (pitch, pitchRate, velocity, yawRate, effortLeft) = values
            return CodecResult.Success(
                TelemetrySample(
                    pitch = pitch,
                    pitchRate = pitchRate,
                    velocity = velocity,
                    yawRate = yawRate,
                    effortLeft = effortLeft,
                    effortRight = values[FLOAT_FIELDS - 1],
                    mode = codedOf(mode),
                    cause = codedOf(cause),
                ),
            )
        }
    }
}
