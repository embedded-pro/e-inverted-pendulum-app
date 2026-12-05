package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.RobotService
import kotlinx.coroutines.flow.toSet
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class RoutingTransportTest {
    private val radio = FakeTransport()
    private val demo = FakeTransport()
    private val demoAddress = "02:00:00:00:00:01"
    private val transport = RoutingTransport(radio, demo, demoAddress)

    @Test
    fun scanListsTheRadioRobotsAndTheDemoRobot() =
        runTest {
            val real = Advertisement("00:80:E1:26:4A:1C", "inverted-pendulum", -60)
            val simulated = Advertisement(demoAddress, "Pendulum demo", -55)
            radio.advertisements += real
            demo.advertisements += simulated

            assertEquals(setOf(real, simulated), transport.scan(RobotService.service).toSet())
        }

    @Test
    fun connectToTheDemoAddressUsesTheDemo() =
        runTest {
            transport.connect(demoAddress)

            assertEquals(listOf(demoAddress), demo.connectRequests)
            assertEquals(emptyList(), radio.connectRequests)
        }

    @Test
    fun connectToAnyOtherAddressUsesTheRadio() =
        runTest {
            transport.connect("00:80:E1:26:4A:1C")

            assertEquals(listOf("00:80:E1:26:4A:1C"), radio.connectRequests)
            assertEquals(emptyList(), demo.connectRequests)
        }

    @Test
    fun availabilityIsTheRadioAvailability() {
        radio.availability.value = RadioAvailability.RADIO_OFF

        assertEquals(RadioAvailability.RADIO_OFF, transport.availability.value)
    }
}
