package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.protocol.Compatibility
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.ProtocolVersion

private const val DEFAULT_MTU = 23
private const val TELEMETRY_MTU = 29
private const val CALIBRATION_MTU = 33
private const val TUNING_MTU = 36

/** Smallest attribute MTU that carries the largest value of [this] feature. */
internal val ProtocolFeature.minimumMtu: Int
    get() =
        when (this) {
            ProtocolFeature.MODE, ProtocolFeature.MOTION -> DEFAULT_MTU
            ProtocolFeature.TELEMETRY -> TELEMETRY_MTU
            ProtocolFeature.CALIBRATION -> CALIBRATION_MTU
            ProtocolFeature.TUNING -> TUNING_MTU
        }

/** Features usable on [link]: ready, present at the robot's protocol version, and fitting the MTU. */
internal fun usableFeatures(link: LinkState): Set<ProtocolFeature> {
    if (link !is LinkState.Ready) return emptySet()
    val version = link.identity.softwareRevision?.let(ProtocolVersion::parse) ?: return emptySet()
    val robot = Compatibility.Compatible(version)
    return ProtocolFeature.entries.filter { robot.supports(it) && link.mtu >= it.minimumMtu }.toSet()
}
