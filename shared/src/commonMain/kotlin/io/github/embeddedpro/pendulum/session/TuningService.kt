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

/**
 * Strategies and parameters of the robot's balance control; see the robot session design, Part F.
 * One request is in flight at a time. The robot decides whether a change is allowed in its mode.
 */
class TuningService internal constructor(
    link: LinkDataPath,
    private val usable: () -> Boolean,
) {
    private val queue = RequestQueue(link, CharacteristicId(RobotService.service, RobotService.tuning))

    /** Describes each strategy from index 0 until the count the robot reports. */
    suspend fun strategies(): TuningResult<StrategyList> =
        describeAll<TuningBody.Strategy, TuningBody.Strategy>(
            TuningRequest::DescribeStrategy,
            count = { it.count },
            item = { _, strategy -> strategy },
        ).map { strategies -> StrategyList(strategies.map { it.name }, strategies.first().active) }

    /** Describes each parameter of the active strategy from index 0 until the count the robot reports. */
    suspend fun parameters(): TuningResult<List<ParameterDescription>> =
        describeAll<TuningBody.Parameter, ParameterDescription>(
            TuningRequest::DescribeParameter,
            count = { it.count },
            item = {
                index,
                parameter,
                ->
                ParameterDescription(index, parameter.name, parameter.value, parameter.range)
            },
        )

    suspend fun select(strategy: Int): TuningResult<Unit> = exchange(TuningRequest.SelectStrategy(strategy)).map { }

    /** Writes [value] when it is inside the parameter's range; the result holds the value the robot now has. */
    suspend fun write(
        parameter: ParameterDescription,
        value: Float,
    ): TuningResult<Float> =
        exchange(TuningRequest.WriteParameter(parameter.index, value, parameter.range))
            .body<TuningBody.StoredValue>()
            .map { it.value }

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
        val items = mutableListOf(item(0, first))
        for (index in 1 until count(first)) {
            when (val described = exchange(request(index)).body<B>()) {
                is TuningResult.NotDone -> return described
                is TuningResult.Done -> items += item(index, described.value)
            }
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
