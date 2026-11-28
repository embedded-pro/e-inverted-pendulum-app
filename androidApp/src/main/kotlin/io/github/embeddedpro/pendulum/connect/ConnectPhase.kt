package io.github.embeddedpro.pendulum.connect

import io.github.embeddedpro.pendulum.link.Advertisement
import io.github.embeddedpro.pendulum.link.LinkFailure
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.protocol.Compatibility
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.ProtocolVersion
import io.github.embeddedpro.pendulum.session.SessionState
import io.github.embeddedpro.pendulum.session.minimumMtu

private const val FOUR_BARS_DBM = -60
private const val THREE_BARS_DBM = -70
private const val TWO_BARS_DBM = -80

/** A robot in the scan list; [bars] from 1 to 4. */
data class FoundRobot(
    val address: String,
    val name: String?,
    val bars: Int,
)

enum class LinkStep {
    CONNECTING,
    CHECKING_VERSION,
    PAIRING,
    AGREEING_MTU,
}

/** One feature of the link; [neededMtu] is set when only the MTU stops it. */
data class FeatureRow(
    val feature: ProtocolFeature,
    val usable: Boolean,
    val neededMtu: Int?,
)

data class LinkDetails(
    val address: String,
    val identity: DeviceInformation,
    val mtu: Int,
    val features: List<FeatureRow>,
)

/** Why the last link failed, as the connect screen design, Part E, words it. */
sealed interface FailureMessage {
    data object NoAnswer : FailureMessage

    /** [updateApp] is true when the robot is newer, so the app needs the update. */
    data class OtherMajor(
        val robot: String,
        val app: String,
        val updateApp: Boolean,
    ) : FailureMessage

    data object FirmwareTooOld : FailureMessage

    data class UnreadableVersion(
        val text: String?,
    ) : FailureMessage

    data object PairingFailed : FailureMessage
}

/** The connect screen's view, one per link phase; see the connect screen design, Part A. */
sealed interface ConnectPhase {
    data object Unavailable : ConnectPhase

    data class Idle(
        val failure: FailureMessage?,
        val robots: List<FoundRobot>,
    ) : ConnectPhase

    data class Scanning(
        val robots: List<FoundRobot>,
    ) : ConnectPhase

    data class Linking(
        val address: String,
        val step: LinkStep,
    ) : ConnectPhase

    data class Ready(
        val details: LinkDetails,
    ) : ConnectPhase

    data class Reconnecting(
        val address: String,
        val attempt: Int,
    ) : ConnectPhase
}

fun signalBars(rssi: Int): Int =
    when {
        rssi >= FOUR_BARS_DBM -> 4
        rssi >= THREE_BARS_DBM -> 3
        rssi >= TWO_BARS_DBM -> 2
        else -> 1
    }

fun connectPhaseOf(
    session: SessionState,
    advertisements: List<Advertisement>,
): ConnectPhase =
    when (val link = session.link) {
        is LinkState.Unavailable -> ConnectPhase.Unavailable
        is LinkState.Idle -> ConnectPhase.Idle(link.failure?.let(::failureMessageOf), robotsOf(advertisements))
        LinkState.Scanning -> ConnectPhase.Scanning(robotsOf(advertisements))
        is LinkState.Connecting -> ConnectPhase.Linking(link.address, LinkStep.CONNECTING)
        is LinkState.Checking -> ConnectPhase.Linking(link.address, LinkStep.CHECKING_VERSION)
        is LinkState.Pairing -> ConnectPhase.Linking(link.address, LinkStep.PAIRING)
        is LinkState.Negotiating -> ConnectPhase.Linking(link.address, LinkStep.AGREEING_MTU)
        is LinkState.Ready ->
            ConnectPhase.Ready(
                LinkDetails(link.address, link.identity, link.mtu, featureRows(link, session.features)),
            )
        is LinkState.Reconnecting -> ConnectPhase.Reconnecting(link.address, link.attempt)
    }

private fun robotsOf(advertisements: List<Advertisement>): List<FoundRobot> =
    advertisements.sortedByDescending { it.rssi }.map { FoundRobot(it.address, it.name, signalBars(it.rssi)) }

private fun featureRows(
    link: LinkState.Ready,
    usable: Set<ProtocolFeature>,
): List<FeatureRow> {
    val robot =
        link.identity.softwareRevision
            ?.let(ProtocolVersion::parse)
            ?.let(Compatibility::Compatible)
    return ProtocolFeature.entries.map { feature ->
        val onlyTheMtuStopsIt = feature !in usable && robot?.supports(feature) == true && link.mtu < feature.minimumMtu
        FeatureRow(feature, feature in usable, if (onlyTheMtuStopsIt) feature.minimumMtu else null)
    }
}

private fun failureMessageOf(failure: LinkFailure): FailureMessage =
    when (failure) {
        is LinkFailure.ConnectFailed -> FailureMessage.NoAnswer
        LinkFailure.PairingFailed -> FailureMessage.PairingFailed
        is LinkFailure.Incompatible ->
            when (val reason = failure.reason) {
                Compatibility.MissingService -> FailureMessage.FirmwareTooOld
                is Compatibility.UnreadableVersion -> FailureMessage.UnreadableVersion(reason.text)
                is Compatibility.OtherMajor ->
                    FailureMessage.OtherMajor(
                        reason.robot.text(),
                        reason.supported.text(),
                        reason.robot.major > reason.supported.major,
                    )
            }
    }

private fun ProtocolVersion.text(): String = "$major.$minor"
