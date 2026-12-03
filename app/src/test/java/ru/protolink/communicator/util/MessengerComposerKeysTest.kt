package ru.protolink.communicator.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerComposerKeysTest {
    @Test
    fun shouldSendOnEnter_bareEnter_true() {
        assertTrue(MessengerComposerKeys.shouldSendOnEnter(isEnterKey = true, shiftDown = false))
    }

    @Test
    fun shouldSendOnEnter_shiftEnter_false() {
        assertFalse(MessengerComposerKeys.shouldSendOnEnter(isEnterKey = true, shiftDown = true))
    }

    @Test
    fun shouldSendOnEnter_nonEnter_false() {
        assertFalse(MessengerComposerKeys.shouldSendOnEnter(isEnterKey = false, shiftDown = false))
        assertFalse(MessengerComposerKeys.shouldSendOnEnter(isEnterKey = false, shiftDown = true))
    }
}
