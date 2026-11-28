package io.github.embeddedpro.pendulum.protocol

private const val FLOAT_SIZE = 4
private const val BITS_PER_BYTE = 8
private const val BYTE_MASK = 0xFF

internal class ByteWriter(
    capacity: Int,
) {
    private val buffer = ByteArray(capacity)
    private var position = 0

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

    fun float32(): Float? =
        take(FLOAT_SIZE)?.let { start ->
            var bits = 0
            repeat(FLOAT_SIZE) { bits = bits or ((bytes[start + it].toInt() and BYTE_MASK) shl (it * BITS_PER_BYTE)) }
            Float.fromBits(bits)
        }

    private fun take(count: Int): Int? {
        if (bytes.size - position < count) return null
        val start = position
        position += count
        return start
    }
}
