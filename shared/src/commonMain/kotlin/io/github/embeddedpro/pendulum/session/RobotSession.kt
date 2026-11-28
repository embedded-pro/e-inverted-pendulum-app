package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.RobotLink
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.CodecResult
import io.github.embeddedpro.pendulum.protocol.ModeState
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.TelemetrySample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val MODE = CharacteristicId(RobotService.service, RobotService.mode)
private val TELEMETRY = CharacteristicId(RobotService.service, RobotService.telemetry)

/** The robot as the user interface sees it; see the robot session design. All work runs in [scope]. */
class RobotSession(
    private val link: RobotLink,
    scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(SessionState(link = link.state.value))

    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    init {
        scope.launch { link.state.collectLatest(::follow) }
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
            launch { observe(MODE, ModeState::decode) { mode -> mutableState.update { it.copy(mode = mode) } } }
            if (ProtocolFeature.TELEMETRY in features) {
                launch {
                    observe(
                        TELEMETRY,
                        TelemetrySample::decode,
                    ) { sample -> mutableState.update { it.copy(telemetry = sample) } }
                }
            }
            readModeOnce()
        }
    }

    private suspend fun readModeOnce() {
        val frame = link.read(MODE).valueOrNull() ?: return
        accept(ModeState.decode(frame)) { mode -> mutableState.update { it.copy(mode = mode) } }
    }

    private suspend fun <T> observe(
        id: CharacteristicId,
        decode: (ByteArray) -> CodecResult<T>,
        onValue: (T) -> Unit,
    ) {
        val frames =
            when (val subscribed = link.subscribe(id)) {
                is TransportResult.Failure -> return
                is TransportResult.Success -> subscribed.value
            }
        frames.collect { frame -> accept(decode(frame), onValue) }
    }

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
