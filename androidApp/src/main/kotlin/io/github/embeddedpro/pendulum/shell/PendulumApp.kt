package io.github.embeddedpro.pendulum.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.embeddedpro.pendulum.R
import io.github.embeddedpro.pendulum.calibration.CalibrationRoute
import io.github.embeddedpro.pendulum.connect.ConnectRoute
import io.github.embeddedpro.pendulum.drive.DriveRoute
import io.github.embeddedpro.pendulum.tuning.TuningRoute
import kotlinx.coroutines.flow.StateFlow

@Composable
fun PendulumApp(graph: AppGraph) {
    val shell = viewModel { ShellViewModel(graph.session.state) }
    val link by shell.link.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val banners = viewModel { BannerViewModel(graph.banners) }
    val bannerState by banners.state.collectAsStateWithLifecycle()
    val bannerEvents =
        remember(banners, navController) {
            BannerEvents(
                banners::onClearFault,
                banners::onStopReconnecting,
            ) { navController.openDestination(Destination.CONNECT) }
        }
    PendulumTheme {
        Scaffold(
            topBar = { LinkBar(link) },
            bottomBar = { DestinationBar(navController) },
        ) { padding ->
            Column(Modifier.padding(padding)) {
                Banners(bannerState, bannerEvents)
                AppNavHost(graph, shell, navController, Modifier.weight(1.0f))
            }
        }
    }
}

@Composable
private fun AppNavHost(
    graph: AppGraph,
    shell: ShellViewModel,
    navController: NavHostController,
    modifier: Modifier,
) {
    NavHost(navController, Destination.CONNECT.route, modifier) {
        composable(Destination.CONNECT.route) { ConnectRoute(graph.radio, graph.connectLink) }
        linkedScreen(Destination.DRIVE, shell.link, navController) { DriveRoute(graph.driveSession) }
        linkedScreen(Destination.TUNING, shell.link, navController) { TuningRoute(graph.tuning) }
        linkedScreen(Destination.CALIBRATION, shell.link, navController) { CalibrationRoute(graph.calibration) }
    }
}

private fun NavGraphBuilder.linkedScreen(
    destination: Destination,
    links: StateFlow<LinkIndicator>,
    navController: NavHostController,
    content: @Composable () -> Unit,
) {
    composable(destination.route) {
        val link by links.collectAsStateWithLifecycle()
        NeedsLinkScreen(destination, ready = link == LinkIndicator.READY, onOpenConnect = {
            navController.openDestination(Destination.CONNECT)
        }, content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkBar(link: LinkIndicator) {
    TopAppBar(
        title = { Text(stringResource(R.string.app_name)) },
        actions = { LinkIndicatorChip(link) },
    )
}

@Composable
private fun DestinationBar(navController: NavHostController) {
    val entry by navController.currentBackStackEntryAsState()
    NavigationBar {
        Destination.entries.forEach { destination ->
            NavigationBarItem(
                selected = entry?.destination?.route == destination.route,
                onClick = { navController.openDestination(destination) },
                icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                label = { Text(stringResource(destination.label)) },
            )
        }
    }
}

/** Opens [destination] with connect as the only screen below it, so back returns to connect. */
private fun NavHostController.openDestination(destination: Destination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
