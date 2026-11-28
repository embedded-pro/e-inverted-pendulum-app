package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ByteCursorTest {
    @Test
    fun writerStoresFloatLittleEndian() {
        val bytes = ByteWriter(4).float32(1.0f).toByteArray()

        assertContentEquals(bytes(0x00, 0x00, 0x80, 0x3F), bytes)
    }

    @Test
    fun writerStoresUnsignedAndSignedBytes() {
        val bytes = ByteWriter(2).uint8(200).int8(-1).toByteArray()

        assertContentEquals(bytes(0xC8, 0xFF), bytes)
    }

    @Test
    fun readerReturnsFloatWrittenByWriter() {
        val reader = ByteReader(ByteWriter(4).float32(-1.6f).toByteArray())

        assertEquals(-1.6f, reader.float32())
    }

    @Test
    fun readerReadsUnsignedAndSignedBytes() {
        val reader = ByteReader(bytes(0xC8, 0xFF))

        assertEquals(200, reader.uint8())
        assertEquals(-1, reader.int8())
    }

    @Test
    fun readerReturnsNullPastTheEnd() {
        val reader = ByteReader(bytes(0x00, 0x00, 0x80))

        assertNull(reader.float32())
    }

    @Test
    fun readerReportsWhenAllBytesAreConsumed() {
        val reader = ByteReader(bytes(0x01))

        reader.uint8()

        assertTrue(reader.isExhausted)
    }
}

internal fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
