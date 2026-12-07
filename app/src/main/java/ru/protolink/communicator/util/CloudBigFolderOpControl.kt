package ru.protolink.communicator.util

/**
 * Decision BF1 / BF1-R — big-folder Cloud Sync/Delete/Add/Map exclusive control chrome helpers.
 * Cancel leaves local disk intact; Retry must not wipe already-local success.
 */
object CloudBigFolderOpControl {
    const val CANCELLING_STATUS = "Cancelling…"
    const val CANCELLED_STATUS = "Cancelled"
    const val MAPPING_STATUS = "Mapping…"
    const val SOFT_BLOCK_BUSY =
        "Cloud op in progress — Cancel or wait before Sync/Delete/Add/Map."

    /** Known-subtree size above this uses progressive DeleteEntity (BF1-R scale honesty). */
    const val PROGRESSIVE_DELETE_KNOWN_THRESHOLD = 12

    /** In-flight Sync/Force/push/delete/map statuses that offer user Cancel. */
    fun isCancellableBusyStatus(status: String?): Boolean {
        if (status.isNullOrBlank()) return false
        if (status.startsWith("Cancelling", ignoreCase = true)) return false
        return status.startsWith("Syncing", ignoreCase = true) ||
            status.startsWith("Uploading", ignoreCase = true) ||
            status.startsWith("Full sync queued", ignoreCase = true) ||
            status.startsWith("Waiting for sync lock", ignoreCase = true) ||
            status.startsWith("Force download", ignoreCase = true) ||
            status.startsWith("Force upload", ignoreCase = true) ||
            status.startsWith("Deleting", ignoreCase = true) ||
            status.startsWith("Mapping", ignoreCase = true) ||
            status.startsWith("Mapped", ignoreCase = true)
    }

    /** Failed / cancelled / timed-out statuses that offer Retry (re-Sync, no local wipe). */
    fun isRetryableStatus(status: String?): Boolean {
        if (status.isNullOrBlank()) return false
        return status.equals(CANCELLED_STATUS, ignoreCase = true) ||
            status.startsWith("Timed out waiting for sync lock", ignoreCase = true) ||
            status.startsWith("Something went wrong", ignoreCase = true) ||
            status.startsWith("Sync failed", ignoreCase = true) ||
            status.startsWith("Force failed", ignoreCase = true) ||
            status.startsWith("Sync error", ignoreCase = true)
    }

    fun shouldUseProgressiveDelete(knownSubtreeCount: Int): Boolean =
        knownSubtreeCount > PROGRESSIVE_DELETE_KNOWN_THRESHOLD

    fun formatDeletingProgress(done: Int, total: Int): String {
        if (total <= 0) return "Deleting…"
        val safeDone = done.coerceIn(0, total)
        return "Deleting… $safeDone/$total"
    }
}
