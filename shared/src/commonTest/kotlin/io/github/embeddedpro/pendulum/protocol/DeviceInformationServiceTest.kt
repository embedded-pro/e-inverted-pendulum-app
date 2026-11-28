package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceInformationServiceTest {
    @Test
    fun serviceUsesTheBluetoothBaseUuid() {
        assertEquals("0000180a-0000-1000-8000-00805f9b34fb", DeviceInformationService.service)
    }

    @Test
    fun softwareRevisionIs2A28() {
        assertEquals("00002a28-0000-1000-8000-00805f9b34fb", DeviceInformationService.softwareRevision)
    }

    @Test
    fun modelNumberIs2A24() {
        assertEquals("00002a24-0000-1000-8000-00805f9b34fb", DeviceInformationService.modelNumber)
    }

    @Test
    fun firmwareRevisionIs2A26() {
        assertEquals("00002a26-0000-1000-8000-00805f9b34fb", DeviceInformationService.firmwareRevision)
    }

    @Test
    fun manufacturerNameIs2A29() {
        assertEquals("00002a29-0000-1000-8000-00805f9b34fb", DeviceInformationService.manufacturerName)
    }
}
