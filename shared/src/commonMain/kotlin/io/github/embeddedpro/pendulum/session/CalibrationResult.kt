package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
import io.github.embeddedpro.pendulum.protocol.CodecError
import io.github.embeddedpro.pendulum.protocol.Coded

/** Outcome of a calibration request. Nothing is retried. */
sealed interface CalibrationResult<out T> {
    /** The robot accepted the request; [value] holds every calibration value read for it. */
    data class Done<out T>(
        val value: T,
    ) : CalibrationResult<T>

    /** Every outcome without a value. */
    sealed interface NotDone : CalibrationResult<Nothing>

    /** The robot did not accept the request, for example while armed. */
    data class Refused(
        val status: Coded<CalibrationStatus>,
    ) : NotDone

    /** The link is not ready or calibration is not usable; nothing was sent. */
    data object NotUsable : NotDone

    /** The codec refused the value, so nothing was sent. */
    data class Rejected(
        val error: CodecError,
    ) : NotDone

    /** The link reported [error], or no reply came in time. */
    data class Failed(
        val error: TransportError,
    ) : NotDone

    /** A reply could not be decoded. */
    data class Malformed(
        val error: CodecError,
    ) : NotDone

    /** The robot accepted the change, but the read that followed gave [read] instead of values. */
    data class AcceptedUnread(
        val read: NotDone,
    ) : NotDone
}
