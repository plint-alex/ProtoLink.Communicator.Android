package ru.protolink.communicator.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** QSB1 + CFC1/QSC1 — no CNT1 path-strip; Locations chrome deleted; no Cloud product title fallback. */
class CloudQsb1TreeOnlyNavTest {
    @Test
    fun cloudScreen_hasNoPathStripCrumbsOrFolderUp() {
        val text = screensKt().readText()
        assertThat(text).doesNotContain("CloudPathStrip.forPathStrip")
        assertThat(text).doesNotContain("contentDescription = \"Up\"")
        assertThat(text).contains("QSB1: no path-strip crumbs/Up")
        assertThat(text).contains("QSB1: path-strip crumb row removed")
        // E9h narrow Back remains; Locations overflow removed (CFC1).
        assertThat(text).contains("contentDescription = \"Back\"")
        assertThat(text).doesNotContain("openSharedWithMe()")
        assertThat(text).doesNotContain("openSharedByMe()")
        assertThat(text).doesNotContain("openRecent()")
    }

    @Test
    fun cloudScreen_hasNoLocationsChrome_And_NoCloudTitleFallback_Cfc1_Qsc1() {
        val text = screensKt().readText()
        assertThat(text).contains("CFC1/QSC1")
        assertThat(text).doesNotContain("ShareSheetCloudStrings.myCloud(lang)")
        assertThat(text).doesNotContain("ShareSheetCloudStrings.sharedWithMe")
        assertThat(text).doesNotContain("ShareSheetCloudStrings.sharedByMe")
        assertThat(text).doesNotContain("ShareSheetCloudStrings.recent")
        // Title/avatar header line removed; facts row kept.
        assertThat(text).doesNotContain("headerTitle.take(1)")
        assertThat(text).contains("items · ")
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
