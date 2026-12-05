package io.github.embeddedpro.pendulum.link

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.merge

/**
 * The platform [radio] with the [demo] robot beside it: a scan lists both, and a connect to [demoAddress]
 * goes to the demo. The radio's availability applies to both.
 */
class RoutingTransport(
    private val radio: Transport,
    private val demo: Transport,
    private val demoAddress: String,
) : Transport {
    override val availability: StateFlow<RadioAvailability> = radio.availability

    override fun scan(service: String): Flow<Advertisement> = merge(radio.scan(service), demo.scan(service))

    override suspend fun connect(address: String): TransportResult<Connection> =
        if (address == demoAddress) demo.connect(address) else radio.connect(address)
}
