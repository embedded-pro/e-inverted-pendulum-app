package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.protocol.ModeState
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.TelemetrySample

/**
 * Everything the user interface shows. [mode] and [telemetry] are null until the robot reports them
 * and clear when the link leaves [LinkState.Ready]. [features] loses a feature whose subscription
 * fails. [droppedFrames] counts malformed frames since the session started.
 */
data class SessionState(
    val link: LinkState,
    val mode: ModeState? = null,
    val telemetry: TelemetrySample? = null,
    val features: Set<ProtocolFeature> = emptySet(),
    val droppedFrames: Int = 0,
)
