package io.github.embeddedpro.pendulum.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private const val ENCRYPTION_POLL_MS = 100L
private const val ENCRYPTION_WAIT_MS = 3_000L

/**
 * Pairing and bonds for one device. Callers hold the connect permission: a link exists only after it was granted.
 * Android starts encryption by itself on a link to a bonded device; a robot that lost the bond refuses it.
 */
@SuppressLint("MissingPermission")
internal class Bonding(
    private val context: Context,
    private val device: BluetoothDevice,
) {
    suspend fun encrypt(connected: StateFlow<Boolean>): TransportResult<Unit> =
        if (device.bondState == BluetoothDevice.BOND_BONDED) awaitEncryption(connected) else pair()

    suspend fun remove(): TransportResult<Unit> {
        if (device.bondState == BluetoothDevice.BOND_NONE) return TransportResult.Success(Unit)
        // removeBond is not public API; it is the only way to clear a bond the robot forgot.
        val end =
            awaitBondState({ device.javaClass.getMethod("removeBond").invoke(device) as Boolean }) {
                it ==
                    BluetoothDevice.BOND_NONE
            }
        return if (end ==
            null
        ) {
            TransportResult.Failure(TransportError.OPERATION_FAILED)
        } else {
            TransportResult.Success(Unit)
        }
    }

    private suspend fun pair(): TransportResult<Unit> {
        val end =
            awaitBondState(device::createBond) {
                it == BluetoothDevice.BOND_BONDED ||
                    it == BluetoothDevice.BOND_NONE
            }
        return if (end == BluetoothDevice.BOND_BONDED) {
            TransportResult.Success(Unit)
        } else {
            TransportResult.Failure(TransportError.PAIRING_FAILED)
        }
    }

    private suspend fun awaitEncryption(connected: StateFlow<Boolean>): TransportResult<Unit> {
        var waited = 0L
        while (waited < ENCRYPTION_WAIT_MS) {
            if (!connected.value) return TransportResult.Failure(TransportError.ENCRYPTION_FAILED)
            if (isEncrypted() == true) return TransportResult.Success(Unit)
            delay(ENCRYPTION_POLL_MS)
            waited += ENCRYPTION_POLL_MS
        }
        return if (isEncrypted() == false) {
            TransportResult.Failure(TransportError.ENCRYPTION_FAILED)
        } else {
            TransportResult.Success(Unit)
        }
    }

    // isEncrypted is not public API; null when the platform hides it, and then a link that survived the wait counts.
    private fun isEncrypted(): Boolean? =
        runCatching { device.javaClass.getMethod("isEncrypted").invoke(device) as Boolean }.getOrNull()

    /** Starts [action] and waits for the first bond state that matches [end]; null when [action] is refused. */
    private suspend fun awaitBondState(
        action: () -> Boolean,
        end: (Int) -> Boolean,
    ): Int? {
        val states = Channel<Int>(Channel.UNLIMITED)
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    if (deviceOf(intent)?.address == device.address) {
                        states.trySend(intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR))
                    }
                }
            }
        context.registerReceiver(receiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED))
        try {
            if (!action()) return null
            while (true) {
                val state = states.receive()
                if (end(state)) return state
            }
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    private companion object {
        fun deviceOf(intent: Intent): BluetoothDevice? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION") // The typed overload exists from API 33.
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
    }
}
