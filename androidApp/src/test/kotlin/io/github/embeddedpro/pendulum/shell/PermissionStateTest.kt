package io.github.embeddedpro.pendulum.shell

import kotlin.test.Test
import kotlin.test.assertEquals

class PermissionStateTest {
    @Test
    fun grantedRequestIsGranted() {
        assertEquals(PermissionState.GRANTED, PermissionState.UNKNOWN.afterRequest(granted = true, rationale = false))
    }

    @Test
    fun refusalWithRationaleIsDenied() {
        assertEquals(PermissionState.DENIED, PermissionState.UNKNOWN.afterRequest(granted = false, rationale = true))
    }

    @Test
    fun firstRefusalWithoutRationaleIsDenied() {
        assertEquals(PermissionState.DENIED, PermissionState.UNKNOWN.afterRequest(granted = false, rationale = false))
    }

    @Test
    fun refusalWithoutRationaleAfterADenialIsBlocked() {
        assertEquals(PermissionState.BLOCKED, PermissionState.DENIED.afterRequest(granted = false, rationale = false))
    }

    @Test
    fun blockedStaysBlockedAfterAnotherRefusal() {
        assertEquals(PermissionState.BLOCKED, PermissionState.BLOCKED.afterRequest(granted = false, rationale = false))
    }

    @Test
    fun permissionGrantedInSettingsIsGranted() {
        assertEquals(PermissionState.GRANTED, PermissionState.BLOCKED.refreshed(granted = true))
    }

    @Test
    fun revokedPermissionIsUnknown() {
        assertEquals(PermissionState.UNKNOWN, PermissionState.GRANTED.refreshed(granted = false))
    }

    @Test
    fun refreshWithoutPermissionKeepsTheRefusal() {
        assertEquals(PermissionState.BLOCKED, PermissionState.BLOCKED.refreshed(granted = false))
    }
}
