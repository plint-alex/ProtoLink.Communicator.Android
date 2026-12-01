package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.protolink.communicator.data.messenger.PendingAttachmentDraft
import ru.protolink.communicator.ui.DeliveryStatus
import ru.protolink.communicator.ui.MessageItem

class MessengerConversationMergeTest {
    private val attachmentId = "3f2b1c44-9a0e-4f2b-8b1e-7a0c5d2e9f10"
    private val messageId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"

    private fun draft(name: String = "waveb-messenger-test.pdf") =
        PendingAttachmentDraft(
            localUri = "content://test/$name",
            fileName = name,
            mimeType = "application/pdf",
            byteLength = 1234L,
            cloudFileEntityId = attachmentId,
            uploadCompleted = true
        )

    private fun sentWithAttachment() =
        MessageItem(
            id = messageId,
            text = "",
            mine = true,
            timestampMillis = 1_000L,
            deliveryStatus = DeliveryStatus.Sent,
            attachmentIds = listOf(attachmentId),
            pendingLocalAttachments = listOf(draft())
        )

    @Test
    fun retain_keepsAttachmentIdsWhenServerRowEmpty() {
        val prev = sentWithAttachment()
        val server = MessageItem(
            id = messageId,
            text = "",
            mine = true,
            timestampMillis = 1_000L,
            deliveryStatus = DeliveryStatus.Sent,
            attachmentIds = emptyList()
        )
        val merged = MessengerConversationMerge.retainClientAttachmentState(prev, server)
        assertThat(merged.attachmentIds).containsExactly(attachmentId)
        assertThat(merged.pendingLocalAttachments).isNotEmpty()
        assertThat(merged.pendingLocalAttachments!![0].fileName).isEqualTo("waveb-messenger-test.pdf")
    }

    @Test
    fun retain_prefersServerAttachmentIdsWhenPresent() {
        val other = "11111111-2222-3333-4444-555555555555"
        val prev = sentWithAttachment()
        val server = MessageItem(
            id = messageId,
            text = "",
            mine = true,
            timestampMillis = 1_000L,
            deliveryStatus = DeliveryStatus.Sent,
            attachmentIds = listOf(other)
        )
        val merged = MessengerConversationMerge.retainClientAttachmentState(prev, server)
        assertThat(merged.attachmentIds).containsExactly(other)
        assertThat(merged.pendingLocalAttachments).isNotEmpty()
    }

    @Test
    fun mergeServerAndPending_doesNotBlankJustSentFileRow() {
        val prev = listOf(sentWithAttachment())
        val serverThin = listOf(
            MessageItem(
                id = messageId,
                text = "",
                mine = true,
                timestampMillis = 1_000L,
                deliveryStatus = DeliveryStatus.Sent,
                attachmentIds = emptyList()
            )
        )
        val merged = MessengerConversationMerge.mergeServerAndPending(prev, serverThin, emptyList())
        assertThat(merged).hasSize(1)
        assertThat(merged[0].attachmentIds).containsExactly(attachmentId)
        assertThat(merged[0].pendingLocalAttachments!!.map { it.fileName })
            .containsExactly("waveb-messenger-test.pdf")
    }

    @Test
    fun mergeServerAndPending_keepsDiskPaintWhenOnlineEmpty() {
        val disk = listOf(
            MessageItem(
                id = "11111111-1111-1111-1111-111111111111",
                text = "Hello Tina!",
                mine = true,
                timestampMillis = 1_000L,
                deliveryStatus = DeliveryStatus.Sent
            ),
            MessageItem(
                id = "22222222-2222-2222-2222-222222222222",
                text = "test 7",
                mine = false,
                timestampMillis = 2_000L,
                deliveryStatus = DeliveryStatus.Sent
            )
        )
        val merged = MessengerConversationMerge.mergeServerAndPending(disk, emptyList(), emptyList())
        assertThat(merged).hasSize(2)
        assertThat(merged.map { it.text }).containsExactly("Hello Tina!", "test 7").inOrder()
    }

    @Test
    fun mergeServerAndPending_emptyOnlineWithEmptyPaint_staysEmpty() {
        val merged = MessengerConversationMerge.mergeServerAndPending(emptyList(), emptyList(), emptyList())
        assertThat(merged).isEmpty()
    }

    @Test
    fun mergeRecentWindow_keepsOlderIdsAcrossRefresh() {
        val older = MessageItem(
            id = "11111111-1111-1111-1111-111111111111",
            text = "old",
            mine = true,
            timestampMillis = 1_000L,
            deliveryStatus = DeliveryStatus.Sent
        )
        val recent = MessageItem(
            id = "22222222-2222-2222-2222-222222222222",
            text = "new",
            mine = false,
            timestampMillis = 2_000L,
            deliveryStatus = DeliveryStatus.Sent
        )
        val merged = MessengerConversationMerge.mergeRecentWindow(
            previous = listOf(older, recent.copy(text = "stale")),
            recentServer = listOf(recent),
            pendingForChat = emptyList()
        )
        assertThat(merged).hasSize(2)
        assertThat(merged.map { it.text }).containsExactly("old", "new").inOrder()
    }

    @Test
    fun mergeOlderWindow_appendsWithoutClobber() {
        val existing = MessageItem(
            id = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
            text = "kept",
            mine = true,
            timestampMillis = 2_000L,
            deliveryStatus = DeliveryStatus.Sent
        )
        val older = MessageItem(
            id = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
            text = "older",
            mine = false,
            timestampMillis = 1_000L,
            deliveryStatus = DeliveryStatus.Sent
        )
        val merged = MessengerConversationMerge.mergeOlderWindow(listOf(existing), listOf(older, existing.copy(text = "stale")))
        assertThat(merged).hasSize(2)
        assertThat(merged.map { it.text }).containsExactly("older", "kept").inOrder()
    }
}
