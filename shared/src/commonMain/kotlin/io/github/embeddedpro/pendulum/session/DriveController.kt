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
private const val VELOCITY_STEP = MotionCommand.VELOCITY_DECAY * TICK_MS / 1_000f
private const val YAW_RATE_STEP = MotionCommand.YAW_RATE_DECAY * TICK_MS / 1_000f
private const val BACKGROUND_LINK_MS = 60_000L
private val STOP = MotionCommand(0.0f, 0.0f)

/**
 * Driving and the background rule; see the robot session design, Parts D and E. Every call runs in
 * [scope], which must run on one thread, so calls stay in order with link changes.
 */
internal class DriveController(
    private val link: RobotLink,
    private val scope: CoroutineScope,
    private val motionUsable: () -> Boolean,
) {
    private var target: MotionCommand? = null
    private var current = STOP
    private var sender: Job? = null
    private var needsRelease = false
    private var foreground = true
    private var backgroundTimer: Job? = null

    fun drive(command: MotionCommand) {
        scope.launch {
            if (!foreground || needsRelease || !motionUsable()) return@launch
            if (command.encode() is CodecResult.Failure) return@launch
            target = command
            if (sender?.isActive != true) sender = scope.launch { send() }
        }
    }

    fun release() {
        scope.launch {
            target = null
            needsRelease = false
        }
    }

    fun linkLost() {
        scope.launch { stop() }
    }

    fun onBackground() {
        scope.launch {
            if (!foreground) return@launch
            foreground = false
            stop()
            backgroundTimer =
                scope.launch {
                    delay(BACKGROUND_LINK_MS)
                    link.disconnect()
                }
        }
    }

    fun onForeground() {
        scope.launch {
            foreground = true
            backgroundTimer?.cancel()
            backgroundTimer = null
        }
    }

    /** Stops at once and sends nothing more; driving waits for a release before a new touch counts. */
    private fun stop() {
        sender?.cancel()
        sender = null
        needsRelease = needsRelease || target != null
        target = null
        current = STOP
    }

    private suspend fun send() {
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
