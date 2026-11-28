package io.github.embeddedpro.pendulum.shell

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build

// Lint cannot see that the API 31 names are used only when sdkVersion is 31 or higher.

/** Permissions to scan for and connect to the robot on [sdkVersion], without the device location. */
@SuppressLint("InlinedApi")
fun bluetoothPermissions(sdkVersion: Int): List<String> =
    if (sdkVersion >= Build.VERSION_CODES.S) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
