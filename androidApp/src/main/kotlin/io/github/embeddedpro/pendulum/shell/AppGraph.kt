package io.github.embeddedpro.pendulum.shell

import io.github.embeddedpro.pendulum.calibration.CalibrationPort
import io.github.embeddedpro.pendulum.calibration.RobotCalibration
import io.github.embeddedpro.pendulum.connect.ConnectLink
import io.github.embeddedpro.pendulum.connect.RobotConnectLink
import io.github.embeddedpro.pendulum.drive.DriveSession
import io.github.embeddedpro.pendulum.drive.RobotDriveSession
import io.github.embeddedpro.pendulum.link.LinkManager
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.link.Transport
import io.github.embeddedpro.pendulum.protocol.VersionCheck
import io.github.embeddedpro.pendulum.session.RobotSession
import io.github.embeddedpro.pendulum.tuning.RobotTuning
import io.github.embeddedpro.pendulum.tuning.TuningPort
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow

/**
 * The parts that live as long as the process, built once; see the app shell design, Part A.
 * [linkDispatcher] runs one task at a time, as the link manager and the robot session need.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppGraph(
    transport: Transport,
    linkDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
) {
    private val linkScope = CoroutineScope(SupervisorJob() + linkDispatcher)

    val link = LinkManager(transport, VersionCheck(), linkScope)
    val session = RobotSession(link, linkScope)
    val radio: StateFlow<RadioAvailability> = transport.availability
    val connectLink: ConnectLink = RobotConnectLink(link, session)
    val driveSession: DriveSession = RobotDriveSession(session)
    val tuning: TuningPort = RobotTuning(session)
    val calibration: CalibrationPort = RobotCalibration(session)
    val banners: BannerPort = RobotBanners(session, link)
}
