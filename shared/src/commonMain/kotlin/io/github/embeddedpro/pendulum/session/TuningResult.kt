package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.CodecError
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.ParameterRange
import io.github.embeddedpro.pendulum.protocol.TuningStatus

/** Outcome of a tuning request. Nothing is retried. */
sealed interface TuningResult<out T> {
    data class Done<out T>(
        val value: T,
    ) : TuningResult<T>

    /** Every outcome without a value. */
    sealed interface NotDone : TuningResult<Nothing>

    /** The robot did not accept the request; a refused write carries the value the robot holds. */
    data class Refused(
        val status: Coded<TuningStatus>,
        val storedValue: Float? = null,
    ) : NotDone

    /** The link is not ready or tuning is not usable; nothing was sent. */
    data object NotUsable : NotDone

    /** The value is not a number, or the value or index is outside its range; nothing was sent. */
    data object OutOfRange : NotDone

    /** The link reported [error], or no reply came in time. */
    data class Failed(
        val error: TransportError,
    ) : NotDone

    /** A reply could not be decoded, or a list's replies disagree with each other. */
    data class Malformed(
        val error: CodecError,
    ) : NotDone
}

/** The robot's control strategies, by index, and the active one. */
data class StrategyList(
    val names: List<String>,
    val active: Int,
)

/** One parameter of the active strategy, as the robot describes it. */
data class ParameterDescription(
    val index: Int,
    val name: String,
    val value: Float,
    val range: ParameterRange,
)

internal inline fun <T, R> TuningResult<T>.map(transform: (T) -> R): TuningResult<R> =
    when (this) {
        is TuningResult.Done -> TuningResult.Done(transform(value))
        is TuningResult.NotDone -> this
    }
