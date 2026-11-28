package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.protocol.ByteReader
import io.github.embeddedpro.pendulum.protocol.ByteWriter
import io.github.embeddedpro.pendulum.protocol.TuningOperation
import io.github.embeddedpro.pendulum.protocol.TuningStatus

private const val REPLY_CAPACITY = 64

private class DemoParameter(
    val name: String,
    var value: Float,
    val minimum: Float,
    val maximum: Float,
)

private class DemoStrategy(
    val name: String,
    val parameters: List<DemoParameter>,
)

/** The demo's strategies and parameters; see the demo transport design, Part D. Not thread-safe. */
internal class DemoTuning(
    private val armed: () -> Boolean,
) {
    private val strategies =
        listOf(
            DemoStrategy(
                "Cascaded PID",
                listOf(
                    DemoParameter("Pitch Kp", 20.0f, 0.0f, 50.0f),
                    DemoParameter("Pitch Kd", 1.5f, 0.0f, 10.0f),
                    DemoParameter("Velocity Kp", 0.8f, 0.0f, 5.0f),
                ),
            ),
            DemoStrategy(
                "LQR",
                listOf(
                    DemoParameter("Q pitch", 100.0f, 0.0f, 1_000.0f),
                    DemoParameter("Q velocity", 10.0f, 0.0f, 100.0f),
                    DemoParameter("R effort", 1.0f, 0.01f, 10.0f),
                ),
            ),
        )
    private var active = 0

    /** The reply to [request], as the robot would send it. */
    fun answer(request: ByteArray): ByteArray {
        val reader = ByteReader(request)
        val operation = reader.uint8() ?: 0
        val index = reader.uint8() ?: 0
        val reply = ByteWriter(REPLY_CAPACITY).uint8(operation).uint8(index)
        when (operation) {
            TuningOperation.DESCRIBE_STRATEGY.code -> describeStrategy(index, reply)
            TuningOperation.SELECT_STRATEGY.code -> select(index, reply)
            TuningOperation.DESCRIBE_PARAMETER.code -> describeParameter(index, reply)
            TuningOperation.WRITE_PARAMETER.code -> write(index, reader.float32(), reply)
            else -> reply.status(TuningStatus.INVALID_REQUEST)
        }
        return reply.toByteArray()
    }

    private fun describeStrategy(
        index: Int,
        reply: ByteWriter,
    ) {
        val strategy = strategies.getOrNull(index) ?: return invalid(reply)
        reply
            .status(TuningStatus.ACCEPTED)
            .uint8(strategies.size)
            .uint8(active)
            .name(strategy.name)
    }

    private fun select(
        index: Int,
        reply: ByteWriter,
    ) {
        when {
            index !in strategies.indices -> reply.status(TuningStatus.INVALID_REQUEST)
            armed() -> reply.status(TuningStatus.REFUSED)
            else -> reply.status(TuningStatus.ACCEPTED).also { active = index }
        }
    }

    private fun describeParameter(
        index: Int,
        reply: ByteWriter,
    ) {
        val parameters = strategies[active].parameters
        val parameter = parameters.getOrNull(index) ?: return invalid(reply)
        reply
            .status(TuningStatus.ACCEPTED)
            .uint8(parameters.size)
            .float32(parameter.value)
            .float32(parameter.minimum)
            .float32(parameter.maximum)
            .name(parameter.name)
    }

    private fun write(
        index: Int,
        value: Float?,
        reply: ByteWriter,
    ) {
        val parameter = strategies[active].parameters.getOrNull(index)
        when {
            parameter == null || value == null -> reply.status(TuningStatus.INVALID_REQUEST)
            armed() -> reply.status(TuningStatus.REFUSED).float32(parameter.value)
            !value.isFinite() || value !in parameter.minimum..parameter.maximum ->
                reply.status(
                    TuningStatus.INVALID_REQUEST,
                )
            else -> reply.status(TuningStatus.ACCEPTED).float32(value).also { parameter.value = value }
        }
    }

    private fun ByteWriter.status(status: TuningStatus): ByteWriter = uint8(status.code)

    private fun invalid(reply: ByteWriter) {
        reply.status(TuningStatus.INVALID_REQUEST)
    }
}

internal fun ByteWriter.name(text: String): ByteWriter {
    val bytes = text.encodeToByteArray()
    uint8(bytes.size)
    bytes.forEach { uint8(it.toInt()) }
    return this
}
