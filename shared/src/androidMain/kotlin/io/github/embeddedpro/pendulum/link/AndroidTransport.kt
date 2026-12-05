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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val LARGEST_MTU = 517

/**
 * The Android Bluetooth radio behind the transport interface.
 * Each connection runs in a child of [scope] until it ends.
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

    // A scan the platform refuses (permission withdrawn, radio off) ends the flow; availability reports the cause.
    @OptIn(ExperimentalUuidApi::class)
    override fun scan(service: String): Flow<Advertisement> =
        Scanner { filters { match { services = listOf(Uuid.parse(service)) } } }
            .advertisements
            .map { Advertisement(it.identifier, it.name, it.rssi) }
            .catch { failure -> if (failure is CancellationException) throw failure }

    override suspend fun connect(address: String): TransportResult<Connection> {
        val device =
            adapter?.getRemoteDevice(address) ?: return TransportResult.Failure(TransportError.OPERATION_FAILED)
        val peripheral = Peripheral(device) { mtu = LARGEST_MTU } as AndroidPeripheral
        val connection = AndroidConnection(address, peripheral, Bonding(appContext, device), scope)
        return when (val opened = connection.open()) {
            is TransportResult.Success -> TransportResult.Success(connection)
            is TransportResult.Failure -> {
                connection.disconnect()
                opened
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
