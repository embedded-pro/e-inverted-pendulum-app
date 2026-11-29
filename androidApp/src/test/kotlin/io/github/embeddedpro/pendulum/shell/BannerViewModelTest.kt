package io.github.embeddedpro.pendulum.shell

import io.github.embeddedpro.pendulum.link.LinkFailure
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.CommandOutcome
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.protocol.ModeState
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val ADDRESS = "02:00:00:00:00:01"
private val READY = LinkState.Ready(ADDRESS, DeviceInformation("1.0", null, null, null), 247)

private class FakeBannerPort : BannerPort {
    override val state = MutableStateFlow(SessionState(link = LinkState.Idle()))
    var clearResult: CommandResult = CommandResult.Accepted
    var clearGate: CompletableDeferred<Unit>? = null
    var clears = 0
    var stops = 0

    override suspend fun clearFault(): CommandResult {
        clears++
        clearGate?.await()
        return clearResult
    }

    override fun stopReconnecting() {
        stops++
    }
}

private fun causeOf(raw: Int): Coded<FaultCause> =
    FaultCause.entries.firstOrNull { it.code == raw }?.let { Coded.Known(it) } ?: Coded.Unknown(raw)

private fun fault(cause: Int) =
    ModeState(Coded.Known(RobotMode.FAULT), causeOf(cause), null, Coded.Known(CommandOutcome.NONE_YET))

@OptIn(ExperimentalCoroutinesApi::class)
class BannerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val port = FakeBannerPort()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun link(state: LinkState) {
        port.state.value = port.state.value.copy(link = state)
    }

    private fun mode(mode: ModeState?) {
        port.state.value = port.state.value.copy(mode = mode)
    }

    private fun TestScope.viewModel() = BannerViewModel(port).also { runCurrent() }

    @Test
    fun noBannerWhenAllIsWell() =
        runTest(dispatcher) {
            link(READY)

            assertEquals(BannerState(null, null), viewModel().state.value)
        }

    @Test
    fun faultShowsTheLatchedCause() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            link(READY)

            mode(fault(FaultCause.FALL.code))
            runCurrent()

            assertEquals(
                Coded.Known(FaultCause.FALL),
                viewModel.state.value.fault
                    ?.cause,
            )
        }

    @Test
    fun unknownCauseKeepsItsCode() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            mode(fault(42))
            runCurrent()

            assertEquals(
                Coded.Unknown(42),
                viewModel.state.value.fault
                    ?.cause,
            )
        }

    @Test
    fun faultBannerGoesWhenTheRobotLeavesFault() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            mode(fault(FaultCause.FALL.code))
            runCurrent()

            mode(
                ModeState(
                    Coded.Known(RobotMode.IDLE),
                    Coded.Known(FaultCause.NONE),
                    null,
                    Coded.Known(CommandOutcome.NONE_YET),
                ),
            )
            runCurrent()

            assertNull(viewModel.state.value.fault)
        }

    @Test
    fun clearFaultIsSent() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            mode(fault(FaultCause.FALL.code))
            runCurrent()

            viewModel.onClearFault()
            runCurrent()

            assertEquals(1, port.clears)
        }

    @Test
    fun secondClearWhileOneIsInFlightIsIgnored() =
        runTest(dispatcher) {
            port.clearGate = CompletableDeferred()
            val viewModel = viewModel()
            mode(fault(FaultCause.FALL.code))
            runCurrent()
            viewModel.onClearFault()
            runCurrent()

            viewModel.onClearFault()
            runCurrent()

            assertEquals(1, port.clears)
        }

    @Test
    fun clearWithoutAFaultSendsNothing() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            viewModel.onClearFault()
            runCurrent()

            assertEquals(0, port.clears)
        }

    @Test
    fun refusedClearIsShown() =
        runTest(dispatcher) {
            port.clearResult = CommandResult.Refused
            val viewModel = viewModel()
            mode(fault(FaultCause.DRIVER_FAULT.code))
            runCurrent()

            viewModel.onClearFault()
            runCurrent()

            assertEquals(
                CommandResult.Refused,
                viewModel.state.value.fault
                    ?.result,
            )
        }

    @Test
    fun clearingIsShownWhileInFlight() =
        runTest(dispatcher) {
            port.clearGate = CompletableDeferred()
            val viewModel = viewModel()
            mode(fault(FaultCause.FALL.code))
            runCurrent()

            viewModel.onClearFault()
            runCurrent()

            assertEquals(
                true,
                viewModel.state.value.fault
                    ?.clearing,
            )
        }

    @Test
    fun reconnectingShowsTheAttempt() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            link(READY)
            runCurrent()

            link(LinkState.Reconnecting(ADDRESS, attempt = 2))
            runCurrent()

            assertEquals(LinkBanner.Reconnecting(2), viewModel.state.value.link)
        }

    @Test
    fun reconnectBannerStaysWhileTheLinkIsRebuilt() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            link(READY)
            runCurrent()
            link(LinkState.Reconnecting(ADDRESS, attempt = 1))
            runCurrent()

            link(LinkState.Connecting(ADDRESS))
            runCurrent()

            assertEquals(LinkBanner.Reconnecting(1), viewModel.state.value.link)
        }

    @Test
    fun linkBannerGoesWhenTheLinkIsReadyAgain() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            link(READY)
            runCurrent()
            link(LinkState.Reconnecting(ADDRESS, attempt = 1))
            runCurrent()

            link(READY)
            runCurrent()

            assertNull(viewModel.state.value.link)
        }

    @Test
    fun failedReconnectionIsShown() =
        runTest(dispatcher) {
            val failure = LinkFailure.ConnectFailed(TransportError.TIMEOUT)
            val viewModel = viewModel()
            link(READY)
            runCurrent()
            link(LinkState.Reconnecting(ADDRESS, attempt = 1))
            runCurrent()

            link(LinkState.Idle(failure))
            runCurrent()

            assertEquals(LinkBanner.Ended(failure), viewModel.state.value.link)
        }

    @Test
    fun endedBannerGoesAtTheNextScan() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            link(READY)
            runCurrent()
            link(LinkState.Idle(LinkFailure.PairingFailed))
            runCurrent()

            link(LinkState.Scanning)
            runCurrent()

            assertNull(viewModel.state.value.link)
        }

    @Test
    fun failureOfAFirstLinkShowsNoBanner() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            link(LinkState.Connecting(ADDRESS))
            runCurrent()

            link(LinkState.Idle(LinkFailure.PairingFailed))
            runCurrent()

            assertNull(viewModel.state.value.link)
        }

    @Test
    fun stoppedReconnectionShowsNoBanner() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            link(READY)
            runCurrent()
            link(LinkState.Reconnecting(ADDRESS, attempt = 1))
            runCurrent()

            link(LinkState.Idle())
            runCurrent()

            assertNull(viewModel.state.value.link)
        }

    @Test
    fun stopEndsTheReconnection() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            viewModel.onStopReconnecting()

            assertEquals(1, port.stops)
        }
}
