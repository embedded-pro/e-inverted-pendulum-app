package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.RobotLink
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.transformWhile

class FakeRobotLink : RobotLink {
    override val state = MutableStateFlow<LinkState>(LinkState.Idle())
    val values = mutableMapOf<CharacteristicId, ByteArray>()
    val writes = mutableListOf<Pair<CharacteristicId, List<Byte>>>()
    val motion = mutableListOf<List<Byte>>()
    val subscriptions = mutableListOf<CharacteristicId>()
    val failingSubscriptions = mutableSetOf<CharacteristicId>()
    var readFailure: TransportError? = null
    var writeFailure: TransportError? = null

    /** Reads and subscriptions, in the order they started. */
    val log = mutableListOf<String>()

    /** Values returned by the next reads of a characteristic, before [values]. */
    val scriptedReads = mutableMapOf<CharacteristicId, ArrayDeque<ByteArray>>()

    /** Notifications sent in answer to the next writes of a characteristic, one per write. */
    val scriptedReplies = mutableMapOf<CharacteristicId, ArrayDeque<ByteArray>>()

    /** When set, a read waits until the test completes it. */
    var readGate: CompletableDeferred<Unit>? = null
    var disconnects = 0
        private set

    private val notified = MutableSharedFlow<Pair<CharacteristicId, ByteArray>?>(extraBufferCapacity = 64)

    fun ready(
        mtu: Int = 247,
        softwareRevision: String = "1.0",
    ) {
        state.value = LinkState.Ready("00:80:E1:26:4A:1C", DeviceInformation(softwareRevision, null, null, null), mtu)
    }

    fun notify(
        id: CharacteristicId,
        vararg bytes: Int,
    ) {
        notified.tryEmit(id to ByteArray(bytes.size) { bytes[it].toByte() })
    }

    /** Ends every notification stream, as a lost link does, without changing [state]. */
    fun endNotifications() {
        notified.tryEmit(null)
    }

    override suspend fun read(id: CharacteristicId): TransportResult<ByteArray> {
        log += "read"
        readGate?.await()
        readFailure?.let { return TransportResult.Failure(it) }
        scriptedReads[id]?.removeFirstOrNull()?.let { return TransportResult.Success(it) }
        return values[id]?.let { TransportResult.Success(it) } ?: TransportResult.Failure(TransportError.NOT_FOUND)
    }

    override suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> {
        writeFailure?.let { return TransportResult.Failure(it) }
        writes += id to value.toList()
        scriptedReplies[id]?.removeFirstOrNull()?.let { notified.tryEmit(id to it) }
        return TransportResult.Success(Unit)
    }

    override suspend fun subscribe(id: CharacteristicId): TransportResult<Flow<ByteArray>> {
        subscriptions += id
        log += "subscribe"
        if (id in failingSubscriptions) return TransportResult.Failure(TransportError.OPERATION_FAILED)
        return TransportResult.Success(
            notified.transformWhile { notification ->
                if (notification?.first == id) emit(notification.second)
                notification != null
            },
        )
    }

    override fun sendMotion(value: ByteArray) {
        motion += value.toList()
    }

    override fun disconnect() {
        disconnects++
    }
}
