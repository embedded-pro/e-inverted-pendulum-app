package io.github.embeddedpro.pendulum.connect

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.shell.PendulumTheme
import io.github.embeddedpro.pendulum.shell.PermissionState
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

private const val ADDRESS = "02:00:00:00:00:01"

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class ConnectScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val tapped = mutableListOf<String>()

    private fun show(
        phase: ConnectPhase,
        permission: PermissionState = PermissionState.GRANTED,
    ) {
        val events =
            ConnectEvents(
                onScan = { tapped += "scan" },
                onRobot = { tapped += "robot $it" },
                onEnd = { tapped += "end" },
                onOpenSettings = { tapped += "settings" },
            )
        compose.setContent {
            PendulumTheme { ConnectScreen(ConnectState(permission, RadioAvailability.AVAILABLE, phase), events) }
        }
    }

    @Test
    fun scanListShowsEachRobot() {
        show(
            ConnectPhase.Scanning(
                listOf(FoundRobot(ADDRESS, "Pendulum demo", 4), FoundRobot("02:00:00:00:00:02", null, 1)),
            ),
        )

        compose.onNodeWithText("Pendulum demo").assertExists()
        compose.onNodeWithText("Unnamed robot").assertExists()
    }

    @Test
    fun robotShowsItsSignalBars() {
        show(ConnectPhase.Scanning(listOf(FoundRobot(ADDRESS, "Pendulum demo", 3))))

        compose.onNodeWithContentDescription("Signal 3 of 4 bars").assertExists()
    }

    @Test
    fun tappingARobotLinksToIt() {
        show(ConnectPhase.Scanning(listOf(FoundRobot(ADDRESS, "Pendulum demo", 4))))

        compose.onNodeWithText("Pendulum demo").performClick()

        assertEquals(listOf("robot $ADDRESS"), tapped)
    }

    @Test
    fun linkingShowsThePresentStep() {
        show(ConnectPhase.Linking(ADDRESS, LinkStep.CHECKING_VERSION))

        compose.onNodeWithText("Checking the protocol version of $ADDRESS…").assertExists()
    }

    @Test
    fun pairingShowsTheDialogHint() {
        show(ConnectPhase.Linking(ADDRESS, LinkStep.PAIRING))

        compose.onNodeWithText("The phone may ask you to pair. Allow it.").assertExists()
    }

    @Test
    fun linkDetailsShowTheRobotIdentity() {
        val identity = DeviceInformation("1.0", "2.3.1", "embedded-pro", "Pendulum")
        show(ConnectPhase.Ready(LinkDetails(ADDRESS, identity, 247, emptyList())))

        compose.onNodeWithText("2.3.1").assertExists()
        compose.onNodeWithText("247").assertExists()
    }

    @Test
    fun featureStoppedByTheMtuNamesTheMtuItNeeds() {
        val identity = DeviceInformation("1.0", null, null, null)
        val tuning = FeatureRow(ProtocolFeature.TUNING, usable = false, neededMtu = 36)
        show(ConnectPhase.Ready(LinkDetails(ADDRESS, identity, 30, listOf(tuning))))

        compose.onNodeWithText("Needs MTU 36").assertExists()
    }

    @Test
    fun versionMismatchSaysWhichSideToUpdate() {
        show(ConnectPhase.Idle(FailureMessage.OtherMajor(robot = "2.0", app = "1.0", updateApp = true), emptyList()))

        compose.onNodeWithText("The robot speaks protocol 2.0 and the app speaks 1.0. Update the app.").assertExists()
    }

    @Test
    fun deniedPermissionShowsAnExplanation() {
        show(ConnectPhase.Idle(null, emptyList()), permission = PermissionState.DENIED)

        compose
            .onNodeWithText(
                "The app needs the nearby devices permission to find the robot. Tap Scan to allow it.",
            ).assertExists()
    }

    @Test
    fun blockedPermissionOffersTheSettings() {
        show(ConnectPhase.Idle(null, emptyList()), permission = PermissionState.BLOCKED)

        compose.onNodeWithText("Open settings").performClick()

        assertEquals(listOf("settings"), tapped)
    }

    @Test
    fun scanIsDisabledWhenBluetoothIsNotAvailable() {
        val events = ConnectEvents({}, {}, {}, {})
        compose.setContent {
            PendulumTheme {
                ConnectScreen(
                    ConnectState(PermissionState.GRANTED, RadioAvailability.UNSUPPORTED, ConnectPhase.Unavailable),
                    events,
                )
            }
        }

        compose.onNodeWithText("Scan").assertIsNotEnabled()
    }
}
