package io.github.embeddedpro.pendulum.demo

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.Connection
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.DeviceInformationService
import io.github.embeddedpro.pendulum.protocol.ProtocolVersion
import io.github.embeddedpro.pendulum.protocol.RobotService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val PAIRING_DELAY_MS = 300L
private const val LARGEST_MTU = 247
private const val MODE_TICK_MS = 40L
private const val TELEMETRY_TICK_MS = 50L
private const val NOTIFICATION_BUFFER = 64

private val MODE = CharacteristicId(RobotService.service, RobotService.mode)
private val MOTION = CharacteristicId(RobotService.service, RobotService.motion)
private val TELEMETRY = CharacteristicId(RobotService.service, RobotService.telemetry)
private val TUNING = CharacteristicId(RobotService.service, RobotService.tuning)
private val CALIBRATION = CharacteristicId(RobotService.service, RobotService.calibration)
private val NOTIFYING = setOf(MODE, TELEMETRY, TUNING, CALIBRATION)

private val deviceInformation =
    mapOf(
        DeviceInformationService.softwareRevision to with(ProtocolVersion.SUPPORTED) { "$major.$minor" },
        DeviceInformationService.firmwareRevision to "demo",
        DeviceInformationService.manufacturerName to "embedded-pro",
        DeviceInformationService.modelNumber to "Demo",
    ).mapKeys { CharacteristicId(DeviceInformationService.service, it.key) }

/** One link to the demo robot. One lock orders every operation and tick, so any thread may call it. */
internal class DemoConnection(
    override val address: String,
    scope: CoroutineScope,
) : Connection {
    private val job = SupervisorJob(scope.coroutineContext[Job])
    private val lock = Mutex()
    private val connected = MutableStateFlow(true)
    private val notifications =
        MutableSharedFlow<Pair<CharacteristicId, ByteArray>?>(
            extraBufferCapacity = NOTIFICATION_BUFFER,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    private val robot: DemoRobot = DemoRobot { calibration.uprightOffset }
    private val calibration = DemoCalibration(armed = { robot.isArmed }, pitch = { robot.pitch })
    private val tuning = DemoTuning(armed = { robot.isArmed })

    override val isConnected: StateFlow<Boolean> = connected.asStateFlow()

    init {
        val ticks = CoroutineScope(scope.coroutineContext + job)
        ticks.launch { every(MODE_TICK_MS) { robot.publishMode()?.let { notify(MODE, it) } } }
        ticks.launch { every(TELEMETRY_TICK_MS) { notify(TELEMETRY, robot.advance(TELEMETRY_TICK_MS)) } }
    }

    override suspend fun read(id: CharacteristicId): TransportResult<ByteArray> =
        whileConnected {
            when (id) {
                MODE -> TransportResult.Success(robot.readableMode())
                else ->
                    deviceInformation[id]?.let { TransportResult.Success(it.encodeToByteArray()) }
                        ?: TransportResult.Failure(TransportError.NOT_FOUND)
            }
        }

    override suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> =
        whileConnected {
            when (id) {
                MODE -> TransportResult.Success(robot.command(value))
                TUNING -> TransportResult.Success(notify(TUNING, tuning.answer(value)))
                CALIBRATION -> TransportResult.Success(notify(CALIBRATION, calibration.answer(value)))
                else -> TransportResult.Failure(TransportError.NOT_FOUND)
            }
        }

    override suspend fun writeWithoutResponse(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> =
        whileConnected {
            val isMotion = id == MOTION
            if (isMotion) {
                TransportResult.Success(
                    robot.motion(value),
                )
            } else {
                TransportResult.Failure(TransportError.NOT_FOUND)
            }
        }

    override suspend fun subscribe(id: CharacteristicId): TransportResult<Flow<ByteArray>> =
        whileConnected {
            if (id !in NOTIFYING) return@whileConnected TransportResult.Failure(TransportError.NOT_FOUND)
            TransportResult.Success(
                notifications
                    .onSubscription { if (!connected.value) emit(null) }
                    .transformWhile { notification ->
                        if (notification?.first == id) emit(notification.second)
                        notification != null
                    },
            )
        }

    override suspend fun encrypt(): TransportResult<Unit> {
        delay(PAIRING_DELAY_MS)
        return whileConnected { TransportResult.Success(Unit) }
    }

    override suspend fun removeBond(): TransportResult<Unit> = whileConnected { TransportResult.Success(Unit) }

    override suspend fun requestMtu(bytes: Int): TransportResult<Int> =
        whileConnected { TransportResult.Success(minOf(bytes, LARGEST_MTU)) }

    override suspend fun disconnect() {
        lock.withLock {
            if (!connected.value) return
            connected.value = false
            job.cancel()
            notifications.tryEmit(null)
        }
    }

    private suspend fun <T> whileConnected(operation: () -> TransportResult<T>): TransportResult<T> =
        lock.withLock { if (connected.value) operation() else TransportResult.Failure(TransportError.DISCONNECTED) }

    private fun notify(
        id: CharacteristicId,
        value: ByteArray,
    ) {
        notifications.tryEmit(id to value)
    }

    private suspend fun every(
        periodMs: Long,
        tick: () -> Unit,
    ) {
        while (true) {
            delay(periodMs)
            lock.withLock { if (connected.value) tick() }
        }
    }
}
