package ru.protolink.communicator.sync.engine

import ru.protolink.communicator.sync.ports.LocalFileSystem

/**
 * SLK1: mapped byte read/write retries a busy/locked file with sleeps 250/500/1000 ms.
 * Missing-path and non-lock failures throw immediately. Sleep stays on the Sync thread.
 */
object MappedLockedFileRetry {
    /** Sleeps between the 4 I/O attempts (max wait 1750 ms per locked file per pass). */
    val lockSleepsMs: IntArray = intArrayOf(250, 500, 1000)

    @Volatile
    var sleepMs: (Long) -> Unit = { Thread.sleep(it) }

    @Volatile
    var waitHook: ((String, Int) -> Unit)? = null

    fun <T> run(
        relativePath: String,
        onWait: ((String, Int) -> Unit)? = waitHook,
        isRetryableLock: (Exception) -> Boolean = { SyncLockedFile.isLocked(it) },
        io: () -> T
    ): T {
        for (attempt in 0..lockSleepsMs.size) {
            try {
                return io()
            } catch (e: Exception) {
                if (!isRetryableLock(e) || attempt >= lockSleepsMs.size) throw e
                val sleep = lockSleepsMs[attempt]
                SyncLockedFile.logWait(relativePath, sleep)
                onWait?.invoke(relativePath, sleep)
                sleepMs(sleep.toLong())
            }
        }
        error("mapped lock retry exhausted")
    }
}

/** Retry mapped byte IO; other LocalFileSystem calls pass through. */
class MappedLockedRetryingFs(
    private val inner: LocalFileSystem,
    private val onWait: (String, Int) -> Unit
) : LocalFileSystem by inner {
    /**
     * Present dest (exists, or unreadable chmod 000) is lock. Media-absent dest is
     * NFR-SYNC-1 even when a later open reports EACCES.
     */
    private fun isPresentMappedLock(rootPath: String, relativePath: String, e: Exception): Boolean {
        if (!SyncLockedFile.isLocked(e)) return false
        return inner.exists(rootPath, relativePath) ||
            !inner.canReadMappedFile(rootPath, relativePath)
    }

    override fun readFile(rootPath: String, relativePath: String): ByteArray =
        MappedLockedFileRetry.run(
            relativePath,
            onWait,
            isRetryableLock = { isPresentMappedLock(rootPath, relativePath, it) }
        ) { inner.readFile(rootPath, relativePath) }

    override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
        MappedLockedFileRetry.run(
            relativePath,
            onWait,
            isRetryableLock = { isPresentMappedLock(rootPath, relativePath, it) }
        ) {
            inner.writeFile(rootPath, relativePath, bytes)
        }
    }

    override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
        try {
            MappedLockedFileRetry.run(
                relativePath,
                onWait,
                isRetryableLock = { isPresentMappedLock(rootPath, relativePath, it) }
            ) {
                inner.fileLengthBytes(rootPath, relativePath)
            }
        } catch (e: Exception) {
            if (isPresentMappedLock(rootPath, relativePath, e)) throw e
            null
        }

    override fun canReadMappedFile(rootPath: String, relativePath: String): Boolean =
        inner.canReadMappedFile(rootPath, relativePath)
}
