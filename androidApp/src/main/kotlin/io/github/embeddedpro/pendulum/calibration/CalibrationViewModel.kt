package io.github.embeddedpro.pendulum.calibration

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.protocol.AxisMap
import io.github.embeddedpro.pendulum.protocol.CalibrationValues
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.protocol.WheelSide
import io.github.embeddedpro.pendulum.protocol.WheelSign
import io.github.embeddedpro.pendulum.session.CalibrationResult
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the calibration screen needs from the robot session. */
interface CalibrationPort {
    val state: StateFlow<SessionState>

    suspend fun readAll(): CalibrationResult<CalibrationValues>

    suspend fun change(change: CalibrationChange): CalibrationResult<CalibrationValues>

    /** Sends the calibrate mode command. */
    suspend fun calibrate(): CommandResult
}

/** The operator's actions on the calibration screen. */
interface CalibrationActions {
    fun onLoadAgain()

    fun onAxes(axes: AxisMap)

    fun onStillness(text: String)

    fun onGeometry(
        field: GeometryField,
        text: String,
    )

    fun onApplyAxes()

    fun onApplyStillness()

    fun onApplyGeometry()

    fun onCaptureUpright()

    fun onMotorSign(
        wheel: WheelSide,
        sign: WheelSign,
    )

    fun onEncoderSign(
        wheel: WheelSide,
        sign: WheelSign,
    )

    fun onCalibrate()
}

private data class Local(
    val phase: CalibrationPhase = CalibrationPhase.NotUsable,
    val message: CalibrationResult.NotDone? = null,
    val recalibrate: Boolean = false,
    val sawCalibrating: Boolean = false,
    val calibrateResult: CommandResult? = null,
)

/**
 * Reading and changing the robot's calibration; see the calibration screen design. Every read and
 * change runs in the work of one load; a new load or the loss of calibration cancels it.
 */
class CalibrationViewModel(
    private val calibration: CalibrationPort,
) : ViewModel(),
    CalibrationActions {
    private val local = MutableStateFlow(Local())
    private var work = Job(viewModelScope.coroutineContext[Job])
    private var calibrating: Job? = null

    val state: StateFlow<CalibrationState> =
        combine(calibration.state, local) { session, current -> stateOf(session, current) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, stateOf(calibration.state.value, local.value))

    init {
        viewModelScope.launch {
            calibration.state.map(::canCalibrate).distinctUntilChanged().collect { usable ->
                if (usable) loadAll() else reset(Local())
            }
        }
        viewModelScope.launch {
            calibration.state
                .map { it.mode?.mode }
                .distinctUntilChanged()
                .collect(::followMode)
        }
    }

    override fun onLoadAgain() {
        if (local.value.phase is CalibrationPhase.Failed) loadAll()
    }

    override fun onAxes(axes: AxisMap) = editDrafts { it.copy(axes = axes) }

    override fun onStillness(text: String) = editDrafts { it.copy(stillness = text) }

    override fun onGeometry(
        field: GeometryField,
        text: String,
    ) = editDrafts { it.with(field, text) }

    override fun onApplyAxes() {
        val drafts = shownPhase()?.drafts ?: return
        if (drafts.canApplyAxes) send(CalibrationChange.Axes(drafts.axes))
    }

    override fun onApplyStillness() {
        shownPhase()?.drafts?.stillnessValue?.let { send(CalibrationChange.Stillness(it)) }
    }

    override fun onApplyGeometry() {
        shownPhase()?.drafts?.geometryValue?.let { send(CalibrationChange.Geometry(it)) }
    }

    override fun onCaptureUpright() = send(CalibrationChange.CaptureUpright)

    override fun onMotorSign(
        wheel: WheelSide,
        sign: WheelSign,
    ) = send(CalibrationChange.MotorSign(wheel, sign))

    override fun onEncoderSign(
        wheel: WheelSide,
        sign: WheelSign,
    ) = send(CalibrationChange.EncoderSign(wheel, sign))

    /** Sends calibrate; ignored while armed or while one is in flight. */
    override fun onCalibrate() {
        if (state.value.armed || calibrating?.isActive == true) return
        local.update { it.copy(calibrateResult = null) }
        calibrating =
            viewModelScope.launch(work) {
                val result = calibration.calibrate()
                if (result != CommandResult.Accepted) local.update { it.copy(calibrateResult = result) }
            }
    }

    private fun send(change: CalibrationChange) {
        val shown = shownPhase() ?: return
        if (state.value.armed || shown.changing) return
        local.update { it.copy(phase = shown.copy(changing = true), message = null) }
        viewModelScope.launch(work) { endChange(change, calibration.change(change)) }
    }

    private fun endChange(
        change: CalibrationChange,
        result: CalibrationResult<CalibrationValues>,
    ) {
        val accepted = result is CalibrationResult.Done || result is CalibrationResult.AcceptedUnread
        val clearsBias = change is CalibrationChange.Axes || change is CalibrationChange.Stillness
        if (accepted && clearsBias) {
            local.update { it.copy(recalibrate = true, sawCalibrating = isCalibrating(calibration.state.value)) }
        }
        when (result) {
            is CalibrationResult.Done -> shown(change, result.value)
            is CalibrationResult.AcceptedUnread -> setPhase(CalibrationPhase.Failed(result))
            is CalibrationResult.NotDone -> refused(result)
        }
    }

    private fun shown(
        change: CalibrationChange,
        values: CalibrationValues,
    ) = local.update { current ->
        val shown = current.phase as? CalibrationPhase.Shown ?: return@update current
        current.copy(phase = CalibrationPhase.Shown(values, shown.drafts.after(change, values)))
    }

    /** The robot did not take the change: keep what the operator typed, and show why. */
    private fun refused(result: CalibrationResult.NotDone) =
        local.update { current ->
            val shown = current.phase as? CalibrationPhase.Shown ?: return@update current
            current.copy(phase = shown.copy(changing = false), message = result)
        }

    private fun followMode(mode: Coded<RobotMode>?) =
        local.update { current ->
            val calibratingNow = mode == Coded.Known(RobotMode.CALIBRATING)
            val doneCalibrating = mode == Coded.Known(RobotMode.IDLE) && current.sawCalibrating
            when {
                !current.recalibrate -> current
                calibratingNow -> current.copy(sawCalibrating = true)
                doneCalibrating -> current.copy(recalibrate = false, sawCalibrating = false)
                else -> current
            }
        }

    private fun loadAll() {
        reset(local.value.copy(phase = CalibrationPhase.Loading, message = null))
        viewModelScope.launch(work) {
            val phase =
                when (val result = calibration.readAll()) {
                    is CalibrationResult.Done -> CalibrationPhase.Shown(result.value, Drafts.of(result.value))
                    is CalibrationResult.NotDone -> CalibrationPhase.Failed(result)
                }
            setPhase(phase)
        }
    }

    /** Cancels every read and change of the last load, then shows [next]. */
    private fun reset(next: Local) {
        work.cancel()
        work = Job(viewModelScope.coroutineContext[Job])
        local.value = next
    }

    private fun setPhase(phase: CalibrationPhase) = local.update { it.copy(phase = phase) }

    private fun shownPhase(): CalibrationPhase.Shown? = local.value.phase as? CalibrationPhase.Shown

    private fun editDrafts(change: (Drafts) -> Drafts) =
        local.update { current ->
            val shown = current.phase as? CalibrationPhase.Shown ?: return@update current
            if (shown.changing) current else current.copy(phase = shown.copy(drafts = change(shown.drafts)))
        }
}

private fun stateOf(
    session: SessionState,
    local: Local,
) = CalibrationState(
    phase = local.phase,
    armed = session.mode?.mode == Coded.Known(RobotMode.ARMED),
    message = local.message,
    recalibrate = local.recalibrate,
    calibrateResult = local.calibrateResult,
)

private fun isCalibrating(session: SessionState): Boolean = session.mode?.mode == Coded.Known(RobotMode.CALIBRATING)

private fun canCalibrate(session: SessionState): Boolean =
    session.link is LinkState.Ready && ProtocolFeature.CALIBRATION in session.features
