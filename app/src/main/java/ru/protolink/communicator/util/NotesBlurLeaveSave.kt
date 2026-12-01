package ru.protolink.communicator.util

/**
 * Decision NBS1 — never cancel a pending Notes debounce without flushing dirty/pending HTML first.
 * Parity with Communicator Windows [NotesBlurLeaveSave].
 */
object NotesBlurLeaveSave {

    /**
     * When the editor buffer is dirty or a debounced save is pending, leave paths must flush
     * before [cancelNotesPendingSave]. Cancel-only is forbidden in that case.
     */
    fun mustFlushBeforeCancel(hasUnsavedWork: Boolean): Boolean = hasUnsavedWork

    /** Dirty flag or a pending debounce buffer/job counts as unsaved work. */
    fun hasUnsavedWork(notesDirty: Boolean, hasPendingDebouncedSave: Boolean): Boolean =
        notesDirty || hasPendingDebouncedSave

    /**
     * Normalize placeholder-empty editor HTML the same way as in-place typing
     * (`<p><br></p>` / blank → empty body).
     */
    fun normalizeHtmlForFlush(html: String?): String {
        if (html.isNullOrEmpty()) return ""
        val t = html.trim()
        if (t == "<p><br></p>" || t == "<br>") return ""
        return html
    }

    /**
     * Whether a flush write is required for the leaving note index URI.
     */
    fun shouldWriteFlush(
        indexUri: String?,
        htmlNormalized: String,
        htmlSyncedToDisk: String,
        hasPendingDebouncedSave: Boolean
    ): Boolean {
        if (indexUri.isNullOrBlank()) return false
        if (hasPendingDebouncedSave) return true
        return htmlNormalized != htmlSyncedToDisk
    }

    /**
     * Tree / note selection change: flush the *previous* open note before loading the next.
     * Same-document reselect must not remount (honor #notes-scroll-calm).
     */
    fun mustFlushPreviousBeforeOpen(
        previousDocumentId: String?,
        nextDocumentId: String,
        hasUnsavedWork: Boolean
    ): Boolean {
        if (previousDocumentId.isNullOrBlank()) return false
        if (previousDocumentId == nextDocumentId) return false
        return hasUnsavedWork
    }

    /**
     * Policy lock: a pending debounce job must be cancelled as part of flush *before* the
     * selected index URI changes, so a stale timer cannot write into the newly selected note.
     */
    fun pendingJobMustTargetPreviousUriOnly(): Boolean = true
}
