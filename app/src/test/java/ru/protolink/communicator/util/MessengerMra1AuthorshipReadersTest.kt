package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import com.google.gson.JsonPrimitive
import org.junit.Test
import ru.protolink.communicator.data.SystemEntities
import ru.protolink.communicator.data.api.EntityValueDto
import ru.protolink.communicator.ui.DeliveryStatus
import ru.protolink.communicator.ui.MessageItem
import java.io.File

/**
 * MRA1 — group sender chrome + on-demand readers parse; MS1 no-ticks still stands.
 */
class MessengerMra1AuthorshipReadersTest {
    private val readerA = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
    private val readerB = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
    private val groupId = "5a5ed163-f419-4277-b885-b953493a78e7"

    @Test
    fun listReaderUserIds_collectsUserParents_skipsSystemAndBare() {
        val values = listOf(
            ev("StringValue", "hi", SystemEntities.MESSAGE),
            ev("StringValue", MessengerReadReceiptPersist.STATUS_READ, SystemEntities.MESSAGE),
            ev("StringValue", MessengerReadReceiptPersist.STATUS_READ, readerA),
            ev("StringValue", MessengerReadReceiptPersist.STATUS_READ, readerB),
            ev("StringValue", MessengerReadReceiptPersist.STATUS_READ, SystemEntities.SENT)
        )

        val ids = MessengerReadReceiptPersist.listReaderUserIds(values)
        assertThat(ids).containsExactly(readerA, readerB)
        assertThat(ids).doesNotContain(SystemEntities.MESSAGE)
        assertThat(ids).doesNotContain(SystemEntities.SENT)
        assertThat(MessengerReadReceiptPersist.hasReaderScopedStatusRead(values, readerA)).isTrue()
    }

    @Test
    fun showSenderName_onlyPeerGroupMessages() {
        val peerGroup = MessageItem(
            id = "1",
            text = "hi",
            mine = false,
            timestampMillis = 1L,
            conversationGroupId = groupId,
            senderDisplayName = "tina"
        )
        assertThat(peerGroup.showSenderName).isTrue()

        val mineGroup = peerGroup.copy(mine = true, senderDisplayName = "alex")
        assertThat(mineGroup.showSenderName).isFalse()

        val peerOneToOne = MessageItem(
            id = "2",
            text = "hi",
            mine = false,
            timestampMillis = 1L,
            partnerUserId = readerA,
            senderDisplayName = "tina"
        )
        assertThat(peerOneToOne.showSenderName).isFalse()
    }

    @Test
    fun messageItem_keepsReadStatus_andNoTickAccessors() {
        val members = MessageItem::class.java.declaredMethods.map { it.name }.toSet()
        assertThat(members.any { it.contains("showTicks", ignoreCase = true) }).isFalse()
        assertThat(members.any { it.contains("ticksText", ignoreCase = true) }).isFalse()

        val read = MessageItem(
            id = "m1",
            text = "hi",
            mine = true,
            timestampMillis = 1L,
            deliveryStatus = DeliveryStatus.Read,
            conversationGroupId = groupId,
            readerUserIds = listOf(readerA)
        )
        assertThat(read.deliveryStatus).isEqualTo(DeliveryStatus.Read)
        assertThat(read.readerUserIds).containsExactly(readerA)
    }

    @Test
    fun screens_source_hasSenderAndWhoRead_noTicks() {
        val screens = locateScreensKt()
        val text = screens.readText()
        assertThat(text).contains("showSenderName")
        assertThat(text).contains("whoReadLabel")
        assertThat(text).contains("onWhoRead")
        assertThat(text).contains("messageReadersDetail")
        assertThat(text).doesNotContain("showTicks")
        assertThat(text).doesNotContain("✓✓")
    }

    private fun locateScreensKt(): File {
        var dir = File("").absoluteFile
        repeat(12) {
            val candidate = File(dir, "app/src/main/java/ru/protolink/communicator/ui/Screens.kt")
            if (candidate.isFile) return candidate
            dir = dir.parentFile ?: error("Screens.kt not found from ${File("").absolutePath}")
        }
        error("Screens.kt not found")
    }

    private fun ev(type: String, value: String, parent: String) = EntityValueDto(
        value = JsonPrimitive(value),
        parents = listOf(parent),
        type = type
    )
}
