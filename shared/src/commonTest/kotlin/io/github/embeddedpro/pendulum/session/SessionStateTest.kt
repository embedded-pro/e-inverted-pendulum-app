package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.CharacteristicId
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.link.TransportError
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.FaultCause
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.protocol.RobotService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class SessionStateTest {
    private val link = FakeRobotLink()
    private val mode = CharacteristicId(RobotService.service, RobotService.mode)
    private val telemetry = CharacteristicId(RobotService.service, RobotService.telemetry)
    private val armedFrame = intArrayOf(3, 0, 1, 1)
    private val telemetryFrame =
        intArrayOf(
            0xCD,
            0xCC,
            0x4C,
            0x3D,
            0xCD,
            0xCC,
            0xCC,
            0xBD,
            0x00,
            0x00,
            0x80,
            0x3E,
            0x00,
            0x00,
            0x00,
            0x3F,
            0x00,
            0x00,
            0x00,
            0x3E,
            0x00,
            0x00,
            0x00,
            0xBE,
            0x03,
            0x00,
        )

    private fun TestScope.session(): RobotSession = RobotSession(link, backgroundScope).also { runCurrent() }

    private fun TestScope.readySession(mtu: Int = 247): RobotSession =
        session().also {
            link.ready(mtu)
            runCurrent()
        }

    @Test
    fun stateMirrorsTheLinkBeforeReady() =
        runTest {
            assertEquals(SessionState(link = LinkState.Idle()), session().state.value)
        }

    @Test
    fun readyShowsTheModeItReads() =
        runTest {
            link.values[mode] = ByteArray(armedFrame.size) { armedFrame[it].toByte() }

            assertEquals(
                Coded.Known(RobotMode.ARMED),
                readySession()
                    .state.value.mode
                    ?.mode,
            )
        }

    @Test
    fun modeNotificationUpdatesTheMode() =
        runTest {
            val session = readySession()

            link.notify(mode, 4, 1, 1, 1)
            runCurrent()

            assertEquals(
                Coded.Known(FaultCause.FALL),
                session.state.value.mode
                    ?.cause,
            )
        }

    @Test
    fun telemetryNotificationUpdatesTheSample() =
        runTest {
            val session = readySession()

            link.notify(telemetry, *telemetryFrame)
            runCurrent()

            assertEquals(
                0.05f,
                session.state.value.telemetry
                    ?.pitch,
            )
        }

    @Test
    fun malformedFrameIsCounted() =
        runTest {
            val session = readySession()

            link.notify(telemetry, 1, 2, 3)
            runCurrent()

            assertEquals(1, session.state.value.droppedFrames)
        }

    @Test
    fun malformedFrameKeepsTheLastGoodValue() =
        runTest {
            val session = readySession()
            link.notify(telemetry, *telemetryFrame)
            runCurrent()

            link.notify(telemetry, 1, 2, 3)
            runCurrent()

            assertEquals(
                0.05f,
                session.state.value.telemetry
                    ?.pitch,
            )
        }

    @Test
    fun linkLossClearsTheRobotFields() =
        runTest {
            val session = readySession()
            link.notify(mode, *armedFrame)
            link.notify(telemetry, *telemetryFrame)
            runCurrent()

            link.state.value = LinkState.Reconnecting("00:80:E1:26:4A:1C", attempt = 1)
            runCurrent()

            assertEquals(
                SessionState(link = LinkState.Reconnecting("00:80:E1:26:4A:1C", attempt = 1)),
                session.state.value,
            )
        }

    @Test
    fun notificationsAfterLinkLossAreIgnored() =
        runTest {
            val session = readySession()
            link.state.value = LinkState.Reconnecting("00:80:E1:26:4A:1C", attempt = 1)
            runCurrent()

            link.notify(mode, *armedFrame)
            runCurrent()

            assertNull(session.state.value.mode)
        }

    @Test
    fun largeMtuMakesEveryFeatureUsable() =
        runTest {
            assertEquals(ProtocolFeature.entries.toSet(), readySession(mtu = 247).state.value.features)
        }

    @Test
    fun mtuOf29AllowsTelemetryButNotCalibration() =
        runTest {
            assertEquals(
                setOf(ProtocolFeature.MODE, ProtocolFeature.MOTION, ProtocolFeature.TELEMETRY),
                readySession(mtu = 29).state.value.features,
            )
        }

    @Test
    fun defaultMtuAllowsOnlyModeAndMotion() =
        runTest {
            assertEquals(
                setOf(ProtocolFeature.MODE, ProtocolFeature.MOTION),
                readySession(mtu = 23).state.value.features,
            )
        }

    @Test
    fun telemetryIsNotSubscribedWhenItDoesNotFit() =
        runTest {
            readySession(mtu = 23)

            assertFalse(telemetry in link.subscriptions)
        }

    @Test
    fun readyReadsTheModeExactlyOnce() =
        runTest {
            readySession()

            assertEquals(1, link.log.count { it == "read" })
        }

    @Test
    fun modeIsSubscribedBeforeItIsRead() =
        runTest {
            readySession(mtu = 23)

            assertEquals(listOf("subscribe", "read"), link.log)
        }

    @Test
    fun lateReadDoesNotHideANewerNotification() =
        runTest {
            link.values[mode] = ByteArray(armedFrame.size) { armedFrame[it].toByte() }
            val gate = CompletableDeferred<Unit>()
            link.readGate = gate
            val session = readySession()

            link.notify(mode, 4, 1, 1, 1)
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            assertEquals(
                Coded.Known(RobotMode.FAULT),
                session.state.value.mode
                    ?.mode,
            )
        }

    @Test
    fun failedModeReadLeavesTheModeUnknown() =
        runTest {
            link.readFailure = TransportError.TIMEOUT

            assertNull(readySession().state.value.mode)
        }

    @Test
    fun failedTelemetrySubscriptionMakesTelemetryUnusable() =
        runTest {
            link.failingSubscriptions += telemetry

            assertFalse(ProtocolFeature.TELEMETRY in readySession().state.value.features)
        }

    @Test
    fun failedModeSubscriptionMakesModeUnusable() =
        runTest {
            link.failingSubscriptions += mode

            assertFalse(ProtocolFeature.MODE in readySession().state.value.features)
        }

    @Test
    fun malformedModeFrameIsCounted() =
        runTest {
            val session = readySession()

            link.notify(mode, 3, 0)
            runCurrent()

            assertEquals(1, session.state.value.droppedFrames)
        }

    @Test
    fun droppedFramesCountAcrossLinks() =
        runTest {
            val session = readySession()
            link.notify(telemetry, 1, 2, 3)
            runCurrent()

            link.state.value = LinkState.Reconnecting("00:80:E1:26:4A:1C", attempt = 1)
            runCurrent()
            link.ready()
            runCurrent()

            assertEquals(1, session.state.value.droppedFrames)
        }

    @Test
    fun mtuOf28HasNoTelemetry() =
        runTest {
            assertFalse(ProtocolFeature.TELEMETRY in readySession(mtu = 28).state.value.features)
        }

    @Test
    fun mtuOf32HasNoCalibration() =
        runTest {
            assertFalse(ProtocolFeature.CALIBRATION in readySession(mtu = 32).state.value.features)
        }

    @Test
    fun mtuOf33HasCalibrationButNoTuning() =
        runTest {
            val features = readySession(mtu = 33).state.value.features

            assertEquals(
                true to false,
                (ProtocolFeature.CALIBRATION in features) to (ProtocolFeature.TUNING in features),
            )
        }

    @Test
    fun mtuOf35HasNoTuning() =
        runTest {
            assertFalse(ProtocolFeature.TUNING in readySession(mtu = 35).state.value.features)
        }

    @Test
    fun mtuOf36HasTuning() =
        runTest {
            assertEquals(true, ProtocolFeature.TUNING in readySession(mtu = 36).state.value.features)
        }
}
