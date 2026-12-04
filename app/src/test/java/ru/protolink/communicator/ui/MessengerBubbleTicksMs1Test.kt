package ru.protolink.communicator.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * MS1 — no per-message ✓/✓✓ chrome; DeliveryStatus.Read + failed/upload chrome remain.
 */
class MessengerBubbleTicksMs1Test {
    @Test
    fun messageItem_hasNoTickAccessors_readStatusStillTracks() {
        val members = MessageItem::class.java.declaredMethods.map { it.name }.toSet()
        assertThat(members.any { it.contains("showTicks", ignoreCase = true) }).isFalse()
        assertThat(members.any { it.contains("ticksText", ignoreCase = true) }).isFalse()
        assertThat(members.any { it.contains("ticksRead", ignoreCase = true) }).isFalse()

        val read = MessageItem(
            id = "m1",
            text = "hi",
            mine = true,
            timestampMillis = 1L,
            deliveryStatus = DeliveryStatus.Read
        )
        assertThat(read.deliveryStatus).isEqualTo(DeliveryStatus.Read)
        assertThat(read.showFailedActions).isFalse()

        val failed = read.copy(deliveryStatus = DeliveryStatus.Failed)
        assertThat(failed.showFailedActions).isTrue()
    }

    @Test
    fun screens_source_hasNoBubbleTickChrome() {
        val screens = locateScreensKt()
        val text = screens.readText()
        assertThat(text).doesNotContain("showTicks")
        assertThat(text).doesNotContain("ticksText")
        assertThat(text).doesNotContain("ticksRead")
        assertThat(text).doesNotContain("TgTickRead")
        assertThat(text).doesNotContain("TgTickSent")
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
}
