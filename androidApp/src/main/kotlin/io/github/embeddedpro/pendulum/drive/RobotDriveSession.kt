package io.github.embeddedpro.pendulum.drive

import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.session.RobotSession
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.flow.StateFlow

/** The drive screen's view of the app's robot session. */
class RobotDriveSession(
    private val session: RobotSession,
) : DriveSession {
    override val state: StateFlow<SessionState> = session.state

    override suspend fun command(command: ModeCommand): CommandResult = session.command(command)

    override fun drive(
        velocity: Float,
        yawRate: Float,
    ) = session.drive(velocity, yawRate)

    override fun release() = session.release()
}
