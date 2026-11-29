package io.github.embeddedpro.pendulum.calibration

import io.github.embeddedpro.pendulum.protocol.AxisMap
import io.github.embeddedpro.pendulum.protocol.CalibrationValues
import io.github.embeddedpro.pendulum.protocol.WheelGeometry
import io.github.embeddedpro.pendulum.protocol.WheelSide
import io.github.embeddedpro.pendulum.protocol.WheelSign
import io.github.embeddedpro.pendulum.session.CalibrationResult
import io.github.embeddedpro.pendulum.session.CommandResult
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs

private const val MILLIMETRES_PER_METRE = 1_000.0f
private const val SHOWN_DIGITS = 6
private const val AXIS_COUNT = 3

/** One change the calibration screen can send. */
sealed interface CalibrationChange {
    data class Axes(
        val axes: AxisMap,
    ) : CalibrationChange

    data class Stillness(
        val limit: Float,
    ) : CalibrationChange

    data object CaptureUpright : CalibrationChange

    data class MotorSign(
        val wheel: WheelSide,
        val sign: WheelSign,
    ) : CalibrationChange

    data class EncoderSign(
        val wheel: WheelSide,
        val sign: WheelSign,
    ) : CalibrationChange

    data class Geometry(
        val geometry: WheelGeometry,
    ) : CalibrationChange
}

enum class GeometryField {
    RADIUS,
    TRACK,
    GEAR_RATIO,
}

/** The operator's edits before *Apply*: the axis map, and the numbers as typed; radius and track in mm. */
data class Drafts(
    val axes: AxisMap,
    val stillness: String,
    val radiusMm: String,
    val trackMm: String,
    val gearRatio: String,
) {
    val canApplyAxes: Boolean
        get() = setOf(axes.x, axes.y, axes.z).map { abs(it.code) }.toSet().size == AXIS_COUNT

    val stillnessValue: Float? get() = number(stillness)

    val geometryValue: WheelGeometry?
        get() {
            val radius = number(radiusMm) ?: return null
            val track = number(trackMm) ?: return null
            val gearRatio = number(gearRatio) ?: return null
            return WheelGeometry(radius / MILLIMETRES_PER_METRE, track / MILLIMETRES_PER_METRE, gearRatio)
        }

    /** These drafts after [change] was accepted: the sent group takes the robot's [values]; the rest is kept. */
    fun after(
        change: CalibrationChange,
        values: CalibrationValues,
    ): Drafts {
        val robot = of(values)
        return when (change) {
            is CalibrationChange.Axes -> copy(axes = robot.axes)
            is CalibrationChange.Stillness -> copy(stillness = robot.stillness)
            is CalibrationChange.Geometry ->
                copy(
                    radiusMm = robot.radiusMm,
                    trackMm = robot.trackMm,
                    gearRatio = robot.gearRatio,
                )
            CalibrationChange.CaptureUpright, is CalibrationChange.MotorSign, is CalibrationChange.EncoderSign -> this
        }
    }

    fun with(
        field: GeometryField,
        text: String,
    ): Drafts =
        when (field) {
            GeometryField.RADIUS -> copy(radiusMm = text)
            GeometryField.TRACK -> copy(trackMm = text)
            GeometryField.GEAR_RATIO -> copy(gearRatio = text)
        }

    companion object {
        fun of(values: CalibrationValues): Drafts {
            val geometry = values.wheels.geometry
            return Drafts(
                axes = values.axes,
                stillness = plain(values.stillnessLimit),
                radiusMm = plain(geometry.radius * MILLIMETRES_PER_METRE),
                trackMm = plain(geometry.track * MILLIMETRES_PER_METRE),
                gearRatio = plain(geometry.gearRatio),
            )
        }
    }
}

sealed interface CalibrationPhase {
    data object NotUsable : CalibrationPhase

    data object Loading : CalibrationPhase

    data class Failed(
        val reason: CalibrationResult.NotDone,
    ) : CalibrationPhase

    data class Shown(
        val values: CalibrationValues,
        val drafts: Drafts,
        val changing: Boolean = false,
    ) : CalibrationPhase {
        val canApplyAxes: Boolean get() = drafts.canApplyAxes
    }
}

/**
 * [message] is the last change that was not done; [recalibrate] asks for *Calibrate*; [calibrateResult]
 * is the outcome of the last *Calibrate* when the robot did not accept it.
 */
data class CalibrationState(
    val phase: CalibrationPhase,
    val armed: Boolean,
    val message: CalibrationResult.NotDone?,
    val recalibrate: Boolean,
    val calibrateResult: CommandResult? = null,
)

/** [text] as a finite number; a comma counts as the decimal point. */
internal fun number(text: String): Float? =
    text
        .trim()
        .replace(',', '.')
        .toFloatOrNull()
        ?.takeIf { it.isFinite() }

private fun plain(value: Float): String =
    BigDecimal(value.toDouble()).round(MathContext(SHOWN_DIGITS)).stripTrailingZeros().toPlainString()
