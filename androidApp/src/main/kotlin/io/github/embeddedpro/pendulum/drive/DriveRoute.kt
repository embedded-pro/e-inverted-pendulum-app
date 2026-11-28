package io.github.embeddedpro.pendulum.drive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/** Connects the drive screen to its state holder. */
@Composable
fun DriveRoute(session: DriveSession) {
    val drive = viewModel { DriveViewModel(session) }
    val state by drive.state.collectAsStateWithLifecycle()
    DriveScreen(state, DriveEvents(drive::onArmHold, drive::onDisarm, drive::onStick, drive::onStickReleased))
}
