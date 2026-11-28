package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.RobotLink
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.CodecResult
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.CommandOutcome
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.protocol.ModeState
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.TelemetrySample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val MODE = CharacteristicId(RobotService.service, RobotService.mode)
private val TELEMETRY = CharacteristicId(RobotService.service, RobotService.telemetry)

/**
 * The robot as the user interface sees it; see the robot session design. All work runs in [scope],
 * which must run on one thread; call the commands from that thread too.
 */
class RobotSession(
    private val link: RobotLink,
    scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(SessionState(link = link.state.value))
    private var modeNotifications = 0

    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    init {
        scope.launch { link.state.collectLatest(::follow) }
    }

    /** Sends [command] and reports the robot's outcome, read back from the mode value. Never retried. */
    suspend fun command(command: ModeCommand): CommandResult {
        if (ProtocolFeature.MODE !in mutableState.value.features) return CommandResult.NotUsable
        val written = link.write(MODE, command.encode())
        if (written is TransportResult.Failure) return CommandResult.Failed(written.error)
        val frame =
            when (val read = link.read(MODE)) {
                is TransportResult.Failure -> return CommandResult.Failed(read.error)
                is TransportResult.Success -> read.value
            }
        val mode = ModeState.decode(frame).valueOrNull() ?: return CommandResult.Unknown
        showMode(mode)
        return outcomeOf(mode, command)
    }

    private fun outcomeOf(
        mode: ModeState,
        command: ModeCommand,
    ): CommandResult =
        when {
            mode.lastCommand != Coded.Known(command) -> CommandResult.Unknown
            mode.outcome == Coded.Known(CommandOutcome.ACCEPTED) -> CommandResult.Accepted
            mode.outcome == Coded.Known(CommandOutcome.REFUSED) -> CommandResult.Refused
            else -> CommandResult.Unknown
        }

    private suspend fun follow(linkState: LinkState) {
        val features = usableFeatures(linkState)
        mutableState.update { previous ->
            if (linkState is LinkState.Ready) {
                previous.copy(link = linkState, features = features)
            } else {
                SessionState(link = linkState, droppedFrames = previous.droppedFrames)
            }
        }
        if (linkState !is LinkState.Ready) return
        coroutineScope {
            if (ProtocolFeature.TELEMETRY in features) launch { followTelemetry() }
            if (ProtocolFeature.MODE in features) followMode()
        }
    }

    private suspend fun followMode() {
        val frames = subscribeOrDisable(MODE, ProtocolFeature.MODE) ?: return
        coroutineScope {
            launch(start = CoroutineStart.UNDISPATCHED) {
                frames.collect { frame ->
                    modeNotifications++
                    accept(ModeState.decode(frame), ::showMode)
                }
            }
            readModeUnlessNotified()
        }
    }

    private suspend fun readModeUnlessNotified() {
        val notifiedBefore = modeNotifications
        val frame = link.read(MODE).valueOrNull() ?: return
        if (modeNotifications == notifiedBefore) accept(ModeState.decode(frame), ::showMode)
    }

    private suspend fun followTelemetry() {
        val frames = subscribeOrDisable(TELEMETRY, ProtocolFeature.TELEMETRY) ?: return
        frames.collect { frame -> accept(TelemetrySample.decode(frame), ::showTelemetry) }
    }

    /** Notifications on [id], or null after removing [feature] from the usable set when the subscription fails. */
    private suspend fun subscribeOrDisable(
        id: CharacteristicId,
        feature: ProtocolFeature,
    ): Flow<ByteArray>? =
        when (val subscribed = link.subscribe(id)) {
            is TransportResult.Success -> subscribed.value
            is TransportResult.Failure -> {
                mutableState.update { it.copy(features = it.features - feature) }
                null
            }
        }

    private fun showMode(mode: ModeState) = mutableState.update { it.copy(mode = mode) }

    private fun showTelemetry(sample: TelemetrySample) = mutableState.update { it.copy(telemetry = sample) }

    private fun <T> accept(
        decoded: CodecResult<T>,
        onValue: (T) -> Unit,
    ) {
        when (decoded) {
            is CodecResult.Success -> onValue(decoded.value)
            is CodecResult.Failure -> mutableState.update { it.copy(droppedFrames = it.droppedFrames + 1) }
        }
    }
}
