package ru.protolink.communicator.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.protolink.communicator.sync.engine.SyncMissingLocalPath
import ru.protolink.communicator.sync.model.FsEntry
import ru.protolink.communicator.sync.ports.LocalFileSystem

/**
 * FTI1 / NFR-SYNC-1: Folders tree and contents listing must not stall Main on SAF.
 * Missing path returns empty and continues. EACCES stays SLK1 lock class.
 */
object MappedSafUiListing {
    suspend fun listImmediateSoft(
        localFs: LocalFileSystem,
        rootPath: String,
        relativePath: String
    ): List<FsEntry> = withContext(Dispatchers.IO) {
        try {
            localFs.listImmediate(rootPath, relativePath)
        } catch (e: Exception) {
            if (!SyncMissingLocalPath.isMissing(e)) throw e
            emptyList()
        }
    }

    suspend fun <T> listChildrenSoft(list: () -> List<T>): List<T> =
        withContext(Dispatchers.IO) {
            try {
                list()
            } catch (e: Exception) {
                if (!SyncMissingLocalPath.isMissing(e)) throw e
                emptyList()
            }
        }
}
