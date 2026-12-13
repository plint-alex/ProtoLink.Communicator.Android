package ru.protolink.communicator.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** QSB1 — Screens.kt has no CNT1 path-strip crumbs/Up; Locations stay on header overflow. */
class CloudQsb1TreeOnlyNavTest {
    @Test
    fun cloudScreen_hasNoPathStripCrumbsOrFolderUp() {
        val text = screensKt().readText()
        assertThat(text).doesNotContain("CloudPathStrip.forPathStrip")
        assertThat(text).doesNotContain("contentDescription = \"Up\"")
        assertThat(text).contains("QSB1: no path-strip crumbs/Up")
        assertThat(text).contains("QSB1: path-strip crumb row removed")
        // E9h narrow Back + Locations overflow remain.
        assertThat(text).contains("contentDescription = \"Back\"")
        assertThat(text).contains("openSharedWithMe()")
        assertThat(text).contains("openSharedByMe()")
        assertThat(text).contains("openRecent()")
    }

    private fun screensKt(): File {
        var dir = File("").absoluteFile
        while (true) {
            val candidate = File(dir, "app/src/main/java/ru/protolink/communicator/ui/Screens.kt")
            if (candidate.isFile) return candidate
            dir = dir.parentFile ?: error("Screens.kt not found from ${File("").absolutePath}")
        }
    }
}
