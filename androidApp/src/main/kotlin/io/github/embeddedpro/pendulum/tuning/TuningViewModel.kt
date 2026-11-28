package io.github.embeddedpro.pendulum.tuning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.embeddedpro.pendulum.link.LinkState
import io.github.embeddedpro.pendulum.protocol.Coded
import io.github.embeddedpro.pendulum.protocol.ProtocolFeature
import io.github.embeddedpro.pendulum.protocol.RobotMode
import io.github.embeddedpro.pendulum.session.ParameterDescription
import io.github.embeddedpro.pendulum.session.SessionState
import io.github.embeddedpro.pendulum.session.StrategyList
import io.github.embeddedpro.pendulum.session.TuningResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the tuning screen needs from the robot session. */
interface TuningPort {
    val state: StateFlow<SessionState>

    suspend fun strategies(): TuningResult<StrategyList>

    suspend fun parameters(): TuningResult<List<ParameterDescription>>

    suspend fun select(strategy: Int): TuningResult<Unit>

    suspend fun write(
        parameter: ParameterDescription,
        value: Float,
    ): TuningResult<Float>
}

/** One parameter as shown: the robot's description, the shown value and whether a write is pending. */
data class ParameterView(
    val description: ParameterDescription,
    val shown: Float,
    val writing: Boolean = false,
)

sealed interface TuningPhase {
    data object NotUsable : TuningPhase

    data object Loading : TuningPhase

    data class Failed(
        val reason: TuningResult.NotDone,
    ) : TuningPhase

    data class Shown(
        val strategies: StrategyList,
        val parameters: List<ParameterView>,
        val selecting: Boolean = false,
    ) : TuningPhase
}

/** What the operator was doing when a change was not done. */
enum class TuningAction {
    SELECT,
    WRITE,
}

data class TuningMessage(
    val action: TuningAction,
    val result: TuningResult.NotDone,
)

/** [message] is the last change that was not done; it clears at the next change or load. */
data class TuningState(
    val phase: TuningPhase,
    val armed: Boolean,
    val message: TuningMessage?,
)

private data class Local(
    val phase: TuningPhase = TuningPhase.NotUsable,
    val message: TuningMessage? = null,
)

/**
 * Loading and changing the robot's tuning; see the tuning screen design. Every load, select and write
 * runs in the work of one load; a new load or the loss of tuning cancels it, so no late reply lands.
 */
class TuningViewModel(
    private val tuning: TuningPort,
) : ViewModel() {
    private val local = MutableStateFlow(Local())
    private var work = Job(viewModelScope.coroutineContext[Job])

    val state: StateFlow<TuningState> =
        combine(
            tuning.state,
            local,
        ) { session, current -> TuningState(current.phase, isArmed(session), current.message) }
            .stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                TuningState(local.value.phase, isArmed(tuning.state.value), null),
            )

    init {
        viewModelScope.launch {
            tuning.state.map(::canTune).distinctUntilChanged().collect { usable ->
                if (usable) loadAll() else reset(Local())
            }
        }
    }

    fun onLoadAgain() {
        if (local.value.phase is TuningPhase.Failed) loadAll()
    }

    fun onSelect(strategy: Int) {
        val shown = shownPhase() ?: return
        if (state.value.armed || shown.selecting) return
        local.update { it.copy(phase = shown.copy(selecting = true), message = null) }
        launchInWork {
            when (val result = tuning.select(strategy)) {
                is TuningResult.Done -> loadAll()
                is TuningResult.NotDone -> endSelect(result)
            }
        }
    }

    /** The slider of parameter [index] moved to [value]; nothing is written until [onSlideEnd]. */
    fun onSlide(
        index: Int,
        value: Float,
    ) {
        if (!canChange()) return
        updateParameter(index) { if (it.writing) it else it.copy(shown = value) }
    }

    /** The operator let go of the slider of parameter [index]: one write, or back to the robot's value. */
    fun onSlideEnd(index: Int) {
        val parameter = shownPhase()?.parameters?.firstOrNull { it.description.index == index } ?: return
        if (parameter.writing) return
        if (!canChange()) return updateParameter(index) { it.copy(shown = it.description.value) }
        local.update { it.copy(message = null) }
        updateParameter(index) { it.copy(writing = true) }
        launchInWork { endWrite(parameter, tuning.write(parameter.description, parameter.shown)) }
    }

    private fun endSelect(result: TuningResult.NotDone) =
        local.update { current ->
            val shown = current.phase as? TuningPhase.Shown ?: return@update current
            current.copy(phase = shown.copy(selecting = false), message = TuningMessage(TuningAction.SELECT, result))
        }

    private fun endWrite(
        parameter: ParameterView,
        result: TuningResult<Float>,
    ) {
        val held =
            when (result) {
                is TuningResult.Done -> result.value
                is TuningResult.Refused -> result.storedValue ?: parameter.description.value
                is TuningResult.NotDone -> parameter.description.value
            }
        updateParameter(parameter.description.index) { ParameterView(it.description.copy(value = held), held) }
        if (result is TuningResult.NotDone) {
            local.update {
                it.copy(
                    message = TuningMessage(TuningAction.WRITE, result),
                )
            }
        }
    }

    private fun loadAll() {
        reset(Local(phase = TuningPhase.Loading))
        launchInWork { local.update { it.copy(phase = loaded()) } }
    }

    private suspend fun loaded(): TuningPhase {
        val strategies =
            when (val result = tuning.strategies()) {
                is TuningResult.NotDone -> return TuningPhase.Failed(result)
                is TuningResult.Done -> result.value
            }
        return when (val result = tuning.parameters()) {
            is TuningResult.NotDone -> TuningPhase.Failed(result)
            is TuningResult.Done -> TuningPhase.Shown(strategies, result.value.map { ParameterView(it, it.value) })
        }
    }

    /** Cancels every load, select and write of the last load, then shows [next]. */
    private fun reset(next: Local) {
        work.cancel()
        work = Job(viewModelScope.coroutineContext[Job])
        local.value = next
    }

    private fun launchInWork(block: suspend () -> Unit) {
        viewModelScope.launch(work) { block() }
    }

    private fun shownPhase(): TuningPhase.Shown? = local.value.phase as? TuningPhase.Shown

    private fun canChange(): Boolean = !state.value.armed && shownPhase()?.selecting == false

    private fun updateParameter(
        index: Int,
        change: (ParameterView) -> ParameterView,
    ) = local.update { current ->
        val shown = current.phase as? TuningPhase.Shown ?: return@update current
        val parameters =
            shown.parameters.map { parameter ->
                if (parameter.description.index ==
                    index
                ) {
                    change(parameter)
                } else {
                    parameter
                }
            }
        current.copy(phase = shown.copy(parameters = parameters))
    }
}

private fun canTune(session: SessionState): Boolean =
    session.link is LinkState.Ready && ProtocolFeature.TUNING in session.features

private fun isArmed(session: SessionState): Boolean = session.mode?.mode == Coded.Known(RobotMode.ARMED)
