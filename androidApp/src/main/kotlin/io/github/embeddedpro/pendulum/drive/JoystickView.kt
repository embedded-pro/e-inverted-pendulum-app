package io.github.embeddedpro.pendulum.drive

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.embeddedpro.pendulum.R

private const val WIDTH_SHARE = 0.8f
private const val KNOB_SHARE = 0.25f
private const val HALF = 0.5f

/**
 * One gesture at a time, for the pointer that went down first: [onMove] with each new position,
 * then [onEnd] once, also when the gesture is cancelled or the element leaves the screen.
 */
internal suspend fun PointerInputScope.trackOnePointer(
    onDown: () -> Unit = {},
    onMove: (Offset) -> Unit = {},
    onEnd: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        onDown()
        try {
            onMove(down.position)
            followPointer(down.id, onMove)
        } finally {
            onEnd()
        }
    }
}

private suspend fun AwaitPointerEventScope.followPointer(
    id: PointerId,
    onMove: (Offset) -> Unit,
) {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return
        if (!change.pressed) return
        if (change.position != change.previousPosition) onMove(change.position)
        change.consume()
    }
}

@Composable
fun Joystick(
    enabled: Boolean,
    onStick: (Float, Float) -> Unit,
    onStickReleased: () -> Unit,
) {
    var knob by remember { mutableStateOf(Offset.Zero) }
    val currentOnStick by rememberUpdatedState(onStick)
    val currentOnReleased by rememberUpdatedState(onStickReleased)
    LaunchedEffect(enabled) { if (!enabled) knob = Offset.Zero }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { knob = Offset.Zero }
    val base = MaterialTheme.colorScheme.surfaceVariant
    val active = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val description = stringResource(if (enabled) R.string.joystick else R.string.joystick_disabled)
    Canvas(
        Modifier
            .fillMaxWidth(WIDTH_SHARE)
            .aspectRatio(1.0f)
            .semantics { contentDescription = description }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                trackOnePointer(
                    onMove = { position ->
                        val radius = size.width * HALF
                        val (x, y) = clampToCircle((position.x - radius) / radius, (position.y - radius) / radius)
                        knob = Offset(x, y)
                        currentOnStick(x, y)
                    },
                    onEnd = {
                        knob = Offset.Zero
                        currentOnReleased()
                    },
                )
            },
    ) {
        val radius = size.minDimension * HALF
        val travel = radius * (1.0f - KNOB_SHARE)
        drawCircle(base, radius)
        drawCircle(active, radius * KNOB_SHARE, center + Offset(knob.x * travel, knob.y * travel))
    }
}
