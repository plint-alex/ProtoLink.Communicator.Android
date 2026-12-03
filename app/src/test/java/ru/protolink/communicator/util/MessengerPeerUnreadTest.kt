package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import com.google.gson.JsonPrimitive
import org.junit.Test
import ru.protolink.communicator.data.SystemEntities
import ru.protolink.communicator.data.api.EntityDto
import ru.protolink.communicator.data.api.EntityValueDto

class MessengerPeerUnreadTest {
    private val me = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
    private val peer = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
    private val other = "cccccccc-cccc-cccc-cccc-cccccccccccc"

    @Test
    fun resolveSender_prefersSenderString_thenCreator() {
        val withSender = listOf(
            ev("StringValue", "hi", SystemEntities.MESSAGE),
            ev("StringValue", "sender:$peer", SystemEntities.SENT)
        )
        assertThat(MessengerPeerUnread.resolveSender(withSender, me)).isEqualTo(peer)

        val conv1 = listOf(ev("StringValue", "hi", SystemEntities.MESSAGE))
        assertThat(MessengerPeerUnread.resolveSender(conv1, peer)).isEqualTo(peer)
        assertThat(MessengerPeerUnread.resolveSender(conv1, null)).isNull()
    }

    @Test
    fun countsAsUnread1to1_conv1WithoutReceiver_usesPeerScope() {
        val opened = 1_000_000L
        val newer = opened + 60_000L
        assertThat(
            MessengerPeerUnread.countsAsUnread1to1(
                myUserId = me,
                peerUserId = peer,
                sender = peer,
                receiver = null,
                hasStatusRead = false,
                stampMs = newer,
                openedUtcMs = opened
            )
        ).isTrue()
        assertThat(
            MessengerPeerUnread.countsAsUnread1to1(
                myUserId = me,
                peerUserId = peer,
                sender = me,
                receiver = null,
                hasStatusRead = false,
                stampMs = newer,
                openedUtcMs = opened
            )
        ).isFalse()
        assertThat(
            MessengerPeerUnread.countsAsUnread1to1(
                myUserId = me,
                peerUserId = peer,
                sender = other,
                receiver = null,
                hasStatusRead = false,
                stampMs = newer,
                openedUtcMs = opened
            )
        ).isFalse()
        assertThat(
            MessengerPeerUnread.countsAsUnread1to1(
                myUserId = me,
                peerUserId = peer,
                sender = peer,
                receiver = null,
                hasStatusRead = true,
                stampMs = newer,
                openedUtcMs = opened
            )
        ).isFalse()
        assertThat(
            MessengerPeerUnread.countsAsUnread1to1(
                myUserId = me,
                peerUserId = peer,
                sender = peer,
                receiver = me,
                hasStatusRead = false,
                stampMs = opened - 1,
                openedUtcMs = opened
            )
        ).isFalse()
    }

    @Test
    fun countUnreadInPeerConversation_conv1BodyOnly_countsInbound() {
        val opened = 1_000_000L
        val inbound = EntityDto(
            id = "11111111-1111-1111-1111-111111111111",
            code = null,
            creationTime = "2026-12-02T05:00:00Z",
            updateTime = "2026-12-02T05:00:00Z",
            values = listOf(
                ev("StringValue", "AT-UN-1 inbound", SystemEntities.MESSAGE),
                ev("DateTimeValue", "2026-12-02T05:00:00Z", SystemEntities.MESSAGE)
            ),
            userWhoCreatedId = peer
        )
        val mine = inbound.copy(
            id = "22222222-2222-2222-2222-222222222222",
            userWhoCreatedId = me
        )
        val read = inbound.copy(
            id = "33333333-3333-3333-3333-333333333333",
            values = inbound.values!! + ev(
                "StringValue",
                MessengerReadReceiptPersist.STATUS_READ,
                SystemEntities.MESSAGE
            )
        )
        assertThat(
            MessengerPeerUnread.countUnreadInPeerConversation(
                listOf(inbound, mine, read),
                me,
                peer,
                openedUtcMillis = 0L
            )
        ).isEqualTo(1)
        assertThat(
            MessengerPeerUnread.countUnreadInPeerConversation(
                listOf(inbound),
                me,
                peer,
                openedUtcMillis = Long.MAX_VALUE
            )
        ).isEqualTo(0)
    }

    private fun ev(type: String, value: String, parent: String) = EntityValueDto(
        value = JsonPrimitive(value),
        parents = listOf(parent),
        type = type
    )
}
