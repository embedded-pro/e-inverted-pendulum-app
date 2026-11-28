package io.github.embeddedpro.pendulum.link

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.transformWhile

class FakeTransport : Transport {
    /** Connects and disconnects, in the order they happened. */
    val log = mutableListOf<String>()
    val robot = FakeConnection(address = "00:80:E1:26:4A:1C", log = log)
    val advertisements = mutableListOf<Advertisement>()
    val connectRequests = mutableListOf<String>()

    /** Failures for the next connect calls, in order; once empty, connect succeeds. */
    val connectFailures = ArrayDeque<TransportError>()

    override val availability = MutableStateFlow(RadioAvailability.AVAILABLE)

    override fun scan(service: String): Flow<Advertisement> = advertisements.toList().asFlow()

    /** When set, connect stays in flight until the test completes it. */
    var connectGate: CompletableDeferred<Unit>? = null

    override suspend fun connect(address: String): TransportResult<Connection> {
        connectRequests += address
        log += "connect"
        connectGate?.await()
        connectFailures.removeFirstOrNull()?.let { return TransportResult.Failure(it) }
        robot.connected.value = true
        return TransportResult.Success(robot)
    }
}

class FakeConnection(
    override val address: String,
    private val log: MutableList<String> = mutableListOf(),
) : Connection {
    enum class Operation { READ, WRITE, WRITE_WITHOUT_RESPONSE, SUBSCRIBE, ENCRYPT, REMOVE_BOND, REQUEST_MTU }

    class Written(
        val id: CharacteristicId,
        val value: ByteArray,
        val withResponse: Boolean,
    )

    val connected = MutableStateFlow(false)
    val values = mutableMapOf<CharacteristicId, ByteArray>()
    val writes = mutableListOf<Written>()
    var mtuLimit = 247
    var bondRemovals = 0
        private set
    var encryptions = 0
        private set
    var disconnects = 0
        private set

    /** When set, disconnect stays in flight until the test completes it. */
    var disconnectGate: CompletableDeferred<Unit>? = null

    /** When set, encrypt stays in flight until the test completes it. */
    var encryptGate: CompletableDeferred<Unit>? = null

    /** When set, a write without response stays in flight until the test completes it. */
    var unacknowledgedWriteGate: CompletableDeferred<Unit>? = null

    private val failures = mutableMapOf<Operation, ArrayDeque<TransportError>>()

    private sealed interface Event {
        class Value(
            val id: CharacteristicId,
            val bytes: ByteArray,
        ) : Event

        data object LinkLost : Event
    }

    private val events = MutableSharedFlow<Event>(extraBufferCapacity = 64)

    override val isConnected: StateFlow<Boolean> = connected

    /** The next call of [operation] fails with [error]. */
    fun fail(
        operation: Operation,
        error: TransportError,
    ) {
        failures.getOrPut(operation) { ArrayDeque() } += error
    }

    fun notify(
        id: CharacteristicId,
        value: ByteArray,
    ) {
        events.tryEmit(Event.Value(id, value))
    }

    fun drop() {
        connected.value = false
        events.tryEmit(Event.LinkLost)
    }

    override suspend fun read(id: CharacteristicId): TransportResult<ByteArray> =
        attempt(Operation.READ) {
            values[id]?.let { TransportResult.Success(it) } ?: TransportResult.Failure(TransportError.NOT_FOUND)
        }

    override suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> = attempt(Operation.WRITE) { record(Written(id, value, withResponse = true)) }

    override suspend fun writeWithoutResponse(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> {
        val result = attempt(Operation.WRITE_WITHOUT_RESPONSE) { record(Written(id, value, withResponse = false)) }
        unacknowledgedWriteGate?.await()
        return result
    }

    override suspend fun subscribe(id: CharacteristicId): TransportResult<Flow<ByteArray>> =
        attempt(Operation.SUBSCRIBE) { TransportResult.Success(valuesUntilLinkLoss(id)) }

    override suspend fun encrypt(): TransportResult<Unit> {
        encryptions++
        encryptGate?.await()
        return attempt(Operation.ENCRYPT) { TransportResult.Success(Unit) }
    }

    override suspend fun removeBond(): TransportResult<Unit> =
        attempt(Operation.REMOVE_BOND) {
            bondRemovals++
            TransportResult.Success(Unit)
        }

    override suspend fun requestMtu(bytes: Int): TransportResult<Int> =
        attempt(Operation.REQUEST_MTU) { TransportResult.Success(minOf(bytes, mtuLimit)) }

    override suspend fun disconnect() {
        disconnectGate?.await()
        disconnects++
        log += "disconnect"
        drop()
    }

    private fun valuesUntilLinkLoss(id: CharacteristicId): Flow<ByteArray> =
        events.transformWhile { event ->
            if (event is Event.Value && event.id == id) emit(event.bytes)
            event !is Event.LinkLost
        }

    private fun record(written: Written): TransportResult<Unit> {
        writes += written
        return TransportResult.Success(Unit)
    }

    private inline fun <T> attempt(
        operation: Operation,
        action: () -> TransportResult<T>,
    ): TransportResult<T> {
        if (!connected.value) return TransportResult.Failure(TransportError.DISCONNECTED)
        failures[operation]?.removeFirstOrNull()?.let { return TransportResult.Failure(it) }
        return action()
    }
}
