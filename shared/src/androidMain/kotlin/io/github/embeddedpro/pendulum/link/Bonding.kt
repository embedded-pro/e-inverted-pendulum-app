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
    /**
     * Encrypts with the bond, or pairs when there is none. Pairing also runs on a lost link: Android then
     * connects for the pairing itself, and the next connection uses the new bond.
     */
    suspend fun encrypt(connected: () -> Boolean): TransportResult<Unit> =
        if (device.bondState == BluetoothDevice.BOND_BONDED) awaitEncryption(connected) else pair()

    suspend fun remove(): TransportResult<Unit> {
        if (device.bondState == BluetoothDevice.BOND_NONE) return TransportResult.Success(Unit)
        val end = awaitBondState(::requestBondRemoval, ::isUnbonded)
        return if (end ==
            null
        ) {
            TransportResult.Failure(TransportError.OPERATION_FAILED)
        } else {
            TransportResult.Success(Unit)
        }
    }

    private suspend fun pair(): TransportResult<Unit> {
        val end = awaitBondState(device::createBond, ::isSettled)
        return if (end == BluetoothDevice.BOND_BONDED) {
            TransportResult.Success(Unit)
        } else {
            TransportResult.Failure(TransportError.PAIRING_FAILED)
        }
    }

    private suspend fun awaitEncryption(connected: () -> Boolean): TransportResult<Unit> {
        var waited = 0L
        while (waited < ENCRYPTION_WAIT_MS) {
            if (!connected()) return TransportResult.Failure(TransportError.ENCRYPTION_FAILED)
            when (isEncrypted()) {
                true, null -> return TransportResult.Success(Unit)
                false -> Unit
            }
            delay(ENCRYPTION_POLL_MS)
            waited += ENCRYPTION_POLL_MS
        }
        return TransportResult.Failure(TransportError.ENCRYPTION_FAILED)
    }

    // removeBond is not public API; it is the only way to clear a bond the robot forgot.
    private fun requestBondRemoval(): Boolean = invokeHidden("removeBond") ?: false

    // isEncrypted is not public API; null when the platform hides it, and then the link is taken as encrypted.
    private fun isEncrypted(): Boolean? = invokeHidden("isEncrypted")

    private fun invokeHidden(method: String): Boolean? =
        try {
            device.javaClass.getMethod(method).invoke(device) as? Boolean
        } catch (hidden: ReflectiveOperationException) {
            null
        } catch (hidden: SecurityException) {
            null
        }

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
        fun isUnbonded(state: Int): Boolean = state == BluetoothDevice.BOND_NONE

        fun isSettled(state: Int): Boolean = state == BluetoothDevice.BOND_BONDED || state == BluetoothDevice.BOND_NONE

        fun deviceOf(intent: Intent): BluetoothDevice? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION") // The typed overload exists from API 33.
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
    }
}
