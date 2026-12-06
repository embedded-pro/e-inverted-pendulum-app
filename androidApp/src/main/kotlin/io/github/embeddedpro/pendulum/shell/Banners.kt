package io.github.embeddedpro.pendulum.shell

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.embeddedpro.pendulum.R
import io.github.embeddedpro.pendulum.link.LinkFailure
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.session.CommandResult

/** The operator's actions on the banners. */
data class BannerEvents(
    val onClearFault: () -> Unit,
    val onStopReconnecting: () -> Unit,
    val onOpenConnect: () -> Unit,
)

/** The fault banner, then the link-loss banner, below the top bar of every screen. */
@Composable
fun Banners(
    state: BannerState,
    events: BannerEvents,
) {
    Column(
        modifier =
            Modifier
                .padding(
                    horizontal = dimensionResource(R.dimen.gutter),
                    vertical = dimensionResource(R.dimen.banner_gap),
                ).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap)),
    ) {
        state.fault?.let { FaultBannerView(it, events.onClearFault) }
        when (val link = state.link) {
            is LinkBanner.Reconnecting ->
                BannerCard(
                    stringResource(reconnectingText(link.balancing), link.attempt),
                    R.string.stop,
                    events.onStopReconnecting,
                )
            is LinkBanner.Ended ->
                BannerCard(
                    stringResource(R.string.banner_link_ended, stringResource(failureText(link.failure))),
                    R.string.open_connect,
                    events.onOpenConnect,
                )
            null -> Unit
        }
    }
}

@Composable
private fun FaultBannerView(
    fault: FaultBanner,
    onClearFault: () -> Unit,
) {
    val cause = fault.cause
    val text =
        when (cause) {
            is Coded.Known -> stringResource(R.string.banner_fault, stringResource(causeText(cause.value)))
            is Coded.Unknown -> stringResource(R.string.banner_fault_unknown, cause.raw)
        }
    val detail = fault.result?.let { stringResource(clearResultText(it)) }
    BannerCard(
        listOfNotNull(text, detail).joinToString("\n"),
        R.string.banner_clear_fault,
        onClearFault,
        enabled = !fault.clearing,
    )
}

@Composable
private fun BannerCard(
    text: String,
    @StringRes action: Int,
    onAction: () -> Unit,
    enabled: Boolean = true,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.gutter))) {
            Text(text, color = MaterialTheme.colorScheme.onErrorContainer)
            OutlinedButton(onClick = onAction, enabled = enabled) { Text(stringResource(action)) }
        }
    }
}

@StringRes
private fun reconnectingText(balancing: Boolean): Int =
    if (balancing) R.string.banner_reconnecting_balancing else R.string.banner_reconnecting_holding

@StringRes
private fun causeText(cause: FaultCause): Int =
    when (cause) {
        FaultCause.NONE -> R.string.cause_none
        FaultCause.FALL -> R.string.cause_fall
        FaultCause.DRIVER_FAULT -> R.string.cause_driver
        FaultCause.ESTIMATE_INVALID -> R.string.cause_estimate
        FaultCause.LOOP_STALLED -> R.string.cause_loop
        FaultCause.SELF_TEST_FAILED -> R.string.cause_self_test
        FaultCause.CALIBRATION_FAILED -> R.string.cause_calibration
    }

@StringRes
private fun clearResultText(result: CommandResult): Int =
    when (result) {
        CommandResult.Accepted -> R.string.banner_clear_accepted
        CommandResult.Refused -> R.string.banner_clear_refused
        CommandResult.Unknown -> R.string.banner_clear_unknown
        CommandResult.NotUsable -> R.string.banner_clear_not_usable
        is CommandResult.Failed -> errorText(result.error)
    }

@StringRes
private fun failureText(failure: LinkFailure): Int =
    when (failure) {
        is LinkFailure.ConnectFailed -> R.string.banner_failure_no_answer
        is LinkFailure.Incompatible -> R.string.banner_failure_incompatible
        LinkFailure.PairingFailed -> R.string.banner_failure_pairing
    }
