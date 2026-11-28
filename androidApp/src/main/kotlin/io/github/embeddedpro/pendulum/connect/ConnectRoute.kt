package io.github.embeddedpro.pendulum.connect

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.embeddedpro.pendulum.link.RadioAvailability
import io.github.embeddedpro.pendulum.shell.bluetoothPermissions
import kotlinx.coroutines.flow.StateFlow

private val PERMISSIONS = bluetoothPermissions(Build.VERSION.SDK_INT)

/** Connects the connect screen to the platform's permission, Bluetooth-on and settings prompts. */
@Composable
fun ConnectRoute(
    radio: StateFlow<RadioAvailability>,
    link: ConnectLink,
) {
    val context = LocalContext.current
    val activity = checkNotNull(LocalActivity.current) { "the connect screen runs inside an activity" }
    val connect = viewModel { ConnectViewModel(radio, context.hasPermissions(), link) }
    val state by connect.state.collectAsStateWithLifecycle()
    val askRadio = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val askPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            if (results.isEmpty()) return@rememberLauncherForActivityResult
            val rationale = PERMISSIONS.any { activity.shouldShowRequestPermissionRationale(it) }
            val step = connect.onPermissionResult(granted = context.hasPermissions(), rationale = rationale)
            if (step == ScanStep.ASK_RADIO) askRadio.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    LifecycleResumeEffect(Unit) {
        connect.onPermissionRefreshed(context.hasPermissions())
        onPauseOrDispose {}
    }
    ConnectScreen(
        state = state,
        events =
            ConnectEvents(
                onScan = {
                    when (connect.onScan()) {
                        ScanStep.ASK_PERMISSION -> askPermission.launch(PERMISSIONS.toTypedArray())
                        ScanStep.ASK_RADIO -> askRadio.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        ScanStep.STARTED, ScanStep.NONE -> Unit
                    }
                },
                onStop = connect::onStop,
                onRobot = connect::onRobot,
                onDisconnect = connect::onDisconnect,
                onOpenSettings = { context.startActivity(context.appSettings()) },
            ),
    )
}

private fun Context.hasPermissions(): Boolean =
    PERMISSIONS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

private fun Context.appSettings(): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
