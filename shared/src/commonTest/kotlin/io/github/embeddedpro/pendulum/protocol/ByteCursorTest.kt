package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ByteCursorTest {
    @Test
    fun writerStoresFloatLittleEndian() {
        val actual = ByteWriter(4).float32(1.0f).toByteArray()

        assertContentEquals(bytes(0x00, 0x00, 0x80, 0x3F), actual)
    }

    @Test
    fun readerReturnsFloatWrittenByWriter() {
        val reader = ByteReader(ByteWriter(4).float32(-1.6f).toByteArray())

        assertEquals(-1.6f, reader.float32())
    }

    @Test
    fun readerReturnsNullPastTheEnd() {
        val reader = ByteReader(bytes(0x00, 0x00, 0x80))

        assertNull(reader.float32())
    }

    @Test
    fun readerReadsUnsignedByte() {
        val reader = ByteReader(bytes(0xC8))

        assertEquals(200, reader.uint8())
    }

    @Test
    fun readerReportsWhenAllBytesAreConsumed() {
        val reader = ByteReader(bytes(0x01))

        reader.uint8()

        assertTrue(reader.isExhausted)
    }
}
