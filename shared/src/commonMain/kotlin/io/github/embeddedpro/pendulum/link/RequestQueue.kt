package io.github.embeddedpro.pendulum.link

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private const val REPLY_TIMEOUT_MS = 2_000L
private const val HEADER_SIZE = 2

/**
 * Request and response on one characteristic, such as tuning or calibration. One request is in flight
 * at a time; the next waits for the reply or the timeout, because the robot ignores a request while it
 * sends a reply. A reply counts only when it repeats the request's first two bytes, so a late reply to an
 * earlier request is ignored. Nothing is retried.
 */
class RequestQueue(
    private val link: LinkDataPath,
    private val characteristic: CharacteristicId,
) {
    private val inFlight = Mutex()

    /** The reply bytes; TIMEOUT after 2 s without a matching reply, or the link's error. */
    suspend fun request(request: ByteArray): TransportResult<ByteArray> = inFlight.withLock { exchange(request) }

    private suspend fun exchange(request: ByteArray): TransportResult<ByteArray> {
        val replies =
            when (val subscribed = link.subscribe(characteristic)) {
                is TransportResult.Failure -> return subscribed
                is TransportResult.Success -> subscribed.value
            }
        return coroutineScope {
            val reply = async(start = CoroutineStart.UNDISPATCHED) { awaitReply(replies, request) }
            when (val written = link.write(characteristic, request)) {
                is TransportResult.Failure -> written.also { reply.cancel() }
                is TransportResult.Success ->
                    reply.await()?.let { TransportResult.Success(it) }
                        ?: TransportResult.Failure(TransportError.TIMEOUT)
            }
        }
    }

    private suspend fun awaitReply(
        replies: Flow<ByteArray>,
        request: ByteArray,
    ): ByteArray? = withTimeoutOrNull(REPLY_TIMEOUT_MS) { replies.first { it.answers(request) } }

    private fun ByteArray.answers(request: ByteArray): Boolean =
        size >= HEADER_SIZE && request.size >= HEADER_SIZE && this[0] == request[0] && this[1] == request[1]
}
