package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.RobotService
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private class FakeDataPath : LinkDataPath {
    val writes = mutableListOf<List<Byte>>()
    var writeFailure: TransportError? = null
    var subscribeFailure: TransportError? = null
    var subscriptions = 0
    private val replies = MutableSharedFlow<ByteArray?>(extraBufferCapacity = 16)

    fun reply(vararg bytes: Int) {
        replies.tryEmit(ByteArray(bytes.size) { bytes[it].toByte() })
    }

    fun loseLink() {
        replies.tryEmit(null)
    }

    override suspend fun read(id: CharacteristicId): TransportResult<ByteArray> =
        TransportResult.Failure(TransportError.NOT_FOUND)

    override suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> {
        writeFailure?.let { return TransportResult.Failure(it) }
        writes += value.toList()
        return TransportResult.Success(Unit)
    }

    override suspend fun subscribe(id: CharacteristicId): TransportResult<Flow<ByteArray>> =
        subscribeFailure?.let { TransportResult.Failure(it) }
            ?: TransportResult.Success(
                replies.also { subscriptions++ }.transformWhile { reply ->
                    if (reply != null) emit(reply)
                    reply != null
                },
            )
}

@OptIn(ExperimentalCoroutinesApi::class)
class RequestQueueTest {
    private val link = FakeDataPath()
    private val describeStrategy = byteArrayOf(1, 0)
    private val selectStrategy = byteArrayOf(2, 1)

    private fun TestScope.newQueue() =
        RequestQueue(link, CharacteristicId(RobotService.service, RobotService.tuning), backgroundScope)

    @Test
    fun requestReturnsTheReplyThatRepeatsItsHeader() =
        runTest {
            val queue = newQueue()
            val result = async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            runCurrent()

            link.reply(1, 0, 0, 2, 1)

            assertContentEquals(byteArrayOf(1, 0, 0, 2, 1), result.await().valueOrNull())
        }

    @Test
    fun replyToAnotherRequestIsIgnored() =
        runTest {
            val queue = newQueue()
            val result = async(start = CoroutineStart.UNDISPATCHED) { queue.request(selectStrategy) }
            runCurrent()

            link.reply(1, 0, 0)
            link.reply(2, 1, 0)

            assertContentEquals(byteArrayOf(2, 1, 0), result.await().valueOrNull())
        }

    @Test
    fun secondRequestWaitsForTheFirstReply() =
        runTest {
            val queue = newQueue()
            async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            async(start = CoroutineStart.UNDISPATCHED) { queue.request(selectStrategy) }
            runCurrent()

            assertEquals(listOf(describeStrategy.toList()), link.writes)
        }

    @Test
    fun secondRequestIsSentAfterTheFirstReply() =
        runTest {
            val queue = newQueue()
            async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            async(start = CoroutineStart.UNDISPATCHED) { queue.request(selectStrategy) }
            runCurrent()

            link.reply(1, 0, 0, 2, 1)
            runCurrent()

            assertEquals(listOf(describeStrategy.toList(), selectStrategy.toList()), link.writes)
        }

    @Test
    fun requestTimesOutAfterTwoSeconds() =
        runTest {
            val queue = newQueue()
            val result = async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }

            advanceTimeBy(2_001)

            assertEquals(TransportResult.Failure(TransportError.TIMEOUT), result.await())
        }

    @Test
    fun timedOutRequestIsNotRetried() =
        runTest {
            val queue = newQueue()
            async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }

            advanceTimeBy(10_000)

            assertEquals(1, link.writes.size)
        }

    @Test
    fun nextRequestRunsAfterATimeout() =
        runTest {
            val queue = newQueue()
            async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            advanceTimeBy(2_001)

            async(start = CoroutineStart.UNDISPATCHED) { queue.request(selectStrategy) }
            runCurrent()

            assertEquals(2, link.writes.size)
        }

    @Test
    fun failedWriteIsReturnedWithoutWaiting() =
        runTest {
            val queue = newQueue()
            link.writeFailure = TransportError.DISCONNECTED

            assertEquals(TransportResult.Failure(TransportError.DISCONNECTED), queue.request(describeStrategy))
        }

    @Test
    fun failedSubscriptionIsReturned() =
        runTest {
            val queue = newQueue()
            link.subscribeFailure = TransportError.OPERATION_FAILED

            assertEquals(TransportResult.Failure(TransportError.OPERATION_FAILED), queue.request(describeStrategy))
        }

    @Test
    fun linkLostDuringTheWaitIsDisconnected() =
        runTest {
            val queue = newQueue()
            val result = async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            runCurrent()

            link.loseLink()

            assertEquals(TransportResult.Failure(TransportError.DISCONNECTED), result.await())
        }

    @Test
    fun cancelledRequestHoldsTheQueueUntilItsTimeout() =
        runTest {
            val queue = newQueue()
            val first = async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            runCurrent()
            first.cancel()
            async(start = CoroutineStart.UNDISPATCHED) { queue.request(selectStrategy) }
            runCurrent()
            val writesBeforeTimeout = link.writes.size

            advanceTimeBy(2_001)

            assertEquals(1 to 2, writesBeforeTimeout to link.writes.size)
        }

    @Test
    fun requestShorterThanItsHeaderIsRefused() =
        runTest {
            val queue = newQueue()
            assertFailsWith<IllegalArgumentException> { queue.request(byteArrayOf(1)) }
        }

    @Test
    fun requestsShareOneSubscription() =
        runTest {
            val queue = newQueue()
            val first = async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            runCurrent()
            link.reply(1, 0, 0, 2, 1)
            first.await()

            val second = async(start = CoroutineStart.UNDISPATCHED) { queue.request(selectStrategy) }
            runCurrent()
            link.reply(2, 1, 0)

            assertEquals(
                1 to byteArrayOf(2, 1, 0).toList(),
                link.subscriptions to second.await().valueOrNull()?.toList(),
            )
        }

    @Test
    fun requestAfterALostLinkSubscribesAgain() =
        runTest {
            val queue = newQueue()
            async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            runCurrent()
            link.loseLink()
            runCurrent()

            val second = async(start = CoroutineStart.UNDISPATCHED) { queue.request(selectStrategy) }
            runCurrent()
            link.reply(2, 1, 0)

            assertEquals(
                2 to byteArrayOf(2, 1, 0).toList(),
                link.subscriptions to second.await().valueOrNull()?.toList(),
            )
        }

    @Test
    fun staleReplyFromATimedOutRequestIsDropped() =
        runTest {
            val queue = newQueue()
            async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            advanceTimeBy(2_001)
            link.reply(1, 0, 9)
            runCurrent()

            val second = async(start = CoroutineStart.UNDISPATCHED) { queue.request(describeStrategy) }
            runCurrent()
            link.reply(1, 0, 0, 2, 1)

            assertContentEquals(byteArrayOf(1, 0, 0, 2, 1), second.await().valueOrNull())
        }
}
