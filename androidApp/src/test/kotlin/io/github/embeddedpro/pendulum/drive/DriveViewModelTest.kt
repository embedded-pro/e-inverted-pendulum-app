package io.github.embeddedpro.pendulum.drive

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.CommandOutcome
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.ModeState
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.protocol.TelemetrySample
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val HOLD_MS = 1_000L
private val READY = LinkState.Ready("02:00:00:00:00:01", DeviceInformation("1.0", null, null, null), 247)

private class FakeDriveSession : DriveSession {
    override val state = MutableStateFlow(SessionState(link = READY))
    val commands = mutableListOf<ModeCommand>()
    val setpoints = mutableListOf<Setpoints>()
    var releases = 0
    var result: CommandResult = CommandResult.Accepted
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun command(command: ModeCommand): CommandResult {
        commands += command
        gate?.await()
        return result
    }

    override fun drive(
        velocity: Float,
        yawRate: Float,
    ) {
        setpoints += Setpoints(velocity, yawRate)
    }

    override fun release() {
        releases++
    }
}

private val SAMPLE =
    TelemetrySample(0.1f, 0.2f, 0.3f, 0.4f, 0.5f, -0.5f, Coded.Known(RobotMode.ARMED), Coded.Known(FaultCause.NONE))

private fun mode(mode: RobotMode) =
    ModeState(Coded.Known(mode), Coded.Known(FaultCause.NONE), null, Coded.Known(CommandOutcome.NONE_YET))

@OptIn(ExperimentalCoroutinesApi::class)
class DriveViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val session = FakeDriveSession()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun robotIn(
        robotMode: RobotMode,
        features: Set<ProtocolFeature> = ProtocolFeature.entries.toSet(),
    ) {
        session.state.value = SessionState(link = READY, mode = mode(robotMode), features = features)
    }

    @Test
    fun idleRobotOffersArm() =
        runTest(dispatcher) {
            robotIn(RobotMode.IDLE)
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertEquals(ModeControl.ARM, viewModel.state.value.control)
        }

    @Test
    fun armedRobotOffersDisarm() =
        runTest(dispatcher) {
            robotIn(RobotMode.ARMED)
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertEquals(ModeControl.DISARM, viewModel.state.value.control)
        }

    @Test
    fun calibratingRobotOffersNoControl() =
        runTest(dispatcher) {
            robotIn(RobotMode.CALIBRATING)
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertEquals(ModeControl.NONE, viewModel.state.value.control)
        }

    @Test
    fun holdingArmForOneSecondSendsArm() =
        runTest(dispatcher) {
            robotIn(RobotMode.IDLE)
            val viewModel = DriveViewModel(session)

            viewModel.onArmHold(true)
            advanceTimeBy(HOLD_MS + 1)

            assertEquals(listOf(ModeCommand.ARM), session.commands)
        }

    @Test
    fun releasingArmEarlySendsNothing() =
        runTest(dispatcher) {
            val viewModel = DriveViewModel(session)
            viewModel.onArmHold(true)
            advanceTimeBy(HOLD_MS - 100)

            viewModel.onArmHold(false)
            advanceTimeBy(HOLD_MS)

            assertEquals(emptyList(), session.commands)
        }

    @Test
    fun armIsSentOnlyOnceWhileHeld() =
        runTest(dispatcher) {
            robotIn(RobotMode.IDLE)
            val viewModel = DriveViewModel(session)

            viewModel.onArmHold(true)
            advanceTimeBy(5 * HOLD_MS)

            assertEquals(1, session.commands.size)
        }

    @Test
    fun holdingIsShownWhileHeld() =
        runTest(dispatcher) {
            val viewModel = DriveViewModel(session)

            viewModel.onArmHold(true)
            runCurrent()

            assertTrue(viewModel.state.value.holding)
        }

    @Test
    fun refusedArmIsShownWithTheMode() =
        runTest(dispatcher) {
            robotIn(RobotMode.IDLE)
            session.result = CommandResult.Refused
            val viewModel = DriveViewModel(session)

            viewModel.onArmHold(true)
            advanceTimeBy(HOLD_MS + 1)

            assertEquals(
                Outcome(ModeCommand.ARM, CommandResult.Refused, Coded.Known(RobotMode.IDLE)),
                viewModel.state.value.outcome,
            )
        }

    @Test
    fun failedArmIsShown() =
        runTest(dispatcher) {
            robotIn(RobotMode.IDLE)
            session.result = CommandResult.Failed(TransportError.DISCONNECTED)
            val viewModel = DriveViewModel(session)

            viewModel.onArmHold(true)
            advanceTimeBy(HOLD_MS + 1)

            assertEquals(
                CommandResult.Failed(TransportError.DISCONNECTED),
                viewModel.state.value.outcome
                    ?.result,
            )
        }

    @Test
    fun disarmIsSentOnOneTap() =
        runTest(dispatcher) {
            val viewModel = DriveViewModel(session)

            viewModel.onDisarm()
            runCurrent()

            assertEquals(listOf(ModeCommand.DISARM), session.commands)
        }

    @Test
    fun joystickIsUsableWhenArmedWithMotion() =
        runTest(dispatcher) {
            robotIn(RobotMode.ARMED)
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertTrue(viewModel.state.value.joystickEnabled)
        }

    @Test
    fun joystickIsDisabledWhenIdle() =
        runTest(dispatcher) {
            robotIn(RobotMode.IDLE)
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertFalse(viewModel.state.value.joystickEnabled)
        }

    @Test
    fun joystickIsDisabledWithoutMotion() =
        runTest(dispatcher) {
            robotIn(RobotMode.ARMED, features = setOf(ProtocolFeature.MODE))
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertFalse(viewModel.state.value.joystickEnabled)
        }

    @Test
    fun stickSendsTheMappedSetpoints() =
        runTest(dispatcher) {
            val viewModel = DriveViewModel(session)

            viewModel.onStick(0.0f, -1.0f)

            assertEquals(1.0f, session.setpoints.single().velocity, 1e-4f)
        }

    @Test
    fun liftingTheThumbReleases() =
        runTest(dispatcher) {
            val viewModel = DriveViewModel(session)

            viewModel.onStickReleased()

            assertEquals(1, session.releases)
        }

    @Test
    fun telemetryIsShownInDegrees() =
        runTest(dispatcher) {
            session.state.value =
                SessionState(
                    link = READY,
                    telemetry =
                        TelemetrySample(
                            0.1f,
                            0.2f,
                            0.3f,
                            0.4f,
                            0.5f,
                            -0.5f,
                            Coded.Known(RobotMode.ARMED),
                            Coded.Known(FaultCause.NONE),
                        ),
                )
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertEquals(5.7296f, checkNotNull(viewModel.state.value.telemetry).pitchDegrees, 1e-3f)
        }

    @Test
    fun leftEffortIsShownInPercent() =
        runTest(dispatcher) {
            session.state.value =
                SessionState(
                    link = READY,
                    telemetry =
                        TelemetrySample(
                            0.1f,
                            0.2f,
                            0.3f,
                            0.4f,
                            0.5f,
                            -0.5f,
                            Coded.Known(RobotMode.ARMED),
                            Coded.Known(FaultCause.NONE),
                        ),
                )
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertEquals(
                50.0f to -50.0f,
                checkNotNull(viewModel.state.value.telemetry).let {
                    it.effortLeftPercent to
                        it.effortRightPercent
                },
            )
        }

    @Test
    fun noSampleShowsNoTelemetry() =
        runTest(dispatcher) {
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertNull(viewModel.state.value.telemetry)
        }

    @Test
    fun rightEffortIsShownInPercent() =
        runTest(dispatcher) {
            session.state.value = SessionState(link = READY, telemetry = SAMPLE)
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertEquals(-50.0f, checkNotNull(viewModel.state.value.telemetry).effortRightPercent, 1e-3f)
        }

    @Test
    fun armIsNotSentWhenTheModeLeftIdleDuringTheHold() =
        runTest(dispatcher) {
            robotIn(RobotMode.IDLE)
            val viewModel = DriveViewModel(session)
            viewModel.onArmHold(true)
            runCurrent()

            robotIn(RobotMode.FAULT)
            advanceTimeBy(HOLD_MS + 1)

            assertEquals(emptyList(), session.commands)
        }

    @Test
    fun liftingDuringTheReadBackKeepsTheOutcome() =
        runTest(dispatcher) {
            robotIn(RobotMode.IDLE)
            session.gate = CompletableDeferred()
            val viewModel = DriveViewModel(session)
            viewModel.onArmHold(true)
            advanceTimeBy(HOLD_MS + 1)

            viewModel.onArmHold(false)
            checkNotNull(session.gate).complete(Unit)
            runCurrent()

            assertEquals(
                CommandResult.Accepted,
                viewModel.state.value.outcome
                    ?.result,
            )
        }

    @Test
    fun secondDisarmWhileOneIsInFlightIsIgnored() =
        runTest(dispatcher) {
            session.gate = CompletableDeferred()
            val viewModel = DriveViewModel(session)
            viewModel.onDisarm()
            runCurrent()

            viewModel.onDisarm()
            runCurrent()

            assertEquals(1, session.commands.size)
        }

    @Test
    fun telemetryThatIsNotUsableIsShown() =
        runTest(dispatcher) {
            robotIn(RobotMode.IDLE, features = setOf(ProtocolFeature.MODE))
            val viewModel = DriveViewModel(session)
            runCurrent()

            assertFalse(viewModel.state.value.telemetryUsable)
        }

    @Test
    fun leavingTheScreenReleasesTheSetpoints() =
        runTest(dispatcher) {
            val store = ViewModelStore()
            ViewModelProvider.create(
                store,
                viewModelFactory { initializer { DriveViewModel(session) } },
            )[DriveViewModel::class]

            store.clear()

            assertEquals(1, session.releases)
        }
}
