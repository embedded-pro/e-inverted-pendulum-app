package io.github.embeddedpro.pendulum.drive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.protocol.TelemetrySample
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val ARM_HOLD_MS = 1_000L
private const val PERCENT = 100.0f
private const val DEGREES_PER_RADIAN = (180.0 / Math.PI).toFloat()

/** What the drive screen needs from the robot session. */
interface DriveSession {
    val state: StateFlow<SessionState>

    suspend fun command(command: ModeCommand): CommandResult

    fun drive(
        velocity: Float,
        yawRate: Float,
    )

    fun release()
}

enum class ModeControl {
    ARM,
    DISARM,
    NONE,
}

/** The result of the last mode command, with the robot's mode when the result came. */
data class Outcome(
    val command: ModeCommand,
    val result: CommandResult,
    val mode: Coded<RobotMode>?,
)

/** One telemetry sample in display units. */
data class TelemetryView(
    val pitchDegrees: Float,
    val velocity: Float,
    val yawRate: Float,
    val pitchRateDegrees: Float,
    val effortLeftPercent: Float,
    val effortRightPercent: Float,
)

data class DriveState(
    val mode: Coded<RobotMode>?,
    val control: ModeControl,
    val holding: Boolean,
    val outcome: Outcome?,
    val joystickEnabled: Boolean,
    val telemetry: TelemetryView?,
    val telemetryUsable: Boolean,
)

private data class Local(
    val holding: Boolean = false,
    val outcome: Outcome? = null,
)

/** Arming, driving and telemetry for the drive screen; see the drive screen design. */
class DriveViewModel(
    private val session: DriveSession,
) : ViewModel() {
    private val local = MutableStateFlow(Local())
    private var hold: Job? = null
    private var inFlight: Job? = null

    val state: StateFlow<DriveState> =
        combine(session.state, local, ::driveStateOf)
            .stateIn(viewModelScope, SharingStarted.Eagerly, driveStateOf(session.state.value, local.value))

    /** The operator pressed or let go of the arm control; arm goes out once after a 1 s hold, if still idle. */
    fun onArmHold(pressed: Boolean) {
        hold?.cancel()
        hold = null
        local.update { it.copy(holding = pressed) }
        if (!pressed) return
        hold =
            viewModelScope.launch {
                delay(ARM_HOLD_MS)
                hold = null
                local.update { it.copy(holding = false) }
                if (state.value.control == ModeControl.ARM) send(ModeCommand.ARM)
            }
    }

    /** One tap; ignored while a mode command is in flight. */
    fun onDisarm() = send(ModeCommand.DISARM)

    /** The thumb is at ([x], [y]) of the stick's reach, x to the right and y down. */
    fun onStick(
        x: Float,
        y: Float,
    ) {
        val setpoints = joystickSetpoints(x, y)
        session.drive(setpoints.velocity, setpoints.yawRate)
    }

    fun onStickReleased() = session.release()

    override fun onCleared() {
        hold?.cancel()
        session.release()
    }

    private fun send(command: ModeCommand) {
        if (inFlight?.isActive == true) return
        inFlight =
            viewModelScope.launch {
                val result = session.command(command)
                local.update {
                    it.copy(
                        outcome =
                            Outcome(
                                command,
                                result,
                                session.state.value.mode
                                    ?.mode,
                            ),
                    )
                }
            }
    }
}

private fun driveStateOf(
    session: SessionState,
    local: Local,
): DriveState {
    val mode = session.mode?.mode
    return DriveState(
        mode = mode,
        control =
            when (mode) {
                Coded.Known(RobotMode.IDLE) -> ModeControl.ARM
                Coded.Known(RobotMode.ARMED) -> ModeControl.DISARM
                else -> ModeControl.NONE
            },
        holding = local.holding,
        outcome = local.outcome,
        joystickEnabled = mode == Coded.Known(RobotMode.ARMED) && ProtocolFeature.MOTION in session.features,
        telemetry = session.telemetry?.let(::telemetryViewOf),
        telemetryUsable = ProtocolFeature.TELEMETRY in session.features,
    )
}

private fun telemetryViewOf(sample: TelemetrySample) =
    TelemetryView(
        pitchDegrees = sample.pitch * DEGREES_PER_RADIAN,
        velocity = sample.velocity,
        yawRate = sample.yawRate,
        pitchRateDegrees = sample.pitchRate * DEGREES_PER_RADIAN,
        effortLeftPercent = sample.effortLeft * PERCENT,
        effortRightPercent = sample.effortRight * PERCENT,
    )
