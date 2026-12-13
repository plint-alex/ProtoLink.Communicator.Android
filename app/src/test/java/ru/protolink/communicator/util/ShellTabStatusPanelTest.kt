package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** STP1 — tabs always visible; status text in same panel; idle blanks text only. */
class ShellTabStatusPanelTest {

    @Test
    fun tabsAlwaysVisible() {
        assertThat(ShellTabStatusPanel.TabsAlwaysVisible).isTrue()
    }

    @Test
    fun showStatusText_blankWhenIdle() {
        assertThat(ShellTabStatusPanel.showStatusText(null)).isFalse()
        assertThat(ShellTabStatusPanel.showStatusText("")).isFalse()
        assertThat(ShellTabStatusPanel.showStatusText("   ")).isFalse()
        assertThat(ShellTabStatusPanel.showStatusText(MessengerStatusStrip.LoadingStatus)).isTrue()
    }

    @Test
    fun resolveDisplayText_messengerAndCloud() {
        assertThat(
            ShellTabStatusPanel.resolveDisplayText(
                isMessengerTab = true,
                isQuickStoreTab = false,
                messengerBottomStatus = null,
                cloudStatus = "Syncing…"
            )
        ).isNull()

        assertThat(
            ShellTabStatusPanel.resolveDisplayText(
                isMessengerTab = true,
                isQuickStoreTab = false,
                messengerBottomStatus = MessengerStatusStrip.LoadingStatus,
                cloudStatus = "Syncing…"
            )
        ).isEqualTo(MessengerStatusStrip.LoadingStatus)

        assertThat(
            ShellTabStatusPanel.resolveDisplayText(
                isMessengerTab = false,
                isQuickStoreTab = true,
                messengerBottomStatus = MessengerStatusStrip.LoadingStatus,
                cloudStatus = "Ready"
            )
        ).isNull()

        assertThat(
            ShellTabStatusPanel.resolveDisplayText(
                isMessengerTab = false,
                isQuickStoreTab = true,
                messengerBottomStatus = null,
                cloudStatus = "Syncing…"
            )
        ).isEqualTo("Syncing…")
    }

    @Test
    fun screens_stp1_bottomBarAlwaysShowsNav_AndShellStatusHelper() {
        val screens = locateScreensKt()
        val text = screens.readText()
        assertThat(text).contains("STP1/STR1: NavigationBar always visible")
        assertThat(text).contains("ShellTabStatusPanel.resolveDisplayText")
        assertThat(text).contains("ShellTabStatusPanel.showStatusText")
        assertThat(text).doesNotContain("hideBottomBar")
        // STR1: status shares the same bottom row as tabs (to the right), not a Column below.
        assertThat(text).contains("busy status sits to the right of tabs")
        assertThat(text).contains("STP1: Messenger status text lives in shell bottomBar")
        // Old under-composer / list-bottom MLS strips must be gone.
        assertThat(text).doesNotContain("MLS3/MLS4/MLS5: chat load/sync strip under composer")
        assertThat(text).doesNotContain("MLS4/MLS5: contacts strip collapsed when idle")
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
