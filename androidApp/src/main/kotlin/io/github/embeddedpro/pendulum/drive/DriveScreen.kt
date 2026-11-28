package io.github.embeddedpro.pendulum.drive

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.embeddedpro.pendulum.R
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.session.CommandResult
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val ARM_HOLD_MS = 1_000
private const val GAUGE_LIMIT_DEGREES = 30.0f
private const val GAUGE_SWEEP_DEGREES = 120.0f
private const val HALF = 0.5f

/** The operator's actions on the drive screen. */
data class DriveEvents(
    val onArmHold: (Boolean) -> Unit,
    val onDisarm: () -> Unit,
    val onStick: (Float, Float) -> Unit,
    val onStickReleased: () -> Unit,
)

@Composable
fun DriveScreen(
    state: DriveState,
    events: DriveEvents,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(
                    rememberScrollState(),
                ).padding(dimensionResource(R.dimen.gutter)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.mode_label, stringResource(modeText(state.mode))),
            style = MaterialTheme.typography.titleMedium,
        )
        PitchGauge(state.telemetry?.pitchDegrees)
        TelemetryNumbers(state)
        EffortBars(state.telemetry)
        ModeControlView(state, events)
        state.outcome?.let { Text(outcomeText(it)) }
        Joystick(state.joystickEnabled, events)
    }
}

@Composable
private fun ModeControlView(
    state: DriveState,
    events: DriveEvents,
) {
    when (state.control) {
        ModeControl.ARM -> ArmControl(state.holding, events.onArmHold)
        ModeControl.DISARM -> Button(onClick = events.onDisarm) { Text(stringResource(R.string.disarm)) }
        ModeControl.NONE -> Unit
    }
}

@Composable
private fun ArmControl(
    holding: Boolean,
    onArmHold: (Boolean) -> Unit,
) {
    val progress by animateFloatAsState(
        if (holding) 1.0f else 0.0f,
        tween(if (holding) ARM_HOLD_MS else 0),
        label = "arm",
    )
    val description = stringResource(R.string.arm_hold)
    Box(
        modifier =
            Modifier
                .size(dimensionResource(R.dimen.arm_size))
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        onArmHold(true)
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                        onArmHold(false)
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxSize())
        Text(stringResource(R.string.arm_hold))
    }
}

@Composable
private fun PitchGauge(pitchDegrees: Float?) {
    val description =
        pitchDegrees?.let { stringResource(R.string.pitch_degrees, it) } ?: stringResource(R.string.no_telemetry)
    val dial = MaterialTheme.colorScheme.surfaceVariant
    val needle = MaterialTheme.colorScheme.primary
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(dimensionResource(R.dimen.gauge_size)).semantics { contentDescription = description }) {
            val stroke = size.minDimension * 0.06f
            val arcSize = Size(size.minDimension - stroke, size.minDimension - stroke)
            val topLeft = Offset(stroke * HALF, stroke * HALF)
            drawArc(
                dial,
                -90.0f - GAUGE_SWEEP_DEGREES * HALF,
                GAUGE_SWEEP_DEGREES,
                false,
                topLeft,
                arcSize,
                style = Stroke(stroke),
            )
            pitchDegrees?.let {
                val clamped = it.coerceIn(-GAUGE_LIMIT_DEGREES, GAUGE_LIMIT_DEGREES)
                val angle =
                    (-90.0f + clamped / GAUGE_LIMIT_DEGREES * GAUGE_SWEEP_DEGREES * HALF) * PI.toFloat() / 180.0f
                val radius = size.minDimension * HALF - stroke
                drawLine(
                    needle,
                    center,
                    center + Offset(cos(angle) * radius, sin(angle) * radius),
                    strokeWidth =
                        stroke * HALF,
                )
            }
        }
        Text(description)
    }
}

@Composable
private fun TelemetryNumbers(state: DriveState) {
    val telemetry = state.telemetry
    if (telemetry == null) {
        Text(stringResource(if (state.telemetryUsable) R.string.no_telemetry else R.string.telemetry_not_usable))
        return
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        Text(stringResource(R.string.velocity_value, telemetry.velocity))
        Text(stringResource(R.string.yaw_rate_value, telemetry.yawRate))
        Text(stringResource(R.string.pitch_rate_value, telemetry.pitchRateDegrees))
    }
}

@Composable
private fun EffortBars(telemetry: TelemetryView?) {
    telemetry ?: return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap)),
    ) {
        EffortBar(stringResource(R.string.effort_left, telemetry.effortLeftPercent), telemetry.effortLeftPercent)
        EffortBar(stringResource(R.string.effort_right, telemetry.effortRightPercent), telemetry.effortRightPercent)
    }
}

@Composable
private fun EffortBar(
    label: String,
    percent: Float,
) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val fill = MaterialTheme.colorScheme.primary
    Text(label)
    Canvas(
        Modifier.fillMaxWidth().size(dimensionResource(R.dimen.bar_height)).semantics { contentDescription = label },
    ) {
        drawRect(track)
        val half = size.width * HALF
        val length = half * (percent / 100.0f).coerceIn(-1.0f, 1.0f)
        val left = if (length >= 0.0f) half else half + length
        drawRect(fill, Offset(left, 0.0f), Size(kotlin.math.abs(length), size.height))
    }
}

@Composable
private fun Joystick(
    enabled: Boolean,
    events: DriveEvents,
) {
    var knob by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(enabled) { if (!enabled) knob = Offset.Zero }
    val base = MaterialTheme.colorScheme.surfaceVariant
    val active = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val description = stringResource(if (enabled) R.string.joystick else R.string.joystick_disabled)
    Canvas(
        Modifier
            .fillMaxWidth(0.8f)
            .aspectRatio(1.0f)
            .semantics { contentDescription = description }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var position = down.position
                    do {
                        val radius = size.width * HALF
                        val (x, y) = clampToCircle((position.x - radius) / radius, (position.y - radius) / radius)
                        knob = Offset(x, y)
                        events.onStick(x, y)
                        val event = awaitPointerEvent()
                        event.changes.firstOrNull()?.let { position = it.position }
                    } while (event.changes.any { it.pressed })
                    knob = Offset.Zero
                    events.onStickReleased()
                }
            },
    ) {
        val radius = size.minDimension * HALF
        drawCircle(base, radius)
        drawCircle(active, radius * 0.25f, center + Offset(knob.x * radius * 0.75f, knob.y * radius * 0.75f))
    }
}

private fun modeText(mode: Coded<RobotMode>?): Int =
    when (mode) {
        Coded.Known(RobotMode.INIT) -> R.string.mode_init
        Coded.Known(RobotMode.CALIBRATING) -> R.string.mode_calibrating
        Coded.Known(RobotMode.IDLE) -> R.string.mode_idle
        Coded.Known(RobotMode.ARMED) -> R.string.mode_armed
        Coded.Known(RobotMode.FAULT) -> R.string.mode_fault
        else -> R.string.mode_unknown
    }

@Composable
private fun outcomeText(outcome: Outcome): String {
    val command = stringResource(if (outcome.command == ModeCommand.ARM) R.string.arm else R.string.disarm)
    return when (val result = outcome.result) {
        CommandResult.Accepted -> stringResource(R.string.outcome_accepted, command)
        CommandResult.Refused ->
            stringResource(
                R.string.outcome_refused,
                command,
                stringResource(modeText(outcome.mode)),
            )
        CommandResult.Unknown -> stringResource(R.string.outcome_unknown, command)
        CommandResult.NotUsable -> stringResource(R.string.outcome_not_usable, command)
        is CommandResult.Failed -> stringResource(R.string.outcome_failed, command, result.error.name)
    }
}
