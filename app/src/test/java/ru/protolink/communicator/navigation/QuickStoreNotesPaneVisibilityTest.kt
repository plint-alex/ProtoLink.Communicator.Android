package ru.protolink.communicator.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Offline AT-QS1-4 visibility rules (parity with Win QuickStoreNotesPaneVisibilityTests). */
class QuickStoreNotesPaneVisibilityTest {
    @Test
    fun hideNotes_whenNoIndex() {
        val mode = QuickStoreNotesPaneVisibility.decide(
            hasIndex = false,
            children = listOf(QuickStoreNotesChild("a.pdf", isDirectory = false))
        )
        assertThat(mode).isEqualTo(QuickStoreNotesPaneMode.HideNotes)
        assertThat(QuickStoreNotesPaneVisibility.showNotesPane(mode)).isFalse()
        assertThat(QuickStoreNotesPaneVisibility.showFolderList(mode)).isTrue()
    }

    @Test
    fun notesOnly_whenIndexAlone() {
        val mode = QuickStoreNotesPaneVisibility.decide(
            hasIndex = true,
            children = listOf(QuickStoreNotesChild("index.html", isDirectory = false))
        )
        assertThat(mode).isEqualTo(QuickStoreNotesPaneMode.NotesOnly)
        assertThat(QuickStoreNotesPaneVisibility.showNotesPane(mode)).isTrue()
        assertThat(QuickStoreNotesPaneVisibility.showFolderList(mode)).isFalse()
    }

    @Test
    fun notesOnly_whenIndexPlusNotePageSubfolder() {
        val mode = QuickStoreNotesPaneVisibility.decide(
            hasIndex = true,
            children = listOf(
                QuickStoreNotesChild("index.html", isDirectory = false),
                QuickStoreNotesChild("child-note", isDirectory = true, hasIndex = true)
            )
        )
        assertThat(mode).isEqualTo(QuickStoreNotesPaneMode.NotesOnly)
        assertThat(QuickStoreNotesPaneVisibility.showFolderList(mode)).isFalse()
    }

    @Test
    fun notesOnly_whenIndexPlusTwoNotePageSubfolders() {
        val mode = QuickStoreNotesPaneVisibility.decide(
            hasIndex = true,
            children = listOf(
                QuickStoreNotesChild("index.html", isDirectory = false),
                QuickStoreNotesChild("Alpha", isDirectory = true, hasIndex = true),
                QuickStoreNotesChild("Beta", isDirectory = true, hasIndex = true)
            )
        )
        assertThat(mode).isEqualTo(QuickStoreNotesPaneMode.NotesOnly)
        assertThat(QuickStoreNotesPaneVisibility.showFolderList(mode)).isFalse()
    }

    @Test
    fun both_whenIndexPlusSiblingFile() {
        val mode = QuickStoreNotesPaneVisibility.decide(
            hasIndex = true,
            children = listOf(
                QuickStoreNotesChild("index.html", isDirectory = false),
                QuickStoreNotesChild("a.pdf", isDirectory = false)
            )
        )
        assertThat(mode).isEqualTo(QuickStoreNotesPaneMode.Both)
        assertThat(QuickStoreNotesPaneVisibility.showNotesPane(mode)).isTrue()
        assertThat(QuickStoreNotesPaneVisibility.showFolderList(mode)).isTrue()
    }

    @Test
    fun both_whenIndexPlusNonNoteSubfolder() {
        val mode = QuickStoreNotesPaneVisibility.decide(
            hasIndex = true,
            children = listOf(
                QuickStoreNotesChild("index.htm", isDirectory = false),
                QuickStoreNotesChild("assets", isDirectory = true, hasIndex = false)
            )
        )
        assertThat(mode).isEqualTo(QuickStoreNotesPaneMode.Both)
    }
}
