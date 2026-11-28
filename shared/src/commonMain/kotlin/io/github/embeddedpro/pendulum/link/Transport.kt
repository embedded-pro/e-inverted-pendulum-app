package io.github.embeddedpro.pendulum.link

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Whether the platform radio can be used at all. */
enum class RadioAvailability {
    AVAILABLE,
    RADIO_OFF,
    PERMISSION_MISSING,
    UNSUPPORTED,
}

/** A GATT characteristic, by service and characteristic UUID. */
data class CharacteristicId(
    val service: String,
    val characteristic: String,
)

/** One advertisement from a robot. [rssi] in dBm. */
data class Advertisement(
    val address: String,
    val name: String?,
    val rssi: Int,
)

/** Why a platform radio operation failed. */
enum class TransportError {
    TIMEOUT,
    DISCONNECTED,

    /** The service or the characteristic does not exist on the device. */
    NOT_FOUND,
    ENCRYPTION_FAILED,
    PAIRING_FAILED,
    OPERATION_FAILED,
}

/** Outcome of a platform radio operation: a value, or one [TransportError]. */
sealed interface TransportResult<out T> {
    data class Success<out T>(
        val value: T,
    ) : TransportResult<T>

    data class Failure(
        val error: TransportError,
    ) : TransportResult<Nothing>

    fun valueOrNull(): T? =
        when (this) {
            is Success -> value
            is Failure -> null
        }
}

/** The platform radio: the seam between the link manager and the platform. */
interface Transport {
    val availability: StateFlow<RadioAvailability>

    /** Advertisements of devices that advertise [service], until the collector stops. */
    fun scan(service: String): Flow<Advertisement>

    /**
     * Connects and discovers the services; a successful connect is ready for reads and writes.
     * When the caller cancels a connect in flight, the implementation releases the platform connection.
     */
    suspend fun connect(address: String): TransportResult<Connection>
}

/**
 * One connected device, callable from any thread. The implementation runs one operation at a time
 * and queues concurrent calls.
 * Every operation fails with DISCONNECTED after link loss.
 */
interface Connection {
    val address: String
    val isConnected: StateFlow<Boolean>

    suspend fun read(id: CharacteristicId): TransportResult<ByteArray>

    /** Write that waits for the device's acknowledgement. */
    suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit>

    suspend fun writeWithoutResponse(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit>

    /**
     * Enables notifications on [id]. The flow holds the values in arrival order
     * and completes when the link is lost.
     */
    suspend fun subscribe(id: CharacteristicId): TransportResult<Flow<ByteArray>>

    /** Pairs when there is no bond, else encrypts with the bond. */
    suspend fun encrypt(): TransportResult<Unit>

    suspend fun removeBond(): TransportResult<Unit>

    /** The agreed attribute MTU in bytes. */
    suspend fun requestMtu(bytes: Int): TransportResult<Int>

    suspend fun disconnect()
}
