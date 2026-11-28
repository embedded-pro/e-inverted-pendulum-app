package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.RobotLink
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

class FakeRobotLink : RobotLink {
    override val state = MutableStateFlow<LinkState>(LinkState.Idle())
    val values = mutableMapOf<CharacteristicId, ByteArray>()
    val writes = mutableListOf<Pair<CharacteristicId, List<Byte>>>()
    val motion = mutableListOf<List<Byte>>()
    val subscriptions = mutableListOf<CharacteristicId>()
    var disconnects = 0
        private set

    private val notified = MutableSharedFlow<Pair<CharacteristicId, ByteArray>>(extraBufferCapacity = 64)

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

    override suspend fun read(id: CharacteristicId): TransportResult<ByteArray> =
        values[id]?.let { TransportResult.Success(it) } ?: TransportResult.Failure(TransportError.NOT_FOUND)

    override suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> {
        writes += id to value.toList()
        return TransportResult.Success(Unit)
    }

    override suspend fun subscribe(id: CharacteristicId): TransportResult<Flow<ByteArray>> {
        subscriptions += id
        return TransportResult.Success(notified.filter { it.first == id }.map { it.second })
    }

    override fun sendMotion(value: ByteArray) {
        motion += value.toList()
    }

    override fun disconnect() {
        disconnects++
    }
}
