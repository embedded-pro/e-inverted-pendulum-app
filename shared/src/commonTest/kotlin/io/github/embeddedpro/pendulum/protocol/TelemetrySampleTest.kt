package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TelemetrySampleTest {
    private val frame =
        bytes(
            0xCD,
            0xCC,
            0x4C,
            0x3D,
            0xCD,
            0xCC,
            0xCC,
            0xBD,
            0x00,
            0x00,
            0x80,
            0x3E,
            0x00,
            0x00,
            0x00,
            0x3F,
            0x00,
            0x00,
            0x00,
            0x3E,
            0x00,
            0x00,
            0x00,
            0xBE,
            0x03,
            0x00,
        )

    @Test
    fun decodesEveryFieldOfAFrame() {
        val expected =
            TelemetrySample(
                pitch = 0.05f,
                pitchRate = -0.1f,
                velocity = 0.25f,
                yawRate = 0.5f,
                effortLeft = 0.125f,
                effortRight = -0.125f,
                mode = Coded.Known(RobotMode.ARMED),
                cause = Coded.Known(FaultCause.NONE),
            )

        assertEquals(CodecResult.Success(expected), TelemetrySample.decode(frame))
    }

    @Test
    fun keepsNonFiniteValues() {
        val withNanPitch = bytes(0x00, 0x00, 0xC0, 0x7F) + frame.copyOfRange(4, frame.size)

        val pitch = TelemetrySample.decode(withNanPitch).valueOrNull()?.pitch

        assertTrue(pitch?.isNaN() == true)
    }

    @Test
    fun keepsRawValueOfUnknownCodes() {
        val withUnknownCodes = frame.copyOf(24) + bytes(9, 7)

        val sample = TelemetrySample.decode(withUnknownCodes).valueOrNull()

        assertEquals(Coded.Unknown(9), sample?.mode)
        assertEquals(Coded.Unknown(7), sample?.cause)
    }

    @Test
    fun reportsShortFrame() {
        assertEquals(CodecResult.Failure(CodecError.TOO_SHORT), TelemetrySample.decode(frame.copyOf(25)))
    }

    @Test
    fun reportsLongFrame() {
        assertEquals(CodecResult.Failure(CodecError.TOO_LONG), TelemetrySample.decode(frame + bytes(0)))
    }
}
