package io.github.embeddedpro.pendulum.shell

import io.github.embeddedpro.pendulum.link.LinkManager
import io.github.embeddedpro.pendulum.link.Transport
import io.github.embeddedpro.pendulum.protocol.VersionCheck
import io.github.embeddedpro.pendulum.session.RobotSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob

/** The parts that live as long as the process, built once; see the app shell design, Part A. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppGraph(
    val transport: Transport,
) {
    private val linkScope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))

    val link = LinkManager(transport, VersionCheck(), linkScope)
    val session = RobotSession(link, linkScope)
}
