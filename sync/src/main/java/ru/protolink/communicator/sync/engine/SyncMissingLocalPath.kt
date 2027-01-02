package ru.protolink.communicator.sync.engine

import java.io.FileNotFoundException
import java.nio.file.NoSuchFileException

/**
 * NFR-SYNC-1: mapped Notes/Cloud item whose local path vanished mid-pass
 * (FileNotFound / DirectoryNotFound / SAF Missing) must soft-fail per item — not abort the sync.
 * Android SAF/File open reports access denied as FileNotFoundException with EACCES /
 * Permission denied — that is SLK1 lock class, not missing-path.
 * Win parity: [SyncMissingLocalPath] / [ContentHashUtil.TrySha256HexFile].
 */
object SyncMissingLocalPath {
    fun isMissing(ex: Throwable): Boolean {
        if (looksLikeAccessDenied(ex)) return false
        if (looksLikeAlreadyExists(ex)) return false
        return when (ex) {
            is FileNotFoundException, is NoSuchFileException -> true
            is IllegalStateException -> {
                val m = ex.message.orEmpty()
                m.startsWith("Missing ") || m.startsWith("Missing file ")
            }
            else -> false
        }
    }

    private fun looksLikeAccessDenied(ex: Throwable): Boolean {
        var cur: Throwable? = ex
        while (cur != null) {
            val m = cur.message.orEmpty()
            if (m.contains("EACCES", ignoreCase = true) ||
                m.contains("Permission denied", ignoreCase = true) ||
                m.contains("EPERM", ignoreCase = true) ||
                m.contains("Access is denied", ignoreCase = true) ||
                m.contains("operation not permitted", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    fun looksLikeAlreadyExists(ex: Throwable): Boolean {
        var cur: Throwable? = ex
        while (cur != null) {
            val m = cur.message.orEmpty()
            if (m.contains("EEXIST", ignoreCase = true) ||
                m.contains("File exists", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    fun log(phase: String, relativePath: String, fullPath: String, ex: Throwable? = null) {
        val detail = when {
            ex == null -> "path gone"
            else -> "${ex.javaClass.simpleName}: ${ex.message}"
        }
        System.err.println(
            "[SyncEngine] soft-fail missing local ($phase): relative=$relativePath full=$fullPath — $detail"
        )
    }
}
