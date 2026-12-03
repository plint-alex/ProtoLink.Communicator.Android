package ru.protolink.communicator.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerConversationScopeTest {
    @Test
    fun messagePageSize_isModest() {
        assertEquals(100, MessengerConversationScope.MESSAGE_PAGE_SIZE)
        assertTrue(MessengerConversationScope.MESSAGE_PAGE_SIZE <= 100)
    }

    @Test
    fun conversationUserIds_pair_returnsBoth() {
        val me = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val partner = "11111111-2222-3333-4444-555555555555"
        val ids = MessengerConversationScope.conversationUserIds(me, partner)
        assertEquals(2, ids.size)
        assertTrue(ids.contains(me))
        assertTrue(ids.contains(partner))
        assertFalse(MessengerConversationScope.isSelfChat(me, partner))
    }

    @Test
    fun conversationUserIds_selfChat_returnsOne() {
        val me = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val ids = MessengerConversationScope.conversationUserIds(me, me)
        assertEquals(listOf(me), ids)
        assertTrue(MessengerConversationScope.isSelfChat(me, me))
    }

    @Test
    fun conversationUserIds_selfChat_caseInsensitive() {
        val me = "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE"
        val ids = MessengerConversationScope.conversationUserIds(me, me.lowercase())
        assertEquals(1, ids.size)
        assertTrue(MessengerConversationScope.isSelfChat(me, me.lowercase()))
    }

    @Test
    fun isValidXorSelection_peerOrGroup_notBoth() {
        val peer = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val group = "0506d4b3-3a74-4a84-9c8b-4687b6ca7ba9"
        assertTrue(MessengerConversationScope.isValidXorSelection(peer, null))
        assertTrue(MessengerConversationScope.isValidXorSelection(null, group))
        assertFalse(MessengerConversationScope.isValidXorSelection(peer, group))
        assertFalse(MessengerConversationScope.isValidXorSelection(null, null))
        assertFalse(MessengerConversationScope.isValidXorSelection("", ""))
    }

    @Test
    fun messagesDiskFileName_groupNamespaceDistinctFromPeer() {
        val owner = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val id = "11111111-2222-3333-4444-555555555555"
        val peer = MessengerConversationScope.messagesDiskFileName(owner, isGroup = false, id)
        val group = MessengerConversationScope.messagesDiskFileName(owner, isGroup = true, id)
        assertEquals(
            "messages-${MessengerConversationScope.normalizeId(owner)}-${MessengerConversationScope.normalizeId(id)}.json",
            peer
        )
        assertEquals(
            "messages-group-${MessengerConversationScope.normalizeId(owner)}-${MessengerConversationScope.normalizeId(id)}.json",
            group
        )
        assertNotEquals(peer, group)
    }
}
