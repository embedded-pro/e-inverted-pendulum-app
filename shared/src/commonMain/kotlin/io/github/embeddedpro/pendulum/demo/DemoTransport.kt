package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.link.Advertisement
import io.github.embeddedpro.pendulum.link.Connection
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.link.Transport
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.RobotService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow

private const val ADVERTISING_INTERVAL_MS = 500L
private const val CONNECT_DELAY_MS = 300L
private const val SIGNAL_STRENGTH_DBM = -55
private const val NAME = "Pendulum demo"

/**
 * A simulated robot behind the transport interface; see the demo transport design. Each connection's
 * simulation runs in [scope] until the connection ends.
 */
class DemoTransport(
    private val scope: CoroutineScope,
) : Transport {
    override val availability: StateFlow<RadioAvailability> =
        MutableStateFlow(RadioAvailability.AVAILABLE).asStateFlow()

    override fun scan(service: String): Flow<Advertisement> =
        if (service != RobotService.service) {
            emptyFlow()
        } else {
            flow {
                while (true) {
                    emit(Advertisement(ADDRESS, NAME, SIGNAL_STRENGTH_DBM))
                    delay(ADVERTISING_INTERVAL_MS)
                }
            }
        }

    override suspend fun connect(address: String): TransportResult<Connection> {
        if (address != ADDRESS) return TransportResult.Failure(TransportError.OPERATION_FAILED)
        delay(CONNECT_DELAY_MS)
        return TransportResult.Success(DemoConnection(ADDRESS, scope))
    }

    companion object {
        /** Address of the one demo robot. */
        const val ADDRESS = "02:00:00:00:00:01"
    }
}
