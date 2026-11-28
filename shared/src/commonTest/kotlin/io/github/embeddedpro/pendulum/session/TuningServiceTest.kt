package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.ByteWriter
import io.github.embeddedpro.pendulum.protocol.CodecError
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.ParameterRange
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.TuningStatus
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

private val TUNING = CharacteristicId(RobotService.service, RobotService.tuning)
private const val PAST_REPLY_TIMEOUT_MS = 2_001L

@OptIn(ExperimentalCoroutinesApi::class)
class TuningServiceTest {
    private val link = FakeRobotLink()
    private val pitchKp =
        ParameterDescription(index = 2, name = "pitch kp", value = 1.0f, range = ParameterRange(0.0f, 50.0f))

    private fun TestScope.readySession(mtu: Int = 247): RobotSession =
        RobotSession(link, backgroundScope).also {
            runCurrent()
            link.ready(mtu = mtu)
            runCurrent()
        }

    private fun reply(bytes: ByteArray) {
        link.scriptedReplies.getOrPut(TUNING) { ArrayDeque() } += bytes
    }

    private fun strategyReply(
        index: Int,
        count: Int,
        active: Int,
        name: String,
    ) = reply(
        header(1, index, 0)
            .uint8(count)
            .uint8(active)
            .text(name)
            .toByteArray(),
    )

    private fun parameterReply(
        index: Int,
        count: Int,
        value: Float,
        name: String,
    ) = reply(parameterFrame(index, count, value, name))

    private fun parameterFrame(
        index: Int,
        count: Int,
        value: Float = 1.5f,
        name: String = "pitch kp",
    ) = header(3, index, 0)
        .uint8(count)
        .float32(value)
        .float32(0.0f)
        .float32(50.0f)
        .text(name)
        .toByteArray()

    private fun header(
        operation: Int,
        index: Int,
        status: Int,
    ) = ByteWriter(64).uint8(operation).uint8(index).uint8(status)

    private fun ByteWriter.text(name: String): ByteWriter {
        val bytes = name.encodeToByteArray()
        uint8(bytes.size)
        bytes.forEach { uint8(it.toInt()) }
        return this
    }

    private fun tuningWrites() = link.writes.filter { it.first == TUNING }.map { it.second }

    @Test
    fun strategiesListEveryStrategyAndTheActiveOne() =
        runTest {
            val session = readySession()
            strategyReply(index = 0, count = 2, active = 1, name = "cascaded pid")
            strategyReply(index = 1, count = 2, active = 1, name = "lqr")

            val result = session.tuning.strategies()

            assertEquals(TuningResult.Done(StrategyList(listOf("cascaded pid", "lqr"), active = 1)), result)
        }

    @Test
    fun strategiesSendOneDescribeRequestPerStrategy() =
        runTest {
            val session = readySession()
            strategyReply(index = 0, count = 2, active = 0, name = "cascaded pid")
            strategyReply(index = 1, count = 2, active = 0, name = "lqr")

            session.tuning.strategies()

            assertEquals(listOf(listOf<Byte>(1, 0), listOf<Byte>(1, 1)), tuningWrites())
        }

    @Test
    fun refusalWhileListingStrategiesIsReported() =
        runTest {
            val session = readySession()
            reply(header(1, 0, 2).toByteArray())

            val result = session.tuning.strategies()

            assertEquals(TuningResult.Refused(Coded.Known(TuningStatus.INVALID_REQUEST)), result)
        }

    @Test
    fun parametersDescribeEveryParameterOfTheActiveStrategy() =
        runTest {
            val session = readySession()
            parameterReply(index = 0, count = 2, value = 1.5f, name = "pitch kp")
            parameterReply(index = 1, count = 2, value = 0.2f, name = "pitch kd")

            val result = session.tuning.parameters()

            assertEquals(
                TuningResult.Done(
                    listOf(
                        ParameterDescription(0, "pitch kp", 1.5f, ParameterRange(0.0f, 50.0f)),
                        ParameterDescription(1, "pitch kd", 0.2f, ParameterRange(0.0f, 50.0f)),
                    ),
                ),
                result,
            )
        }

    @Test
    fun selectReportsAcceptance() =
        runTest {
            val session = readySession()
            reply(header(2, 1, 0).toByteArray())

            assertEquals(TuningResult.Done(Unit), session.tuning.select(strategy = 1))
        }

    @Test
    fun selectReportsRefusal() =
        runTest {
            val session = readySession()
            reply(header(2, 1, 1).toByteArray())

            assertEquals(TuningResult.Refused(Coded.Known(TuningStatus.REFUSED)), session.tuning.select(strategy = 1))
        }

    @Test
    fun acceptedWriteReturnsTheStoredValue() =
        runTest {
            val session = readySession()
            reply(header(4, 2, 0).float32(2.0f).toByteArray())

            assertEquals(TuningResult.Done(2.0f), session.tuning.write(pitchKp, 2.0f))
        }

    @Test
    fun refusedWriteReturnsTheStoredValue() =
        runTest {
            val session = readySession()
            reply(header(4, 2, 1).float32(1.0f).toByteArray())

            val result = session.tuning.write(pitchKp, 2.0f)

            assertEquals(TuningResult.Refused(Coded.Known(TuningStatus.REFUSED), storedValue = 1.0f), result)
        }

    @Test
    fun writeOutsideTheRangeIsRejected() =
        runTest {
            val session = readySession()

            assertEquals(TuningResult.OutOfRange, session.tuning.write(pitchKp, 50.5f))
        }

    @Test
    fun writeOutsideTheRangeIsNotSent() =
        runTest {
            val session = readySession()

            session.tuning.write(pitchKp, 50.5f)

            assertEquals(emptyList(), tuningWrites())
        }

    @Test
    fun tuningIsNotUsableWithASmallMtu() =
        runTest {
            val session = readySession(mtu = 33)

            assertEquals(TuningResult.NotUsable, session.tuning.select(strategy = 1))
        }

    @Test
    fun unusableTuningSendsNothing() =
        runTest {
            val session = readySession(mtu = 33)

            session.tuning.parameters()
            session.tuning.write(pitchKp, 2.0f)

            assertEquals(emptyList(), tuningWrites())
        }

    @Test
    fun tuningIsNotUsableBeforeReady() =
        runTest {
            val session = RobotSession(link, backgroundScope).also { runCurrent() }

            assertEquals(TuningResult.NotUsable, session.tuning.strategies())
        }

    @Test
    fun malformedReplyIsReported() =
        runTest {
            val session = readySession()
            reply(header(1, 0, 0).uint8(2).toByteArray())

            assertEquals(TuningResult.Malformed(CodecError.TOO_SHORT), session.tuning.strategies())
        }

    @Test
    fun missingReplyTimesOut() =
        runTest {
            val session = readySession()
            val result = async(start = CoroutineStart.UNDISPATCHED) { session.tuning.select(strategy = 1) }

            advanceTimeBy(PAST_REPLY_TIMEOUT_MS)

            assertEquals(TuningResult.Failed(TransportError.TIMEOUT), result.await())
        }

    @Test
    fun failedWriteIsReported() =
        runTest {
            val session = readySession()
            link.writeFailure = TransportError.DISCONNECTED

            assertEquals(TuningResult.Failed(TransportError.DISCONNECTED), session.tuning.select(strategy = 1))
        }

    @Test
    fun parametersAreNotUsableWithASmallMtu() =
        runTest {
            val session = readySession(mtu = 33)

            assertEquals(TuningResult.NotUsable, session.tuning.parameters())
        }

    @Test
    fun writeIsNotUsableWithASmallMtu() =
        runTest {
            val session = readySession(mtu = 33)

            assertEquals(TuningResult.NotUsable, session.tuning.write(pitchKp, 2.0f))
        }

    @Test
    fun singleStrategyNeedsOneRequest() =
        runTest {
            val session = readySession()
            strategyReply(index = 0, count = 1, active = 0, name = "lqr")

            assertEquals(TuningResult.Done(StrategyList(listOf("lqr"), active = 0)), session.tuning.strategies())
        }

    @Test
    fun countOfZeroIsMalformed() =
        runTest {
            val session = readySession()
            strategyReply(index = 0, count = 0, active = 0, name = "lqr")

            assertEquals(TuningResult.Malformed(CodecError.BAD_VALUE), session.tuning.strategies())
        }

    @Test
    fun activeStrategyOutsideTheListIsMalformed() =
        runTest {
            val session = readySession()
            strategyReply(index = 0, count = 1, active = 1, name = "lqr")

            assertEquals(TuningResult.Malformed(CodecError.BAD_VALUE), session.tuning.strategies())
        }

    @Test
    fun countThatChangesDuringAListIsMalformed() =
        runTest {
            val session = readySession()
            parameterReply(index = 0, count = 2, value = 1.5f, name = "pitch kp")
            parameterReply(index = 1, count = 3, value = 0.2f, name = "pitch kd")

            assertEquals(TuningResult.Malformed(CodecError.BAD_VALUE), session.tuning.parameters())
        }

    @Test
    fun refusalInsideAListIsReported() =
        runTest {
            val session = readySession()
            parameterReply(index = 0, count = 3, value = 1.5f, name = "pitch kp")
            reply(header(3, 1, 1).toByteArray())

            assertEquals(TuningResult.Refused(Coded.Known(TuningStatus.REFUSED)), session.tuning.parameters())
        }

    @Test
    fun refusalInsideAListEndsTheList() =
        runTest {
            val session = readySession()
            parameterReply(index = 0, count = 3, value = 1.5f, name = "pitch kp")
            reply(header(3, 1, 1).toByteArray())

            session.tuning.parameters()

            assertEquals(listOf(listOf<Byte>(3, 0), listOf<Byte>(3, 1)), tuningWrites())
        }

    @Test
    fun timeoutInsideAListIsReported() =
        runTest {
            val session = readySession()
            parameterReply(index = 0, count = 2, value = 1.5f, name = "pitch kp")
            val result = async(start = CoroutineStart.UNDISPATCHED) { session.tuning.parameters() }

            advanceTimeBy(PAST_REPLY_TIMEOUT_MS)

            assertEquals(TuningResult.Failed(TransportError.TIMEOUT), result.await())
        }

    @Test
    fun linkLossInsideAListEndsTheList() =
        runTest {
            val session = readySession()
            parameterReply(index = 0, count = 2, value = 1.5f, name = "pitch kp")
            val result = async(start = CoroutineStart.UNDISPATCHED) { session.tuning.parameters() }
            runCurrent()

            link.endNotifications()

            assertEquals(TuningResult.Failed(TransportError.DISCONNECTED), result.await())
        }

    @Test
    fun changeWaitsUntilAListEnds() =
        runTest {
            val session = readySession()
            async(start = CoroutineStart.UNDISPATCHED) { session.tuning.parameters() }
            async(start = CoroutineStart.UNDISPATCHED) { session.tuning.select(strategy = 1) }
            runCurrent()

            parameterReply(index = 1, count = 2, value = 0.2f, name = "pitch kd")
            link.notify(TUNING, *parameterFrame(index = 0, count = 2).map { it.toInt() }.toIntArray())
            runCurrent()

            assertEquals(listOf(listOf<Byte>(3, 0), listOf<Byte>(3, 1)), tuningWrites().take(2))
        }

    @Test
    fun writeAtTheRangeLimitsIsSent() =
        runTest {
            val session = readySession()
            reply(header(4, 2, 0).float32(0.0f).toByteArray())
            reply(header(4, 2, 0).float32(50.0f).toByteArray())

            val results = listOf(session.tuning.write(pitchKp, 0.0f), session.tuning.write(pitchKp, 50.0f))

            assertEquals(listOf(TuningResult.Done(0.0f), TuningResult.Done(50.0f)), results)
        }

    @Test
    fun writeOfNotANumberIsRejected() =
        runTest {
            val session = readySession()

            assertEquals(TuningResult.OutOfRange, session.tuning.write(pitchKp, Float.NaN))
        }

    @Test
    fun invalidWriteHasNoStoredValue() =
        runTest {
            val session = readySession()
            reply(header(4, 2, 2).toByteArray())

            val result = session.tuning.write(pitchKp, 2.0f)

            assertEquals(TuningResult.Refused(Coded.Known(TuningStatus.INVALID_REQUEST)), result)
        }

    @Test
    fun unknownStatusIsReportedAsRefused() =
        runTest {
            val session = readySession()
            reply(header(4, 2, 9).toByteArray())

            assertEquals(TuningResult.Refused(Coded.Unknown(9)), session.tuning.write(pitchKp, 2.0f))
        }

    @Test
    fun strategyIndexAboveOneByteIsRejected() =
        runTest {
            val session = readySession()

            assertEquals(TuningResult.OutOfRange, session.tuning.select(strategy = 256))
        }
}
