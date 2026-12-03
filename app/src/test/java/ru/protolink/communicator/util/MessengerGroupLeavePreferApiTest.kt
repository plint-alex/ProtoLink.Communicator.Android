package ru.protolink.communicator.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerGroupLeavePreferApiTest {
    @Test
    fun buildLeavePath_matchesLeave1PreferApi() {
        val id = "dcd7703a-1111-2222-3333-444444444444"
        assertEquals(
            "api/Messenger/groups/$id/leave",
            MessengerGroupLeavePreferApi.buildLeavePath(id)
        )
    }

    @Test
    fun atNdc5_forbidsSoftHideDeleteEntityParentIdsLeave() {
        assertFalse(MessengerGroupLeavePreferApi.isSoftHideLeaveAllowed())
        assertFalse(MessengerGroupLeavePreferApi.isDeleteEntityLeaveAllowed())
        assertFalse(MessengerGroupLeavePreferApi.isClientParentIdsLeaveAllowed())
    }

    @Test
    fun shouldDropChatsRowAfterLeaveHttp_onlyOnSuccess() {
        assertTrue(MessengerGroupLeavePreferApi.shouldDropChatsRowAfterLeaveHttp(true))
        assertFalse(MessengerGroupLeavePreferApi.shouldDropChatsRowAfterLeaveHttp(false))
    }
}
