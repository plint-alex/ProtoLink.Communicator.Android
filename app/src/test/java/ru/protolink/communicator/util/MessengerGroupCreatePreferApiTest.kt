package ru.protolink.communicator.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerGroupCreatePreferApiTest {
    private val self = "38a106af-1111-2222-3333-444444444444"
    private val alex = "a52b6095-7952-4535-90a1-ce8bdaf7f9c7"
    private val tina = "3a9a71a3-8c00-4b68-bf41-99f4a12245f1"

    @Test
    fun canSubmit_requiresTwoOthersAndTitle() {
        assertFalse(MessengerGroupCreatePreferApi.canSubmit(listOf(alex), "Team"))
        assertFalse(MessengerGroupCreatePreferApi.canSubmit(listOf(alex, tina), "  "))
        assertTrue(MessengerGroupCreatePreferApi.canSubmit(listOf(alex, tina), "Team"))
    }

    @Test
    fun memberUserIdsForRequest_includesSelf_dedupes() {
        val members = MessengerGroupCreatePreferApi.memberUserIdsForRequest(
            selfUserId = self,
            otherMemberIds = listOf(alex, tina, self, alex)
        )
        assertEquals(3, members.size)
        assertTrue(members.any { it.equals(self, true) })
        assertTrue(members.any { it.equals(alex, true) })
        assertTrue(members.any { it.equals(tina, true) })
    }

    @Test
    fun parseCreateResponse_readsGroupIdAndReused() {
        val group = "dcd7703a-1111-2222-3333-444444444444"
        val json =
            """{"groupId":"$group","title":"alex+owner+Tina","memberUserIds":[],"reused":true}"""
        val parsed = MessengerGroupCreatePreferApi.parseCreateResponse(json)!!
        assertEquals(group, parsed.groupId)
        assertEquals("alex+owner+Tina", parsed.title)
        assertTrue(parsed.reused)
    }

    @Test
    fun createPath_isPreferApiGroups() {
        assertEquals("api/Messenger/groups", MessengerGroupCreatePreferApi.CREATE_PATH)
    }
}
