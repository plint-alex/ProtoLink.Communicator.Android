package ru.protolink.communicator.util

/**
 * SMP1 Phase 2: Folders-tree / sync status chrome refreshes in sequence — start the next
 * update only after the previous completes (coalesce overlapping requests into one follow-up).
 * Parallel byte IO stays OK; this serializes stamp+rebuild only.
 */
object FolderTreeStatusCadence {
    fun run(busy: BooleanArray, queued: BooleanArray, update: () -> Unit) {
        require(busy.size == 1 && queued.size == 1)
        if (busy[0]) {
            queued[0] = true
            return
        }
        busy[0] = true
        try {
            do {
                queued[0] = false
                update()
            } while (queued[0])
        } finally {
            busy[0] = false
        }
    }
}
