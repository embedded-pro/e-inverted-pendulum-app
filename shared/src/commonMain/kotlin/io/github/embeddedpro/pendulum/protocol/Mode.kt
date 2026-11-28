package io.github.embeddedpro.pendulum.protocol

/** Size of the mode characteristic value, in bytes. */
internal const val MODE_SIZE = 4

/** Safety supervisor mode of the robot. */
enum class RobotMode(
    override val code: Int,
) : WireCode {
    INIT(0),
    CALIBRATING(1),
    IDLE(2),
    ARMED(3),
    FAULT(4),
}

/** Cause the supervisor latched; meaningful in [RobotMode.FAULT]. */
enum class FaultCause(
    override val code: Int,
) : WireCode {
    NONE(0),
    FALL(1),
    DRIVER_FAULT(2),
    ESTIMATE_INVALID(3),
    LOOP_STALLED(4),
    SELF_TEST_FAILED(5),
    CALIBRATION_FAILED(6),
}

/** Result of the last mode command. */
enum class CommandOutcome(
    override val code: Int,
) : WireCode {
    NONE_YET(0),
    ACCEPTED(1),
    REFUSED(2),
}

/** Command written to the mode characteristic. */
enum class ModeCommand(
    override val code: Int,
) : WireCode {
    ARM(1),
    DISARM(2),
    CLEAR_FAULT(3),
    CALIBRATE(4),
    ;

    fun encode(): ByteArray = byteArrayOf(code.toByte())
}

/** Value of the mode characteristic. [lastCommand] is null before the first command. */
data class ModeState(
    val mode: Coded<RobotMode>,
    val cause: Coded<FaultCause>,
    val lastCommand: Coded<ModeCommand>?,
    val outcome: Coded<CommandOutcome>,
) {
    companion object {
        private const val NO_COMMAND = 0

        fun decode(frame: ByteArray): CodecResult<ModeState> {
            val reader = ByteReader(frame)
            val mode = reader.uint8()
            val cause = reader.uint8()
            val command = reader.uint8()
            val outcome = reader.uint8()
            if (mode == null || cause == null || command == null || outcome == null) {
                return CodecResult.Failure(CodecError.TOO_SHORT)
            }
            if (!reader.isExhausted) return CodecResult.Failure(CodecError.TOO_LONG)
            return CodecResult.Success(
                ModeState(
                    mode = codedOf(mode),
                    cause = codedOf(cause),
                    lastCommand = if (command == NO_COMMAND) null else codedOf(command),
                    outcome = codedOf(outcome),
                ),
            )
        }
    }
}
