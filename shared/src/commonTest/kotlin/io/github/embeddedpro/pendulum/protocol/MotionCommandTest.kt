package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class MotionCommandTest {
    @Test
    fun encodesFullForwardAndFullLeftTurn() {
        val encoded = MotionCommand(velocity = 1.0f, yawRate = 1.6f).encode()

        assertContentEquals(bytes(0x00, 0x00, 0x80, 0x3F, 0xCD, 0xCC, 0xCC, 0x3F), encoded.valueOrNull())
    }

    @Test
    fun encodesFullReverseAndFullRightTurn() {
        val encoded = MotionCommand(velocity = -1.0f, yawRate = -1.6f).encode()

        assertContentEquals(bytes(0x00, 0x00, 0x80, 0xBF, 0xCD, 0xCC, 0xCC, 0xBF), encoded.valueOrNull())
    }

    @Test
    fun encodesStop() {
        val encoded = MotionCommand(velocity = 0.0f, yawRate = 0.0f).encode()

        assertContentEquals(ByteArray(8), encoded.valueOrNull())
    }

    @Test
    fun refusesVelocityAboveLimit() {
        val encoded = MotionCommand(velocity = 1.01f, yawRate = 0.0f).encode()

        assertEquals(CodecResult.Failure(CodecError.OUT_OF_RANGE), encoded)
    }

    @Test
    fun refusesYawRateBelowLimit() {
        val encoded = MotionCommand(velocity = 0.0f, yawRate = -1.61f).encode()

        assertEquals(CodecResult.Failure(CodecError.OUT_OF_RANGE), encoded)
    }

    @Test
    fun refusesNotANumber() {
        val encoded = MotionCommand(velocity = Float.NaN, yawRate = 0.0f).encode()

        assertEquals(CodecResult.Failure(CodecError.NOT_A_NUMBER), encoded)
    }

    @Test
    fun refusesInfinity() {
        val encoded = MotionCommand(velocity = 0.0f, yawRate = Float.POSITIVE_INFINITY).encode()

        assertEquals(CodecResult.Failure(CodecError.NOT_A_NUMBER), encoded)
    }
}
