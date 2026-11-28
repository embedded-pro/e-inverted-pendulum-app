package io.github.embeddedpro.pendulum.tuning

import io.github.embeddedpro.pendulum.session.ParameterDescription
import io.github.embeddedpro.pendulum.session.RobotSession
import io.github.embeddedpro.pendulum.session.SessionState
import io.github.embeddedpro.pendulum.session.StrategyList
import io.github.embeddedpro.pendulum.session.TuningResult
import kotlinx.coroutines.flow.StateFlow

/** The tuning screen's view of the app's robot session. */
class RobotTuning(
    private val session: RobotSession,
) : TuningPort {
    override val state: StateFlow<SessionState> = session.state

    override suspend fun strategies(): TuningResult<StrategyList> = session.tuning.strategies()

    override suspend fun parameters(): TuningResult<List<ParameterDescription>> = session.tuning.parameters()

    override suspend fun select(strategy: Int): TuningResult<Unit> = session.tuning.select(strategy)

    override suspend fun write(
        parameter: ParameterDescription,
        value: Float,
    ): TuningResult<Float> = session.tuning.write(parameter, value)
}
