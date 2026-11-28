package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceInformationServiceTest {
    @Test
    fun serviceUsesTheBluetoothBaseUuid() {
        assertEquals("0000180a-0000-1000-8000-00805f9b34fb", DeviceInformationService.service)
    }

    @Test
    fun softwareRevisionCarriesTheProtocolVersion() {
        assertEquals("00002a28-0000-1000-8000-00805f9b34fb", DeviceInformationService.softwareRevision)
    }
}
