package ru.protolink.communicator.navigation

import ru.protolink.communicator.data.NotesSiblingFiles

/**
 * QS1 / AT-QS1-4: Notes pane vs folder contents list for the open Quick store folder.
 * Notes pane only when index.html/htm exists; notes-only hides the list;
 * both when index plus other non-Notes children; no index hides Notes.
 *
 * Pure rules (SAF/FS listing supplied by caller) — mirrors Win QuickStoreNotesPaneVisibility.
 * QSH1: NotesOnly → showFolderList=false (CloudScreen gates contents panel / browse row).
 */
enum class QuickStoreNotesPaneMode {
    /** No index — show folder list only. */
    HideNotes,

    /** Index only (plus Notes-owned note-page folders) — editor, hide list. */
    NotesOnly,

    /** Index plus sibling files/folders — editor and list. */
    Both
}

data class QuickStoreNotesChild(
    val name: String,
    val isDirectory: Boolean,
    /** For directories: true when that child folder itself has index.html/htm. */
    val hasIndex: Boolean = false
)

object QuickStoreNotesPaneVisibility {
    fun showNotesPane(mode: QuickStoreNotesPaneMode): Boolean =
        mode == QuickStoreNotesPaneMode.NotesOnly || mode == QuickStoreNotesPaneMode.Both

    fun showFolderList(mode: QuickStoreNotesPaneMode): Boolean =
        mode == QuickStoreNotesPaneMode.HideNotes || mode == QuickStoreNotesPaneMode.Both

    fun decide(hasIndex: Boolean, children: List<QuickStoreNotesChild>): QuickStoreNotesPaneMode {
        if (!hasIndex) return QuickStoreNotesPaneMode.HideNotes
        return if (hasNonNotesChildren(children)) {
            QuickStoreNotesPaneMode.Both
        } else {
            QuickStoreNotesPaneMode.NotesOnly
        }
    }

    /**
     * True when the folder has a non-Notes-owned file or a subfolder that is not itself a note page
     * (no index). Note-page subfolders (have index) do not force the contents list (E5a / QS1).
     */
    fun hasNonNotesChildren(children: List<QuickStoreNotesChild>): Boolean {
        for (child in children) {
            if (!child.isDirectory && !NotesSiblingFiles.isNotesOwnedFileName(child.name)) {
                return true
            }
            if (child.isDirectory && !child.hasIndex) {
                return true
            }
        }
        return false
    }

    fun hasIndexFileName(name: String?): Boolean =
        NotesSiblingFiles.isNotesOwnedFileName(name)
}
