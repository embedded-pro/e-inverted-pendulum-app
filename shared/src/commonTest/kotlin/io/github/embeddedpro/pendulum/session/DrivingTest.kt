package io.github.embeddedpro.pendulum.session

import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.protocol.ByteReader
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class DrivingTest {
    private val link = FakeRobotLink()

    private fun TestScope.readySession(): RobotSession =
        RobotSession(link, backgroundScope).also {
            runCurrent()
            link.ready()
            runCurrent()
        }

    private fun sent(): List<Pair<Float, Float>> =
        link.motion.map { bytes ->
            val reader = ByteReader(ByteArray(bytes.size) { bytes[it] })
            (reader.float32() ?: Float.NaN) to (reader.float32() ?: Float.NaN)
        }

    @Test
    fun drivingSendsTwentyTimesPerSecond() =
        runTest {
            val session = readySession()

            session.drive(velocity = 0.3f, yawRate = 0.0f)
            advanceTimeBy(1_000)

            assertEquals(20, link.motion.size)
        }

    @Test
    fun drivingSendsTheLatestSetpoints() =
        runTest {
            val session = readySession()
            session.drive(velocity = 0.3f, yawRate = 0.0f)
            runCurrent()

            session.drive(velocity = 0.5f, yawRate = 0.4f)
            advanceTimeBy(51)

            assertEquals(0.5f to 0.4f, sent().last())
        }

    @Test
    fun releaseRampsDownAtTheRobotDecayRate() =
        runTest {
            val session = readySession()
            session.drive(velocity = 1.0f, yawRate = 1.6f)
            runCurrent()

            session.release()
            advanceTimeBy(51)

            val (velocity, yawRate) = sent().last()
            assertEquals(0.975f to 1.52f, velocity.round() to yawRate.round())
        }

    @Test
    fun rampFromFullSpeedEndsWithZeroAfterTwoSeconds() =
        runTest {
            val session = readySession()
            session.drive(velocity = 1.0f, yawRate = 0.0f)
            runCurrent()

            session.release()
            advanceTimeBy(2_100)

            assertEquals(0.0f to 0.0f, sent().last())
        }

    @Test
    fun nothingIsSentAfterTheRampEnds() =
        runTest {
            val session = readySession()
            session.drive(velocity = 1.0f, yawRate = 0.0f)
            runCurrent()
            session.release()
            advanceTimeBy(2_100)
            val sentAfterRamp = link.motion.size

            advanceTimeBy(5_000)

            assertEquals(sentAfterRamp, link.motion.size)
        }

    @Test
    fun touchDuringTheRampDrivesAgain() =
        runTest {
            val session = readySession()
            session.drive(velocity = 1.0f, yawRate = 0.0f)
            runCurrent()
            session.release()
            advanceTimeBy(500)

            session.drive(velocity = 0.2f, yawRate = 0.0f)
            advanceTimeBy(51)

            assertEquals(0.2f to 0.0f, sent().last())
        }

    @Test
    fun linkLossStopsDrivingWithoutAStopSetpoint() =
        runTest {
            val session = readySession()
            session.drive(velocity = 0.5f, yawRate = 0.0f)
            advanceTimeBy(101)
            val sentBeforeLoss = link.motion.size

            link.state.value = LinkState.Reconnecting("00:80:E1:26:4A:1C", attempt = 1)
            advanceTimeBy(1_000)

            assertEquals(sentBeforeLoss, link.motion.size)
        }

    @Test
    fun drivingDoesNotResumeWhenTheLinkReturns() =
        runTest {
            val session = readySession()
            session.drive(velocity = 0.5f, yawRate = 0.0f)
            runCurrent()
            link.state.value = LinkState.Reconnecting("00:80:E1:26:4A:1C", attempt = 1)
            runCurrent()
            val sentBeforeReturn = link.motion.size

            link.ready()
            advanceTimeBy(1_000)

            assertEquals(sentBeforeReturn, link.motion.size)
        }

    @Test
    fun backgroundStopsDrivingWithoutAStopSetpoint() =
        runTest {
            val session = readySession()
            session.drive(velocity = 0.5f, yawRate = 0.0f)
            runCurrent()
            val sentBeforeBackground = link.motion.size

            session.onBackground()
            advanceTimeBy(1_000)

            assertEquals(sentBeforeBackground, link.motion.size)
        }

    @Test
    fun driveIsIgnoredInTheBackground() =
        runTest {
            val session = readySession()
            session.onBackground()

            session.drive(velocity = 0.5f, yawRate = 0.0f)
            advanceTimeBy(1_000)

            assertEquals(0, link.motion.size)
        }

    @Test
    fun driveIsIgnoredBeforeReady() =
        runTest {
            val session = RobotSession(link, backgroundScope).also { runCurrent() }

            session.drive(velocity = 0.5f, yawRate = 0.0f)
            advanceTimeBy(1_000)

            assertEquals(0, link.motion.size)
        }

    @Test
    fun setpointOutsideTheRobotRangeIsNotSent() =
        runTest {
            val session = readySession()

            session.drive(velocity = 1.5f, yawRate = 0.0f)
            advanceTimeBy(1_000)

            assertEquals(0, link.motion.size)
        }

    @Test
    fun sixtySecondsInTheBackgroundEndTheLink() =
        runTest {
            val session = readySession()

            session.onBackground()
            advanceTimeBy(60_001)

            assertEquals(1, link.disconnects)
        }

    @Test
    fun returningWithinSixtySecondsKeepsTheLink() =
        runTest {
            val session = readySession()
            session.onBackground()
            advanceTimeBy(30_000)

            session.onForeground()
            advanceTimeBy(60_000)

            assertEquals(0, link.disconnects)
        }

    @Test
    fun drivingWorksAgainAfterReturningToTheForeground() =
        runTest {
            val session = readySession()
            session.onBackground()
            session.onForeground()

            session.drive(velocity = 0.3f, yawRate = 0.0f)
            advanceTimeBy(1_000)

            assertEquals(20, link.motion.size)
        }

    private fun Float.round(): Float = kotlin.math.round(this * 1000) / 1000
}
