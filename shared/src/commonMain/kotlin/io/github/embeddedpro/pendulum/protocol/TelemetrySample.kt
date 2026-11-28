package io.github.embeddedpro.pendulum.protocol

/** Size of one telemetry notification, in bytes. */
internal const val TELEMETRY_SIZE = 26

/** Largest normalised motor effort in either direction. */
internal const val EFFORT_LIMIT = 1.0f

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
        fun decode(frame: ByteArray): CodecResult<TelemetrySample> {
            val reader = ByteReader(frame)
            val sample =
                TelemetrySample(
                    pitch = reader.float32() ?: return tooShort(),
                    pitchRate = reader.float32() ?: return tooShort(),
                    velocity = reader.float32() ?: return tooShort(),
                    yawRate = reader.float32() ?: return tooShort(),
                    effortLeft = reader.float32() ?: return tooShort(),
                    effortRight = reader.float32() ?: return tooShort(),
                    mode = codedOf(reader.uint8() ?: return tooShort()),
                    cause = codedOf(reader.uint8() ?: return tooShort()),
                )
            if (!reader.isExhausted) return CodecResult.Failure(CodecError.TOO_LONG)
            return CodecResult.Success(sample)
        }
    }
}
