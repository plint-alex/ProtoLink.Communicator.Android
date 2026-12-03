package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MessengerEditDeletePreferApiTest {
    private val messageId = "8f3a1111-2222-3333-4444-555555555555"
    private val attachmentId = "3f2b1c44-9a0e-4f2b-8b1e-7a0c5d2e9f10"

    @Test
    fun paths_matchPreferApiWire() {
        assertThat(MessengerEditDeletePreferApi.buildEditPath(messageId))
            .isEqualTo("api/Messenger/messages/$messageId")
        assertThat(MessengerEditDeletePreferApi.buildDeletePath(messageId))
            .isEqualTo("api/Messenger/messages/$messageId/delete")
    }

    @Test
    fun atMed_forbidsSoftHideUpdateEntityParentIdsLastingPath() {
        assertThat(MessengerEditDeletePreferApi.isSoftHideDeleteAllowed()).isFalse()
        assertThat(MessengerEditDeletePreferApi.isRawUpdateEntityEditDeleteAllowed()).isFalse()
        assertThat(MessengerEditDeletePreferApi.isClientParentIdsEditDeleteAllowed()).isFalse()
    }

    @Test
    fun canSenderMutate_requiresSenderLastingNotDeleted() {
        assertThat(
            MessengerEditDeletePreferApi.canSenderMutate(true, false, false, messageId)
        ).isTrue()
        assertThat(
            MessengerEditDeletePreferApi.canSenderMutate(false, false, false, messageId)
        ).isFalse()
        assertThat(
            MessengerEditDeletePreferApi.canSenderMutate(true, true, false, messageId)
        ).isFalse()
        assertThat(
            MessengerEditDeletePreferApi.canSenderMutate(true, false, true, messageId)
        ).isFalse()
        assertThat(
            MessengerEditDeletePreferApi.canSenderMutate(true, false, false, "local-1")
        ).isFalse()
        assertThat(
            MessengerEditDeletePreferApi.canSenderMutate(true, false, false, null)
        ).isFalse()
    }

    @Test
    fun canSaveEditedBody_atMed10_emptyCaptionOkWithAttachment() {
        assertThat(MessengerEditDeletePreferApi.canSaveEditedBody("", 1)).isTrue()
        assertThat(MessengerEditDeletePreferApi.canSaveEditedBody("  hi  ", 0)).isTrue()
        assertThat(MessengerEditDeletePreferApi.canSaveEditedBody("   ", 0)).isFalse()
        assertThat(MessengerEditDeletePreferApi.canSaveEditedBody(null, 0)).isFalse()
    }

    @Test
    fun parseEditAndDeleteResponses() {
        val editedAt = "2026-12-02T04:18:00.0000000Z"
        val edit = MessengerEditDeletePreferApi.parseEditResponse(
            """{"messageId":"$messageId","editedAt":"$editedAt"}"""
        )
        assertThat(edit).isNotNull()
        assertThat(edit!!.messageId).isEqualTo(messageId)
        assertThat(edit.editedAt).isNotNull()

        val del = MessengerEditDeletePreferApi.parseDeleteResponse(
            """{"messageId":"$messageId","deleted":true}"""
        )
        assertThat(del).isNotNull()
        assertThat(del!!.messageId).isEqualTo(messageId)
        assertThat(del.deleted).isTrue()
    }

    @Test
    fun shareAccountStrings_m15_englishAndRussian_distinctFromFileRemoved() {
        assertThat(ShareAccountStrings.editMessageLabel("en")).isEqualTo("Edit")
        assertThat(ShareAccountStrings.editMessageLabel("ru")).isEqualTo("Редактировать")
        assertThat(ShareAccountStrings.deleteMessageLabel("en")).isEqualTo("Delete")
        assertThat(ShareAccountStrings.deleteMessageLabel("ru")).isEqualTo("Удалить")
        assertThat(ShareAccountStrings.editedMarkerLabel("en")).isEqualTo("edited")
        assertThat(ShareAccountStrings.editedMarkerLabel("ru")).isEqualTo("изменено")
        assertThat(ShareAccountStrings.messageDeletedTombstone("en")).isEqualTo("Message deleted")
        assertThat(ShareAccountStrings.messageDeletedTombstone("ru")).isEqualTo("Сообщение удалено")
        assertThat(ShareAccountStrings.deleteMessageConfirm("en"))
            .isEqualTo("Delete this message for everyone?")
        assertThat(ShareAccountStrings.deleteMessageConfirm("ru"))
            .isEqualTo("Удалить это сообщение у всех?")
        assertThat(ShareAccountStrings.messageDeletedTombstone("en"))
            .isNotEqualTo(MessengerAttachmentRender.TOMBSTONE_REMOVED_EN)
    }

    @Test
    fun messageStringValues_skipsEditedPrefix_andDetectsDeleted() {
        val parsed = MessageStringValues.parse(
            listOf(
                "sender:11111111-1111-1111-1111-111111111111",
                "edited:2026-12-02T04:18:00.0000000Z",
                "attachment:$attachmentId",
                "caption"
            )
        )
        assertThat(parsed.bodyText).isEqualTo("caption")
        assertThat(parsed.attachmentIds).containsExactly(attachmentId)
        assertThat(MessageStringValues.isEdited(listOf("edited:2026-12-02T04:18:00.0000000Z"))).isTrue()
        assertThat(MessageStringValues.isDeleted(listOf("status:deleted"))).isTrue()
        assertThat(MessageStringValues.isDeleted(listOf("status:read"))).isFalse()
        assertThat(parsed.bodyText).doesNotContain("edited:")
    }
}
