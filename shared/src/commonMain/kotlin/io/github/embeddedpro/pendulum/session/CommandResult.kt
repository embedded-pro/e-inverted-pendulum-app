package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.TransportError

/** What the robot did with a mode command. A command is never retried. */
sealed interface CommandResult {
    data object Accepted : CommandResult

    data object Refused : CommandResult

    /** The mode read back reports another command; another command came between. */
    data object Unknown : CommandResult

    /** The link is not ready or the mode feature is not usable; nothing was sent. */
    data object NotUsable : CommandResult

    data class Failed(
        val error: TransportError,
    ) : CommandResult
}
