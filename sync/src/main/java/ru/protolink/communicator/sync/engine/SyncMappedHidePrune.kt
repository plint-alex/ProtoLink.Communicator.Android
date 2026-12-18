package ru.protolink.communicator.sync.engine

import kotlinx.coroutines.CancellationException
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.LocalFileSystem
import ru.protolink.communicator.sync.ports.MetadataStore
import ru.protolink.communicator.sync.ports.RemoteCloud

/**
 * AT-MHC: after a mapping walk, parent listing omit + GetEntities-by-id omit means the CloudFile is hidden.
 * Prune that local mirror without waiting for sibling mapping walks.
 * Listing-miss kids that GetEntities-by-id still returns stay for later rematerialize.
 */
internal object SyncMappedHidePrune {
    suspend fun pruneOmittedHiddenAfterWalk(
        store: MetadataStore,
        fs: LocalFileSystem,
        remote: RemoteCloud,
        mapping: SyncMapping,
        remoteLocated: List<RemoteChangeClassifier.RemoteLocated>
    ) {
        val listed = remoteLocated
            .filter { it.mappingId == mapping.id }
            .map { it.entry.id }
            .toHashSet()
        val omitted = store.getAll(mapping.id).filter { it.remoteId.isNotBlank() && it.remoteId !in listed }
        if (omitted.isEmpty()) return

        val stillVisible = try {
            SyncMappedVisibleConfirm.loadVisibleIds(remote, omitted.map { it.remoteId })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            SyncRemoteDownload.logMaterializeFailed(
                "PruneHiddenAfterWalk.VisibleConfirm",
                mapping.localRootPath,
                mapping.cloudFolderId,
                e.message ?: e.javaClass.simpleName
            )
            return
        }

        for (meta in omitted) {
            if (meta.remoteId in stillVisible) continue
            if (isLocalDirty(fs, mapping, meta)) continue
            tryDeleteLocalAndDropMeta(store, fs, mapping, meta)
        }
    }

    suspend fun tryDeleteLocalAndDropMeta(
        store: MetadataStore,
        fs: LocalFileSystem,
        mapping: SyncMapping,
        meta: SyncItemMeta
    ): Boolean {
        if (AgentsRoleQueuePaths.isUnderAgentsTree(meta.relativePath) ||
            AgentsRoleQueuePaths.isForcePruneProtected(meta.relativePath, null)
        ) {
            return false
        }
        return try {
            if (fs.exists(mapping.localRootPath, meta.relativePath)) {
                fs.delete(mapping.localRootPath, meta.relativePath, meta.isFolder)
            }
            if (fs.exists(mapping.localRootPath, meta.relativePath)) {
                SyncRemoteDownload.logMaterializeFailed(
                    "ApplyRemotePhase.Removed",
                    meta.relativePath,
                    meta.remoteId,
                    "local path still present after prune"
                )
                false
            } else {
                MappedHideLocalTombstones.remember(mapping.id, meta.relativePath)
                store.delete(mapping.id, meta.relativePath)
                true
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            SyncRemoteDownload.logMaterializeFailed(
                "ApplyRemotePhase.Removed",
                meta.relativePath,
                meta.remoteId,
                e.message ?: e.javaClass.simpleName
            )
            false
        }
    }

    private fun isLocalDirty(
        fs: LocalFileSystem,
        mapping: SyncMapping,
        meta: SyncItemMeta
    ): Boolean {
        if (meta.isFolder) return false
        val length = fs.fileLengthBytes(mapping.localRootPath, meta.relativePath) ?: return false
        return length != meta.sizeBytes
    }
}
