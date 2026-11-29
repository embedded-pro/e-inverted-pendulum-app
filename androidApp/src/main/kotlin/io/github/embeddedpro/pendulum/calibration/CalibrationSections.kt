package io.github.embeddedpro.pendulum.calibration

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import io.github.embeddedpro.pendulum.R
import io.github.embeddedpro.pendulum.protocol.SignedAxis
import io.github.embeddedpro.pendulum.protocol.WheelSide
import io.github.embeddedpro.pendulum.protocol.WheelSign
import io.github.embeddedpro.pendulum.protocol.WheelValues

private const val DEGREES_PER_RADIAN = (180.0 / Math.PI).toFloat()

@Composable
internal fun AxisSection(
    drafts: Drafts,
    enabled: Boolean,
    actions: CalibrationActions,
) = Section(R.string.calibration_axes) {
    val axes = drafts.axes
    AxisRow(stringResource(R.string.calibration_body_x), axes.x, enabled) { actions.onAxes(axes.copy(x = it)) }
    AxisRow(stringResource(R.string.calibration_body_y), axes.y, enabled) { actions.onAxes(axes.copy(y = it)) }
    AxisRow(stringResource(R.string.calibration_body_z), axes.z, enabled) { actions.onAxes(axes.copy(z = it)) }
    if (!drafts.canApplyAxes) Text(stringResource(R.string.calibration_axes_once))
    Button(onClick = actions::onApplyAxes, enabled = enabled && drafts.canApplyAxes) {
        Text(stringResource(R.string.calibration_apply))
    }
}

@Composable
private fun AxisRow(
    label: String,
    axis: SignedAxis,
    enabled: Boolean,
    onPick: (SignedAxis) -> Unit,
) = LabelledRow(label) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = enabled) { Text(axisText(axis)) }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        SignedAxis.entries.forEach { choice ->
            DropdownMenuItem(text = { Text(axisText(choice)) }, onClick = {
                open = false
                onPick(choice)
            })
        }
    }
}

@Composable
internal fun StillnessSection(
    drafts: Drafts,
    enabled: Boolean,
    actions: CalibrationActions,
) = Section(R.string.calibration_stillness) {
    NumberField(drafts.stillness, stringResource(R.string.calibration_stillness_unit), enabled, actions::onStillness)
    Button(onClick = actions::onApplyStillness, enabled = enabled && drafts.stillnessValue != null) {
        Text(stringResource(R.string.calibration_apply))
    }
}

@Composable
internal fun UprightSection(
    offset: Float,
    enabled: Boolean,
    onCapture: () -> Unit,
) = Section(R.string.calibration_upright) {
    Text(stringResource(R.string.calibration_upright_value, offset * DEGREES_PER_RADIAN))
    Text(stringResource(R.string.calibration_upright_hint))
    Button(onClick = onCapture, enabled = enabled) { Text(stringResource(R.string.calibration_capture)) }
}

@Composable
internal fun SignSection(
    wheels: WheelValues,
    enabled: Boolean,
    actions: CalibrationActions,
) = Section(R.string.calibration_signs) {
    SignRow(stringResource(R.string.calibration_motor_left), wheels.motorSign.left, enabled) {
        actions.onMotorSign(WheelSide.LEFT, it)
    }
    SignRow(stringResource(R.string.calibration_motor_right), wheels.motorSign.right, enabled) {
        actions.onMotorSign(WheelSide.RIGHT, it)
    }
    SignRow(stringResource(R.string.calibration_encoder_left), wheels.encoderSign.left, enabled) {
        actions.onEncoderSign(WheelSide.LEFT, it)
    }
    SignRow(stringResource(R.string.calibration_encoder_right), wheels.encoderSign.right, enabled) {
        actions.onEncoderSign(WheelSide.RIGHT, it)
    }
}

@Composable
private fun SignRow(
    label: String,
    sign: WheelSign,
    enabled: Boolean,
    onSign: (WheelSign) -> Unit,
) = LabelledRow(label) {
    Switch(
        checked = sign == WheelSign.INVERTED,
        onCheckedChange = { onSign(if (it) WheelSign.INVERTED else WheelSign.NORMAL) },
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
internal fun GeometrySection(
    drafts: Drafts,
    enabled: Boolean,
    actions: CalibrationActions,
) = Section(R.string.calibration_geometry) {
    NumberField(drafts.radiusMm, stringResource(R.string.calibration_radius), enabled) {
        actions.onGeometry(GeometryField.RADIUS, it)
    }
    NumberField(drafts.trackMm, stringResource(R.string.calibration_track), enabled) {
        actions.onGeometry(GeometryField.TRACK, it)
    }
    NumberField(drafts.gearRatio, stringResource(R.string.calibration_gear_ratio), enabled) {
        actions.onGeometry(GeometryField.GEAR_RATIO, it)
    }
    Button(onClick = actions::onApplyGeometry, enabled = enabled && drafts.geometryValue != null) {
        Text(stringResource(R.string.calibration_apply))
    }
}

@Composable
private fun NumberField(
    text: String,
    label: String,
    enabled: Boolean,
    onText: (String) -> Unit,
) {
    OutlinedTextField(
        value = text,
        onValueChange = onText,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        isError = number(text) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
private fun axisText(axis: SignedAxis): String =
    stringResource(
        when (axis) {
            SignedAxis.PLUS_X -> R.string.axis_plus_x
            SignedAxis.MINUS_X -> R.string.axis_minus_x
            SignedAxis.PLUS_Y -> R.string.axis_plus_y
            SignedAxis.MINUS_Y -> R.string.axis_minus_y
            SignedAxis.PLUS_Z -> R.string.axis_plus_z
            SignedAxis.MINUS_Z -> R.string.axis_minus_z
        },
    )
