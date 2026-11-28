package io.github.embeddedpro.pendulum.shell

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.embeddedpro.pendulum.R

/** The four screens in the bottom bar, in bar order. */
enum class Destination(
    val route: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
) {
    CONNECT("connect", R.string.screen_connect, R.drawable.ic_connect),
    DRIVE("drive", R.string.screen_drive, R.drawable.ic_drive),
    TUNING("tuning", R.string.screen_tuning, R.drawable.ic_tuning),
    CALIBRATION("calibration", R.string.screen_calibration, R.drawable.ic_calibration),
}
