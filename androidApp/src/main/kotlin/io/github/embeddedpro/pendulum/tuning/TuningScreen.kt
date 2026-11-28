package io.github.embeddedpro.pendulum.tuning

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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import io.github.embeddedpro.pendulum.R
import io.github.embeddedpro.pendulum.session.TuningResult
import io.github.embeddedpro.pendulum.shell.errorText
import java.util.Locale

private const val SLIDER_STEPS = 99
private const val VALUE_FORMAT = "%.3g"

/** The operator's actions on the tuning screen. */
data class TuningEvents(
    val onLoadAgain: () -> Unit,
    val onSelect: (Int) -> Unit,
    val onSlide: (Int, Float) -> Unit,
    val onSlideEnd: (Int) -> Unit,
)

@Composable
fun TuningScreen(
    state: TuningState,
    events: TuningEvents,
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
        Text(stringResource(R.string.screen_tuning), style = MaterialTheme.typography.headlineSmall)
        if (state.armed) Text(stringResource(R.string.tuning_disarm_first), color = MaterialTheme.colorScheme.error)
        state.message?.let { Text(messageText(it), color = MaterialTheme.colorScheme.error) }
        when (val phase = state.phase) {
            TuningPhase.NotUsable -> Text(stringResource(R.string.tuning_not_usable))
            TuningPhase.Loading -> Text(stringResource(R.string.tuning_loading))
            is TuningPhase.Failed -> FailedView(phase, events.onLoadAgain)
            is TuningPhase.Shown -> ShownView(phase, enabled = !state.armed, events)
        }
    }
}

@Composable
private fun FailedView(
    phase: TuningPhase.Failed,
    onLoadAgain: () -> Unit,
) {
    Text(stringResource(R.string.tuning_load_failed, reasonText(phase.reason)))
    Button(onClick = onLoadAgain) { Text(stringResource(R.string.tuning_load_again)) }
}

@Composable
private fun ShownView(
    phase: TuningPhase.Shown,
    enabled: Boolean,
    events: TuningEvents,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap))) {
        phase.strategies.names.forEachIndexed { index, name ->
            FilterChip(
                selected = index == phase.strategies.active,
                onClick = { events.onSelect(index) },
                label = { Text(name) },
                enabled = enabled && !phase.selecting,
            )
        }
    }
    phase.parameters.forEachIndexed { index, parameter ->
        ParameterCard(
            parameter,
            enabled,
            onSlide = { events.onSlide(index, it) },
            onSlideEnd = { events.onSlideEnd(index) },
        )
    }
}

@Composable
private fun ParameterCard(
    parameter: ParameterView,
    enabled: Boolean,
    onSlide: (Float) -> Unit,
    onSlideEnd: () -> Unit,
) {
    val range = parameter.description.range
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.gutter))) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(parameter.description.name, style = MaterialTheme.typography.titleMedium)
                Text(formatted(parameter.shown))
            }
            Slider(
                value = parameter.shown,
                onValueChange = onSlide,
                onValueChangeFinished = onSlideEnd,
                valueRange = range.minimum..range.maximum,
                steps = SLIDER_STEPS,
                enabled = enabled && !parameter.writing,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatted(range.minimum), style = MaterialTheme.typography.bodySmall)
                Text(formatted(range.maximum), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun messageText(message: TuningMessage): String {
    val template =
        when (message.action) {
            TuningAction.SELECT -> R.string.tuning_select_failed
            TuningAction.WRITE -> R.string.tuning_write_failed
        }
    return stringResource(template, reasonText(message.result))
}

@Composable
private fun reasonText(result: TuningResult.NotDone): String =
    when (result) {
        is TuningResult.Refused -> stringResource(R.string.reason_refused)
        TuningResult.NotUsable -> stringResource(R.string.reason_not_usable)
        TuningResult.OutOfRange -> stringResource(R.string.reason_out_of_range)
        is TuningResult.Failed -> stringResource(errorText(result.error))
        is TuningResult.Malformed -> stringResource(R.string.reason_malformed)
    }

private fun formatted(value: Float): String = String.format(Locale.getDefault(), VALUE_FORMAT, value)
