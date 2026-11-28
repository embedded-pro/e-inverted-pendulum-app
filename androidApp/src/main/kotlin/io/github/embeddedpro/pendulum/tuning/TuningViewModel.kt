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

/** [message] is the result of the last change that was not done. */
data class TuningState(
    val phase: TuningPhase,
    val armed: Boolean,
    val message: TuningResult.NotDone?,
)

private data class Local(
    val phase: TuningPhase = TuningPhase.NotUsable,
    val message: TuningResult.NotDone? = null,
)

/** Loading and changing the robot's tuning; see the tuning screen design. */
class TuningViewModel(
    private val tuning: TuningPort,
) : ViewModel() {
    private val local = MutableStateFlow(Local())
    private var load: Job? = null

    val state: StateFlow<TuningState> =
        combine(tuning.state, local) { session, local -> TuningState(local.phase, isArmed(session), local.message) }
            .stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                TuningState(local.value.phase, isArmed(tuning.state.value), null),
            )

    init {
        viewModelScope.launch {
            tuning.state.map(::canTune).distinctUntilChanged().collect { usable ->
                if (usable) loadAll() else stopLoading()
            }
        }
    }

    fun onLoadAgain() = loadAll()

    fun onSelect(strategy: Int) {
        val shown = local.value.phase as? TuningPhase.Shown ?: return
        if (state.value.armed || shown.selecting) return
        setPhase(shown.copy(selecting = true))
        viewModelScope.launch {
            when (val result = tuning.select(strategy)) {
                is TuningResult.Done -> loadAll()
                is TuningResult.NotDone -> local.update { it.copy(phase = shown, message = result) }
            }
        }
    }

    /** The slider for [index] moved to [value]; nothing is written until [onSlideEnd]. */
    fun onSlide(
        index: Int,
        value: Float,
    ) {
        if (state.value.armed) return
        updateParameter(index) { if (it.writing) it else it.copy(shown = value) }
    }

    fun onSlideEnd(index: Int) {
        if (state.value.armed) return
        val parameter = (local.value.phase as? TuningPhase.Shown)?.parameters?.getOrNull(index) ?: return
        if (parameter.writing) return
        updateParameter(index) { it.copy(writing = true) }
        viewModelScope.launch { finishWrite(index, parameter, tuning.write(parameter.description, parameter.shown)) }
    }

    private fun finishWrite(
        index: Int,
        parameter: ParameterView,
        result: TuningResult<Float>,
    ) {
        val held =
            when (result) {
                is TuningResult.Done -> result.value
                is TuningResult.Refused -> result.storedValue ?: parameter.description.value
                is TuningResult.NotDone -> parameter.description.value
            }
        updateParameter(index) { ParameterView(it.description.copy(value = held), held) }
        if (result is TuningResult.NotDone) local.update { it.copy(message = result) }
    }

    private fun loadAll() {
        load?.cancel()
        local.update { it.copy(phase = TuningPhase.Loading) }
        load = viewModelScope.launch { setPhase(loaded()) }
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

    private fun stopLoading() {
        load?.cancel()
        local.value = Local()
    }

    private fun setPhase(phase: TuningPhase) = local.update { it.copy(phase = phase) }

    private fun updateParameter(
        index: Int,
        change: (ParameterView) -> ParameterView,
    ) = local.update { current ->
        val shown = current.phase as? TuningPhase.Shown ?: return@update current
        val parameters =
            shown.parameters.mapIndexed { i, parameter ->
                if (i ==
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
