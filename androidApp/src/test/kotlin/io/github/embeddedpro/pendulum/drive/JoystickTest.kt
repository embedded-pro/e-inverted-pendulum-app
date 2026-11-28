package io.github.embeddedpro.pendulum.drive

import kotlin.test.Test
import kotlin.test.assertEquals

private const val TOLERANCE = 1e-4f

class JoystickTest {
    @Test
    fun centreGivesZero() {
        assertEquals(Setpoints(0.0f, 0.0f), joystickSetpoints(0.0f, 0.0f))
    }

    @Test
    fun insideTheDeadZoneGivesZero() {
        assertEquals(Setpoints(0.0f, 0.0f), joystickSetpoints(0.03f, -0.03f))
    }

    @Test
    fun fullUpIsFullForward() {
        assertEquals(1.0f, joystickSetpoints(0.0f, -1.0f).velocity, TOLERANCE)
    }

    @Test
    fun fullDownIsFullReverse() {
        assertEquals(-1.0f, joystickSetpoints(0.0f, 1.0f).velocity, TOLERANCE)
    }

    @Test
    fun fullLeftTurnsLeftAtFullRate() {
        assertEquals(1.6f, joystickSetpoints(-1.0f, 0.0f).yawRate, TOLERANCE)
    }

    @Test
    fun fullRightTurnsRightAtFullRate() {
        assertEquals(-1.6f, joystickSetpoints(1.0f, 0.0f).yawRate, TOLERANCE)
    }

    @Test
    fun halfwayBeyondTheDeadZoneIsHalfSpeed() {
        assertEquals(0.5f, joystickSetpoints(0.0f, -0.525f).velocity, TOLERANCE)
    }

    @Test
    fun positionOutsideTheCircleIsHeldAtTheEdge() {
        assertEquals(1.0f, joystickSetpoints(0.0f, -3.0f).velocity, TOLERANCE)
    }

    @Test
    fun diagonalStaysInsideTheRobotRange() {
        val setpoints = joystickSetpoints(1.0f, -1.0f)

        assertEquals(1.0f, setpoints.velocity / 0.70710677f, 1e-3f)
    }

    @Test
    fun knobIsHeldInsideTheCircle() {
        assertEquals(1.0f, clampToCircle(3.0f, 4.0f).let { kotlin.math.hypot(it.first, it.second) }, TOLERANCE)
    }
}
