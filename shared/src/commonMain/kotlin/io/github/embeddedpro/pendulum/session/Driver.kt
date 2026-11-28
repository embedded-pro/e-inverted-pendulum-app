package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.RobotLink
import io.github.embeddedpro.pendulum.protocol.CodecResult
import io.github.embeddedpro.pendulum.protocol.MotionCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private const val TICK_MS = 50L
private const val VELOCITY_STEP = 0.5f * TICK_MS / 1_000f
private const val YAW_RATE_STEP = 1.6f * TICK_MS / 1_000f
private val STOP = MotionCommand(0.0f, 0.0f)

/** Sends setpoints every tick while driving, and ramps them to zero after release. Runs in [scope]. */
internal class Driver(
    private val link: RobotLink,
    private val scope: CoroutineScope,
) {
    private var target: MotionCommand? = null
    private var current = STOP
    private var job: Job? = null

    /** Drives towards [command] from the next tick; ignored when [command] is outside the robot's range. */
    fun drive(command: MotionCommand) {
        if (command.encode() is CodecResult.Failure) return
        target = command
        if (job?.isActive != true) job = scope.launch { run() }
    }

    /** Ramps the setpoints to zero at the robot's decay rate, sends zero, then stops. */
    fun release() {
        target = null
    }

    /** Stops at once and sends nothing more. */
    fun stop() {
        job?.cancel()
        job = null
        target = null
        current = STOP
    }

    private suspend fun run() {
        while (true) {
            val goal = target
            current = goal ?: rampedTowardsZero(current)
            current.encode().valueOrNull()?.let(link::sendMotion)
            if (goal == null && current == STOP) break
            delay(TICK_MS)
        }
    }

    private fun rampedTowardsZero(command: MotionCommand) =
        MotionCommand(
            velocity = command.velocity.towardsZero(VELOCITY_STEP),
            yawRate = command.yawRate.towardsZero(YAW_RATE_STEP),
        )

    private fun Float.towardsZero(step: Float): Float = if (abs(this) <= step) 0.0f else this - sign * step
}
