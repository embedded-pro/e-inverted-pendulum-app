package io.github.embeddedpro.pendulum.protocol

internal const val FLOAT_SIZE = 4
private const val BITS_PER_BYTE = 8
private const val BYTE_MASK = 0xFF

internal class ByteWriter(
    capacity: Int,
) {
    private val buffer = ByteArray(capacity)
    private var position = 0

    fun uint8(value: Int): ByteWriter = put(value.toByte())

    fun int8(value: Int): ByteWriter = put(value.toByte())

    fun float32(value: Float): ByteWriter {
        val bits = value.toRawBits()
        repeat(FLOAT_SIZE) { put((bits ushr (it * BITS_PER_BYTE)).toByte()) }
        return this
    }

    fun toByteArray(): ByteArray = buffer.copyOf(position)

    private fun put(byte: Byte): ByteWriter {
        buffer[position++] = byte
        return this
    }
}

internal class ByteReader(
    private val bytes: ByteArray,
) {
    private var position = 0

    val isExhausted: Boolean get() = position == bytes.size

    fun uint8(): Int? = take(1)?.let { bytes[it].toInt() and BYTE_MASK }

    fun int8(): Int? = take(1)?.let { bytes[it].toInt() }

    fun float32(): Float? =
        take(FLOAT_SIZE)?.let { start ->
            var bits = 0
            repeat(FLOAT_SIZE) { bits = bits or ((bytes[start + it].toInt() and BYTE_MASK) shl (it * BITS_PER_BYTE)) }
            Float.fromBits(bits)
        }

    fun bytes(count: Int): ByteArray? = take(count)?.let { bytes.copyOfRange(it, it + count) }

    private fun take(count: Int): Int? {
        if (bytes.size - position < count) return null
        val start = position
        position += count
        return start
    }
}

internal fun ByteReader.name(): CodecResult<String> {
    val length = uint8() ?: return tooShort()
    val text = bytes(length) ?: return tooShort()
    return try {
        CodecResult.Success(text.decodeToString(throwOnInvalidSequence = true))
    } catch (_: CharacterCodingException) {
        CodecResult.Failure(CodecError.BAD_TEXT)
    }
}

internal inline fun <reified E> ByteReader.member(): CodecResult<E> where E : Enum<E>, E : WireCode {
    val raw = int8() ?: return tooShort()
    return enumValues<E>().firstOrNull { it.code == raw }?.let { CodecResult.Success(it) }
        ?: CodecResult.Failure(CodecError.BAD_VALUE)
}
