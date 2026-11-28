package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class ModeTest {
    @Test
    fun encodesArm() {
        assertContentEquals(bytes(1), ModeCommand.ARM.encode())
    }

    @Test
    fun encodesDisarm() {
        assertContentEquals(bytes(2), ModeCommand.DISARM.encode())
    }

    @Test
    fun encodesClearFault() {
        assertContentEquals(bytes(3), ModeCommand.CLEAR_FAULT.encode())
    }

    @Test
    fun encodesCalibrate() {
        assertContentEquals(bytes(4), ModeCommand.CALIBRATE.encode())
    }

    @Test
    fun decodesInitModeAndNoCommandYet() {
        assertEquals(
            state(RobotMode.INIT, FaultCause.NONE, null, CommandOutcome.NONE_YET),
            ModeState.decode(bytes(0, 0, 0, 0)),
        )
    }

    @Test
    fun decodesCalibratingModeFallAndAcceptedArm() {
        assertEquals(
            state(RobotMode.CALIBRATING, FaultCause.FALL, ModeCommand.ARM, CommandOutcome.ACCEPTED),
            ModeState.decode(bytes(1, 1, 1, 1)),
        )
    }

    @Test
    fun decodesIdleModeDriverFaultAndRefusedDisarm() {
        assertEquals(
            state(RobotMode.IDLE, FaultCause.DRIVER_FAULT, ModeCommand.DISARM, CommandOutcome.REFUSED),
            ModeState.decode(bytes(2, 2, 2, 2)),
        )
    }

    @Test
    fun decodesArmedModeEstimateInvalidAndClearFault() {
        assertEquals(
            state(RobotMode.ARMED, FaultCause.ESTIMATE_INVALID, ModeCommand.CLEAR_FAULT, CommandOutcome.ACCEPTED),
            ModeState.decode(bytes(3, 3, 3, 1)),
        )
    }

    @Test
    fun decodesFaultModeLoopStalledAndCalibrate() {
        assertEquals(
            state(RobotMode.FAULT, FaultCause.LOOP_STALLED, ModeCommand.CALIBRATE, CommandOutcome.REFUSED),
            ModeState.decode(bytes(4, 4, 4, 2)),
        )
    }

    @Test
    fun decodesSelfTestFailedCause() {
        assertEquals(
            state(RobotMode.FAULT, FaultCause.SELF_TEST_FAILED, ModeCommand.ARM, CommandOutcome.REFUSED),
            ModeState.decode(bytes(4, 5, 1, 2)),
        )
    }

    @Test
    fun decodesCalibrationFailedCause() {
        assertEquals(
            state(RobotMode.FAULT, FaultCause.CALIBRATION_FAILED, ModeCommand.CALIBRATE, CommandOutcome.REFUSED),
            ModeState.decode(bytes(4, 6, 4, 2)),
        )
    }

    @Test
    fun keepsRawValueOfUnknownCodes() {
        assertEquals(
            CodecResult.Success(ModeState(Coded.Unknown(9), Coded.Unknown(7), Coded.Unknown(5), Coded.Unknown(255))),
            ModeState.decode(bytes(9, 7, 5, 255)),
        )
    }

    @Test
    fun reportsShortFrame() {
        assertEquals(CodecResult.Failure(CodecError.TOO_SHORT), ModeState.decode(bytes(3, 0, 1)))
    }

    @Test
    fun reportsLongFrame() {
        assertEquals(CodecResult.Failure(CodecError.TOO_LONG), ModeState.decode(bytes(3, 0, 1, 1, 0)))
    }

    private fun state(
        mode: RobotMode,
        cause: FaultCause,
        lastCommand: ModeCommand?,
        outcome: CommandOutcome,
    ): CodecResult<ModeState> =
        CodecResult.Success(
            ModeState(
                Coded.Known(mode),
                Coded.Known(cause),
                lastCommand?.let { Coded.Known(it) },
                Coded.Known(outcome),
            ),
        )
}
