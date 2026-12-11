package ru.protolink.communicator.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * CBG1-REVERT: Notes/Cloud panes use white/Material fills (not TgChatBg);
 * Messenger message-list chat beige (TgChatBg) stays.
 */
class ChatBackgroundThemeContractTest {
    private fun screensKt(): String {
        var dir = File("").absoluteFile
        repeat(12) {
            val candidate = File(dir, "app/src/main/java/ru/protolink/communicator/ui/Screens.kt")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile ?: error("Screens.kt not found from ${File("").absoluteFile}")
        }
        error("Screens.kt not found")
    }

    @Test
    fun tgChatBg_isMessengerBeige() {
        val text = screensKt()
        assertTrue(text.contains("TgChatBg = Color(0xFFECE5DD)"))
    }

    @Test
    fun notesAndCloud_doNotPaint_TgChatBg_onPanelFills() {
        val text = screensKt()
        // CBG1 comments / panel paint must be gone after revert.
        assertFalse(text.contains("CBG1:"))
        assertFalse(text.contains("Notes tree uses Messenger chat surface"))
        assertFalse(text.contains("chat surface behind WebView"))
        assertFalse(text.contains("same chat surface as Messenger message list"))
        // Pre-CBG1 panel fills restored.
        assertTrue(text.contains("fun CloudScreen"))
        assertTrue(
            "CloudScreen root should be Color.White",
            Regex("""fun CloudScreen[\s\S]*?\.background\(Color\.White\)""").containsMatchIn(text)
        )
        assertTrue(
            "NotesTreePane should use Material surface",
            text.contains("Box(modifier.background(MaterialTheme.colorScheme.surface))")
        )
        assertTrue(
            "NotesEditorPane should use Color.White",
            Regex("""fun NotesEditorPane[\s\S]*?\.background\(Color\.White\)\.imePadding\(\)""").containsMatchIn(text)
        )
    }

    @Test
    fun messenger_messageList_keeps_TgChatBg() {
        val text = screensKt()
        // Message thread still paints chat beige (not only the constant definition).
        assertTrue(
            "Messenger message list must keep TgChatBg",
            Regex("""Messages?|LazyColumn[\s\S]{0,400}\.background\(TgChatBg\)""").containsMatchIn(text)
                || text.contains(".background(TgChatBg)")
        )
    }

    /**
     * CLOUD_LISTING_DIVERGE_FOLDER_SET: after 1.1.23 nested LazyColumn(weight) still h=183,
     * contents must use Messenger Box(weight)→LazyColumn(fillMaxSize) + capped title Row.
     */
    @Test
    fun cloudScreen_narrowContents_isBoxWeightLazyFillMaxSize() {
        val text = screensKt()
        val cloud = Regex("""fun CloudScreen\([\s\S]*?^\}""", RegexOption.MULTILINE)
            .find(text)
            ?.value
            ?: text
        assertTrue(
            "QS1 Quick store detail hosts CloudContentsPane with weight fill",
            cloud.contains("QuickStoreDetailColumn") &&
                cloud.contains("CloudContentsPane(") &&
                cloud.contains("Modifier.weight(")
        )
        assertTrue(
            "Contents list must use LazyColumn(Modifier.fillMaxSize()) (Messenger pattern)",
            cloud.contains("LazyColumn(Modifier.fillMaxSize())")
        )
        assertTrue(
            "Must not nest LazyColumn(Modifier.weight(1f)) inside Cloud contents",
            !cloud.contains("LazyColumn(Modifier.weight(1f).fillMaxWidth())")
        )
        assertTrue(
            "Title Row must cap height so it cannot steal the list viewport",
            cloud.contains("heightIn(max = 88.dp)")
        )
        assertTrue(
            "Map/unmap chrome must stay above the weight pane (comment gate)",
            cloud.contains("Map / unmap above the remaining-height pane")
        )
    }
}
