package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.LinkDataPath
import io.github.embeddedpro.pendulum.link.RequestQueue
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.CodecError
import io.github.embeddedpro.pendulum.protocol.CodecResult
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.TuningBody
import io.github.embeddedpro.pendulum.protocol.TuningReply
import io.github.embeddedpro.pendulum.protocol.TuningRequest
import io.github.embeddedpro.pendulum.protocol.TuningStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Strategies and parameters of the robot's balance control; see the robot session design, Part F.
 * One operation runs at a time, so a list never mixes with a change. The robot decides whether a
 * change is allowed in its mode.
 */
class TuningService internal constructor(
    link: LinkDataPath,
    scope: CoroutineScope,
    private val usable: () -> Boolean,
) {
    private val queue = RequestQueue(link, CharacteristicId(RobotService.service, RobotService.tuning), scope)
    private val operation = Mutex()

    /** Describes each strategy from index 0 until the count the robot reports. */
    suspend fun strategies(): TuningResult<StrategyList> =
        operation.withLock {
            when (
                val described =
                    describeAll(
                        TuningRequest::DescribeStrategy,
                        TuningBody.Strategy::count,
                    ) { _, it -> it }
            ) {
                is TuningResult.NotDone -> described
                is TuningResult.Done -> strategyList(described.value)
            }
        }

    /** Describes each parameter of the active strategy from index 0 until the count the robot reports. */
    suspend fun parameters(): TuningResult<List<ParameterDescription>> =
        operation.withLock { describeAll(TuningRequest::DescribeParameter, TuningBody.Parameter::count, ::description) }

    /** Makes [strategy] the active one. */
    suspend fun select(strategy: Int): TuningResult<Unit> =
        operation.withLock { exchange(TuningRequest.SelectStrategy(strategy)).map { } }

    /** Writes [value] when it is inside the parameter's range; the result holds the value the robot now has. */
    suspend fun write(
        parameter: ParameterDescription,
        value: Float,
    ): TuningResult<Float> =
        operation.withLock {
            exchange(TuningRequest.WriteParameter(parameter.index, value, parameter.range))
                .body<TuningBody.StoredValue>()
                .map { it.value }
        }

    private fun strategyList(strategies: List<TuningBody.Strategy>): TuningResult<StrategyList> {
        val active = strategies.first().active
        if (active !in strategies.indices) return TuningResult.Malformed(CodecError.BAD_VALUE)
        return TuningResult.Done(StrategyList(strategies.map { it.name }, active))
    }

    private fun description(
        index: Int,
        parameter: TuningBody.Parameter,
    ) = ParameterDescription(index, parameter.name, parameter.value, parameter.range)

    /** Every item, or the first result that is not done; Malformed when the robot's counts disagree. */
    private suspend inline fun <reified B : TuningBody, R> describeAll(
        request: (Int) -> TuningRequest,
        count: (B) -> Int,
        item: (Int, B) -> R,
    ): TuningResult<List<R>> {
        val first =
            when (val described = exchange(request(0)).body<B>()) {
                is TuningResult.NotDone -> return described
                is TuningResult.Done -> described.value
            }
        val total = count(first)
        if (total == 0) return TuningResult.Malformed(CodecError.BAD_VALUE)
        val items = mutableListOf(item(0, first))
        for (index in 1 until total) {
            val next =
                when (val described = exchange(request(index)).body<B>()) {
                    is TuningResult.NotDone -> return described
                    is TuningResult.Done -> described.value
                }
            if (count(next) != total) return TuningResult.Malformed(CodecError.BAD_VALUE)
            items += item(index, next)
        }
        return TuningResult.Done(items)
    }

    private suspend fun exchange(request: TuningRequest): TuningResult<TuningBody> {
        if (!usable()) return TuningResult.NotUsable
        val bytes =
            when (val encoded = request.encode()) {
                is CodecResult.Failure -> return TuningResult.OutOfRange
                is CodecResult.Success -> encoded.value
            }
        val frame =
            when (val replied = queue.request(bytes)) {
                is TransportResult.Failure -> return TuningResult.Failed(replied.error)
                is TransportResult.Success -> replied.value
            }
        val reply =
            when (val decoded = TuningReply.decode(request, frame)) {
                is CodecResult.Failure -> return TuningResult.Malformed(decoded.error)
                is CodecResult.Success -> decoded.value
            }
        return if (reply.status == Coded.Known(TuningStatus.ACCEPTED)) {
            TuningResult.Done(reply.body)
        } else {
            TuningResult.Refused(reply.status, (reply.body as? TuningBody.StoredValue)?.value)
        }
    }

    private inline fun <reified B : TuningBody> TuningResult<TuningBody>.body(): TuningResult<B> =
        when (this) {
            is TuningResult.Done ->
                (value as? B)?.let { TuningResult.Done(it) }
                    ?: TuningResult.Malformed(CodecError.BAD_VALUE)
            is TuningResult.NotDone -> this
        }
}
