package io.github.embeddedpro.pendulum

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.embeddedpro.pendulum.demo.DemoTransport
import io.github.embeddedpro.pendulum.shell.AppGraph
import io.github.embeddedpro.pendulum.shell.ForegroundReporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class PendulumApplication : Application() {
    val graph by lazy { AppGraph(DemoTransport(CoroutineScope(SupervisorJob() + Dispatchers.Default))) }

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner
            .get()
            .lifecycle
            .addObserver(ForegroundReporter(graph.session::onForeground, graph.session::onBackground))
    }
}
