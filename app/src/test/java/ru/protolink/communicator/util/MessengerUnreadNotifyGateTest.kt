package ru.protolink.communicator.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerUnreadNotifyGateTest {
    @Test
    fun shouldShowOsNotification_atUn4And5() {
        // AT-UN-4: from other + chat not open → notify
        assertTrue(MessengerUnreadNotifyGate.shouldShowOsNotification(true, false, true))
        // AT-UN-4: from other + app backgrounded even if chat open → notify
        assertTrue(MessengerUnreadNotifyGate.shouldShowOsNotification(true, true, false))
        // AT-UN-5: matching chat open + foreground → suppress
        assertFalse(MessengerUnreadNotifyGate.shouldShowOsNotification(true, true, true))
        // Own send never notifies
        assertFalse(MessengerUnreadNotifyGate.shouldShowOsNotification(false, false, true))
        assertFalse(MessengerUnreadNotifyGate.shouldShowOsNotification(false, false, false))
    }
}
