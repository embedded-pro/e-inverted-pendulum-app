package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.LinkDataPath
import io.github.embeddedpro.pendulum.link.RequestQueue
import io.github.embeddedpro.pendulum.link.TransportResult
import io.github.embeddedpro.pendulum.protocol.AxisMap
import io.github.embeddedpro.pendulum.protocol.CalibrationReply
import io.github.embeddedpro.pendulum.protocol.CalibrationRequest
import io.github.embeddedpro.pendulum.protocol.CalibrationStatus
import io.github.embeddedpro.pendulum.protocol.CalibrationValues
import io.github.embeddedpro.pendulum.protocol.CodecError
import io.github.embeddedpro.pendulum.protocol.CodecResult
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.WheelGeometry
import io.github.embeddedpro.pendulum.protocol.WheelSide
import io.github.embeddedpro.pendulum.protocol.WheelSign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Run-time calibration values of the robot; see the robot session design, Part F. Each accepted
 * change is followed by a read of every value, and nothing else goes between the two; a change gives
 * the values read after it. The robot decides whether a change is allowed in its mode.
 */
class CalibrationService internal constructor(
    link: LinkDataPath,
    scope: CoroutineScope,
    private val usable: () -> Boolean,
) {
    private val queue = RequestQueue(link, CharacteristicId(RobotService.service, RobotService.calibration), scope)
    private val operation = Mutex()

    /** Every calibration value. */
    suspend fun readAll(): CalibrationResult<CalibrationValues> = operation.withLock { read() }

    /** Maps each body axis to a sensor axis; a map must use each sensor axis once. */
    suspend fun setAxisMap(axes: AxisMap): CalibrationResult<CalibrationValues> =
        change(CalibrationRequest.SetAxisMap(axes))

    /** Gyroscope rate below which the robot counts as still, in rad/s. */
    suspend fun setStillness(limit: Float): CalibrationResult<CalibrationValues> =
        change(CalibrationRequest.SetStillness(limit))

    /** Pitch of the upright balance point, in rad. */
    suspend fun setUpright(offset: Float): CalibrationResult<CalibrationValues> =
        change(CalibrationRequest.SetUpright(offset))

    /** Makes the robot's present pitch the upright balance point. */
    suspend fun captureUpright(): CalibrationResult<CalibrationValues> = change(CalibrationRequest.CaptureUpright)

    /** Direction of the [wheel]'s motor. */
    suspend fun setMotorSign(
        wheel: WheelSide,
        sign: WheelSign,
    ): CalibrationResult<CalibrationValues> = change(CalibrationRequest.SetMotorSign(wheel, sign))

    /** Direction of the [wheel]'s encoder. */
    suspend fun setEncoderSign(
        wheel: WheelSide,
        sign: WheelSign,
    ): CalibrationResult<CalibrationValues> = change(CalibrationRequest.SetEncoderSign(wheel, sign))

    /** Wheel radius, track and gear ratio. */
    suspend fun setGeometry(geometry: WheelGeometry): CalibrationResult<CalibrationValues> =
        change(CalibrationRequest.SetGeometry(geometry))

    private suspend fun change(request: CalibrationRequest): CalibrationResult<CalibrationValues> =
        operation.withLock {
            when (val changed = exchange(request)) {
                is CalibrationResult.NotDone -> changed
                is CalibrationResult.Done ->
                    when (val values = read()) {
                        is CalibrationResult.NotDone -> CalibrationResult.AcceptedUnread(values)
                        is CalibrationResult.Done -> values
                    }
            }
        }

    private suspend fun read(): CalibrationResult<CalibrationValues> =
        when (val reply = exchange(CalibrationRequest.ReadAll)) {
            is CalibrationResult.NotDone -> reply
            is CalibrationResult.Done ->
                reply.value?.let { CalibrationResult.Done(it) } ?: CalibrationResult.Malformed(CodecError.BAD_VALUE)
        }

    /** The reply's values on acceptance; null when an accepted reply carries none. */
    private suspend fun exchange(request: CalibrationRequest): CalibrationResult<CalibrationValues?> {
        if (!usable()) return CalibrationResult.NotUsable
        val bytes =
            when (val encoded = request.encode()) {
                is CodecResult.Failure -> return CalibrationResult.Rejected(encoded.error)
                is CodecResult.Success -> encoded.value
            }
        val frame =
            when (val replied = queue.request(bytes)) {
                is TransportResult.Failure -> return CalibrationResult.Failed(replied.error)
                is TransportResult.Success -> replied.value
            }
        val reply =
            when (val decoded = CalibrationReply.decode(request, frame)) {
                is CodecResult.Failure -> return CalibrationResult.Malformed(decoded.error)
                is CodecResult.Success -> decoded.value
            }
        return if (reply.status == Coded.Known(CalibrationStatus.ACCEPTED)) {
            CalibrationResult.Done(reply.values)
        } else {
            CalibrationResult.Refused(reply.status)
        }
    }
}
