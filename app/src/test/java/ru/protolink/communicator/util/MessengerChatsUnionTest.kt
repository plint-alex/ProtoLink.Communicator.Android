package ru.protolink.communicator.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerChatsUnionTest {
    @Test
    fun parseRows_peerAndGroup_xorKeys() {
        val peer = "a52b6095-7952-4535-90a1-ce8bdaf7f9c7"
        val group = "0506d4b3-3a74-4a84-9c8b-4687b6ca7ba9"
        val json =
            "[" +
                """{"kind":"peer","partnerUserId":"$peer","conversationGroupId":null,"title":"alex"},""" +
                """{"kind":"group","partnerUserId":null,"conversationGroupId":"$group","title":"alex+owner+Tina"}""" +
                "]"

        val rows = MessengerChatsUnion.parseRows(json)
        assertEquals(2, rows.size)
        assertTrue(
            rows.any {
                it.kind == MessengerConversationScope.KIND_PEER &&
                    it.partnerUserId == peer &&
                    it.conversationGroupId == null
            }
        )
        assertTrue(
            rows.any {
                it.kind == MessengerConversationScope.KIND_GROUP &&
                    it.conversationGroupId == group &&
                    it.partnerUserId == null &&
                    it.title == "alex+owner+Tina"
            }
        )

        val groups = MessengerChatsUnion.groupRowsOnly(rows)
        assertEquals(1, groups.size)
        assertEquals(group, groups[0].conversationGroupId)
    }

    @Test
    fun parseRows_groupKind_dropsPartnerKey() {
        val peer = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val group = "0506d4b3-3a74-4a84-9c8b-4687b6ca7ba9"
        val json =
            """[{"kind":"group","partnerUserId":"$peer","conversationGroupId":"$group","title":"bad"}]"""
        val rows = MessengerChatsUnion.parseRows(json)
        assertEquals(1, rows.size)
        assertEquals(MessengerConversationScope.KIND_GROUP, rows[0].kind)
        assertNull(rows[0].partnerUserId)
        assertEquals(group, rows[0].conversationGroupId)
    }
}
