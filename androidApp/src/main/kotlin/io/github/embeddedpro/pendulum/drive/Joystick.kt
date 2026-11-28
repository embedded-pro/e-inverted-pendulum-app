package io.github.embeddedpro.pendulum.drive

import io.github.embeddedpro.pendulum.protocol.MotionCommand
import kotlin.math.hypot

private const val DEAD_ZONE = 0.05f

/** Forward velocity in m/s and yaw rate in rad/s; positive yaw rate turns left. */
data class Setpoints(
    val velocity: Float,
    val yawRate: Float,
)

/** The point ([x], [y]) moved onto the unit circle when it lies outside it. */
fun clampToCircle(
    x: Float,
    y: Float,
): Pair<Float, Float> {
    val reach = hypot(x, y)
    return if (reach <= 1.0f) x to y else x / reach to y / reach
}

/**
 * Setpoints for a stick at ([x], [y]) of its reach, x to the right and y down; see the drive screen
 * design, Part B. Linear beyond a dead zone of 5 % of the reach.
 */
fun joystickSetpoints(
    x: Float,
    y: Float,
): Setpoints {
    val (cx, cy) = clampToCircle(x, y)
    val reach = hypot(cx, cy)
    if (reach < DEAD_ZONE) return Setpoints(0.0f, 0.0f)
    val scale = (reach - DEAD_ZONE) / (1.0f - DEAD_ZONE) / reach
    return Setpoints(
        velocity = -cy * scale * MotionCommand.VELOCITY_LIMIT,
        yawRate = -cx * scale * MotionCommand.YAW_RATE_LIMIT,
    )
}
