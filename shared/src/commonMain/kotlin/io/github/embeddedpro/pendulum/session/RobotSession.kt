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
import io.github.embeddedpro.pendulum.protocol.MotionCommand
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.TelemetrySample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val MODE = CharacteristicId(RobotService.service, RobotService.mode)
private val TELEMETRY = CharacteristicId(RobotService.service, RobotService.telemetry)
private const val READ_BACK_INTERVAL_MS = 50L
private const val READ_BACK_ATTEMPTS = 4

/**
 * The robot as the user interface sees it; see the robot session design. Following the link and
 * driving run in [scope], which must run on one thread. Every public call may come from any thread.
 */
class RobotSession(
    private val link: RobotLink,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(SessionState(link = link.state.value))
    private var modeNotifications = 0
    private val commandInFlight = Mutex()
    private val driving = DriveController(link, scope) { ProtocolFeature.MOTION in mutableState.value.features }

    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    /** Strategies and parameters; refused before sending when tuning is not usable. */
    val tuning = TuningService(link, scope) { ProtocolFeature.TUNING in mutableState.value.features }

    /** Calibration values; refused before sending when calibration is not usable. */
    val calibration = CalibrationService(link, scope) { ProtocolFeature.CALIBRATION in mutableState.value.features }

    init {
        scope.launch { link.state.collectLatest(::follow) }
    }

    /**
     * Drives with [velocity] in m/s and [yawRate] in rad/s from the next tick, at 20 Hz. Ignored in the
     * background, when motion is not usable, when a setpoint is outside the robot's range, or after an
     * interruption until [release].
     */
    fun drive(
        velocity: Float,
        yawRate: Float,
    ) = driving.drive(MotionCommand(velocity, yawRate))

    /** The operator let go: ramp the setpoints to zero at the robot's decay rate, then send nothing. */
    fun release() = driving.release()

    /** The app left the foreground: stop driving now, and end the link after 60 s. */
    fun onBackground() = driving.onBackground()

    /** The app returned: keep the link. Driving needs a new touch. */
    fun onForeground() = driving.onForeground()

    /**
     * Sends [command] and reports the robot's outcome, read back from the mode value. One command is in
     * flight at a time. The robot updates the readable value on its next tick, so the first read waits
     * one tick and a stale read is read again, at most four times. The command is never written again.
     * The shown mode comes from the mode notification, not from this read.
     */
    suspend fun command(command: ModeCommand): CommandResult =
        commandInFlight.withLock {
            if (ProtocolFeature.MODE !in mutableState.value.features) return CommandResult.NotUsable
            val written = link.write(MODE, command.encode())
            if (written is TransportResult.Failure) return CommandResult.Failed(written.error)
            readOutcome(command)
        }

    private suspend fun readOutcome(command: ModeCommand): CommandResult {
        repeat(READ_BACK_ATTEMPTS) {
            delay(READ_BACK_INTERVAL_MS)
            val frame =
                when (val read = link.read(MODE)) {
                    is TransportResult.Failure -> return CommandResult.Failed(read.error)
                    is TransportResult.Success -> read.value
                }
            val mode = decodeCounted(frame) ?: return@repeat
            if (mode.lastCommand == Coded.Known(command)) return outcomeOf(mode)
        }
        return CommandResult.Unknown
    }

    private fun decodeCounted(frame: ByteArray): ModeState? {
        var decoded: ModeState? = null
        accept(ModeState.decode(frame)) { decoded = it }
        return decoded
    }

    private fun outcomeOf(mode: ModeState): CommandResult =
        when (mode.outcome) {
            Coded.Known(CommandOutcome.ACCEPTED) -> CommandResult.Accepted
            Coded.Known(CommandOutcome.REFUSED) -> CommandResult.Refused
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
        if (linkState !is LinkState.Ready) return driving.linkLost()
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
                driving.linkLost()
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
        driving.linkLost()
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
