package io.github.embeddedpro.pendulum.calibration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import io.github.embeddedpro.pendulum.R
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.session.CalibrationResult
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.shell.errorText

@Composable
fun CalibrationScreen(
    state: CalibrationState,
    actions: CalibrationActions,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(
                    rememberScrollState(),
                ).padding(dimensionResource(R.dimen.gutter)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap)),
    ) {
        Text(stringResource(R.string.screen_calibration), style = MaterialTheme.typography.headlineSmall)
        if (state.armed) {
            Text(
                stringResource(R.string.calibration_disarm_first),
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (state.recalibrate) RecalibrateBanner(enabled = !state.armed, actions::onCalibrate)
        state.message?.let {
            Text(
                stringResource(R.string.calibration_change_failed, reasonText(it)),
                color = MaterialTheme.colorScheme.error,
            )
        }
        state.calibrateResult?.let { Text(calibrateText(it), color = MaterialTheme.colorScheme.error) }
        when (val phase = state.phase) {
            CalibrationPhase.NotUsable -> Text(stringResource(R.string.calibration_not_usable))
            CalibrationPhase.Loading -> Text(stringResource(R.string.calibration_loading))
            is CalibrationPhase.Failed -> FailedView(phase, actions::onLoadAgain)
            is CalibrationPhase.Shown -> CalibrationSections(phase, enabled = !state.armed && !phase.changing, actions)
        }
    }
}

@Composable
private fun RecalibrateBanner(
    enabled: Boolean,
    onCalibrate: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.gutter))) {
            Text(stringResource(R.string.calibration_recalibrate))
            Button(onClick = onCalibrate, enabled = enabled) { Text(stringResource(R.string.calibration_calibrate)) }
        }
    }
}

@Composable
private fun FailedView(
    phase: CalibrationPhase.Failed,
    onLoadAgain: () -> Unit,
) {
    val reason = phase.reason
    val text =
        if (reason is CalibrationResult.AcceptedUnread) {
            stringResource(R.string.calibration_accepted_unread, reasonText(reason.read))
        } else {
            stringResource(R.string.calibration_load_failed, reasonText(reason))
        }
    Text(text)
    Button(onClick = onLoadAgain) { Text(stringResource(R.string.tuning_load_again)) }
}

@Composable
private fun CalibrationSections(
    phase: CalibrationPhase.Shown,
    enabled: Boolean,
    actions: CalibrationActions,
) {
    AxisSection(phase.drafts, enabled, actions)
    StillnessSection(phase.drafts, enabled, actions)
    UprightSection(phase.values.uprightOffset, enabled, actions::onCaptureUpright)
    SignSection(phase.values.wheels, enabled, actions)
    GeometrySection(phase.drafts, enabled, actions)
}

@Composable
internal fun Section(
    title: Int,
    content: @Composable () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(dimensionResource(R.dimen.gutter)),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap)),
        ) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
internal fun LabelledRow(
    label: String,
    content: @Composable () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        content()
    }
}

@Composable
private fun reasonText(result: CalibrationResult.NotDone): String =
    when (result) {
        is CalibrationResult.Refused -> stringResource(refusalText(result.status))
        CalibrationResult.NotUsable -> stringResource(R.string.calibration_reason_not_usable)
        is CalibrationResult.Rejected -> stringResource(R.string.calibration_rejected)
        is CalibrationResult.Failed -> stringResource(errorText(result.error))
        is CalibrationResult.Malformed -> stringResource(R.string.reason_malformed)
        is CalibrationResult.AcceptedUnread -> reasonText(result.read)
    }

@Composable
private fun calibrateText(result: CommandResult): String {
    val command = stringResource(R.string.calibration_calibrate)
    return when (result) {
        CommandResult.Accepted -> stringResource(R.string.outcome_accepted, command)
        CommandResult.Refused -> stringResource(R.string.calibration_calibrate_refused)
        CommandResult.Unknown -> stringResource(R.string.outcome_unknown, command)
        CommandResult.NotUsable -> stringResource(R.string.outcome_not_usable, command)
        is CommandResult.Failed ->
            stringResource(
                R.string.outcome_failed,
                command,
                stringResource(errorText(result.error)),
            )
    }
}

private fun refusalText(status: Coded<CalibrationStatus>): Int =
    when (status) {
        Coded.Known(CalibrationStatus.ARMED) -> R.string.calibration_refused_armed
        Coded.Known(CalibrationStatus.LOADING) -> R.string.calibration_refused_loading
        else -> R.string.calibration_refused_invalid
    }
