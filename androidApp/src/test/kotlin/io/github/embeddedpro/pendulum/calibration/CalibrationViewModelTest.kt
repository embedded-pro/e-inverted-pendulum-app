package io.github.embeddedpro.pendulum.calibration

import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.AxisMap
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
import io.github.embeddedpro.pendulum.protocol.CalibrationValues
import io.github.embeddedpro.pendulum.protocol.CodecError
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.CommandOutcome
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.protocol.ModeState
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.protocol.SidePair
import io.github.embeddedpro.pendulum.protocol.SignedAxis
import io.github.embeddedpro.pendulum.protocol.WheelGeometry
import io.github.embeddedpro.pendulum.protocol.WheelSide
import io.github.embeddedpro.pendulum.protocol.WheelSign
import io.github.embeddedpro.pendulum.protocol.WheelValues
import io.github.embeddedpro.pendulum.session.CalibrationResult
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
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val READY = LinkState.Ready("02:00:00:00:00:01", DeviceInformation("1.0", null, null, null), 247)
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
private val SWAPPED = AxisMap(SignedAxis.PLUS_Y, SignedAxis.MINUS_X, SignedAxis.PLUS_Z)

private class FakeCalibration : CalibrationPort {
    override val state = MutableStateFlow(SessionState(link = LinkState.Idle()))
    var readResult: CalibrationResult<CalibrationValues> = CalibrationResult.Done(VALUES)
    var changeResult: CalibrationResult<CalibrationValues>? = null
    var changeGate: CompletableDeferred<Unit>? = null
    val changes = mutableListOf<CalibrationChange>()
    var reads = 0
    var calibrations = 0
    var calibrateResult: CommandResult = CommandResult.Accepted
    var calibrateGate: CompletableDeferred<Unit>? = null

    override suspend fun readAll() = readResult.also { reads++ }

    override suspend fun change(change: CalibrationChange): CalibrationResult<CalibrationValues> {
        changes += change
        changeGate?.await()
        return changeResult ?: CalibrationResult.Done(VALUES)
    }

    override suspend fun calibrate(): CommandResult {
        calibrations++
        calibrateGate?.await()
        return calibrateResult
    }
}

private fun mode(mode: RobotMode) =
    ModeState(Coded.Known(mode), Coded.Known(FaultCause.NONE), null, Coded.Known(CommandOutcome.NONE_YET))

@OptIn(ExperimentalCoroutinesApi::class)
class CalibrationViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val calibration = FakeCalibration()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun ready(robotMode: RobotMode = RobotMode.IDLE) {
        calibration.state.value =
            SessionState(link = READY, mode = mode(robotMode), features = ProtocolFeature.entries.toSet())
    }

    private fun lose() {
        calibration.state.value = SessionState(link = LinkState.Reconnecting(READY.address, 1))
    }

    private fun shown(viewModel: CalibrationViewModel) = assertIs<CalibrationPhase.Shown>(viewModel.state.value.phase)

    private fun TestScope.loaded(robotMode: RobotMode = RobotMode.IDLE): CalibrationViewModel {
        val viewModel = CalibrationViewModel(calibration)
        ready(robotMode)
        runCurrent()
        return viewModel
    }

    @Test
    fun readyLinkReadsEveryValue() =
        runTest(dispatcher) {
            assertEquals(VALUES, shown(loaded()).values)
        }

    @Test
    fun noLinkReadsNothing() =
        runTest(dispatcher) {
            CalibrationViewModel(calibration)
            runCurrent()

            assertEquals(0, calibration.reads)
        }

    @Test
    fun calibrationNotUsableIsShown() =
        runTest(dispatcher) {
            val viewModel = CalibrationViewModel(calibration)

            calibration.state.value = SessionState(link = READY, features = setOf(ProtocolFeature.MODE))
            runCurrent()

            assertEquals(CalibrationPhase.NotUsable, viewModel.state.value.phase)
        }

    @Test
    fun failedReadIsShown() =
        runTest(dispatcher) {
            calibration.readResult = CalibrationResult.Failed(TransportError.TIMEOUT)

            assertEquals(
                CalibrationPhase.Failed(CalibrationResult.Failed(TransportError.TIMEOUT)),
                loaded().state.value.phase,
            )
        }

    @Test
    fun loadAgainReads() =
        runTest(dispatcher) {
            calibration.readResult = CalibrationResult.Failed(TransportError.TIMEOUT)
            val viewModel = loaded()
            calibration.readResult = CalibrationResult.Done(VALUES)

            viewModel.onLoadAgain()
            runCurrent()

            shown(viewModel)
        }

    @Test
    fun newLinkReadsAgain() =
        runTest(dispatcher) {
            loaded()
            lose()
            runCurrent()

            ready()
            runCurrent()

            assertEquals(2, calibration.reads)
        }

    @Test
    fun draftsStartFromTheRobotValues() =
        runTest(dispatcher) {
            val drafts = shown(loaded()).drafts

            assertEquals(Drafts(VALUES.axes, "0.05", "40", "160", "30"), drafts)
        }

    @Test
    fun axisMapIsSentOnApply() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)

            viewModel.onApplyAxes()
            runCurrent()

            assertEquals(listOf<CalibrationChange>(CalibrationChange.Axes(SWAPPED)), calibration.changes)
        }

    @Test
    fun axisMapThatRepeatsASensorAxisCannotBeApplied() =
        runTest(dispatcher) {
            val viewModel = loaded()

            viewModel.onAxes(AxisMap(SignedAxis.PLUS_X, SignedAxis.MINUS_X, SignedAxis.PLUS_Z))
            runCurrent()

            assertFalse(shown(viewModel).canApplyAxes)
        }

    @Test
    fun stillnessTextIsSentAsANumber() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onStillness("0.08")

            viewModel.onApplyStillness()
            runCurrent()

            assertEquals(listOf<CalibrationChange>(CalibrationChange.Stillness(0.08f)), calibration.changes)
        }

    @Test
    fun stillnessThatIsNotANumberIsNotSent() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onStillness("abc")

            viewModel.onApplyStillness()
            runCurrent()

            assertEquals(emptyList(), calibration.changes)
        }

    @Test
    fun geometryIsSentInMetres() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onGeometry(GeometryField.RADIUS, "50")

            viewModel.onApplyGeometry()
            runCurrent()

            assertEquals(
                listOf<CalibrationChange>(CalibrationChange.Geometry(WheelGeometry(0.05f, 0.16f, 30.0f))),
                calibration.changes,
            )
        }

    @Test
    fun signSwitchIsSentAtOnce() =
        runTest(dispatcher) {
            val viewModel = loaded()

            viewModel.onMotorSign(WheelSide.RIGHT, WheelSign.INVERTED)
            runCurrent()

            assertEquals(
                listOf<CalibrationChange>(CalibrationChange.MotorSign(WheelSide.RIGHT, WheelSign.INVERTED)),
                calibration.changes,
            )
        }

    @Test
    fun captureIsSent() =
        runTest(dispatcher) {
            val viewModel = loaded()

            viewModel.onCaptureUpright()
            runCurrent()

            assertEquals(listOf<CalibrationChange>(CalibrationChange.CaptureUpright), calibration.changes)
        }

    @Test
    fun acceptedChangeShowsTheValuesReadAfterIt() =
        runTest(dispatcher) {
            val after = VALUES.copy(axes = SWAPPED)
            calibration.changeResult = CalibrationResult.Done(after)
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)

            viewModel.onApplyAxes()
            runCurrent()

            assertEquals(after, shown(viewModel).values)
        }

    @Test
    fun refusedChangeIsShown() =
        runTest(dispatcher) {
            calibration.changeResult = CalibrationResult.Refused(Coded.Known(CalibrationStatus.ARMED))
            val viewModel = loaded()

            viewModel.onCaptureUpright()
            runCurrent()

            assertEquals(CalibrationResult.Refused(Coded.Known(CalibrationStatus.ARMED)), viewModel.state.value.message)
        }

    @Test
    fun refusedChangeKeepsTheDrafts() =
        runTest(dispatcher) {
            calibration.changeResult = CalibrationResult.Refused(Coded.Known(CalibrationStatus.INVALID_REQUEST))
            val viewModel = loaded()
            viewModel.onStillness("9")

            viewModel.onApplyStillness()
            runCurrent()

            assertEquals("9", shown(viewModel).drafts.stillness)
        }

    @Test
    fun acceptedChangeWithAFailedReadAsksToLoadAgain() =
        runTest(dispatcher) {
            val unread = CalibrationResult.AcceptedUnread(CalibrationResult.Failed(TransportError.TIMEOUT))
            calibration.changeResult = unread
            val viewModel = loaded()

            viewModel.onCaptureUpright()
            runCurrent()

            assertEquals(CalibrationPhase.Failed(unread), viewModel.state.value.phase)
        }

    @Test
    fun onlyOneChangeIsSentAtATime() =
        runTest(dispatcher) {
            calibration.changeGate = CompletableDeferred()
            val viewModel = loaded()
            viewModel.onCaptureUpright()
            runCurrent()

            viewModel.onMotorSign(WheelSide.LEFT, WheelSign.INVERTED)
            runCurrent()

            assertEquals(1, calibration.changes.size)
        }

    @Test
    fun changeWhileArmedIsNotSent() =
        runTest(dispatcher) {
            val viewModel = loaded(RobotMode.ARMED)

            viewModel.onCaptureUpright()
            runCurrent()

            assertEquals(emptyList(), calibration.changes)
        }

    @Test
    fun armedIsShown() =
        runTest(dispatcher) {
            assertTrue(loaded(RobotMode.ARMED).state.value.armed)
        }

    @Test
    fun acceptedAxisMapAsksForCalibrate() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)

            viewModel.onApplyAxes()
            runCurrent()

            assertTrue(viewModel.state.value.recalibrate)
        }

    @Test
    fun acceptedStillnessAsksForCalibrate() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onStillness("0.08")

            viewModel.onApplyStillness()
            runCurrent()

            assertTrue(viewModel.state.value.recalibrate)
        }

    @Test
    fun signChangeDoesNotAskForCalibrate() =
        runTest(dispatcher) {
            val viewModel = loaded()

            viewModel.onMotorSign(WheelSide.LEFT, WheelSign.INVERTED)
            runCurrent()

            assertFalse(viewModel.state.value.recalibrate)
        }

    @Test
    fun refusedAxisMapDoesNotAskForCalibrate() =
        runTest(dispatcher) {
            calibration.changeResult = CalibrationResult.Refused(Coded.Known(CalibrationStatus.ARMED))
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)

            viewModel.onApplyAxes()
            runCurrent()

            assertFalse(viewModel.state.value.recalibrate)
        }

    @Test
    fun calibrateIsSent() =
        runTest(dispatcher) {
            val viewModel = loaded()

            viewModel.onCalibrate()
            runCurrent()

            assertEquals(1, calibration.calibrations)
        }

    @Test
    fun calibrateWhileArmedIsNotSent() =
        runTest(dispatcher) {
            val viewModel = loaded(RobotMode.ARMED)

            viewModel.onCalibrate()
            runCurrent()

            assertEquals(0, calibration.calibrations)
        }

    @Test
    fun bannerClearsAfterCalibratingThenIdle() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)
            viewModel.onApplyAxes()
            runCurrent()

            ready(RobotMode.CALIBRATING)
            runCurrent()
            ready(RobotMode.IDLE)
            runCurrent()

            assertFalse(viewModel.state.value.recalibrate)
        }

    @Test
    fun bannerStaysWhileCalibrating() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)
            viewModel.onApplyAxes()
            runCurrent()

            ready(RobotMode.CALIBRATING)
            runCurrent()

            assertTrue(viewModel.state.value.recalibrate)
        }

    @Test
    fun bannerClearsWhenTheLinkEnds() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)
            viewModel.onApplyAxes()
            runCurrent()

            lose()
            runCurrent()

            assertFalse(viewModel.state.value.recalibrate)
        }

    @Test
    fun changeReplyAfterLinkLossIsIgnored() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            calibration.changeGate = gate
            calibration.changeResult = CalibrationResult.Refused(Coded.Known(CalibrationStatus.ARMED))
            val viewModel = loaded()
            viewModel.onCaptureUpright()
            runCurrent()

            lose()
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            assertNull(viewModel.state.value.message)
        }

    @Test
    fun nextChangeClearsAnEarlierMessage() =
        runTest(dispatcher) {
            calibration.changeResult = CalibrationResult.Refused(Coded.Known(CalibrationStatus.LOADING))
            val viewModel = loaded()
            viewModel.onCaptureUpright()
            runCurrent()
            calibration.changeResult = null

            viewModel.onCaptureUpright()
            runCurrent()

            assertNull(viewModel.state.value.message)
        }

    @Test
    fun acceptedChangeKeepsTheOtherDrafts() =
        runTest(dispatcher) {
            val viewModel = loaded()
            viewModel.onStillness("0.08")

            viewModel.onMotorSign(WheelSide.LEFT, WheelSign.INVERTED)
            runCurrent()

            assertEquals("0.08", shown(viewModel).drafts.stillness)
        }

    @Test
    fun rejectedChangeIsShown() =
        runTest(dispatcher) {
            val rejected = CalibrationResult.Rejected(CodecError.OUT_OF_RANGE)
            calibration.changeResult = rejected
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)

            viewModel.onApplyAxes()
            runCurrent()

            assertEquals(rejected, viewModel.state.value.message)
        }

    @Test
    fun acceptedAxisMapWithAFailedReadStillAsksForCalibrate() =
        runTest(dispatcher) {
            calibration.changeResult =
                CalibrationResult.AcceptedUnread(CalibrationResult.Failed(TransportError.TIMEOUT))
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)

            viewModel.onApplyAxes()
            runCurrent()

            assertTrue(viewModel.state.value.recalibrate)
        }

    @Test
    fun bannerStaysAfterLoadAgain() =
        runTest(dispatcher) {
            calibration.changeResult =
                CalibrationResult.AcceptedUnread(CalibrationResult.Failed(TransportError.TIMEOUT))
            val viewModel = loaded()
            viewModel.onAxes(SWAPPED)
            viewModel.onApplyAxes()
            runCurrent()

            viewModel.onLoadAgain()
            runCurrent()

            assertTrue(viewModel.state.value.recalibrate)
        }

    @Test
    fun bannerClearsWhenTheRobotWasAlreadyCalibrating() =
        runTest(dispatcher) {
            val viewModel = loaded(RobotMode.CALIBRATING)
            viewModel.onAxes(SWAPPED)
            viewModel.onApplyAxes()
            runCurrent()

            ready(RobotMode.IDLE)
            runCurrent()

            assertFalse(viewModel.state.value.recalibrate)
        }

    @Test
    fun refusedCalibrateIsShown() =
        runTest(dispatcher) {
            calibration.calibrateResult = CommandResult.Refused
            val viewModel = loaded()

            viewModel.onCalibrate()
            runCurrent()

            assertEquals(CommandResult.Refused, viewModel.state.value.calibrateResult)
        }

    @Test
    fun acceptedCalibrateShowsNoResult() =
        runTest(dispatcher) {
            val viewModel = loaded()

            viewModel.onCalibrate()
            runCurrent()

            assertNull(viewModel.state.value.calibrateResult)
        }

    @Test
    fun secondCalibrateWhileOneIsInFlightIsIgnored() =
        runTest(dispatcher) {
            calibration.calibrateGate = CompletableDeferred()
            val viewModel = loaded()
            viewModel.onCalibrate()
            runCurrent()

            viewModel.onCalibrate()
            runCurrent()

            assertEquals(1, calibration.calibrations)
        }

    @Test
    fun calibrateReplyAfterLinkLossIsIgnored() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            calibration.calibrateGate = gate
            calibration.calibrateResult = CommandResult.Refused
            val viewModel = loaded()
            viewModel.onCalibrate()
            runCurrent()

            lose()
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            assertNull(viewModel.state.value.calibrateResult)
        }

    @Test
    fun loadAgainShowsTheNewValues() =
        runTest(dispatcher) {
            calibration.readResult = CalibrationResult.Failed(TransportError.TIMEOUT)
            val viewModel = loaded()
            calibration.readResult = CalibrationResult.Done(VALUES.copy(stillnessLimit = 0.07f))

            viewModel.onLoadAgain()
            runCurrent()

            assertEquals(0.07f, shown(viewModel).values.stillnessLimit)
        }
}
