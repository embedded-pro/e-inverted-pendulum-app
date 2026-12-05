package io.github.embeddedpro.pendulum

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.embeddedpro.pendulum.demo.DemoTransport
import io.github.embeddedpro.pendulum.link.AndroidTransport
import io.github.embeddedpro.pendulum.link.RoutingTransport
import io.github.embeddedpro.pendulum.shell.AppGraph
import io.github.embeddedpro.pendulum.shell.ForegroundReporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class PendulumApplication : Application() {
    private val transportScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val graph by lazy {
        AppGraph(
            RoutingTransport(
                AndroidTransport(this, transportScope),
                DemoTransport(transportScope),
                DemoTransport.ADDRESS,
            ),
        )
    }

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner
            .get()
            .lifecycle
            .addObserver(ForegroundReporter(graph.session::onForeground, graph.session::onBackground))
    }
}
