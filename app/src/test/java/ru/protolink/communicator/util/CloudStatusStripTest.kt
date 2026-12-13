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
    fun screens_bottomBar_usesCloudStatusStripHelper() {
        val screens = locateScreensKt()
        val text = screens.readText()
        assertThat(text).contains("CloudStatusStrip.showStatusBanner")
        // Must not paint Ready solely because status.isNotBlank() in shell bottomBar.
        val csb3Marker = "CSB3: never paint quiet Ready"
        val markerIdx = text.indexOf(csb3Marker)
        assertThat(markerIdx).isAtLeast(0)
        val bottomBarIdx = text.indexOf("bottomBar = {")
        assertThat(bottomBarIdx).isAtLeast(0)
        assertThat(markerIdx).isGreaterThan(bottomBarIdx)
        val slice = text.substring(markerIdx, (markerIdx + 400).coerceAtMost(text.length))
        assertThat(slice).contains("CloudStatusStrip.showStatusBanner")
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
