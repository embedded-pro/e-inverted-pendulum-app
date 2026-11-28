package io.github.embeddedpro.pendulum.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.embeddedpro.pendulum.session.SessionState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The link indicator for the top bar of every screen. */
class ShellViewModel(
    session: StateFlow<SessionState>,
) : ViewModel() {
    val link: StateFlow<LinkIndicator> =
        session
            .map { linkIndicatorOf(it.link) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, linkIndicatorOf(session.value.link))
}
