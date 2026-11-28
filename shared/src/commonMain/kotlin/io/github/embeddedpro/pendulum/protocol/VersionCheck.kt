package io.github.embeddedpro.pendulum.protocol

/** Wire format version that the robot publishes as `MAJOR.MINOR`. */
data class ProtocolVersion(
    val major: Int,
    val minor: Int,
) {
    companion object {
        /** The protocol version this app speaks. */
        val SUPPORTED = ProtocolVersion(1, 0)

        /** The version in [text], or null when [text] is not exactly two decimal numbers joined by a dot. */
        fun parse(text: String): ProtocolVersion? {
            val parts = text.split('.')
            if (parts.size != 2 || parts.any { it.isEmpty() || !it.all { digit -> digit in '0'..'9' } }) return null
            val major = parts[0].toIntOrNull() ?: return null
            val minor = parts[1].toIntOrNull() ?: return null
            return ProtocolVersion(major, minor)
        }
    }
}

/** Text values of the robot's Device Information service. Each is null when the robot does not publish it. */
data class DeviceInformation(
    val softwareRevision: String?,
    val firmwareRevision: String?,
    val manufacturer: String?,
    val model: String?,
)

/** A feature of the wire format, with the minor version that first had it. */
enum class ProtocolFeature(
    val sinceMinor: Int,
) {
    MOTION(0),
    MODE(0),
    TELEMETRY(0),
    TUNING(0),
    CALIBRATION(0),
}

/** Whether the app can talk to a robot. */
sealed interface Compatibility {
    data class Compatible(
        val robot: ProtocolVersion,
    ) : Compatibility {
        fun supports(feature: ProtocolFeature): Boolean = robot.minor >= feature.sinceMinor
    }

    sealed interface Incompatible : Compatibility

    /** The robot firmware predates version control. */
    data object MissingService : Incompatible

    /** The software revision is absent or not `MAJOR.MINOR`; [text] is shown for diagnosis. */
    data class UnreadableVersion(
        val text: String?,
    ) : Incompatible

    data class OtherMajor(
        val robot: ProtocolVersion,
        val supported: ProtocolVersion,
    ) : Incompatible
}

/** Decides compatibility from the Device Information service, before pairing. */
class VersionCheck(
    private val supported: ProtocolVersion = ProtocolVersion.SUPPORTED,
) {
    /** [information] is null when the robot has no Device Information service. */
    fun check(information: DeviceInformation?): Compatibility {
        if (information == null) return Compatibility.MissingService
        val text = information.softwareRevision
        val robot = text?.let(ProtocolVersion::parse) ?: return Compatibility.UnreadableVersion(text)
        if (robot.major != supported.major) return Compatibility.OtherMajor(robot, supported)
        return Compatibility.Compatible(robot)
    }
}
