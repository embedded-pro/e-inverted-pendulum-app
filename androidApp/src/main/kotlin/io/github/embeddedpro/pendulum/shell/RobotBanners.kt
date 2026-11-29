package io.github.embeddedpro.pendulum.shell

import io.github.embeddedpro.pendulum.link.LinkManager
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.session.RobotSession
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.flow.StateFlow

/** The banners' view of the app's robot session and link manager. */
class RobotBanners(
    private val session: RobotSession,
    private val link: LinkManager,
) : BannerPort {
    override val state: StateFlow<SessionState> = session.state

    override suspend fun clearFault(): CommandResult = session.command(ModeCommand.CLEAR_FAULT)

    override fun stopReconnecting() = link.disconnect()
}
