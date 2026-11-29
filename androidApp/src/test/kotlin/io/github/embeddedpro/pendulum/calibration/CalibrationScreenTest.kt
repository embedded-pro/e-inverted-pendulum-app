package io.github.embeddedpro.pendulum.calibration

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.embeddedpro.pendulum.protocol.AxisMap
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
import io.github.embeddedpro.pendulum.protocol.CalibrationValues
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.SidePair
import io.github.embeddedpro.pendulum.protocol.SignedAxis
import io.github.embeddedpro.pendulum.protocol.WheelGeometry
import io.github.embeddedpro.pendulum.protocol.WheelSide
import io.github.embeddedpro.pendulum.protocol.WheelSign
import io.github.embeddedpro.pendulum.protocol.WheelValues
import io.github.embeddedpro.pendulum.session.CalibrationResult
import io.github.embeddedpro.pendulum.shell.PendulumTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

private val VALUES =
    CalibrationValues(
        axes = AxisMap(SignedAxis.PLUS_X, SignedAxis.PLUS_Y, SignedAxis.PLUS_Z),
        stillnessLimit = 0.05f,
        uprightOffset = 0.01f,
        wheels =
            WheelValues(
                motorSign = SidePair(WheelSign.NORMAL, WheelSign.NORMAL),
                encoderSign = SidePair(WheelSign.NORMAL, WheelSign.NORMAL),
                geometry = WheelGeometry(radius = 0.04f, track = 0.16f, gearRatio = 30.0f),
            ),
    )
private val SHOWN = CalibrationPhase.Shown(VALUES, Drafts.of(VALUES))
private val REFUSED_ARMED = CalibrationResult.Refused(Coded.Known(CalibrationStatus.ARMED))
private val REFUSED_LOADING = CalibrationResult.Refused(Coded.Known(CalibrationStatus.LOADING))

private class RecordingActions : CalibrationActions {
    val calls = mutableListOf<String>()

    override fun onLoadAgain() {
        calls += "load"
    }

    override fun onAxes(axes: AxisMap) {
        calls += "axes $axes"
    }

    override fun onStillness(text: String) {
        calls += "stillness $text"
    }

    override fun onGeometry(
        field: GeometryField,
        text: String,
    ) {
        calls += "geometry $field $text"
    }

    override fun onApplyAxes() {
        calls += "apply axes"
    }

    override fun onApplyStillness() {
        calls += "apply stillness"
    }

    override fun onApplyGeometry() {
        calls += "apply geometry"
    }

    override fun onCaptureUpright() {
        calls += "capture"
    }

    override fun onMotorSign(
        wheel: WheelSide,
        sign: WheelSign,
    ) {
        calls += "motor $wheel $sign"
    }

    override fun onEncoderSign(
        wheel: WheelSide,
        sign: WheelSign,
    ) {
        calls += "encoder $wheel $sign"
    }

    override fun onCalibrate() {
        calls += "calibrate"
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class CalibrationScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val actions = RecordingActions()

    private fun show(state: CalibrationState) {
        compose.setContent { PendulumTheme { CalibrationScreen(state, actions) } }
    }

    private fun state(
        phase: CalibrationPhase,
        armed: Boolean = false,
        recalibrate: Boolean = false,
    ) = CalibrationState(phase, armed, message = null, recalibrate = recalibrate)

    @Test
    fun loadingSaysSo() {
        show(state(CalibrationPhase.Loading))

        compose.onNodeWithText("Reading the calibration…").assertExists()
    }

    @Test
    fun acceptedButUnreadSaysTheChangeWasMade() {
        show(state(CalibrationPhase.Failed(CalibrationResult.AcceptedUnread(REFUSED_LOADING))))

        compose
            .onNodeWithText(
                "The change was made, but the values could not be read: " +
                    "the robot is still loading its calibration, so try again.",
            ).assertExists()
    }

    @Test
    fun loadAgainReadsAgain() {
        show(state(CalibrationPhase.Failed(CalibrationResult.AcceptedUnread(REFUSED_LOADING))))

        compose.onNodeWithText("Load again").performClick()

        assertEquals(listOf("load"), actions.calls)
    }

    @Test
    fun uprightOffsetShowsInDegrees() {
        show(state(SHOWN))

        compose.onNodeWithText("Offset 0.57°").assertExists()
    }

    @Test
    fun captureTakesThePresentPitch() {
        show(state(SHOWN))

        compose.onNodeWithText("Capture").performScrollTo().performClick()

        assertEquals(listOf("capture"), actions.calls)
    }

    @Test
    fun motorSwitchSendsTheOtherSign() {
        show(state(SHOWN))

        compose.onNodeWithContentDescription("Left motor").performScrollTo().performClick()

        assertEquals(listOf("motor LEFT INVERTED"), actions.calls)
    }

    @Test
    fun axisMapThatRepeatsAnAxisCannotBeApplied() {
        val repeated = SHOWN.copy(drafts = SHOWN.drafts.copy(axes = VALUES.axes.copy(y = SignedAxis.MINUS_X)))
        show(state(repeated))

        compose.onNodeWithText("Use each sensor axis once.").assertExists()
        compose.onAllNodesWithText("Apply").onFirst().assertIsNotEnabled()
    }

    @Test
    fun recalibrateBannerSendsCalibrate() {
        show(state(SHOWN, recalibrate = true))

        compose.onNodeWithText("Calibrate").performClick()

        assertEquals(listOf("calibrate"), actions.calls)
    }

    @Test
    fun armedSaysToDisarmFirst() {
        show(state(SHOWN, armed = true))

        compose.onNodeWithText("The robot is armed. Disarm it to change the calibration.").assertExists()
    }

    @Test
    fun armedDisablesChangesAndCalibrate() {
        show(state(SHOWN, armed = true, recalibrate = true))

        compose.onNodeWithText("Capture").assertIsNotEnabled()
        compose.onNodeWithText("Calibrate").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Left motor").assertIsNotEnabled()
    }

    @Test
    fun refusalIsShown() {
        show(CalibrationState(SHOWN, armed = false, message = REFUSED_ARMED, recalibrate = false))

        compose.onNodeWithText("The change was not made: the robot is armed, so disarm it first.").assertExists()
    }
}
