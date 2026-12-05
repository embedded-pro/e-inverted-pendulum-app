package io.github.embeddedpro.pendulum.link

import com.juul.kable.AndroidPeripheral
import com.juul.kable.Characteristic
import com.juul.kable.GattStatusException
import com.juul.kable.NotConnectedException
import com.juul.kable.State
import com.juul.kable.WriteType
import com.juul.kable.characteristicOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val DEFAULT_MTU = 23
private const val NOTIFICATION_BUFFER = 64
private const val GATT_INSUFFICIENT_AUTHENTICATION = 0x05
private const val GATT_INSUFFICIENT_ENCRYPTION = 0x0F

/** One robot connection over a Kable peripheral. Kable runs one GATT operation at a time and queues the rest. */
internal class AndroidConnection(
    override val address: String,
    private val peripheral: AndroidPeripheral,
    private val bonding: Bonding,
    parent: CoroutineScope,
) : Connection {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext.job))

    override val isConnected: StateFlow<Boolean> =
        peripheral.state
            .map { it is State.Connected }
            .stateIn(scope, SharingStarted.Eagerly, peripheral.state.value is State.Connected)

    /** Connects and discovers the services. */
    suspend fun open(): TransportResult<Unit> = attempt { peripheral.connect() }

    override suspend fun read(id: CharacteristicId): TransportResult<ByteArray> =
        attempt { peripheral.read(id.kable()) }

    override suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> = attempt { peripheral.write(id.kable(), value, WriteType.WithResponse) }

    override suspend fun writeWithoutResponse(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> = attempt { peripheral.write(id.kable(), value, WriteType.WithoutResponse) }

    override suspend fun subscribe(id: CharacteristicId): TransportResult<Flow<ByteArray>> {
        if (!isConnected.value) return TransportResult.Failure(TransportError.DISCONNECTED)
        val values = Channel<ByteArray>(NOTIFICATION_BUFFER, BufferOverflow.DROP_OLDEST)
        val enabled = CompletableDeferred<TransportResult<Unit>>()
        scope.launch {
            launch {
                isConnected.first { !it }
                values.close()
                enabled.complete(TransportResult.Failure(TransportError.DISCONNECTED))
            }
            val outcome =
                attempt {
                    peripheral
                        .observe(
                            id.kable(),
                        ) { enabled.complete(TransportResult.Success(Unit)) }
                        .collect(values::send)
                }
            if (outcome is TransportResult.Failure) enabled.complete(outcome)
            values.close()
        }
        return when (val outcome = enabled.await()) {
            is TransportResult.Success -> TransportResult.Success(values.receiveAsFlow())
            is TransportResult.Failure -> outcome
        }
    }

    override suspend fun encrypt(): TransportResult<Unit> =
        if (!isConnected.value) TransportResult.Failure(TransportError.DISCONNECTED) else bonding.encrypt(isConnected)

    override suspend fun removeBond(): TransportResult<Unit> = bonding.remove()

    override suspend fun requestMtu(bytes: Int): TransportResult<Int> =
        if (isConnected.value) {
            TransportResult.Success(minOf(bytes, peripheral.mtu.value ?: DEFAULT_MTU))
        } else {
            TransportResult.Failure(TransportError.DISCONNECTED)
        }

    override suspend fun disconnect() {
        withContext(NonCancellable) {
            attempt { peripheral.disconnect() }
            peripheral.close()
            scope.cancel()
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): TransportResult<T> =
        try {
            TransportResult.Success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            TransportResult.Failure(errorOf(failure))
        }

    private companion object {
        fun errorOf(failure: Exception): TransportError =
            when (failure) {
                is NotConnectedException -> TransportError.DISCONNECTED
                is NoSuchElementException -> TransportError.NOT_FOUND
                is GattStatusException ->
                    when (failure.status) {
                        GATT_INSUFFICIENT_AUTHENTICATION,
                        GATT_INSUFFICIENT_ENCRYPTION,
                        -> TransportError.ENCRYPTION_FAILED
                        else -> TransportError.OPERATION_FAILED
                    }
                is IOException, is IllegalStateException, is SecurityException -> TransportError.OPERATION_FAILED
                else -> throw failure
            }

        @OptIn(ExperimentalUuidApi::class)
        fun CharacteristicId.kable(): Characteristic = characteristicOf(Uuid.parse(service), Uuid.parse(characteristic))
    }
}
