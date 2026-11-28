package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.Compatibility
import io.github.embeddedpro.pendulum.protocol.RobotService
import io.github.embeddedpro.pendulum.protocol.VersionCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val CONNECT_TIMEOUT_MS = 10_000L
private const val PAIRING_TIMEOUT_MS = 30_000L
private const val LARGEST_MTU = 517
private const val DEFAULT_MTU = 23
private val RECONNECT_DELAYS_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L)
private const val LONGEST_RECONNECT_DELAY_MS = 10_000L
private val MOTION = CharacteristicId(RobotService.service, RobotService.motion)
private val NOT_READY = TransportResult.Failure(TransportError.DISCONNECTED)

/**
 * Owns the link to one robot; see the link manager design.
 * [scope] must run on one thread: link control and all link work are confined to it.
 * The data path (read, write, subscribe, motion) may be called from any thread.
 */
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

    /** The ready link with its own motion queue and sender; both end with the link. */
    private class ReadyLink(
        val connection: Connection,
        val motion: Channel<ByteArray>,
        val sender: Job,
    )

    private var connection: Connection? = null
    private val readyLink = MutableStateFlow<ReadyLink?>(null)

    val state: StateFlow<LinkState> = mutableState.asStateFlow()

    /** Robots found by the last scan, one entry per address with its latest signal. */
    val scanResults: StateFlow<List<Advertisement>> = mutableScanResults.asStateFlow()

    init {
        scope.launch { transport.availability.collect(::onAvailability) }
    }

    /** Current value of [id]; DISCONNECTED unless [LinkState.Ready]. */
    suspend fun read(id: CharacteristicId): TransportResult<ByteArray> =
        readyLink.value.let { ready -> if (ready == null) NOT_READY else ready.connection.read(id) }

    /** Acknowledged write; DISCONNECTED unless [LinkState.Ready]. */
    suspend fun write(
        id: CharacteristicId,
        value: ByteArray,
    ): TransportResult<Unit> =
        readyLink.value.let { ready ->
            if (ready ==
                null
            ) {
                NOT_READY
            } else {
                ready.connection.write(id, value)
            }
        }

    /** Notifications on [id], unchanged and in arrival order, until the link is lost. */
    suspend fun subscribe(id: CharacteristicId): TransportResult<Flow<ByteArray>> =
        readyLink.value.let { ready -> if (ready == null) NOT_READY else ready.connection.subscribe(id) }

    /**
     * Queues a copy of a motion value, written without response. At most one value waits; a newer one
     * replaces it. Each link has its own queue, so a value sent before [LinkState.Ready], or still waiting
     * when the link ends, is never written on another link. A failed motion write is not reported:
     * motion is sent again at its own rate, and link loss shows in [state].
     */
    fun sendMotion(value: ByteArray) {
        readyLink.value?.let { it.motion.trySend(value.copyOf()) }
    }

    private fun openReadyLink(link: Connection) {
        val motion = Channel<ByteArray>(Channel.CONFLATED)
        val sender = scope.launch { for (value in motion) link.writeWithoutResponse(MOTION, value) }
        readyLink.value = ReadyLink(link, motion, sender)
    }

    private fun closeReadyLink() {
        val ready = readyLink.value ?: return
        readyLink.value = null
        ready.motion.close()
        ready.sender.cancel()
    }

    /** Starts a scan. Only from [LinkState.Idle]; otherwise ignored. */
    fun scan() {
        scope.launch {
            if (mutableState.value !is LinkState.Idle) return@launch
            replaceWork {
                mutableScanResults.value = emptyList()
                mutableState.value = LinkState.Scanning
                transport.scan(RobotService.service).collect(::addAdvertisement)
            }
        }
    }

    /** Ends a scan and returns to [LinkState.Idle]. Only from [LinkState.Scanning]. */
    fun stopScan() {
        scope.launch {
            if (mutableState.value == LinkState.Scanning) replaceWork { mutableState.value = LinkState.Idle() }
        }
    }

    /** Ends any current link or scan, then links to [address]. Ignored while [LinkState.Unavailable]. */
    fun connect(address: String) {
        scope.launch {
            if (mutableState.value !is LinkState.Unavailable) replaceWork { runLink(address) }
        }
    }

    /** Ends any link, scan or reconnection. Ends in [LinkState.Idle] unless the radio is unavailable. */
    fun disconnect() {
        scope.launch {
            if (mutableState.value !is LinkState.Unavailable) replaceWork { mutableState.value = LinkState.Idle() }
        }
    }

    private fun replaceWork(next: suspend () -> Unit) {
        val previous = work
        work =
            scope.launch {
                previous?.cancelAndJoin()
                connection?.let { release(it) }
                next()
            }
    }

    private fun onAvailability(availability: RadioAvailability) {
        if (availability != RadioAvailability.AVAILABLE) {
            replaceWork {
                val now = transport.availability.value
                mutableState.value =
                    if (now == RadioAvailability.AVAILABLE) LinkState.Idle() else LinkState.Unavailable(now)
            }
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
        val outcome = checkAndPair(address, link)
        if (outcome is Outcome.Failed) release(link)
        return outcome
    }

    private suspend fun checkAndPair(
        address: String,
        link: Connection,
    ): Outcome {
        mutableState.value = LinkState.Checking(address)
        val identity =
            when (val read = link.readDeviceInformation()) {
                is TransportResult.Failure -> return Outcome.Failed(LinkFailure.ConnectFailed(read.error))
                is TransportResult.Success -> read.value
            }
        val known =
            when (val compatibility = versionCheck.check(identity)) {
                is Compatibility.Incompatible -> return Outcome.Failed(
                    LinkFailure.Incompatible(compatibility, identity),
                )
                is Compatibility.Compatible ->
                    identity ?: return Outcome.Failed(LinkFailure.Incompatible(Compatibility.MissingService, null))
            }
        mutableState.value = LinkState.Pairing(address, known)
        if (!pair(link)) return Outcome.Failed(LinkFailure.PairingFailed)
        mutableState.value = LinkState.Negotiating(address, known)
        val mtu = negotiateMtu(link) ?: return Outcome.Failed(LinkFailure.ConnectFailed(TransportError.DISCONNECTED))
        openReadyLink(link)
        mutableState.value = LinkState.Ready(address, known, mtu)
        return Outcome.Established(link)
    }

    /** The agreed MTU, the default after a refused request, or null when the link is lost. */
    private suspend fun negotiateMtu(link: Connection): Int? =
        when (val agreed = link.requestMtu(LARGEST_MTU)) {
            is TransportResult.Success -> agreed.value
            is TransportResult.Failure -> if (agreed.error == TransportError.DISCONNECTED) null else DEFAULT_MTU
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

    private suspend fun holdUntilLost(link: Connection) {
        link.isConnected.first { !it }
        release(link)
    }

    private suspend fun release(link: Connection) {
        closeReadyLink()
        if (connection === link) connection = null
        withContext(NonCancellable) { link.disconnect() }
    }

    private fun finish(failure: LinkFailure) {
        mutableState.value = LinkState.Idle(failure)
    }

    private companion object {
        fun initialState(availability: RadioAvailability): LinkState =
            if (availability == RadioAvailability.AVAILABLE) LinkState.Idle() else LinkState.Unavailable(availability)
    }
}
