package io.github.embeddedpro.pendulum.tuning

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.ParameterRange
import io.github.embeddedpro.pendulum.session.ParameterDescription
import io.github.embeddedpro.pendulum.session.StrategyList
import io.github.embeddedpro.pendulum.session.TuningResult
import io.github.embeddedpro.pendulum.shell.PendulumTheme
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

private val KP = ParameterDescription(0, "kp", 1.5f, ParameterRange(0.0f, 4.0f))
private val SHOWN =
    TuningPhase.Shown(
        StrategyList(listOf("Cascaded PID", "LQR"), active = 0),
        listOf(ParameterView(KP, 1.5f)),
    )
private val REFUSED = TuningResult.Refused(Coded.Unknown(9))

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class TuningScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun show(
        phase: TuningPhase,
        armed: Boolean = false,
        message: TuningMessage? = null,
    ) {
        val handlers =
            TuningEvents(
                onLoadAgain = { events += "load" },
                onSelect = { events += "select $it" },
                onSlide = { index, value -> events += "slide $index $value" },
                onSlideEnd = { events += "end $it" },
            )
        compose.setContent { PendulumTheme { TuningScreen(TuningState(phase, armed, message), handlers) } }
    }

    @Test
    fun loadingSaysSo() {
        show(TuningPhase.Loading)

        compose.onNodeWithText("Loading the tuning…").assertExists()
    }

    @Test
    fun notUsableSaysWhereToLook() {
        show(TuningPhase.NotUsable)

        compose.onNodeWithText("Tuning is not usable on this link. See Connect.").assertExists()
    }

    @Test
    fun failedLoadShowsTheReason() {
        show(TuningPhase.Failed(REFUSED))

        compose.onNodeWithText("Loading failed: the robot refused it.").assertExists()
    }

    @Test
    fun loadAgainLoadsAgain() {
        show(TuningPhase.Failed(REFUSED))

        compose.onNodeWithText("Load again").performClick()

        assertEquals(listOf("load"), events)
    }

    @Test
    fun parameterShowsItsName() {
        show(SHOWN)

        compose.onNodeWithText("kp").assertExists()
    }

    @Test
    fun parameterValueHasThreeSignificantDigits() {
        show(SHOWN)

        compose.onNodeWithText("1.50").assertExists()
    }

    @Test
    fun parameterShowsTheRangeEnds() {
        show(SHOWN)

        compose.onNodeWithText("0.00").assertExists()
        compose.onNodeWithText("4.00").assertExists()
    }

    @Test
    fun tappingAnotherStrategySelectsIt() {
        show(SHOWN)

        compose.onNodeWithText("LQR").performClick()

        assertEquals(listOf("select 1"), events)
    }

    @Test
    fun sliderWritesOnceWhenLetGo() {
        show(SHOWN)

        compose
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress),
            ).performSemanticsAction(SemanticsActions.SetProgress) {
                it(2.0f)
            }

        assertEquals(listOf("slide 0 2.0", "end 0"), events)
    }

    @Test
    fun armedSaysToDisarmFirst() {
        show(SHOWN, armed = true)

        compose.onNodeWithText("The robot is armed. Disarm it to change the tuning.").assertExists()
    }

    @Test
    fun armedDisablesTheControls() {
        show(SHOWN, armed = true)

        compose.onNodeWithText("LQR").assertIsNotEnabled()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).assertIsNotEnabled()
    }

    @Test
    fun refusedWriteSaysTheShownValueIsTheRobots() {
        show(SHOWN, message = TuningMessage(TuningAction.WRITE, REFUSED))

        compose
            .onNodeWithText(
                "The value was not changed: the robot refused it. The value shown is the one the robot holds.",
            ).assertExists()
    }
}
