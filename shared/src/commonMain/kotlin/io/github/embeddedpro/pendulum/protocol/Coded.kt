package io.github.embeddedpro.pendulum.protocol

/** A code from the robot: a value the app knows, or the raw number of one it does not. */
sealed interface Coded<out T> {
    data class Known<out T>(
        val value: T,
    ) : Coded<T>

    data class Unknown(
        val raw: Int,
    ) : Coded<Nothing>
}

/** An enumeration value with its wire code. */
interface WireCode {
    val code: Int
}

internal inline fun <reified E> codedOf(raw: Int): Coded<E> where E : Enum<E>, E : WireCode =
    enumValues<E>().firstOrNull { it.code == raw }?.let { Coded.Known(it) } ?: Coded.Unknown(raw)
