package io.github.embeddedpro.pendulum.link

import kotlinx.coroutines.flow.StateFlow

/** What the robot session needs from the link: its state, the data path, motion and disconnect. */
interface RobotLink : LinkDataPath {
    val state: StateFlow<LinkState>

    /** Queues a motion value; at most one waits, a newer one replaces it. */
    fun sendMotion(value: ByteArray)

    /** Ends the link and any reconnection. */
    fun disconnect()
}
