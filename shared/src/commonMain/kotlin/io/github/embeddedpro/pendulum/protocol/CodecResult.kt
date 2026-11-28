package io.github.embeddedpro.pendulum.protocol

/** Why the codec could not encode or decode a message. */
enum class CodecError {
    /** The message ends before a field that its layout requires. */
    TOO_SHORT,

    /** Bytes remain after the last field of a fixed-size message. */
    TOO_LONG,

    /** The operation or index in a response is not the one requested. */
    MISMATCHED_REPLY,

    /** A name is not valid UTF-8. */
    BAD_TEXT,

    /** A value to encode is outside the range the robot accepts. */
    OUT_OF_RANGE,

    /** A value to encode is not a finite number. */
    NOT_A_NUMBER,
}

/** Outcome of an encode or decode: a value, or one [CodecError]. */
sealed interface CodecResult<out T> {
    data class Success<out T>(
        val value: T,
    ) : CodecResult<T>

    data class Failure(
        val error: CodecError,
    ) : CodecResult<Nothing>

    fun valueOrNull(): T? =
        when (this) {
            is Success -> value
            is Failure -> null
        }
}
