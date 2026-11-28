package io.github.embeddedpro.pendulum

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.embeddedpro.pendulum.shell.PendulumApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = (application as PendulumApplication).graph
        setContent { PendulumApp(graph) }
    }
}
