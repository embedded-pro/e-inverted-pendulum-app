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
import kotlinx.coroutines.Job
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
private const val BACKGROUND_LINK_MS = 60_000L

/**
 * The robot as the user interface sees it; see the robot session design. Following the link and
 * driving run in [scope], which must run on one thread; call the driving and lifecycle functions from
 * that thread. Commands may be called from any thread.
 */
class RobotSession(
    private val link: RobotLink,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(SessionState(link = link.state.value))
    private var modeNotifications = 0
    private val commandInFlight = Mutex()
    private val driver = Driver(link, scope)
    private var foreground = true
    private var backgroundTimer: Job? = null

    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    init {
        scope.launch { link.state.collectLatest(::follow) }
    }

    /**
     * Drives with [velocity] in m/s and [yawRate] in rad/s from the next tick, at 20 Hz. Ignored in the
     * background, when motion is not usable, or when a setpoint is outside the robot's range.
     */
    fun drive(
        velocity: Float,
        yawRate: Float,
    ) {
        if (foreground && ProtocolFeature.MOTION in mutableState.value.features) {
            driver.drive(MotionCommand(velocity, yawRate))
        }
    }

    /** The operator let go: ramp the setpoints to zero at the robot's decay rate, then send nothing. */
    fun release() = driver.release()

    /** The app left the foreground: stop driving now, and end the link after 60 s. */
    fun onBackground() {
        foreground = false
        driver.stop()
        backgroundTimer?.cancel()
        backgroundTimer =
            scope.launch {
                delay(BACKGROUND_LINK_MS)
                link.disconnect()
            }
    }

    /** The app returned: keep the link. Driving needs a new touch. */
    fun onForeground() {
        foreground = true
        backgroundTimer?.cancel()
        backgroundTimer = null
    }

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
        if (linkState !is LinkState.Ready) return driver.stop()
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
