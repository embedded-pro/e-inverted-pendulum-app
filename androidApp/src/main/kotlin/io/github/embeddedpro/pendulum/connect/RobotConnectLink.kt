package io.github.embeddedpro.pendulum.connect

import io.github.embeddedpro.pendulum.link.Advertisement
import io.github.embeddedpro.pendulum.link.LinkManager
import io.github.embeddedpro.pendulum.session.RobotSession
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.flow.StateFlow

/** The connect screen's view of the app's link manager and robot session. */
class RobotConnectLink(
    private val link: LinkManager,
    session: RobotSession,
) : ConnectLink {
    override val session: StateFlow<SessionState> = session.state
    override val scanResults: StateFlow<List<Advertisement>> = link.scanResults

    override fun scan() = link.scan()

    override fun stopScan() = link.stopScan()

    override fun connect(address: String) = link.connect(address)

    override fun disconnect() = link.disconnect()
}
