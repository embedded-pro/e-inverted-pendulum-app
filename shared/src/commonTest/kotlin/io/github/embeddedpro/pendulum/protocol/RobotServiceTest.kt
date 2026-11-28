package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

class RobotServiceTest {
    @Test
    fun serviceUuidMatchesFirmware() {
        assertEquals("c7a10001-5f6e-4d2b-9a3c-8e1f4b6d2a70", RobotService.service)
    }

    @Test
    fun characteristicUuidsFollowTheWireFormatTable() {
        assertEquals(
            listOf(
                "c7a10002-5f6e-4d2b-9a3c-8e1f4b6d2a70",
                "c7a10003-5f6e-4d2b-9a3c-8e1f4b6d2a70",
                "c7a10004-5f6e-4d2b-9a3c-8e1f4b6d2a70",
                "c7a10005-5f6e-4d2b-9a3c-8e1f4b6d2a70",
                "c7a10006-5f6e-4d2b-9a3c-8e1f4b6d2a70",
            ),
            RobotService.characteristics,
        )
    }
}
