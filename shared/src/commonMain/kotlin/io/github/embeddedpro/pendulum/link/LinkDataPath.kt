package io.github.embeddedpro.pendulum.link

import kotlinx.coroutines.flow.Flow

/** Reads, acknowledged writes and notifications on the current link. Callable from any thread. */
interface LinkDataPath {
    /** Current value of [id]; DISCONNECTED when no link is ready. */
    suspend fun read(id: CharacteristicId): TransportResult<ByteArray>

    /** Acknowledged write; DISCONNECTED when no link is ready. */
    suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit>

    /** Notifications on [id], unchanged and in arrival order, until the link is lost. */
    suspend fun subscribe(id: CharacteristicId): TransportResult<Flow<ByteArray>>
}
