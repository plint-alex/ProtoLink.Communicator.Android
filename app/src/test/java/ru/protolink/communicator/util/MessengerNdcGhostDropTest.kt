package ru.protolink.communicator.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessengerNdcGhostDropTest {
    private data class Row(val id: String, val isGroup: Boolean)

    @Test
    fun dropOmittedGroups_keepsApiGroup_dropsGhostSeed() {
        val canonical = "dcd7703a-1111-2222-3333-444444444444"
        val ghost = "0506d4b3-3a74-4a84-9c8b-4687b6ca7ba9"
        val peer = "a52b6095-7952-4535-90a1-ce8bdaf7f9c7"
        val contacts = listOf(
            Row(peer, false),
            Row(ghost, true),
            Row(canonical, true)
        )

        val next = MessengerNdcGhostDrop.dropOmittedGroups(
            contacts = contacts,
            apiGroupIds = listOf(canonical),
            isGroup = { it.isGroup },
            idOf = { it.id }
        )

        assertEquals(2, next.size)
        assertTrue(next.any { it.id == peer && !it.isGroup })
        assertTrue(next.any { it.id.equals(canonical, true) && it.isGroup })
        assertFalse(next.any { it.id.equals(ghost, true) })
    }

    @Test
    fun dropOmittedGroups_emptyApi_dropsAllLocalGroups() {
        val ghost = "0506d4b3-3a74-4a84-9c8b-4687b6ca7ba9"
        val peer = "a52b6095-7952-4535-90a1-ce8bdaf7f9c7"
        val next = MessengerNdcGhostDrop.dropOmittedGroups(
            contacts = listOf(Row(peer, false), Row(ghost, true)),
            apiGroupIds = emptyList(),
            isGroup = { it.isGroup },
            idOf = { it.id }
        )
        assertEquals(1, next.size)
        assertEquals(peer, next[0].id)
    }

    @Test
    fun omittedGroupIds_listsGhostOnly() {
        val canonical = "dcd7703a-1111-2222-3333-444444444444"
        val ghost = "0506d4b3-3a74-4a84-9c8b-4687b6ca7ba9"
        val omitted = MessengerNdcGhostDrop.omittedGroupIds(
            contacts = listOf(Row(ghost, true), Row(canonical, true)),
            apiGroupIds = listOf(canonical),
            isGroup = { it.isGroup },
            idOf = { it.id }
        )
        assertEquals(listOf(ghost), omitted)
    }

    @Test
    fun isSelectedGroupDropped_trueWhenOmitted() {
        assertTrue(
            MessengerNdcGhostDrop.isSelectedGroupDropped(
                selectedId = "0506d4b3-3a74-4a84-9c8b-4687b6ca7ba9",
                selectedIsGroup = true,
                apiGroupIds = listOf("dcd7703a-1111-2222-3333-444444444444")
            )
        )
        assertFalse(
            MessengerNdcGhostDrop.isSelectedGroupDropped(
                selectedId = "dcd7703a-1111-2222-3333-444444444444",
                selectedIsGroup = true,
                apiGroupIds = listOf("dcd7703a-1111-2222-3333-444444444444")
            )
        )
        assertFalse(
            MessengerNdcGhostDrop.isSelectedGroupDropped(
                selectedId = "a52b6095-7952-4535-90a1-ce8bdaf7f9c7",
                selectedIsGroup = false,
                apiGroupIds = emptyList()
            )
        )
    }
}
