package io.github.embeddedpro.pendulum.connect

import io.github.embeddedpro.pendulum.link.Advertisement
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.session.SessionState
import io.github.embeddedpro.pendulum.shell.PermissionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeConnectLink : ConnectLink {
    override val session = MutableStateFlow(SessionState(link = LinkState.Idle()))
    override val scanResults = MutableStateFlow<List<Advertisement>>(emptyList())
    val actions = mutableListOf<String>()

    override fun scan() {
        actions += "scan"
    }

    override fun stopScan() {
        actions += "stop"
    }

    override fun connect(address: String) {
        actions += "connect $address"
    }

    override fun disconnect() {
        actions += "disconnect"
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModelTest {
    private val radio = MutableStateFlow(RadioAvailability.AVAILABLE)
    private val link = FakeConnectLink()
    private val scans get() = link.actions.count { it == "scan" }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(granted: Boolean = false) = ConnectViewModel(radio, granted, link)

    @Test
    fun scanWithoutPermissionAsksForIt() {
        assertEquals(ScanStep.ASK_PERMISSION, viewModel().onScan())
    }

    @Test
    fun scanWithoutPermissionDoesNotScan() {
        viewModel().onScan()

        assertEquals(0, scans)
    }

    @Test
    fun scanWithPermissionAndRadioStarts() {
        assertEquals(ScanStep.STARTED, viewModel(granted = true).onScan())
    }

    @Test
    fun scanWithPermissionAndRadioScans() {
        viewModel(granted = true).onScan()

        assertEquals(1, scans)
    }

    @Test
    fun grantedPermissionStartsTheScan() {
        val viewModel = viewModel()

        viewModel.onPermissionResult(granted = true, rationale = false)

        assertEquals(1, scans)
    }

    @Test
    fun deniedPermissionShowsAnExplanation() {
        val viewModel = viewModel()

        viewModel.onPermissionResult(granted = false, rationale = true)

        assertEquals(Notice.PERMISSION_DENIED, viewModel.state.value.notice)
    }

    @Test
    fun blockedPermissionOffersTheSettings() {
        val viewModel = viewModel()
        viewModel.onPermissionResult(granted = false, rationale = true)

        viewModel.onPermissionResult(granted = false, rationale = false)

        assertEquals(Notice.PERMISSION_BLOCKED, viewModel.state.value.notice)
    }

    @Test
    fun radioOffAsksToTurnItOn() {
        radio.value = RadioAvailability.RADIO_OFF

        assertEquals(ScanStep.ASK_RADIO, viewModel(granted = true).onScan())
    }

    @Test
    fun radioOffIsShown() {
        radio.value = RadioAvailability.RADIO_OFF

        assertEquals(Notice.RADIO_OFF, viewModel(granted = true).state.value.notice)
    }

    @Test
    fun unsupportedRadioHasNoNextStep() {
        radio.value = RadioAvailability.UNSUPPORTED

        assertEquals(ScanStep.NONE, viewModel(granted = true).onScan())
    }

    @Test
    fun unsupportedRadioDoesNotScan() {
        radio.value = RadioAvailability.UNSUPPORTED

        viewModel(granted = true).onScan()

        assertEquals(0, scans)
    }

    @Test
    fun unsupportedRadioIsShown() {
        radio.value = RadioAvailability.UNSUPPORTED

        assertEquals(Notice.UNSUPPORTED, viewModel(granted = true).state.value.notice)
    }

    @Test
    fun permissionGivenInSettingsIsUsedOnReturn() {
        val viewModel = viewModel()
        viewModel.onPermissionResult(granted = false, rationale = true)

        viewModel.onPermissionRefreshed(granted = true)

        assertEquals(PermissionState.GRANTED, viewModel.state.value.permission)
    }

    @Test
    fun grantedPermissionWithRadioOnHasNoNotice() {
        assertEquals(Notice.NONE, viewModel(granted = true).state.value.notice)
    }

    @Test
    fun stopEndsTheScan() {
        viewModel().onStop()

        assertEquals(listOf("stop"), link.actions)
    }

    @Test
    fun tappedRobotIsLinked() {
        viewModel().onRobot("02:00:00:00:00:01")

        assertEquals(listOf("connect 02:00:00:00:00:01"), link.actions)
    }

    @Test
    fun disconnectEndsTheLink() {
        viewModel().onDisconnect()

        assertEquals(listOf("disconnect"), link.actions)
    }

    @Test
    fun linkPhaseFollowsTheSession() {
        val viewModel = viewModel()

        link.session.value = SessionState(link = LinkState.Scanning)

        assertEquals(ConnectPhase.Scanning(emptyList()), viewModel.state.value.phase)
    }
}
