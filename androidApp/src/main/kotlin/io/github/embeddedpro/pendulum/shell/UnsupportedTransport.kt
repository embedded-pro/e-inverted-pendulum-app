package io.github.embeddedpro.pendulum.shell

import io.github.embeddedpro.pendulum.link.Advertisement
import io.github.embeddedpro.pendulum.link.Connection
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.link.Transport
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.link.TransportResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow

/** A radio that is never available: the app's transport until a real or demo transport exists. */
class UnsupportedTransport : Transport {
    override val availability: StateFlow<RadioAvailability> =
        MutableStateFlow(RadioAvailability.UNSUPPORTED).asStateFlow()

    override fun scan(service: String): Flow<Advertisement> = emptyFlow()

    override suspend fun connect(address: String): TransportResult<Connection> =
        TransportResult.Failure(TransportError.OPERATION_FAILED)
}
