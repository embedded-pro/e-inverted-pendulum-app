package io.github.embeddedpro.pendulum

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.embeddedpro.pendulum.shell.AppGraph
import io.github.embeddedpro.pendulum.shell.ForegroundReporter
import io.github.embeddedpro.pendulum.shell.UnsupportedTransport

class PendulumApplication : Application() {
    val graph by lazy { AppGraph(UnsupportedTransport()) }

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner
            .get()
            .lifecycle
            .addObserver(ForegroundReporter(graph.session::onForeground, graph.session::onBackground))
    }
}
