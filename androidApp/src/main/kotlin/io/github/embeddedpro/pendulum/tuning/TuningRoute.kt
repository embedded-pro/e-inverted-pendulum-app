package io.github.embeddedpro.pendulum.tuning

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/** Connects the tuning screen to its state holder. */
@Composable
fun TuningRoute(tuning: TuningPort) {
    val viewModel = viewModel { TuningViewModel(tuning) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val events =
        remember(viewModel) {
            TuningEvents(viewModel::onLoadAgain, viewModel::onSelect, viewModel::onSlide, viewModel::onSlideEnd)
        }
    TuningScreen(state, events)
}
