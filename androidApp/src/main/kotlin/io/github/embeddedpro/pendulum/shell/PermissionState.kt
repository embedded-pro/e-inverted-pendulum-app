package io.github.embeddedpro.pendulum.shell

/** Bluetooth permission state, as in the app shell design, Part D. */
enum class PermissionState {
    UNKNOWN,
    GRANTED,
    DENIED,

    /** The platform no longer shows the request; only system settings can grant it. */
    BLOCKED,
    ;

    /** The state after the platform's request; a refusal without rationale after a refusal is final. */
    fun afterRequest(
        granted: Boolean,
        rationale: Boolean,
    ): PermissionState =
        when {
            granted -> GRANTED
            rationale -> DENIED
            this == DENIED || this == BLOCKED -> BLOCKED
            else -> DENIED
        }

    /** The state when the app returns, from what the platform now reports. */
    fun refreshed(granted: Boolean): PermissionState =
        when {
            granted -> GRANTED
            this == GRANTED -> UNKNOWN
            else -> this
        }
}
