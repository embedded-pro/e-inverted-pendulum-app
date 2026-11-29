package io.github.embeddedpro.pendulum.drive

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.shell.PendulumTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

private val IDLE =
    DriveState(
        mode = Coded.Known(RobotMode.IDLE),
        control = ModeControl.ARM,
        holding = false,
        outcome = null,
        joystickEnabled = false,
        telemetry = null,
        telemetryUsable = true,
    )
private val ARMED = IDLE.copy(mode = Coded.Known(RobotMode.ARMED), control = ModeControl.DISARM, joystickEnabled = true)
private val SAMPLE = TelemetryView(2.5f, 0.4f, -0.3f, 1.2f, 25.0f, -50.0f)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class DriveScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun show(state: DriveState) {
        val handlers =
            DriveEvents(
                onArmHold = { events += "hold $it" },
                onDisarm = { events += "disarm" },
                onStick = { _, _ -> events += "stick" },
                onStickReleased = { events += "released" },
            )
        compose.setContent { PendulumTheme { DriveScreen(state, handlers) } }
    }

    @Test
    fun screenShowsTheMode() {
        show(IDLE)

        compose.onNodeWithText("Mode: idle").assertExists()
    }

    @Test
    fun pressingAndLiftingArmReportsTheHold() {
        show(IDLE)

        compose.onNodeWithContentDescription("Hold to arm").performTouchInput {
            down(center)
            up()
        }

        assertEquals(listOf("hold true", "hold false"), events)
    }

    @Test
    fun armedShowsDisarmThatSendsOnOneTap() {
        show(ARMED)

        compose.onNodeWithText("Disarm").performClick()

        assertEquals(listOf("disarm"), events)
    }

    @Test
    fun refusedOutcomeNamesTheMode() {
        show(IDLE.copy(outcome = Outcome(ModeCommand.ARM, CommandResult.Refused, Coded.Known(RobotMode.CALIBRATING))))

        compose.onNodeWithText("Arm refused: the robot was calibrating.").assertExists()
    }

    @Test
    fun noSampleShowsNoTelemetryOnTheGauge() {
        show(IDLE)

        compose.onNodeWithText("No telemetry").assertExists()
    }

    @Test
    fun noSampleShowsNoTelemetryOnTheBars() {
        show(IDLE)

        compose.onNodeWithText("Motor efforts: no telemetry").assertExists()
    }

    @Test
    fun telemetryNotUsableSaysWhy() {
        show(IDLE.copy(telemetryUsable = false))

        compose.onNodeWithText("Telemetry is not usable on this link. See Connect.").assertExists()
    }

    @Test
    fun sampleFillsTheGauge() {
        show(ARMED.copy(telemetry = SAMPLE))

        compose.onNodeWithText("Pitch 2.5°").assertExists()
    }

    @Test
    fun sampleFillsTheNumbers() {
        show(ARMED.copy(telemetry = SAMPLE))

        compose.onNodeWithText("0.4 m/s").assertExists()
    }

    @Test
    fun sampleFillsTheBars() {
        show(ARMED.copy(telemetry = SAMPLE))

        compose.onNodeWithContentDescription("Left motor 25 %").assertExists()
        compose.onNodeWithContentDescription("Right motor -50 %").assertExists()
    }

    @Test
    fun joystickIsDisabledUntilArmed() {
        show(IDLE)

        compose.onNodeWithContentDescription("Joystick, available when armed").assertExists()
    }

    @Test
    fun draggingTheJoystickDrivesAndLiftingReleases() {
        show(ARMED)

        compose.onNodeWithContentDescription("Joystick").performTouchInput {
            down(center)
            moveBy(Offset(0.0f, -width / 4.0f))
            up()
        }

        assertEquals("stick", events.first())
        assertEquals("released", events.last())
    }
}
