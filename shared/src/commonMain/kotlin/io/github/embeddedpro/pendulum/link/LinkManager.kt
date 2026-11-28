package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.Compatibility
import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.DeviceInformationService
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.VersionCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val CONNECT_TIMEOUT_MS = 10_000L
private const val PAIRING_TIMEOUT_MS = 30_000L
private const val LARGEST_MTU = 517
private const val DEFAULT_MTU = 23
private val RECONNECT_DELAYS_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L)
private const val LONGEST_RECONNECT_DELAY_MS = 10_000L

/** Owns the link to one robot; see the link manager design. All work runs in [scope]. */
class LinkManager(
    private val transport: Transport,
    private val versionCheck: VersionCheck,
    private val scope: CoroutineScope,
) {
    private sealed interface Outcome {
        data class Established(
            val connection: Connection,
        ) : Outcome

        data class Failed(
            val failure: LinkFailure,
        ) : Outcome
    }

    private val mutableState = MutableStateFlow(initialState(transport.availability.value))
    private val mutableScanResults = MutableStateFlow<List<Advertisement>>(emptyList())
    private var work: Job? = null
    private var connection: Connection? = null

    val state: StateFlow<LinkState> = mutableState.asStateFlow()
    val scanResults: StateFlow<List<Advertisement>> = mutableScanResults.asStateFlow()

    init {
        scope.launch { transport.availability.collect(::onAvailability) }
    }

    fun scan() {
        if (mutableState.value !is LinkState.Idle) return
        mutableScanResults.value = emptyList()
        mutableState.value = LinkState.Scanning
        work = scope.launch { transport.scan(RobotService.service).collect(::addAdvertisement) }
    }

    fun stopScan() {
        if (mutableState.value != LinkState.Scanning) return
        work?.cancel()
        mutableState.value = LinkState.Idle()
    }

    fun connect(address: String) {
        if (mutableState.value is LinkState.Unavailable) return
        endLink()
        work = scope.launch { runLink(address) }
    }

    fun disconnect() {
        endLink()
        mutableState.value = LinkState.Idle()
    }

    private fun endLink() {
        work?.cancel()
        val ending = connection
        connection = null
        ending?.let { scope.launch { it.disconnect() } }
    }

    private fun onAvailability(availability: RadioAvailability) {
        if (availability != RadioAvailability.AVAILABLE) {
            endLink()
            mutableState.value = LinkState.Unavailable(availability)
        } else if (mutableState.value is LinkState.Unavailable) {
            mutableState.value = LinkState.Idle()
        }
    }

    private fun addAdvertisement(advertisement: Advertisement) {
        mutableScanResults.update { found -> found.filterNot { it.address == advertisement.address } + advertisement }
    }

    private suspend fun runLink(address: String) {
        when (val outcome = establish(address)) {
            is Outcome.Failed -> return finish(outcome.failure)
            is Outcome.Established -> holdUntilLost(outcome.connection)
        }
        reconnect(address)
    }

    private suspend fun reconnect(address: String) {
        var attempt = 0
        while (true) {
            mutableState.value = LinkState.Reconnecting(address, attempt + 1)
            delay(RECONNECT_DELAYS_MS.getOrElse(attempt) { LONGEST_RECONNECT_DELAY_MS })
            attempt++
            when (val outcome = establish(address)) {
                is Outcome.Failed -> if (outcome.failure !is LinkFailure.ConnectFailed) return finish(outcome.failure)
                is Outcome.Established -> {
                    holdUntilLost(outcome.connection)
                    attempt = 0
                }
            }
        }
    }

    private suspend fun establish(address: String): Outcome {
        mutableState.value = LinkState.Connecting(address)
        val opened = withTimeoutOrNull(CONNECT_TIMEOUT_MS) { transport.connect(address) }
        val link =
            when (opened) {
                null -> return Outcome.Failed(LinkFailure.ConnectFailed(TransportError.TIMEOUT))
                is TransportResult.Failure -> return Outcome.Failed(LinkFailure.ConnectFailed(opened.error))
                is TransportResult.Success -> opened.value
            }
        connection = link
        return checkAndPair(address, link).also { if (it is Outcome.Failed) endLink() }
    }

    private suspend fun checkAndPair(
        address: String,
        link: Connection,
    ): Outcome {
        mutableState.value = LinkState.Checking(address)
        val identity =
            when (val read = readIdentity(link)) {
                is TransportResult.Failure -> return Outcome.Failed(LinkFailure.ConnectFailed(read.error))
                is TransportResult.Success -> read.value
            }
        val compatibility = versionCheck.check(identity)
        if (compatibility is Compatibility.Incompatible) return Outcome.Failed(LinkFailure.Incompatible(compatibility))
        val known = identity ?: return Outcome.Failed(LinkFailure.Incompatible(Compatibility.MissingService))
        mutableState.value = LinkState.Pairing(address, known)
        if (!pair(link)) return Outcome.Failed(LinkFailure.PairingFailed)
        mutableState.value = LinkState.Negotiating(address, known)
        val mtu = link.requestMtu(LARGEST_MTU).valueOrNull() ?: DEFAULT_MTU
        mutableState.value = LinkState.Ready(address, known, mtu)
        return Outcome.Established(link)
    }

    private suspend fun pair(link: Connection): Boolean =
        withTimeoutOrNull(PAIRING_TIMEOUT_MS) {
            when (val encrypted = link.encrypt()) {
                is TransportResult.Success -> true
                is TransportResult.Failure ->
                    encrypted.error == TransportError.ENCRYPTION_FAILED &&
                        link.removeBond() is TransportResult.Success &&
                        link.encrypt() is TransportResult.Success
            }
        } ?: false

    private suspend fun readIdentity(link: Connection): TransportResult<DeviceInformation?> {
        val texts =
            listOf(
                DeviceInformationService.softwareRevision,
                DeviceInformationService.firmwareRevision,
                DeviceInformationService.manufacturerName,
                DeviceInformationService.modelNumber,
            ).map { uuid ->
                when (val read = link.read(CharacteristicId(DeviceInformationService.service, uuid))) {
                    is TransportResult.Success -> read.value.decodeToString()
                    is TransportResult.Failure -> if (read.error == TransportError.NOT_FOUND) null else return read
                }
            }
        if (texts.all { it == null }) return TransportResult.Success(null)
        val (software, firmware, manufacturer, model) = texts
        return TransportResult.Success(DeviceInformation(software, firmware, manufacturer, model))
    }

    private suspend fun holdUntilLost(link: Connection) {
        link.isConnected.first { !it }
        connection = null
    }

    private fun finish(failure: LinkFailure) {
        mutableState.value = LinkState.Idle(failure)
    }

    private companion object {
        fun initialState(availability: RadioAvailability): LinkState =
            if (availability == RadioAvailability.AVAILABLE) LinkState.Idle() else LinkState.Unavailable(availability)
    }
}
