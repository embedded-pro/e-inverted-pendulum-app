package io.github.embeddedpro.pendulum.connect

import io.github.embeddedpro.pendulum.demo.DemoTransport
import io.github.embeddedpro.pendulum.link.LinkManager
import io.github.embeddedpro.pendulum.protocol.VersionCheck
import io.github.embeddedpro.pendulum.session.RobotSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val FIRST_ADVERTISEMENT_MS = 100L
private const val LINK_READY_MS = 2_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectDemoTest {
    private val dispatcher = StandardTestDispatcher()

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): ConnectViewModel {
        Dispatchers.setMain(dispatcher)
        val transport = DemoTransport(backgroundScope)
        val link = LinkManager(transport, VersionCheck(), backgroundScope)
        val session = RobotSession(link, backgroundScope)
        return ConnectViewModel(transport.availability, permissionGranted = true, RobotConnectLink(link, session))
    }

    private fun TestScope.linkedToTheDemo(): ConnectViewModel {
        val viewModel = viewModel()
        viewModel.onScan()
        advanceTimeBy(FIRST_ADVERTISEMENT_MS)
        viewModel.onRobot(DemoTransport.ADDRESS)
        advanceTimeBy(LINK_READY_MS)
        return viewModel
    }

    @Test
    fun scanListsTheDemoRobot() =
        runTest(dispatcher) {
            val viewModel = viewModel()

            viewModel.onScan()
            advanceTimeBy(FIRST_ADVERTISEMENT_MS)

            assertEquals(
                listOf(
                    "Pendulum demo",
                ),
                assertIs<ConnectPhase.Scanning>(viewModel.state.value.phase).robots.map {
                    it.name
                },
            )
        }

    @Test
    fun tappingTheDemoRobotShowsItsDetails() =
        runTest(dispatcher) {
            val details = assertIs<ConnectPhase.Ready>(linkedToTheDemo().state.value.phase).details

            assertEquals("Demo", details.identity.model)
        }

    @Test
    fun demoLinkHasEveryFeature() =
        runTest(dispatcher) {
            val details = assertIs<ConnectPhase.Ready>(linkedToTheDemo().state.value.phase).details

            assertTrue(details.features.all { it.usable })
        }

    @Test
    fun disconnectReturnsToIdle() =
        runTest(dispatcher) {
            val viewModel = linkedToTheDemo()

            viewModel.onEnd()
            advanceTimeBy(FIRST_ADVERTISEMENT_MS)

            assertIs<ConnectPhase.Idle>(viewModel.state.value.phase)
        }

    @Test
    fun cancelWhileLinkingReturnsToIdle() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.onRobot(DemoTransport.ADDRESS)
            advanceTimeBy(FIRST_ADVERTISEMENT_MS)

            viewModel.onEnd()
            advanceTimeBy(FIRST_ADVERTISEMENT_MS)

            assertIs<ConnectPhase.Idle>(viewModel.state.value.phase)
        }

    @Test
    fun stopWhileScanningReturnsToIdle() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.onScan()
            advanceTimeBy(FIRST_ADVERTISEMENT_MS)

            viewModel.onEnd()
            advanceTimeBy(FIRST_ADVERTISEMENT_MS)

            assertIs<ConnectPhase.Idle>(viewModel.state.value.phase)
        }
}
