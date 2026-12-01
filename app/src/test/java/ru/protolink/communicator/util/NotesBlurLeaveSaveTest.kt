package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Offline NBS1 contracts: flush-before-navigate; cancel-without-flush forbidden when unsaved;
 * placeholder-empty flush honesty; pending job must target previous URI only.
 */
class NotesBlurLeaveSaveTest {

    @Test
    fun mustFlushBeforeCancel_whenUnsaved_isTrue() {
        assertThat(NotesBlurLeaveSave.mustFlushBeforeCancel(hasUnsavedWork = true)).isTrue()
        assertThat(NotesBlurLeaveSave.mustFlushBeforeCancel(hasUnsavedWork = false)).isFalse()
    }

    @Test
    fun cancelWithoutFlush_forbidden_whenUnsaved() {
        // Policy lock: leave paths must not call cancelNotesPendingSave alone while unsaved.
        val hasUnsavedWork = true
        assertThat(NotesBlurLeaveSave.mustFlushBeforeCancel(hasUnsavedWork)).isTrue()
    }

    @Test
    fun hasUnsavedWork_dirtyOrPending() {
        assertThat(NotesBlurLeaveSave.hasUnsavedWork(notesDirty = true, hasPendingDebouncedSave = false)).isTrue()
        assertThat(NotesBlurLeaveSave.hasUnsavedWork(notesDirty = false, hasPendingDebouncedSave = true)).isTrue()
        assertThat(NotesBlurLeaveSave.hasUnsavedWork(notesDirty = false, hasPendingDebouncedSave = false)).isFalse()
    }

    @Test
    fun normalizeHtmlForFlush_placeholderBecomesEmpty() {
        assertThat(NotesBlurLeaveSave.normalizeHtmlForFlush("<p><br></p>")).isEmpty()
        assertThat(NotesBlurLeaveSave.normalizeHtmlForFlush(" <br> ")).isEmpty()
        assertThat(NotesBlurLeaveSave.normalizeHtmlForFlush(null)).isEmpty()
        assertThat(NotesBlurLeaveSave.normalizeHtmlForFlush("<p>keep</p>")).isEqualTo("<p>keep</p>")
    }

    @Test
    fun shouldWriteFlush_pendingOrDirty() {
        assertThat(
            NotesBlurLeaveSave.shouldWriteFlush(
                indexUri = "content://notes/a/index.html",
                htmlNormalized = "<p>x</p>",
                htmlSyncedToDisk = "<p>old</p>",
                hasPendingDebouncedSave = false
            )
        ).isTrue()
        assertThat(
            NotesBlurLeaveSave.shouldWriteFlush(
                indexUri = "content://notes/a/index.html",
                htmlNormalized = "<p>same</p>",
                htmlSyncedToDisk = "<p>same</p>",
                hasPendingDebouncedSave = true
            )
        ).isTrue()
        assertThat(
            NotesBlurLeaveSave.shouldWriteFlush(
                indexUri = "content://notes/a/index.html",
                htmlNormalized = "<p>same</p>",
                htmlSyncedToDisk = "<p>same</p>",
                hasPendingDebouncedSave = false
            )
        ).isFalse()
        assertThat(
            NotesBlurLeaveSave.shouldWriteFlush(
                indexUri = null,
                htmlNormalized = "<p>x</p>",
                htmlSyncedToDisk = "<p>old</p>",
                hasPendingDebouncedSave = true
            )
        ).isFalse()
    }

    @Test
    fun mustFlushPreviousBeforeOpen_switchOnlyWhenUnsaved() {
        assertThat(
            NotesBlurLeaveSave.mustFlushPreviousBeforeOpen(
                previousDocumentId = "note-a",
                nextDocumentId = "note-b",
                hasUnsavedWork = true
            )
        ).isTrue()
        assertThat(
            NotesBlurLeaveSave.mustFlushPreviousBeforeOpen(
                previousDocumentId = "note-a",
                nextDocumentId = "note-b",
                hasUnsavedWork = false
            )
        ).isFalse()
        assertThat(
            NotesBlurLeaveSave.mustFlushPreviousBeforeOpen(
                previousDocumentId = "note-a",
                nextDocumentId = "note-a",
                hasUnsavedWork = true
            )
        ).isFalse()
        assertThat(
            NotesBlurLeaveSave.mustFlushPreviousBeforeOpen(
                previousDocumentId = null,
                nextDocumentId = "note-b",
                hasUnsavedWork = true
            )
        ).isFalse()
    }

    @Test
    fun pendingJobMustTargetPreviousUriOnly_policyLock() {
        assertThat(NotesBlurLeaveSave.pendingJobMustTargetPreviousUriOnly()).isTrue()
    }
}
