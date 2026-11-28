package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class TuningTest {
    private val pitchKpRange = ParameterRange(minimum = 0.0f, maximum = 50.0f)
    private val describeStrategy = TuningRequest.DescribeStrategy(index = 0)
    private val selectStrategy = TuningRequest.SelectStrategy(index = 1)
    private val describeParameter = TuningRequest.DescribeParameter(index = 0)
    private val writeParameter = TuningRequest.WriteParameter(index = 2, value = 2.0f, range = pitchKpRange)

    @Test
    fun encodesDescribeStrategy() {
        assertContentEquals(bytes(1, 0), describeStrategy.encode().valueOrNull())
    }

    @Test
    fun encodesSelectStrategy() {
        assertContentEquals(bytes(2, 1), selectStrategy.encode().valueOrNull())
    }

    @Test
    fun encodesDescribeParameter() {
        assertContentEquals(bytes(3, 0), describeParameter.encode().valueOrNull())
    }

    @Test
    fun encodesWriteParameter() {
        assertContentEquals(bytes(4, 2, 0x00, 0x00, 0x00, 0x40), writeParameter.encode().valueOrNull())
    }

    @Test
    fun refusesWriteOutsideDescriptorRange() {
        val request = TuningRequest.WriteParameter(index = 2, value = 50.5f, range = pitchKpRange)

        assertEquals(CodecResult.Failure(CodecError.OUT_OF_RANGE), request.encode())
    }

    @Test
    fun refusesWriteOfNotANumber() {
        val request = TuningRequest.WriteParameter(index = 2, value = Float.NaN, range = pitchKpRange)

        assertEquals(CodecResult.Failure(CodecError.NOT_A_NUMBER), request.encode())
    }

    @Test
    fun refusesWriteBelowDescriptorRange() {
        val request = TuningRequest.WriteParameter(index = 2, value = -0.1f, range = pitchKpRange)

        assertEquals(CodecResult.Failure(CodecError.OUT_OF_RANGE), request.encode())
    }

    @Test
    fun refusesWriteOfInfinity() {
        val request = TuningRequest.WriteParameter(index = 2, value = Float.NEGATIVE_INFINITY, range = pitchKpRange)

        assertEquals(CodecResult.Failure(CodecError.NOT_A_NUMBER), request.encode())
    }

    @Test
    fun refusesNegativeIndex() {
        assertEquals(CodecResult.Failure(CodecError.OUT_OF_RANGE), TuningRequest.DescribeParameter(index = -1).encode())
    }

    @Test
    fun refusesIndexThatDoesNotFitOneByte() {
        assertEquals(CodecResult.Failure(CodecError.OUT_OF_RANGE), TuningRequest.SelectStrategy(index = 256).encode())
    }

    @Test
    fun decodesStrategyDescription() {
        val frame = bytes(1, 0, 0, 2, 1, 12) + "Cascaded PID".encodeToByteArray()

        assertEquals(
            accepted(TuningBody.Strategy(count = 2, active = 1, name = "Cascaded PID")),
            TuningReply.decode(describeStrategy, frame),
        )
    }

    @Test
    fun decodesParameterDescription() {
        val frame =
            bytes(3, 0, 0, 9, 0x00, 0x00, 0x00, 0x40, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x48, 0x42, 8) +
                "pitch.kp".encodeToByteArray()

        assertEquals(
            accepted(TuningBody.Parameter(count = 9, value = 2.0f, range = pitchKpRange, name = "pitch.kp")),
            TuningReply.decode(describeParameter, frame),
        )
    }

    @Test
    fun decodesAcceptedSelect() {
        assertEquals(accepted(TuningBody.None), TuningReply.decode(selectStrategy, bytes(2, 1, 0)))
    }

    @Test
    fun decodesRefusedSelect() {
        assertEquals(
            reply(TuningStatus.REFUSED, TuningBody.None),
            TuningReply.decode(selectStrategy, bytes(2, 1, 1)),
        )
    }

    @Test
    fun decodesStoredValueOfAcceptedWrite() {
        assertEquals(
            accepted(TuningBody.StoredValue(2.0f)),
            TuningReply.decode(writeParameter, bytes(4, 2, 0, 0x00, 0x00, 0x00, 0x40)),
        )
    }

    @Test
    fun decodesStoredValueOfRefusedWrite() {
        assertEquals(
            reply(TuningStatus.REFUSED, TuningBody.StoredValue(0.0f)),
            TuningReply.decode(writeParameter, bytes(4, 2, 1, 0x00, 0x00, 0x00, 0x00)),
        )
    }

    @Test
    fun decodesInvalidRequestWithoutBody() {
        assertEquals(
            reply(TuningStatus.INVALID_REQUEST, TuningBody.None),
            TuningReply.decode(writeParameter, bytes(4, 2, 2)),
        )
    }

    @Test
    fun decodesMtuTooSmallWithoutBody() {
        assertEquals(
            reply(TuningStatus.MTU_TOO_SMALL, TuningBody.None),
            TuningReply.decode(describeParameter, bytes(3, 0, 3)),
        )
    }

    @Test
    fun keepsRawValueOfUnknownStatus() {
        assertEquals(
            CodecResult.Success(TuningReply(Coded.Unknown(9), TuningBody.None)),
            TuningReply.decode(selectStrategy, bytes(2, 1, 9, 0xAA)),
        )
    }

    @Test
    fun reportsReplyToAnotherOperation() {
        assertEquals(
            CodecResult.Failure(CodecError.MISMATCHED_REPLY),
            TuningReply.decode(selectStrategy, bytes(1, 1, 0)),
        )
    }

    @Test
    fun reportsReplyForAnotherIndex() {
        assertEquals(
            CodecResult.Failure(CodecError.MISMATCHED_REPLY),
            TuningReply.decode(selectStrategy, bytes(2, 0, 0)),
        )
    }

    @Test
    fun reportsShortHeader() {
        assertEquals(CodecResult.Failure(CodecError.TOO_SHORT), TuningReply.decode(selectStrategy, bytes(2, 1)))
    }

    @Test
    fun reportsNameLongerThanFrame() {
        assertEquals(
            CodecResult.Failure(CodecError.TOO_SHORT),
            TuningReply.decode(describeStrategy, bytes(1, 0, 0, 2, 1, 12, 0x43)),
        )
    }

    @Test
    fun reportsShortStoredValue() {
        assertEquals(
            CodecResult.Failure(CodecError.TOO_SHORT),
            TuningReply.decode(writeParameter, bytes(4, 2, 0, 0x00, 0x00, 0x00)),
        )
    }

    @Test
    fun reportsBytesAfterTheBody() {
        assertEquals(CodecResult.Failure(CodecError.TOO_LONG), TuningReply.decode(selectStrategy, bytes(2, 1, 0, 0)))
    }

    @Test
    fun reportsNameThatIsNotUtf8() {
        assertEquals(
            CodecResult.Failure(CodecError.BAD_TEXT),
            TuningReply.decode(describeStrategy, bytes(1, 0, 0, 2, 1, 1, 0xFF)),
        )
    }

    private fun accepted(body: TuningBody): CodecResult<TuningReply> = reply(TuningStatus.ACCEPTED, body)

    private fun reply(
        status: TuningStatus,
        body: TuningBody,
    ): CodecResult<TuningReply> = CodecResult.Success(TuningReply(Coded.Known(status), body))
}
