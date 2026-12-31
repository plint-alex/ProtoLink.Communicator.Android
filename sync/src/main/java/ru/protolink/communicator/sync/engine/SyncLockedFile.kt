package ru.protolink.communicator.sync.engine

/**
 * SLK1: mapped Sync byte lock / in-use / access-denied. Distinct from NFR-SYNC-1 missing-path.
 * Android EACCES FileNotFound is lock because [SyncMissingLocalPath.isMissing] excludes it.
 */
object SyncLockedFile {
    fun isLocked(ex: Throwable): Boolean {
        if (SyncMissingLocalPath.isMissing(ex)) return false
        var cur: Throwable? = ex
        while (cur != null) {
            if (cur is java.io.IOException || cur is SecurityException) return true
            cur = cur.cause
        }
        return false
    }

    fun logWait(relativePath: String, sleepMs: Int) {
        val name = fileName(relativePath)
        System.err.println("[SyncEngine] locked wait ${sleepMs}ms: $name relative=$relativePath")
    }

    fun logDeferred(phase: String, relativePath: String, ex: Throwable) {
        val name = fileName(relativePath)
        System.err.println(
            "[SyncEngine] locked deferred $name ($phase): relative=$relativePath — ${ex.javaClass.simpleName}: ${ex.message}"
        )
    }

    fun fileName(relativePath: String): String {
        val trimmed = relativePath.replace('\\', '/').trim('/')
        val slash = trimmed.lastIndexOf('/')
        return if (slash < 0) trimmed.ifBlank { relativePath } else trimmed.substring(slash + 1)
    }
}
