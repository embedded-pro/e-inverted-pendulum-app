package io.github.embeddedpro.pendulum.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VersionCheckTest {
    private val check = VersionCheck(supported = ProtocolVersion(1, 2))

    @Test
    fun parsesMajorAndMinor() {
        assertEquals(ProtocolVersion(1, 10), ProtocolVersion.parse("1.10"))
    }

    @Test
    fun rejectsVersionWithPatch() {
        assertNull(ProtocolVersion.parse("1.0.3"))
    }

    @Test
    fun rejectsVersionWithPrefix() {
        assertNull(ProtocolVersion.parse("v1.0"))
    }

    @Test
    fun rejectsVersionWithSign() {
        assertNull(ProtocolVersion.parse("1.-1"))
    }

    @Test
    fun rejectsDigitsOutsideAscii() {
        assertNull(ProtocolVersion.parse("\u0661.\u0660"))
    }

    @Test
    fun acceptsSameMajorAndMinor() {
        assertEquals(Compatibility.Compatible(ProtocolVersion(1, 2)), check.check(robot("1.2")))
    }

    @Test
    fun acceptsSameMajorWithHigherMinor() {
        assertEquals(Compatibility.Compatible(ProtocolVersion(1, 5)), check.check(robot("1.5")))
    }

    @Test
    fun acceptsSameMajorWithLowerMinor() {
        assertEquals(Compatibility.Compatible(ProtocolVersion(1, 1)), check.check(robot("1.1")))
    }

    @Test
    fun refusesOtherMajor() {
        assertEquals(
            Compatibility.OtherMajor(robot = ProtocolVersion(2, 0), supported = ProtocolVersion(1, 2)),
            check.check(robot("2.0")),
        )
    }

    @Test
    fun refusesRobotWithoutDeviceInformationService() {
        assertEquals(Compatibility.MissingService, check.check(null))
    }

    @Test
    fun refusesUnreadableSoftwareRevision() {
        assertEquals(Compatibility.UnreadableVersion("1.0.3"), check.check(robot("1.0.3")))
    }

    @Test
    fun refusesMissingSoftwareRevision() {
        assertEquals(Compatibility.UnreadableVersion(null), check.check(robot(null)))
    }

    @Test
    fun firstProtocolVersionSupportsEveryFeature() {
        val compatible = Compatibility.Compatible(ProtocolVersion(1, 0))

        assertTrue(ProtocolFeature.entries.all { compatible.supports(it) })
    }

    @Test
    fun appSupportsProtocolOneZero() {
        assertEquals(ProtocolVersion(1, 0), ProtocolVersion.SUPPORTED)
    }

    private fun robot(softwareRevision: String?) =
        DeviceInformation(
            softwareRevision = softwareRevision,
            firmwareRevision = "0.4.0",
            manufacturer = "embedded-pro",
            model = "e-inverted-pendulum",
        )
}
