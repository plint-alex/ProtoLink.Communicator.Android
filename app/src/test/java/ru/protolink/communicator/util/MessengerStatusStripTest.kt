package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** MLS1/MLS2/MLS3/MLS4/MLS5 — loading ⇒ bottom status; idle collapsed; multi rotates one-by-one. */
class MessengerStatusStripTest {

    @Test
    fun resolveBottomStatus_loadingGoesToBottom() {
        assertThat(MessengerStatusStrip.resolveBottomStatus(true, false))
            .isEqualTo(MessengerStatusStrip.LoadingStatus)
        assertThat(MessengerStatusStrip.resolveBottomStatus(false, true))
            .isEqualTo(MessengerStatusStrip.UpdatingStatus)
        assertThat(MessengerStatusStrip.resolveBottomStatus(true, true))
            .isEqualTo(MessengerStatusStrip.LoadingStatus)
        assertThat(MessengerStatusStrip.resolveBottomStatus(false, false))
            .isEmpty()
        assertThat(MessengerStatusStrip.resolveBottomStatus(false, false, "Copied"))
            .isEqualTo("Copied")
    }

    @Test
    fun resolveBottomStatus_idleDoesNotPaintReady() {
        val idle = MessengerStatusStrip.resolveBottomStatus(false, false)
        assertThat(idle).isEmpty()
        assertThat(idle).isNotEqualTo(MessengerStatusStrip.ReadyStatus)
    }

    @Test
    fun centerOverlays_alwaysAbsent() {
        assertThat(MessengerStatusStrip.showCenterChatLoading(true)).isFalse()
        assertThat(MessengerStatusStrip.showCenterChatLoading(false)).isFalse()
        assertThat(MessengerStatusStrip.showCenterContactsLoading(true)).isFalse()
        assertThat(MessengerStatusStrip.showCenterContactsLoading(false)).isFalse()
    }

    @Test
    fun bottomStrip_collapsedWhenIdle_visibleWhenBusy() {
        // MLS4: supersedes MLS2 reserved idle height.
        assertThat(MessengerStatusStrip.showBottomStatusStrip(false, false)).isFalse()
        assertThat(MessengerStatusStrip.showBottomStatusStrip(true, false)).isTrue()
        assertThat(MessengerStatusStrip.showBottomStatusStrip(false, true)).isTrue()
        assertThat(MessengerStatusStrip.showBottomStatusStrip(false, false, "Copied")).isTrue()
        assertThat(MessengerStatusStrip.showBottomStatusStrip("")).isFalse()
        assertThat(MessengerStatusStrip.showBottomStatusStrip(MessengerStatusStrip.LoadingStatus)).isTrue()
    }

    @Test
    fun listConcurrentCandidates_listsAllHonestStatuses_noConcat() {
        assertThat(MessengerStatusStrip.listConcurrentCandidates(true, true))
            .containsExactly(
                MessengerStatusStrip.LoadingStatus,
                MessengerStatusStrip.UpdatingStatus
            )
            .inOrder()
        assertThat(MessengerStatusStrip.listConcurrentCandidates(true, true, "Copied"))
            .containsExactly(
                MessengerStatusStrip.LoadingStatus,
                MessengerStatusStrip.UpdatingStatus,
                "Copied"
            )
            .inOrder()
    }

    @Test
    fun resolveVisibleStatus_rotatesOneByOne_whileMulti() {
        val candidates = MessengerStatusStrip.listConcurrentCandidates(true, true, "Copied")
        assertThat(candidates).hasSize(3)
        assertThat(MessengerStatusStrip.resolveVisibleStatus(candidates, 0))
            .isEqualTo(MessengerStatusStrip.LoadingStatus)
        assertThat(
            MessengerStatusStrip.resolveVisibleStatus(
                candidates,
                MessengerStatusStrip.RotateIntervalMs.toLong()
            )
        ).isEqualTo(MessengerStatusStrip.UpdatingStatus)
        assertThat(
            MessengerStatusStrip.resolveVisibleStatus(
                candidates,
                MessengerStatusStrip.RotateIntervalMs * 2L
            )
        ).isEqualTo("Copied")
        assertThat(
            MessengerStatusStrip.resolveVisibleStatus(
                candidates,
                MessengerStatusStrip.RotateIntervalMs * 3L
            )
        ).isEqualTo(MessengerStatusStrip.LoadingStatus)

        for (i in 0 until 10) {
            val visible = MessengerStatusStrip.resolveVisibleStatus(
                candidates,
                i * MessengerStatusStrip.RotateIntervalMs.toLong()
            )
            assertThat(candidates).contains(visible)
            assertThat(visible).doesNotContain(" / ")
        }
    }

    @Test
    fun resolveVisibleStatus_singleCandidate_showsImmediately() {
        val one = MessengerStatusStrip.listConcurrentCandidates(true, false)
        assertThat(
            MessengerStatusStrip.resolveVisibleStatus(
                one,
                MessengerStatusStrip.RotateIntervalMs * 99L
            )
        ).isEqualTo(MessengerStatusStrip.LoadingStatus)
    }

    @Test
    fun screens_chatStatusStrip_underComposer() {
        val screens = locateScreensKt()
        val text = screens.readText()
        val mls3Marker = "MLS3/MLS4/MLS5: chat load/sync strip under composer"
        val mls3Idx = text.indexOf(mls3Marker)
        assertThat(mls3Idx).isAtLeast(0)
        val sendIdx = text.lastIndexOf("else \"Send\"", mls3Idx)
        assertThat(sendIdx).isAtLeast(0)
        assertThat(sendIdx).isLessThan(mls3Idx)
        val stripSlice = text.substring(mls3Idx, (mls3Idx + 900).coerceAtMost(text.length))
        assertThat(stripSlice).contains("rememberMessengerBottomStatusText")
        assertThat(stripSlice).contains("showBottomStatusStrip")
        assertThat(stripSlice).contains("heightIn(min = 28.dp)")
        // Contacts-list strip stays earlier in Screens.kt (list bottom) — not under chat composer.
        val contactsStripIdx = text.indexOf("isChatLoading = false")
        assertThat(contactsStripIdx).isAtLeast(0)
        assertThat(contactsStripIdx).isLessThan(mls3Idx)
    }

    @Test
    fun screens_wiresMls5RememberHelper() {
        val screens = locateScreensKt()
        val text = screens.readText()
        assertThat(text).contains("rememberMessengerBottomStatusText")
        val helper = locateBottomStatusHelperKt()
        val helperText = helper.readText()
        assertThat(helperText).contains("listConcurrentCandidates")
        assertThat(helperText).contains("RotateIntervalMs")
        assertThat(helperText).contains("resolveVisibleStatus")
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

    private fun locateBottomStatusHelperKt(): File {
        var dir = File("").absoluteFile
        repeat(12) {
            val candidate = File(dir, "app/src/main/java/ru/protolink/communicator/ui/MessengerBottomStatusText.kt")
            if (candidate.isFile) return candidate
            dir = dir.parentFile ?: error("MessengerBottomStatusText.kt not found from ${File("").absolutePath}")
        }
        error("MessengerBottomStatusText.kt not found")
    }
}
