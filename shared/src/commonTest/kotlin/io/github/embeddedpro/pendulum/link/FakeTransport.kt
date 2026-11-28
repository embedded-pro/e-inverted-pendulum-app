package io.github.embeddedpro.pendulum.link

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

class FakeTransport : Transport {
    val robot = FakeConnection(address = "00:80:E1:26:4A:1C")
    val advertisements = mutableListOf<Advertisement>()
    val connectRequests = mutableListOf<String>()
    var connectFailure: TransportError? = null

    override val availability = MutableStateFlow(RadioAvailability.AVAILABLE)

    override fun scan(service: String): Flow<Advertisement> = advertisements.toList().asFlow()

    override suspend fun connect(address: String): TransportResult<Connection> {
        connectRequests += address
        connectFailure?.let { return TransportResult.Failure(it) }
        robot.connected.value = true
        return TransportResult.Success(robot)
    }
}

class FakeConnection(
    override val address: String,
) : Connection {
    class Written(
        val id: CharacteristicId,
        val value: ByteArray,
        val withResponse: Boolean,
    )

    val connected = MutableStateFlow(false)
    val values = mutableMapOf<CharacteristicId, ByteArray>()
    val writes = mutableListOf<Written>()
    val encryptResults = ArrayDeque<TransportResult<Unit>>()
    var mtuLimit = 247
    var bondRemovals = 0
        private set

    private val notified = MutableSharedFlow<Pair<CharacteristicId, ByteArray>>(extraBufferCapacity = 64)

    override val isConnected: StateFlow<Boolean> = connected

    fun notify(
        id: CharacteristicId,
        value: ByteArray,
    ) {
        notified.tryEmit(id to value)
    }

    fun drop() {
        connected.value = false
    }

    override suspend fun read(id: CharacteristicId): TransportResult<ByteArray> =
        whenConnected {
            values[id]?.let { TransportResult.Success(it) }
                ?: TransportResult.Failure(TransportError.NOT_FOUND)
        }

    override suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> = whenConnected { record(Written(id, value, withResponse = true)) }

    override suspend fun writeWithoutResponse(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> = whenConnected { record(Written(id, value, withResponse = false)) }

    override fun notifications(id: CharacteristicId): Flow<ByteArray> =
        notified.filter { it.first == id }.map { it.second }

    override suspend fun encrypt(): TransportResult<Unit> =
        whenConnected {
            encryptResults.removeFirstOrNull()
                ?: TransportResult.Success(Unit)
        }

    override suspend fun removeBond(): TransportResult<Unit> {
        bondRemovals++
        return TransportResult.Success(Unit)
    }

    override suspend fun requestMtu(bytes: Int): TransportResult<Int> =
        whenConnected {
            TransportResult.Success(minOf(bytes, mtuLimit))
        }

    override suspend fun disconnect() = drop()

    private fun record(written: Written): TransportResult<Unit> {
        writes += written
        return TransportResult.Success(Unit)
    }

    private inline fun <T> whenConnected(operation: () -> TransportResult<T>): TransportResult<T> =
        if (connected.value) operation() else TransportResult.Failure(TransportError.DISCONNECTED)
}
