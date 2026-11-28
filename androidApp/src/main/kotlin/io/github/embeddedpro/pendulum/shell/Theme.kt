package io.github.embeddedpro.pendulum.shell

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.colorResource
import io.github.embeddedpro.pendulum.R

@Composable
fun PendulumTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme =
            darkColorScheme(
                primary = colorResource(R.color.accent),
                background = colorResource(R.color.surface),
                surface = colorResource(R.color.surface),
            ),
        content = content,
    )
}
