package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import com.google.gson.JsonPrimitive
import org.junit.Test
import ru.protolink.communicator.data.SystemEntities
import ru.protolink.communicator.data.api.EntityValueDto

class MessengerGroupUnreadTest {
    private val reader = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
    private val sender = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
    private val group = "cccccccc-cccc-cccc-cccc-cccccccccccc"
    private val otherGroup = "dddddddd-dddd-dddd-dddd-dddddddddddd"

    @Test
    fun tryResolveGroupReceiver_onlyKnownGroups() {
        assertThat(
            MessengerGroupUnread.tryResolveGroupReceiver(group, setOf(group, otherGroup))
        ).isEqualTo(group)
        assertThat(
            MessengerGroupUnread.tryResolveGroupReceiver(reader, setOf(group))
        ).isNull()
        assertThat(
            MessengerGroupUnread.tryResolveGroupReceiver(null, setOf(group))
        ).isNull()
    }

    @Test
    fun countsAsUnreadForReader_requiresInboundAfterOpen_andNoReaderScopedMark() {
        val opened = 1_000_000L
        val newer = opened + 5 * 60_000L
        val older = opened - 5 * 60_000L
        val values = listOf(
            ev("StringValue", "hi", SystemEntities.MESSAGE),
            ev("StringValue", "sender:$sender", SystemEntities.SENT),
            ev("StringValue", "receiver:$group", SystemEntities.RECEIVED)
        )

        assertThat(
            MessengerGroupUnread.countsAsUnreadForReader(reader, sender, values, newer, opened)
        ).isTrue()
        assertThat(
            MessengerGroupUnread.countsAsUnreadForReader(reader, sender, values, older, opened)
        ).isFalse()
        assertThat(
            MessengerGroupUnread.countsAsUnreadForReader(reader, reader, values, newer, opened)
        ).isFalse()

        val withScoped = values + ev(
            "StringValue",
            MessengerReadReceiptPersist.STATUS_READ,
            reader
        )
        assertThat(
            MessengerGroupUnread.countsAsUnreadForReader(reader, sender, withScoped, newer, opened)
        ).isFalse()

        // Bare unscoped status:read must not clear group unread (RR1).
        val bare = values + ev(
            "StringValue",
            MessengerReadReceiptPersist.STATUS_READ,
            SystemEntities.MESSAGE
        )
        assertThat(
            MessengerGroupUnread.countsAsUnreadForReader(reader, sender, bare, newer, opened)
        ).isTrue()
    }

    @Test
    fun hasReaderScopedStatusRead_requiresReaderParent() {
        val bare = listOf(
            ev("StringValue", MessengerReadReceiptPersist.STATUS_READ, SystemEntities.MESSAGE)
        )
        assertThat(MessengerReadReceiptPersist.hasReaderScopedStatusRead(bare, reader)).isFalse()

        val scoped = listOf(
            ev("StringValue", MessengerReadReceiptPersist.STATUS_READ, reader)
        )
        assertThat(MessengerReadReceiptPersist.hasReaderScopedStatusRead(scoped, reader)).isTrue()
        assertThat(MessengerReadReceiptPersist.hasReaderScopedStatusRead(scoped, sender)).isFalse()
    }

    private fun ev(type: String, value: String, parent: String) = EntityValueDto(
        value = JsonPrimitive(value),
        parents = listOf(parent),
        type = type
    )
}
