package io.github.embeddedpro.pendulum.connect

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import io.github.embeddedpro.pendulum.R
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.shell.PendulumTheme
import io.github.embeddedpro.pendulum.shell.PermissionState

private const val MAX_BARS = 4

/** The operator's actions on the connect screen. */
data class ConnectEvents(
    val onScan: () -> Unit,
    val onRobot: (String) -> Unit,
    val onEnd: () -> Unit,
    val onOpenSettings: () -> Unit,
)

@Composable
fun ConnectScreen(
    state: ConnectState,
    events: ConnectEvents,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(
                    rememberScrollState(),
                ).padding(dimensionResource(R.dimen.gutter)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap)),
    ) {
        Text(stringResource(R.string.screen_connect), style = MaterialTheme.typography.headlineSmall)
        noticeText(state.notice)?.let { Text(stringResource(it)) }
        if (state.notice == Notice.PERMISSION_BLOCKED) {
            OutlinedButton(onClick = events.onOpenSettings) { Text(stringResource(R.string.open_settings)) }
        }
        PhaseView(state, events)
    }
}

@Composable
private fun PhaseView(
    state: ConnectState,
    events: ConnectEvents,
) {
    when (val phase = state.phase) {
        ConnectPhase.Unavailable -> ScanButton(state.notice != Notice.UNSUPPORTED, events.onScan)
        is ConnectPhase.Idle -> IdleView(phase, state.notice != Notice.UNSUPPORTED, events)
        is ConnectPhase.Scanning -> ScanningView(phase, events)
        is ConnectPhase.Linking -> LinkingView(phase, events.onEnd)
        is ConnectPhase.Ready -> LinkDetailsView(phase.details, events.onEnd)
        is ConnectPhase.Reconnecting -> ReconnectingView(phase, events.onEnd)
    }
}

@Composable
private fun ScanButton(
    enabled: Boolean,
    onScan: () -> Unit,
) {
    Button(onClick = onScan, enabled = enabled) { Text(stringResource(R.string.scan)) }
}

@Composable
private fun IdleView(
    phase: ConnectPhase.Idle,
    canScan: Boolean,
    events: ConnectEvents,
) {
    phase.failure?.let { Text(failureText(it), color = MaterialTheme.colorScheme.error) }
    ScanButton(canScan, events.onScan)
    RobotList(phase.robots, events.onRobot)
}

@Composable
private fun ScanningView(
    phase: ConnectPhase.Scanning,
    events: ConnectEvents,
) {
    Text(stringResource(R.string.scanning))
    OutlinedButton(onClick = events.onEnd) { Text(stringResource(R.string.stop)) }
    RobotList(phase.robots, events.onRobot)
}

@Composable
private fun RobotList(
    robots: List<FoundRobot>,
    onRobot: (String) -> Unit,
) {
    robots.forEach { robot ->
        Card(modifier = Modifier.fillMaxWidth().clickable { onRobot(robot.address) }) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(dimensionResource(R.dimen.gutter)),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        robot.name ?: stringResource(R.string.unnamed_robot),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(robot.address, style = MaterialTheme.typography.bodySmall)
                }
                SignalBars(robot.bars)
            }
        }
    }
}

@Composable
private fun SignalBars(bars: Int) {
    val description = stringResource(R.string.signal_bars, bars)
    Row(
        modifier = Modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.bar_gap)),
        verticalAlignment = Alignment.Bottom,
    ) {
        (1..MAX_BARS).forEach { bar ->
            val color = if (bar <= bars) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
            Box(
                Modifier
                    .width(dimensionResource(R.dimen.bar_width))
                    .height(dimensionResource(R.dimen.bar_step) * bar)
                    .background(color),
            )
        }
    }
}

@Composable
private fun LinkingView(
    phase: ConnectPhase.Linking,
    onCancel: () -> Unit,
) {
    Text(stringResource(stepText(phase.step), phase.address))
    if (phase.step == LinkStep.PAIRING) Text(stringResource(R.string.pairing_dialog_hint))
    OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
}

@Composable
private fun ReconnectingView(
    phase: ConnectPhase.Reconnecting,
    onStop: () -> Unit,
) {
    Text(stringResource(R.string.reconnecting_attempt, phase.address, phase.attempt))
    OutlinedButton(onClick = onStop) { Text(stringResource(R.string.stop)) }
}

@Composable
private fun LinkDetailsView(
    details: LinkDetails,
    onDisconnect: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(dimensionResource(R.dimen.gutter)),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.gap)),
        ) {
            DetailRow(R.string.detail_model, details.identity.model)
            DetailRow(R.string.detail_manufacturer, details.identity.manufacturer)
            DetailRow(R.string.detail_firmware, details.identity.firmwareRevision)
            DetailRow(R.string.detail_protocol, details.identity.softwareRevision)
            DetailRow(R.string.detail_mtu, details.mtu.toString())
            details.features.forEach { FeatureLine(it) }
        }
    }
    Button(onClick = onDisconnect) { Text(stringResource(R.string.disconnect)) }
}

@Composable
private fun DetailRow(
    @StringRes label: Int,
    value: String?,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(label))
        Text(value ?: stringResource(R.string.not_published))
    }
}

@Composable
private fun FeatureLine(row: FeatureRow) {
    val status =
        when {
            row.usable -> stringResource(R.string.feature_usable)
            row.neededMtu != null -> stringResource(R.string.feature_needs_mtu, row.neededMtu)
            else -> stringResource(R.string.feature_not_usable)
        }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(featureText(row.feature)))
        Text(status)
    }
}

@Composable
private fun failureText(failure: FailureMessage): String =
    when (failure) {
        FailureMessage.NoAnswer -> stringResource(R.string.failure_no_answer)
        is FailureMessage.OtherMajor -> otherMajorText(failure)
        FailureMessage.FirmwareTooOld -> stringResource(R.string.failure_firmware_too_old)
        is FailureMessage.UnreadableVersion ->
            stringResource(R.string.failure_unreadable_version, failure.text ?: stringResource(R.string.not_published))
        FailureMessage.PairingFailed -> stringResource(R.string.failure_pairing)
    }

@Composable
private fun otherMajorText(failure: FailureMessage.OtherMajor): String {
    val text =
        if (failure.updateApp) {
            R.string.failure_other_major_update_app
        } else {
            R.string.failure_other_major_update_firmware
        }
    return stringResource(text, failure.robot, failure.app)
}

private fun noticeText(notice: Notice): Int? =
    when (notice) {
        Notice.NONE -> null
        Notice.PERMISSION_DENIED -> R.string.notice_permission_denied
        Notice.PERMISSION_BLOCKED -> R.string.notice_permission_blocked
        Notice.RADIO_OFF -> R.string.notice_radio_off
        Notice.UNSUPPORTED -> R.string.notice_unsupported
    }

private fun stepText(step: LinkStep): Int =
    when (step) {
        LinkStep.CONNECTING -> R.string.step_connecting
        LinkStep.CHECKING_VERSION -> R.string.step_checking_version
        LinkStep.PAIRING -> R.string.step_pairing
        LinkStep.AGREEING_MTU -> R.string.step_agreeing_mtu
    }

private fun featureText(feature: ProtocolFeature): Int =
    when (feature) {
        ProtocolFeature.MOTION -> R.string.feature_motion
        ProtocolFeature.MODE -> R.string.feature_mode
        ProtocolFeature.TELEMETRY -> R.string.feature_telemetry
        ProtocolFeature.TUNING -> R.string.feature_tuning
        ProtocolFeature.CALIBRATION -> R.string.feature_calibration
    }

private val previewEvents = ConnectEvents({}, {}, {}, {})

@Preview
@Composable
private fun ConnectScreenScanningPreview() {
    PendulumTheme {
        ConnectScreen(
            ConnectState(
                PermissionState.GRANTED,
                RadioAvailability.AVAILABLE,
                ConnectPhase.Scanning(listOf(FoundRobot("02:00:00:00:00:01", "Pendulum demo", 4))),
            ),
            previewEvents,
        )
    }
}
