package io.github.embeddedpro.pendulum.link

import com.juul.kable.GattStatusException
import com.juul.kable.NotConnectedException
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidConnectionErrorTest {
    @Test
    fun aLostConnectionIsDisconnected() {
        assertEquals(TransportError.DISCONNECTED, AndroidConnection.errorOf(NotConnectedException()))
    }

    @Test
    fun aMissingCharacteristicIsNotFound() {
        assertEquals(TransportError.NOT_FOUND, AndroidConnection.errorOf(NoSuchElementException()))
    }

    @Test
    fun insufficientAuthenticationIsAnEncryptionFailure() {
        assertEquals(TransportError.ENCRYPTION_FAILED, AndroidConnection.errorOf(GattStatusException(status = 0x05)))
    }

    @Test
    fun insufficientEncryptionIsAnEncryptionFailure() {
        assertEquals(TransportError.ENCRYPTION_FAILED, AndroidConnection.errorOf(GattStatusException(status = 0x0F)))
    }

    @Test
    fun anyOtherGattStatusIsAFailedOperation() {
        assertEquals(TransportError.OPERATION_FAILED, AndroidConnection.errorOf(GattStatusException(status = 0x85)))
    }

    @Test
    fun anyOtherFailureIsAFailedOperation() {
        assertEquals(TransportError.OPERATION_FAILED, AndroidConnection.errorOf(IllegalArgumentException()))
    }
}
