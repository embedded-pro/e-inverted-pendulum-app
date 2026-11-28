package io.github.embeddedpro.pendulum.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import io.github.embeddedpro.pendulum.R

/** A screen that needs a ready link: [content] when ready; otherwise why, and a way to open connect. */
@Composable
fun NeedsLinkScreen(
    destination: Destination,
    ready: Boolean,
    onOpenConnect: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (ready) return content()
    Column(
        modifier = Modifier.fillMaxSize().padding(dimensionResource(R.dimen.gutter)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap)),
    ) {
        Text(stringResource(destination.label), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.needs_link))
        Button(onClick = onOpenConnect) { Text(stringResource(R.string.open_connect)) }
    }
}

/** The title of a screen whose content comes in a later step. */
@Composable
fun ScreenTitle(destination: Destination) {
    Text(
        stringResource(destination.label),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(dimensionResource(R.dimen.gutter)),
    )
}
