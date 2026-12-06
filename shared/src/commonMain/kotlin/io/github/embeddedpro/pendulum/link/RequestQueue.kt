package io.github.embeddedpro.pendulum.link

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val REPLY_TIMEOUT_MS = 2_000L
private const val HEADER_SIZE = 2
private const val INBOX_CAPACITY = 16

/**
 * Request and response on one characteristic, such as tuning or calibration. One request is in flight
 * at a time; the next waits for the reply or the timeout, because the robot ignores a request while it
 * sends a reply. A reply counts only when it repeats the request's first two bytes, so a late reply to an
 * earlier request is ignored. Nothing is retried. The first request enables notifications, which stay on
 * until the link ends; the next request after that enables them again. Notifications collect in [scope].
 */
class RequestQueue(
    private val link: LinkDataPath,
    private val characteristic: CharacteristicId,
    private val scope: CoroutineScope,
) {
    private val inFlight = Mutex()
    private var inbox: ReceiveChannel<ByteArray>? = null

    /**
     * The reply bytes; TIMEOUT after 2 s without a matching reply; DISCONNECTED when the link is lost;
     * or the link's error. A cancelled caller still holds the queue until its reply or timeout, so the
     * next request never reaches the robot while it sends a reply. [request] holds at least two bytes.
     */
    suspend fun request(request: ByteArray): TransportResult<ByteArray> {
        require(request.size >= HEADER_SIZE) { "a request starts with an operation and an index byte" }
        return inFlight.withLock { withContext(NonCancellable) { exchange(request) } }
    }

    private suspend fun exchange(request: ByteArray): TransportResult<ByteArray> {
        val replies =
            when (val subscribed = subscription()) {
                is TransportResult.Failure -> return subscribed
                is TransportResult.Success -> subscribed.value
            }
        return when (val written = link.write(characteristic, request)) {
            is TransportResult.Failure -> written
            is TransportResult.Success ->
                awaitReply(replies, request)
                    ?: TransportResult.Failure(TransportError.TIMEOUT)
        }
    }

    private suspend fun subscription(): TransportResult<ReceiveChannel<ByteArray>> {
        inbox?.let { open ->
            open.discardStale()
            if (!open.isClosedForReceive) return TransportResult.Success(open)
        }
        return when (val subscribed = link.subscribe(characteristic)) {
            is TransportResult.Failure -> subscribed
            is TransportResult.Success -> TransportResult.Success(collect(subscribed.value).also { inbox = it })
        }
    }

    private fun collect(notifications: Flow<ByteArray>): ReceiveChannel<ByteArray> {
        val channel = Channel<ByteArray>(INBOX_CAPACITY)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                notifications.collect { channel.send(it) }
            } finally {
                channel.close()
            }
        }
        return channel
    }

    /** The matching reply; DISCONNECTED when the notifications end first; null on timeout. */
    private suspend fun awaitReply(
        replies: ReceiveChannel<ByteArray>,
        request: ByteArray,
    ): TransportResult<ByteArray>? =
        withTimeoutOrNull(REPLY_TIMEOUT_MS) {
            for (reply in replies) {
                if (reply.answers(request)) return@withTimeoutOrNull TransportResult.Success(reply)
            }
            TransportResult.Failure(TransportError.DISCONNECTED)
        }

    private fun ReceiveChannel<ByteArray>.discardStale() {
        while (tryReceive().isSuccess) Unit
    }

    private fun ByteArray.answers(request: ByteArray): Boolean =
        size >= HEADER_SIZE && this[0] == request[0] && this[1] == request[1]
}
