package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.protocol.ByteReader
import io.github.embeddedpro.pendulum.protocol.ByteWriter
import io.github.embeddedpro.pendulum.protocol.CommandOutcome
import io.github.embeddedpro.pendulum.protocol.EFFORT_LIMIT
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.protocol.MODE_SIZE
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.MotionCommand
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.protocol.TELEMETRY_SIZE
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sin

private const val CALIBRATION_MS = 2_000L
private const val FALL_MS = 5_000L
private const val COMMAND_TIMEOUT_MS = 500L
private const val LAG_MS = 300f
private const val MS_PER_S = 1_000f
private const val LEAN_PER_ACCELERATION = 0.05f
private const val SWAY = 0.01f
private const val SWAY_RATE = 3.0f
private const val EFFORT_PER_PITCH = 2.0f
private const val EFFORT_PER_VELOCITY = 0.3f
private const val EFFORT_PER_YAW_RATE = 0.2f

/** The demo's mode, motion and telemetry; see the demo transport design, Parts B and C. Not thread-safe. */
internal class DemoRobot(
    private val uprightOffset: () -> Float,
) {
    private var mode = RobotMode.IDLE
    private var cause = FaultCause.NONE
    private var lastCommand = 0
    private var outcome = CommandOutcome.NONE_YET
    private var published = modeFrame()
    private var calibratingLeftMs = 0L
    private var fullSpeedMs = 0L
    private var sinceMotionMs = 0L
    private var target = MotionCommand(0.0f, 0.0f)
    private var velocity = 0.0f
    private var yawRate = 0.0f
    private var elapsedMs = 0L

    private var armedPitch = 0.0f

    /** The present pitch; at rest it is the upright offset. */
    val pitch: Float get() = if (isArmed) armedPitch else uprightOffset()

    val isArmed: Boolean get() = mode == RobotMode.ARMED

    fun readableMode(): ByteArray = published.copyOf()

    /** Records the command and its outcome at once; the readable value follows on the next tick. */
    fun command(value: ByteArray) {
        val code = ByteReader(value).uint8() ?: return
        lastCommand = code
        val next = ModeCommand.entries.firstOrNull { it.code == code }?.let(::nextMode)
        outcome = if (next == null) CommandOutcome.REFUSED else CommandOutcome.ACCEPTED
        next?.let(::enter)
    }

    /** The new mode value when it changed since the last tick, else null. */
    fun publishMode(): ByteArray? {
        val frame = modeFrame()
        if (frame.contentEquals(published)) return null
        published = frame
        return frame.copyOf()
    }

    fun motion(value: ByteArray) {
        val reader = ByteReader(value)
        target = MotionCommand(reader.float32() ?: return, reader.float32() ?: return)
        sinceMotionMs = 0L
    }

    /** Moves the simulation on by [stepMs] and returns one telemetry frame. */
    fun advance(stepMs: Long): ByteArray {
        elapsedMs += stepMs
        if (mode == RobotMode.CALIBRATING) {
            calibratingLeftMs -= stepMs
            if (calibratingLeftMs <= 0L) mode = RobotMode.IDLE
        }
        followTarget(stepMs)
        return telemetryFrame(stepMs)
    }

    private fun nextMode(command: ModeCommand): RobotMode? =
        when {
            command == ModeCommand.ARM && mode == RobotMode.IDLE -> RobotMode.ARMED
            command == ModeCommand.DISARM && mode == RobotMode.ARMED -> RobotMode.IDLE
            command == ModeCommand.CALIBRATE && mode == RobotMode.IDLE -> RobotMode.CALIBRATING
            command == ModeCommand.CLEAR_FAULT && mode == RobotMode.FAULT -> RobotMode.IDLE
            else -> null
        }

    private fun enter(next: RobotMode) {
        mode = next
        cause = FaultCause.NONE
        if (next == RobotMode.CALIBRATING) calibratingLeftMs = CALIBRATION_MS
        stop()
    }

    private fun stop() {
        target = MotionCommand(0.0f, 0.0f)
        velocity = 0.0f
        yawRate = 0.0f
        fullSpeedMs = 0L
    }

    private fun followTarget(stepMs: Long) {
        if (!isArmed) return stop()
        sinceMotionMs += stepMs
        if (sinceMotionMs > COMMAND_TIMEOUT_MS) target = decayed(target, stepMs)
        fullSpeedMs = if (abs(target.velocity) >= MotionCommand.VELOCITY_LIMIT) fullSpeedMs + stepMs else 0L
        if (fullSpeedMs >= FALL_MS) return fall()
        velocity += (target.velocity - velocity) * stepMs / LAG_MS
        yawRate += (target.yawRate - yawRate) * stepMs / LAG_MS
    }

    private fun fall() {
        mode = RobotMode.FAULT
        cause = FaultCause.FALL
        stop()
    }

    private fun decayed(
        command: MotionCommand,
        stepMs: Long,
    ) = MotionCommand(
        velocity = command.velocity.towardsZero(MotionCommand.VELOCITY_DECAY * stepMs / MS_PER_S),
        yawRate = command.yawRate.towardsZero(MotionCommand.YAW_RATE_DECAY * stepMs / MS_PER_S),
    )

    private fun telemetryFrame(stepMs: Long): ByteArray {
        val previousPitch = pitch
        val previousVelocity = velocity
        armedPitch = if (isArmed) armedPitch(stepMs, previousVelocity) else 0.0f
        val pitchRate = (pitch - previousPitch) * MS_PER_S / stepMs
        val base = if (isArmed) pitch * EFFORT_PER_PITCH + velocity * EFFORT_PER_VELOCITY else 0.0f
        return ByteWriter(TELEMETRY_SIZE)
            .float32(pitch)
            .float32(pitchRate)
            .float32(velocity)
            .float32(yawRate)
            .float32(effort(base - yawRate * EFFORT_PER_YAW_RATE))
            .float32(effort(base + yawRate * EFFORT_PER_YAW_RATE))
            .uint8(mode.code)
            .uint8(cause.code)
            .toByteArray()
    }

    private fun armedPitch(
        stepMs: Long,
        previousVelocity: Float,
    ): Float {
        val acceleration = (velocity - previousVelocity) * MS_PER_S / stepMs
        return uprightOffset() + acceleration * LEAN_PER_ACCELERATION + SWAY * sin(SWAY_RATE * elapsedMs / MS_PER_S)
    }

    private fun modeFrame(): ByteArray =
        ByteWriter(MODE_SIZE)
            .uint8(mode.code)
            .uint8(cause.code)
            .uint8(lastCommand)
            .uint8(outcome.code)
            .toByteArray()

    private fun effort(value: Float): Float = value.coerceIn(-EFFORT_LIMIT, EFFORT_LIMIT)

    private fun Float.towardsZero(step: Float): Float = if (abs(this) <= step) 0.0f else this - sign * step
}
