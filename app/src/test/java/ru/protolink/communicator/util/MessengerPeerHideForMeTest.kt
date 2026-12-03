package ru.protolink.communicator.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerPeerHideForMeTest {
    private data class Row(val id: String, val isGroup: Boolean)

    private val self = "38a106af-1111-2222-3333-444444444444"
    private val alex = "a52b6095-7952-4535-90a1-ce8bdaf7f9c7"
    private val tina = "3a9a71a3-8c00-4b68-bf41-99f4a12245f1"
    private val group = "dcd7703a-1111-2222-3333-444444444444"

    @Test
    fun omitHiddenPeers_hidesPeer_keepsGroup() {
        val next = MessengerPeerHideForMe.omitHiddenPeers(
            contacts = listOf(Row(alex, false), Row(tina, false), Row(group, true)),
            hiddenPartnerIds = listOf(alex),
            isGroup = { it.isGroup },
            idOf = { it.id }
        )
        assertEquals(2, next.size)
        assertTrue(next.any { it.id == tina })
        assertTrue(next.any { it.id == group && it.isGroup })
        assertFalse(next.any { it.id == alex })
    }

    @Test
    fun withHiddenPartner_addsDurableId() {
        val set = MessengerPeerHideForMe.withHiddenPartner(emptySet(), alex)
        assertTrue(set.any { it.equals(alex, true) })
    }

    @Test
    fun canHidePeer_rejectsGroupAndSelf() {
        assertTrue(MessengerPeerHideForMe.canHidePeer(false, self, alex))
        assertFalse(MessengerPeerHideForMe.canHidePeer(true, self, group))
        assertFalse(MessengerPeerHideForMe.canHidePeer(false, self, self))
    }
}
