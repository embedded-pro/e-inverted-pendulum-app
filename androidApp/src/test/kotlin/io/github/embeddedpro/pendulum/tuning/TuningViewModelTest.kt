package io.github.embeddedpro.pendulum.tuning

import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.CommandOutcome
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.protocol.ModeState
import io.github.embeddedpro.pendulum.protocol.ParameterRange
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.protocol.TuningStatus
import io.github.embeddedpro.pendulum.session.ParameterDescription
import io.github.embeddedpro.pendulum.session.SessionState
import io.github.embeddedpro.pendulum.session.StrategyList
import io.github.embeddedpro.pendulum.session.TuningResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val READY = LinkState.Ready("02:00:00:00:00:01", DeviceInformation("1.0", null, null, null), 247)
private val PITCH_KP = ParameterDescription(0, "Pitch Kp", 20.0f, ParameterRange(0.0f, 50.0f))
private val PITCH_KD = ParameterDescription(1, "Pitch Kd", 1.5f, ParameterRange(0.0f, 10.0f))
private val STRATEGIES = StrategyList(listOf("Cascaded PID", "LQR"), active = 0)

private class FakeTuning : TuningPort {
    override val state = MutableStateFlow(SessionState(link = LinkState.Idle()))
    var strategies: TuningResult<StrategyList> = TuningResult.Done(STRATEGIES)
    var parameters: TuningResult<List<ParameterDescription>> = TuningResult.Done(listOf(PITCH_KP, PITCH_KD))
    var selectResult: TuningResult<Unit> = TuningResult.Done(Unit)
    var writeResult: TuningResult<Float>? = null
    var writeGate: CompletableDeferred<Unit>? = null
    var selectGate: CompletableDeferred<Unit>? = null
    val calls = mutableListOf<String>()

    override suspend fun strategies() = strategies.also { calls += "strategies" }

    override suspend fun parameters() = parameters.also { calls += "parameters" }

    override suspend fun select(strategy: Int): TuningResult<Unit> {
        calls += "select $strategy"
        selectGate?.await()
        return selectResult
    }

    override suspend fun write(
        parameter: ParameterDescription,
        value: Float,
    ): TuningResult<Float> {
        calls += "write ${parameter.index} $value"
        writeGate?.await()
        return writeResult ?: TuningResult.Done(value)
    }
}

private fun mode(mode: RobotMode) =
    ModeState(Coded.Known(mode), Coded.Known(FaultCause.NONE), null, Coded.Known(CommandOutcome.NONE_YET))

@OptIn(ExperimentalCoroutinesApi::class)
class TuningViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val tuning = FakeTuning()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun ready(robotMode: RobotMode = RobotMode.IDLE) {
        tuning.state.value =
            SessionState(link = READY, mode = mode(robotMode), features = ProtocolFeature.entries.toSet())
    }

    private fun shown(viewModel: TuningViewModel) = assertIs<TuningPhase.Shown>(viewModel.state.value.phase)

    @Test
    fun readyLinkLoadsStrategiesAndParameters() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)

            ready()
            runCurrent()

            assertEquals(listOf("Pitch Kp", "Pitch Kd"), shown(viewModel).parameters.map { it.description.name })
        }

    @Test
    fun loadingShowsTheStrategies() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)

            ready()
            runCurrent()

            assertEquals(STRATEGIES, shown(viewModel).strategies)
        }

    @Test
    fun noLinkLoadsNothing() =
        runTest(dispatcher) {
            TuningViewModel(tuning)
            runCurrent()

            assertEquals(emptyList(), tuning.calls)
        }

    @Test
    fun tuningNotUsableIsShown() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)

            tuning.state.value = SessionState(link = READY, features = setOf(ProtocolFeature.MODE))
            runCurrent()

            assertEquals(TuningPhase.NotUsable, viewModel.state.value.phase)
        }

    @Test
    fun failedLoadIsShown() =
        runTest(dispatcher) {
            tuning.strategies = TuningResult.Failed(TransportError.TIMEOUT)
            val viewModel = TuningViewModel(tuning)

            ready()
            runCurrent()

            assertEquals(TuningPhase.Failed(TuningResult.Failed(TransportError.TIMEOUT)), viewModel.state.value.phase)
        }

    @Test
    fun failedLoadIsNotRetriedByItself() =
        runTest(dispatcher) {
            tuning.strategies = TuningResult.Failed(TransportError.TIMEOUT)
            TuningViewModel(tuning)
            ready()
            runCurrent()

            ready(RobotMode.ARMED)
            runCurrent()

            assertEquals(listOf("strategies"), tuning.calls)
        }

    @Test
    fun loadAgainLoads() =
        runTest(dispatcher) {
            tuning.strategies = TuningResult.Failed(TransportError.TIMEOUT)
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            tuning.strategies = TuningResult.Done(STRATEGIES)

            viewModel.onLoadAgain()
            runCurrent()

            shown(viewModel)
        }

    @Test
    fun newLinkLoadsAgain() =
        runTest(dispatcher) {
            TuningViewModel(tuning)
            ready()
            runCurrent()
            tuning.state.value = SessionState(link = LinkState.Reconnecting(READY.address, 1))
            runCurrent()

            ready()
            runCurrent()

            assertEquals(2, tuning.calls.count { it == "strategies" })
        }

    @Test
    fun acceptedSelectLoadsAgain() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()

            viewModel.onSelect(1)
            runCurrent()

            assertEquals(listOf("strategies", "parameters", "select 1", "strategies", "parameters"), tuning.calls)
        }

    @Test
    fun refusedSelectIsShown() =
        runTest(dispatcher) {
            tuning.selectResult = TuningResult.Refused(Coded.Known(TuningStatus.REFUSED))
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()

            viewModel.onSelect(1)
            runCurrent()

            assertEquals(
                TuningMessage(TuningAction.SELECT, TuningResult.Refused(Coded.Known(TuningStatus.REFUSED))),
                viewModel.state.value.message,
            )
        }

    @Test
    fun selectWhileArmedSendsNothing() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)
            ready(RobotMode.ARMED)
            runCurrent()

            viewModel.onSelect(1)
            runCurrent()

            assertEquals(listOf("strategies", "parameters"), tuning.calls)
        }

    @Test
    fun controlsAreDisabledWhileArmed() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)

            ready(RobotMode.ARMED)
            runCurrent()

            assertTrue(viewModel.state.value.armed)
        }

    @Test
    fun slidingShowsTheValue() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()

            viewModel.onSlide(0, 25.0f)
            runCurrent()

            assertEquals(25.0f, shown(viewModel).parameters[0].shown)
        }

    @Test
    fun slidingDoesNotWrite() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()

            viewModel.onSlide(0, 25.0f)
            runCurrent()

            assertEquals(listOf("strategies", "parameters"), tuning.calls)
        }

    @Test
    fun releasingTheSliderWritesOnce() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 25.0f)
            viewModel.onSlide(0, 30.0f)

            viewModel.onSlideEnd(0)
            runCurrent()

            assertEquals(listOf("write 0 30.0"), tuning.calls.filter { it.startsWith("write") })
        }

    @Test
    fun acceptedWriteShowsTheRobotValue() =
        runTest(dispatcher) {
            tuning.writeResult = TuningResult.Done(29.5f)
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 30.0f)

            viewModel.onSlideEnd(0)
            runCurrent()

            assertEquals(29.5f, shown(viewModel).parameters[0].shown)
        }

    @Test
    fun refusedWriteShowsTheHeldValue() =
        runTest(dispatcher) {
            tuning.writeResult = TuningResult.Refused(Coded.Known(TuningStatus.REFUSED), storedValue = 20.0f)
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 30.0f)

            viewModel.onSlideEnd(0)
            runCurrent()

            assertEquals(20.0f, shown(viewModel).parameters[0].shown)
        }

    @Test
    fun failedWriteReturnsToTheLastKnownValue() =
        runTest(dispatcher) {
            tuning.writeResult = TuningResult.Failed(TransportError.TIMEOUT)
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 30.0f)

            viewModel.onSlideEnd(0)
            runCurrent()

            assertEquals(20.0f, shown(viewModel).parameters[0].shown)
        }

    @Test
    fun failedWriteIsShown() =
        runTest(dispatcher) {
            tuning.writeResult = TuningResult.Failed(TransportError.TIMEOUT)
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 30.0f)

            viewModel.onSlideEnd(0)
            runCurrent()

            assertEquals(
                TuningMessage(TuningAction.WRITE, TuningResult.Failed(TransportError.TIMEOUT)),
                viewModel.state.value.message,
            )
        }

    @Test
    fun parameterIsDisabledWhileItsWriteIsPending() =
        runTest(dispatcher) {
            tuning.writeGate = CompletableDeferred()
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 30.0f)

            viewModel.onSlideEnd(0)
            runCurrent()

            assertTrue(shown(viewModel).parameters[0].writing)
        }

    @Test
    fun slideWhileArmedChangesNothing() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)
            ready(RobotMode.ARMED)
            runCurrent()

            viewModel.onSlide(0, 30.0f)
            runCurrent()

            assertEquals(20.0f, shown(viewModel).parameters[0].shown)
        }

    @Test
    fun noMessageBeforeAnyChange() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()

            assertNull(viewModel.state.value.message)
        }

    @Test
    fun refusedSelectKeepsThePreviousStrategy() =
        runTest(dispatcher) {
            tuning.selectResult = TuningResult.Refused(Coded.Known(TuningStatus.REFUSED))
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()

            viewModel.onSelect(1)
            runCurrent()

            assertEquals(0, shown(viewModel).strategies.active)
        }

    @Test
    fun refusedSelectEndsTheSelection() =
        runTest(dispatcher) {
            tuning.selectResult = TuningResult.Refused(Coded.Known(TuningStatus.REFUSED))
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()

            viewModel.onSelect(1)
            runCurrent()

            assertFalse(shown(viewModel).selecting)
        }

    @Test
    fun releaseWhileSelectingWritesNothing() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            tuning.selectGate = gate
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSelect(1)
            runCurrent()

            viewModel.onSlide(0, 30.0f)
            viewModel.onSlideEnd(0)
            runCurrent()

            assertEquals(emptyList(), tuning.calls.filter { it.startsWith("write") })
        }

    @Test
    fun releaseWhileArmedReturnsToTheRobotValue() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 30.0f)
            ready(RobotMode.ARMED)
            runCurrent()

            viewModel.onSlideEnd(0)
            runCurrent()

            assertEquals(20.0f, shown(viewModel).parameters[0].shown)
        }

    @Test
    fun refusedWriteWithoutAHeldValueShowsTheLastKnownValue() =
        runTest(dispatcher) {
            tuning.writeResult = TuningResult.Refused(Coded.Known(TuningStatus.INVALID_REQUEST))
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 30.0f)

            viewModel.onSlideEnd(0)
            runCurrent()

            assertEquals(20.0f, shown(viewModel).parameters[0].shown)
        }

    @Test
    fun writeReplyAfterANewLinkIsIgnored() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            tuning.writeGate = gate
            tuning.writeResult = TuningResult.Done(45.0f)
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 45.0f)
            viewModel.onSlideEnd(0)
            runCurrent()
            tuning.state.value = SessionState(link = LinkState.Reconnecting(READY.address, 1))
            runCurrent()
            ready()
            runCurrent()

            gate.complete(Unit)
            runCurrent()

            assertEquals(20.0f, shown(viewModel).parameters[0].shown)
        }

    @Test
    fun linkLossDuringAWriteLeavesNoMessage() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            tuning.writeGate = gate
            tuning.writeResult = TuningResult.Failed(TransportError.DISCONNECTED)
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlide(0, 30.0f)
            viewModel.onSlideEnd(0)
            runCurrent()

            tuning.state.value = SessionState(link = LinkState.Reconnecting(READY.address, 1))
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            assertNull(viewModel.state.value.message)
        }

    @Test
    fun selectReplyAfterLinkLossIsIgnored() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            tuning.selectGate = gate
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSelect(1)
            runCurrent()

            tuning.state.value = SessionState(link = LinkState.Reconnecting(READY.address, 1))
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            assertEquals(TuningPhase.NotUsable, viewModel.state.value.phase)
        }

    @Test
    fun acceptedWriteClearsAnEarlierMessage() =
        runTest(dispatcher) {
            tuning.writeResult = TuningResult.Failed(TransportError.TIMEOUT)
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()
            viewModel.onSlideEnd(0)
            runCurrent()
            tuning.writeResult = null

            viewModel.onSlideEnd(0)
            runCurrent()

            assertNull(viewModel.state.value.message)
        }

    @Test
    fun loadAgainOutsideAFailureDoesNothing() =
        runTest(dispatcher) {
            val viewModel = TuningViewModel(tuning)
            ready()
            runCurrent()

            viewModel.onLoadAgain()
            runCurrent()

            assertEquals(1, tuning.calls.count { it == "strategies" })
        }
}
