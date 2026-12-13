package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** CSB3 — quiet Ready collapsed; busy/honest statuses still show; Screens wires helper. */
class CloudStatusStripTest {

    @Test
    fun quietReady_hidden() {
        assertThat(CloudStatusStrip.isQuietReadyStatus("Ready")).isTrue()
        assertThat(CloudStatusStrip.isQuietReadyStatus("ready")).isTrue()
        // NER1
        assertThat(CloudStatusStrip.isQuietReadyStatus("Notes editor ready")).isTrue()
        assertThat(CloudStatusStrip.isQuietReadyStatus("Notes either ready")).isTrue()
        assertThat(CloudStatusStrip.isQuietReadyStatus("")).isTrue()
        assertThat(CloudStatusStrip.isQuietReadyStatus("   ")).isTrue()
        assertThat(CloudStatusStrip.isQuietReadyStatus(null)).isTrue()
        assertThat(CloudStatusStrip.showStatusBanner("Ready")).isFalse()
        assertThat(CloudStatusStrip.showStatusBanner(null)).isFalse()
    }

    @Test
    fun busyHonest_visible() {
        listOf(
            "Loading…",
            "Loading...",
            "Syncing…",
            "Cancelling…",
            "Deleting…",
            "Soft Ready",
            "Error: boom",
            "Force download…",
            "Waiting for network…"
        ).forEach { status ->
            assertThat(CloudStatusStrip.isQuietReadyStatus(status)).isFalse()
            assertThat(CloudStatusStrip.showStatusBanner(status)).isTrue()
        }
    }

    @Test
    fun screens_bottomBar_usesShellTabStatusPanel_Stp1() {
        val screens = locateScreensKt()
        val text = screens.readText()
        val bottomBarIdx = text.indexOf("bottomBar = {")
        assertThat(bottomBarIdx).isAtLeast(0)
        val stp1Idx = text.indexOf("STP1/STR1: NavigationBar always visible", bottomBarIdx)
        assertThat(stp1Idx).isAtLeast(0)
        val endIdx = text.indexOf(") { padding ->", stp1Idx).let { if (it < 0) text.length else it }
        val slice = text.substring(stp1Idx, endIdx)
        assertThat(slice).contains("ShellTabStatusPanel.resolveDisplayText")
        assertThat(slice).contains("ShellTabStatusPanel.showStatusText")
        assertThat(slice).contains("busy status sits to the right of tabs")
        assertThat(slice).contains("CSB3/MLS4/STP1/NER1: never paint quiet Ready")
        assertThat(text).doesNotContain("hideBottomBar")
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
