package ru.protolink.communicator.ui.messenger

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * MCP1 — Choose-from-Cloud must not expose in-folder Filter TextField; list stays unfiltered.
 */
class CloudPickerMcp1NoInFolderSearchTest {
    @Test
    fun cloudPickerDialog_source_hasNoInFolderFilter() {
        val src = locateCloudPickerDialogKt()
        val text = src.readText()
        assertThat(text).doesNotContain("Filter in folder")
        assertThat(text).doesNotContain("OutlinedTextField")
        assertThat(text).doesNotContain("var filter by remember")
        assertThat(text).contains("items(items, key = { it.id })")
    }

    private fun locateCloudPickerDialogKt(): File {
        var dir = File("").absoluteFile
        repeat(12) {
            val candidate = File(
                dir,
                "app/src/main/java/ru/protolink/communicator/ui/messenger/CloudPickerDialog.kt"
            )
            if (candidate.isFile) return candidate
            dir = dir.parentFile ?: error("CloudPickerDialog.kt not found from ${File("").absolutePath}")
        }
        error("CloudPickerDialog.kt not found")
    }
}
