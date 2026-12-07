package ru.protolink.communicator.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * MS2 — restore per-message ✓/✓✓ for mine and peer; failed/upload chrome remain.
 */
class MessengerBubbleTicksMs2Test {
    @Test
    fun messageItem_showTicks_mineAndPeer_readUsesDoubleTick() {
        val mineSent = MessageItem(
            id = "m1",
            text = "hi",
            mine = true,
            timestampMillis = 1L,
            deliveryStatus = DeliveryStatus.Sent
        )
        assertThat(mineSent.showTicks).isTrue()
        assertThat(mineSent.ticksText).isEqualTo("✓")
        assertThat(mineSent.ticksRead).isFalse()

        val peerRead = MessageItem(
            id = "m2",
            text = "yo",
            mine = false,
            timestampMillis = 2L,
            deliveryStatus = DeliveryStatus.Read
        )
        assertThat(peerRead.showTicks).isTrue()
        assertThat(peerRead.ticksText).isEqualTo("✓✓")
        assertThat(peerRead.ticksRead).isTrue()

        val uploading = mineSent.copy(deliveryStatus = DeliveryStatus.Uploading)
        assertThat(uploading.showTicks).isFalse()
        assertThat(uploading.ticksText).isEmpty()

        val failed = mineSent.copy(deliveryStatus = DeliveryStatus.Failed)
        assertThat(failed.showTicks).isFalse()
        assertThat(failed.showFailedActions).isTrue()
    }

    @Test
    fun screens_source_hasBubbleTickChrome() {
        val screens = locateScreensKt()
        val text = screens.readText()
        assertThat(text).contains("showTicks")
        assertThat(text).contains("ticksText")
        assertThat(text).contains("ticksRead")
        assertThat(text).contains("TgTickRead")
        assertThat(text).contains("TgTickSent")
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
}
