package io.github.embeddedpro.pendulum.link

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.juul.kable.AndroidPeripheral
import com.juul.kable.Peripheral
import com.juul.kable.Scanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val LARGEST_MTU = 517

/**
 * The Android Bluetooth radio behind the transport interface. It lives as long as the process,
 * so its radio-state receiver stays registered. Each connection runs in a child of [scope] until it ends.
 */
class AndroidTransport(
    context: Context,
    private val scope: CoroutineScope,
) : Transport {
    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? =
        appContext.getSystemService(BluetoothManager::class.java)?.adapter
    private val mutableAvailability = MutableStateFlow(availabilityOf(adapter?.state))

    override val availability: StateFlow<RadioAvailability> = mutableAvailability.asStateFlow()

    init {
        if (adapter != null) {
            appContext.registerReceiver(
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) {
                        val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                        mutableAvailability.value = availabilityOf(state)
                    }
                },
                IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            )
        }
    }

    // A scan the platform refuses ends the flow. The connect screen asks for the permission before each scan,
    // and availability reports a radio that is off.
    @OptIn(ExperimentalUuidApi::class)
    override fun scan(service: String): Flow<Advertisement> =
        Scanner { filters { match { services = listOf(Uuid.parse(service)) } } }
            .advertisements
            .map { Advertisement(it.identifier, it.name, it.rssi) }
            .catch { failure -> if (failure is CancellationException) throw failure }

    override suspend fun connect(address: String): TransportResult<Connection> {
        if (adapter == null || !BluetoothAdapter.checkBluetoothAddress(address)) {
            return TransportResult.Failure(TransportError.OPERATION_FAILED)
        }
        val device = adapter.getRemoteDevice(address)
        val peripheral = Peripheral(device) { mtu = LARGEST_MTU } as AndroidPeripheral
        try {
            peripheral.connect()
        } catch (cancelled: CancellationException) {
            release(peripheral)
            throw cancelled
        } catch (failure: Exception) {
            release(peripheral)
            return TransportResult.Failure(AndroidConnection.errorOf(failure))
        }
        return TransportResult.Success(AndroidConnection(address, peripheral, Bonding(appContext, device), scope))
    }

    private suspend fun release(peripheral: AndroidPeripheral) {
        withContext(NonCancellable) {
            try {
                peripheral.disconnect()
            } finally {
                peripheral.close()
            }
        }
    }

    private companion object {
        fun availabilityOf(state: Int?): RadioAvailability =
            when (state) {
                null -> RadioAvailability.UNSUPPORTED
                BluetoothAdapter.STATE_ON -> RadioAvailability.AVAILABLE
                else -> RadioAvailability.RADIO_OFF
            }
    }
}
