package io.github.embeddedpro.pendulum.calibration

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/** Connects the calibration screen to its state holder. */
@Composable
fun CalibrationRoute(calibration: CalibrationPort) {
    val viewModel = viewModel { CalibrationViewModel(calibration) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    CalibrationScreen(state, viewModel)
}
