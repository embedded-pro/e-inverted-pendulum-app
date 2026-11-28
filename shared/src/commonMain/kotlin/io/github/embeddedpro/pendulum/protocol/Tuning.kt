package io.github.embeddedpro.pendulum.protocol

private const val MAX_INDEX = 255
private const val HEADER_SIZE = 2
private const val WRITE_SIZE = 6

/** Status the robot returns for every tuning request. */
enum class TuningStatus(
    override val code: Int,
) : WireCode {
    ACCEPTED(0),
    REFUSED(1),
    INVALID_REQUEST(2),
    MTU_TOO_SMALL(3),
}

/** Request written to the tuning characteristic. The robot answers each with a [TuningReply]. */
sealed interface TuningRequest {
    val operation: Int
    val index: Int

    fun encode(): CodecResult<ByteArray> =
        if (index !in 0..MAX_INDEX) {
            CodecResult.Failure(CodecError.OUT_OF_RANGE)
        } else {
            CodecResult.Success(ByteWriter(HEADER_SIZE).uint8(operation).uint8(index).toByteArray())
        }

    data class DescribeStrategy(
        override val index: Int,
    ) : TuningRequest {
        override val operation: Int get() = 1
    }

    data class SelectStrategy(
        override val index: Int,
    ) : TuningRequest {
        override val operation: Int get() = 2
    }

    data class DescribeParameter(
        override val index: Int,
    ) : TuningRequest {
        override val operation: Int get() = 3
    }

    /** Writes [value]; [minimum] and [maximum] come from the parameter description. */
    data class WriteParameter(
        override val index: Int,
        val value: Float,
        val minimum: Float,
        val maximum: Float,
    ) : TuningRequest {
        override val operation: Int get() = 4

        override fun encode(): CodecResult<ByteArray> {
            if (!value.isFinite()) return CodecResult.Failure(CodecError.NOT_A_NUMBER)
            if (index !in 0..MAX_INDEX ||
                value !in minimum..maximum
            ) {
                return CodecResult.Failure(CodecError.OUT_OF_RANGE)
            }
            return CodecResult.Success(
                ByteWriter(WRITE_SIZE)
                    .uint8(operation)
                    .uint8(index)
                    .float32(value)
                    .toByteArray(),
            )
        }
    }
}

/** Content of a tuning response after its status. */
sealed interface TuningBody {
    data object None : TuningBody

    data class Strategy(
        val count: Int,
        val active: Int,
        val name: String,
    ) : TuningBody

    data class Parameter(
        val count: Int,
        val value: Float,
        val minimum: Float,
        val maximum: Float,
        val name: String,
    ) : TuningBody

    /** Value the robot holds after a write, accepted or refused. */
    data class StoredValue(
        val value: Float,
    ) : TuningBody
}

/** Response on the tuning characteristic. An unknown [status] has no body. */
data class TuningReply(
    val status: Coded<TuningStatus>,
    val body: TuningBody,
) {
    companion object {
        fun decode(
            request: TuningRequest,
            frame: ByteArray,
        ): CodecResult<TuningReply> {
            val reader = ByteReader(frame)
            val operation = reader.uint8() ?: return tooShort()
            val index = reader.uint8() ?: return tooShort()
            val status = codedOf<TuningStatus>(reader.uint8() ?: return tooShort())
            if (operation != request.operation || index != request.index) {
                return CodecResult.Failure(CodecError.MISMATCHED_REPLY)
            }
            if (status !is Coded.Known) return CodecResult.Success(TuningReply(status, TuningBody.None))
            return readBody(request, status.value, reader).then { body ->
                if (reader.isExhausted) {
                    CodecResult.Success(TuningReply(status, body))
                } else {
                    CodecResult.Failure(CodecError.TOO_LONG)
                }
            }
        }

        private fun readBody(
            request: TuningRequest,
            status: TuningStatus,
            reader: ByteReader,
        ): CodecResult<TuningBody> =
            when {
                request is TuningRequest.WriteParameter &&
                    status != TuningStatus.INVALID_REQUEST &&
                    status != TuningStatus.MTU_TOO_SMALL -> readStoredValue(reader)
                status != TuningStatus.ACCEPTED -> CodecResult.Success(TuningBody.None)
                request is TuningRequest.DescribeStrategy -> readStrategy(reader)
                request is TuningRequest.DescribeParameter -> readParameter(reader)
                else -> CodecResult.Success(TuningBody.None)
            }

        private fun readStoredValue(reader: ByteReader): CodecResult<TuningBody> =
            CodecResult.Success(TuningBody.StoredValue(reader.float32() ?: return tooShort()))

        private fun readStrategy(reader: ByteReader): CodecResult<TuningBody> {
            val count = reader.uint8() ?: return tooShort()
            val active = reader.uint8() ?: return tooShort()
            return reader.name().then { CodecResult.Success(TuningBody.Strategy(count, active, it)) }
        }

        private fun readParameter(reader: ByteReader): CodecResult<TuningBody> {
            val count = reader.uint8() ?: return tooShort()
            val value = reader.float32() ?: return tooShort()
            val minimum = reader.float32() ?: return tooShort()
            val maximum = reader.float32() ?: return tooShort()
            return reader.name().then { CodecResult.Success(TuningBody.Parameter(count, value, minimum, maximum, it)) }
        }
    }
}
