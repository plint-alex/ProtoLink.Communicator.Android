package ru.protolink.communicator.sync.engine

import ru.protolink.communicator.sync.model.CloudItemSyncStatus
import ru.protolink.communicator.sync.ports.LocalFileSystem

/**
 * CDC1 pure helpers — which incomplete locals to discard when Delete aborts transfers.
 * Never whole-tree wipe; Soft Ready / NFR-SYNC-1 sibling safety.
 */
object CloudDeleteCancelTransfers {
    data class MetaRow(
        val remoteId: String,
        val relativePath: String,
        val isFolder: Boolean,
        val syncPhase: String?
    )

    /**
     * Incomplete download partial for an aborted id: local file exists while meta still awaits
     * bytes (Transferring / Pending meta). Complete Synced files are left for mirror purge.
     */
    fun shouldDiscardIncompletePartial(
        isFolder: Boolean,
        syncPhase: String?,
        localFileExists: Boolean
    ): Boolean {
        if (isFolder) return false
        if (!localFileExists) return false
        return CloudItemSyncStatus.isAwaitingLocalBytes(syncPhase)
    }

    fun shouldSkipTransfer(remoteId: String, isAborted: (String) -> Boolean): Boolean {
        val id = remoteId.replace("-", "").lowercase()
        return id.isNotEmpty() && isAborted(remoteId)
    }

    /**
     * Discard incomplete partials for aborted download ids under one mapping root.
     * Returns discarded relative paths. Sibling files untouched.
     */
    fun discardIncompletePartialsForIds(
        fs: LocalFileSystem,
        rootUri: String,
        rows: Iterable<MetaRow>,
        abortedIds: Set<String>
    ): List<String> {
        val aborted = abortedIds.map { CloudTransferAbortGate.normalizeId(it) }.toHashSet()
        val discarded = mutableListOf<String>()
        for (row in rows) {
            if (!aborted.contains(CloudTransferAbortGate.normalizeId(row.remoteId))) continue
            val exists = runCatching {
                fs.exists(rootUri, row.relativePath)
            }.getOrDefault(false)
            if (!shouldDiscardIncompletePartial(row.isFolder, row.syncPhase, exists)) continue
            runCatching { fs.delete(rootUri, row.relativePath, isFolder = false) }
            discarded.add(row.relativePath.replace('\\', '/').trim('/'))
        }
        return discarded
    }
}
