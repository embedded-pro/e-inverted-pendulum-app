package io.github.embeddedpro.pendulum.shell

import androidx.annotation.StringRes
import io.github.embeddedpro.pendulum.R
import io.github.embeddedpro.pendulum.link.TransportError

/** The words for a link error, for every screen. */
@StringRes
fun errorText(error: TransportError): Int =
    when (error) {
        TransportError.TIMEOUT -> R.string.error_timeout
        TransportError.DISCONNECTED -> R.string.error_disconnected
        TransportError.NOT_FOUND -> R.string.error_not_found
        TransportError.ENCRYPTION_FAILED -> R.string.error_encryption
        TransportError.PAIRING_FAILED -> R.string.error_pairing
        TransportError.OPERATION_FAILED -> R.string.error_operation
    }
