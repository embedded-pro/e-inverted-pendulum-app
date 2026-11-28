package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.protocol.ByteWriter
import io.github.embeddedpro.pendulum.protocol.TuningStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class DemoTuningTest {
    private val tuning = DemoTuning(armed = { false })

    private fun status(bytes: ByteArray): Int = tuning.answer(bytes)[2].toInt()

    @Test
    fun parameterOutsideTheStrategyIsInvalid() {
        assertEquals(TuningStatus.INVALID_REQUEST.code, status(ByteWriter(2).uint8(3).uint8(3).toByteArray()))
    }

    @Test
    fun selectOfAnUnknownStrategyIsInvalid() {
        assertEquals(TuningStatus.INVALID_REQUEST.code, status(ByteWriter(2).uint8(2).uint8(5).toByteArray()))
    }

    @Test
    fun writeWithoutAValueIsInvalid() {
        assertEquals(TuningStatus.INVALID_REQUEST.code, status(ByteWriter(2).uint8(4).uint8(0).toByteArray()))
    }

    @Test
    fun writeOfAnUnknownParameterIsInvalid() {
        assertEquals(
            TuningStatus.INVALID_REQUEST.code,
            status(
                ByteWriter(6)
                    .uint8(4)
                    .uint8(7)
                    .float32(1.0f)
                    .toByteArray(),
            ),
        )
    }

    @Test
    fun writeThatIsNotANumberIsInvalid() {
        assertEquals(
            TuningStatus.INVALID_REQUEST.code,
            status(
                ByteWriter(6)
                    .uint8(4)
                    .uint8(0)
                    .float32(Float.NaN)
                    .toByteArray(),
            ),
        )
    }

    @Test
    fun unknownOperationIsInvalid() {
        assertEquals(TuningStatus.INVALID_REQUEST.code, status(ByteWriter(2).uint8(9).uint8(0).toByteArray()))
    }

    @Test
    fun emptyRequestIsAnsweredAsInvalid() {
        assertEquals(TuningStatus.INVALID_REQUEST.code, status(ByteArray(0)))
    }
}
