package io.github.embeddedpro.pendulum.shell

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import io.github.embeddedpro.pendulum.R

@Composable
fun LinkIndicatorChip(link: LinkIndicator) {
    val label =
        when (link) {
            LinkIndicator.NOT_CONNECTED -> R.string.link_not_connected
            LinkIndicator.CONNECTING -> R.string.link_connecting
            LinkIndicator.READY -> R.string.link_ready
            LinkIndicator.RECONNECTING -> R.string.link_reconnecting
        }
    AssistChip(
        onClick = {},
        label = { Text(stringResource(label)) },
        modifier = Modifier.padding(end = dimensionResource(R.dimen.gutter)),
    )
}
