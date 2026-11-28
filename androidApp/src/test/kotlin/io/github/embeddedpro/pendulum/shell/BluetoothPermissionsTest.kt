package io.github.embeddedpro.pendulum.shell

import android.Manifest
import kotlin.test.Test
import kotlin.test.assertEquals

class BluetoothPermissionsTest {
    @Test
    fun androidTwelveNeedsScanAndConnect() {
        assertEquals(
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT),
            bluetoothPermissions(sdkVersion = 31),
        )
    }

    @Test
    fun androidElevenNeedsFineLocation() {
        assertEquals(listOf(Manifest.permission.ACCESS_FINE_LOCATION), bluetoothPermissions(sdkVersion = 30))
    }
}
