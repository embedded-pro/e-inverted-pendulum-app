package io.github.embeddedpro.pendulum.calibration

import io.github.embeddedpro.pendulum.protocol.CalibrationValues
import io.github.embeddedpro.pendulum.protocol.ModeCommand
import io.github.embeddedpro.pendulum.session.CalibrationResult
import io.github.embeddedpro.pendulum.session.CommandResult
import io.github.embeddedpro.pendulum.session.RobotSession
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.flow.StateFlow

/** The calibration screen's view of the app's robot session. */
class RobotCalibration(
    private val session: RobotSession,
) : CalibrationPort {
    override val state: StateFlow<SessionState> = session.state

    override suspend fun readAll(): CalibrationResult<CalibrationValues> = session.calibration.readAll()

    override suspend fun change(change: CalibrationChange): CalibrationResult<CalibrationValues> {
        val service = session.calibration
        return when (change) {
            is CalibrationChange.Axes -> service.setAxisMap(change.axes)
            is CalibrationChange.Stillness -> service.setStillness(change.limit)
            CalibrationChange.CaptureUpright -> service.captureUpright()
            is CalibrationChange.MotorSign -> service.setMotorSign(change.wheel, change.sign)
            is CalibrationChange.EncoderSign -> service.setEncoderSign(change.wheel, change.sign)
            is CalibrationChange.Geometry -> service.setGeometry(change.geometry)
        }
    }

    override suspend fun calibrate(): CommandResult = session.command(ModeCommand.CALIBRATE)
}
