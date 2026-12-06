package io.github.embeddedpro.pendulum.shell

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.embeddedpro.pendulum.link.LinkFailure
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.session.CommandResult
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

private val FELL = FaultBanner(Coded.Known(FaultCause.FALL), clearing = false, result = null)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class BannersTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    private fun show(state: BannerState) {
        val handlers = BannerEvents({ events += "clear" }, { events += "stop" }, { events += "connect" })
        compose.setContent { PendulumTheme { Banners(state, handlers) } }
    }

    @Test
    fun faultBannerNamesTheCause() {
        show(BannerState(FELL, link = null))

        compose.onNodeWithText("The robot is in fault: the robot fell.").assertExists()
    }

    @Test
    fun clearFaultSendsTheClear() {
        show(BannerState(FELL, link = null))

        compose.onNodeWithText("Clear fault").performClick()

        assertEquals(listOf("clear"), events)
    }

    @Test
    fun unknownCauseShowsItsCode() {
        show(BannerState(FELL.copy(cause = Coded.Unknown(9)), link = null))

        compose.onNodeWithText("The robot is in fault: unknown cause, code 9.").assertExists()
    }

    @Test
    fun clearFaultIsDisabledWhileClearing() {
        show(BannerState(FELL.copy(clearing = true), link = null))

        compose.onNodeWithText("Clear fault").assertIsNotEnabled()
    }

    @Test
    fun refusedClearIsShown() {
        show(BannerState(FELL.copy(result = CommandResult.Refused), link = null))

        compose.onNodeWithText("The robot refused to clear the fault.", substring = true).assertExists()
    }

    @Test
    fun reconnectingShowsTheAttempt() {
        show(BannerState(fault = null, link = LinkBanner.Reconnecting(2, balancing = true)))

        compose
            .onNodeWithText("The link was lost. Reconnecting, attempt 2. The robot keeps balancing in place.")
            .assertExists()
    }

    @Test
    fun reconnectingWithoutBalancingSaysTheRobotStaysInItsMode() {
        show(BannerState(fault = null, link = LinkBanner.Reconnecting(2, balancing = false)))

        compose
            .onNodeWithText("The link was lost. Reconnecting, attempt 2. The robot stays in its mode.")
            .assertExists()
    }

    @Test
    fun stopEndsTheReconnection() {
        show(BannerState(fault = null, link = LinkBanner.Reconnecting(2, balancing = true)))

        compose.onNodeWithText("Stop").performClick()

        assertEquals(listOf("stop"), events)
    }

    @Test
    fun endedLinkSaysWhy() {
        show(BannerState(fault = null, link = LinkBanner.Ended(LinkFailure.PairingFailed)))

        compose.onNodeWithText("The link ended: pairing did not finish. Scan and try again.").assertExists()
    }

    @Test
    fun endedLinkOpensConnect() {
        show(BannerState(fault = null, link = LinkBanner.Ended(LinkFailure.PairingFailed)))

        compose.onNodeWithText("Open Connect").performClick()

        assertEquals(listOf("connect"), events)
    }
}
