package ru.protolink.communicator.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerGroupMarkReadPreferApiTest {
    private val group = "cccccccc-cccc-cccc-cccc-cccccccccccc"
    private val msg = "11111111-1111-1111-1111-111111111111"

    @Test
    fun preferApi_batchPath_andBody_useLockedWire() {
        assertEquals(
            "api/Messenger/groups/$group/messages/read",
            MessengerGroupMarkReadPreferApi.buildBatchReadPath(group)
        )
        assertEquals(
            "api/Messenger/messages/$msg/read",
            MessengerGroupMarkReadPreferApi.buildSingleReadPath(msg)
        )

        val body = MessengerGroupMarkReadPreferApi.buildBatchBody(
            listOf(msg, "", "00000000-0000-0000-0000-000000000000", msg.uppercase())
        )
        val ids = body["messageIds"].orEmpty()
        assertEquals(1, ids.size)
        assertTrue(ids[0].equals(msg, ignoreCase = true))
        assertFalse(ids.any { it.startsWith("00000000") })
    }

    @Test
    fun forbidsClientParentIdsMarkRead() {
        assertFalse(MessengerGroupMarkReadPreferApi.isClientParentIdsMarkReadAllowed())
    }
}
