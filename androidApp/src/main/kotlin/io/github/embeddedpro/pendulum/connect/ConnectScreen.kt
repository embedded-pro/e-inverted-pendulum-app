package io.github.embeddedpro.pendulum.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import io.github.embeddedpro.pendulum.R
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.shell.PendulumTheme
import io.github.embeddedpro.pendulum.shell.PermissionState

@Composable
fun ConnectScreen(
    state: ConnectState,
    onScan: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(dimensionResource(R.dimen.gutter)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap)),
    ) {
        Text(stringResource(R.string.screen_connect), style = MaterialTheme.typography.headlineSmall)
        noticeText(state.notice)?.let { Text(stringResource(it)) }
        Button(onClick = onScan, enabled = state.notice != Notice.UNSUPPORTED) {
            Text(stringResource(R.string.scan))
        }
        if (state.notice == Notice.PERMISSION_BLOCKED) {
            OutlinedButton(onClick = onOpenSettings) { Text(stringResource(R.string.open_settings)) }
        }
    }
}

private fun noticeText(notice: Notice): Int? =
    when (notice) {
        Notice.NONE -> null
        Notice.PERMISSION_DENIED -> R.string.notice_permission_denied
        Notice.PERMISSION_BLOCKED -> R.string.notice_permission_blocked
        Notice.RADIO_OFF -> R.string.notice_radio_off
        Notice.UNSUPPORTED -> R.string.notice_unsupported
    }

@Preview
@Composable
private fun ConnectScreenBlockedPreview() {
    PendulumTheme {
        ConnectScreen(
            ConnectState(PermissionState.BLOCKED, RadioAvailability.AVAILABLE),
            onScan = {},
            onOpenSettings = {},
        )
    }
}
