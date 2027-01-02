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
        pruneUnconfirmed(store, fs, remote, mapping, omitted, "PruneHiddenAfterWalk.VisibleConfirm")
    }

    /**
     * AT-MHC: GetEntities-by-id omit is hide proof. Run before leftover sibling Push so
     * mapped leftovers do not wait for a sibling upload/walk.
     */
    suspend fun pruneHiddenMappedById(
        store: MetadataStore,
        fs: LocalFileSystem,
        remote: RemoteCloud,
        mapping: SyncMapping
    ) {
        val bound = store.getAll(mapping.id).filter { it.remoteId.isNotBlank() }
        pruneUnconfirmed(store, fs, remote, mapping, bound, "PruneHiddenById.VisibleConfirm")
    }

    private suspend fun pruneUnconfirmed(
        store: MetadataStore,
        fs: LocalFileSystem,
        remote: RemoteCloud,
        mapping: SyncMapping,
        candidates: List<SyncItemMeta>,
        confirmPhase: String
    ) {
        if (candidates.isEmpty()) return

        val stillVisible = try {
            SyncMappedVisibleConfirm.loadVisibleIds(remote, candidates.map { it.remoteId })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            SyncRemoteDownload.logMaterializeFailed(
                confirmPhase,
                mapping.localRootPath,
                mapping.cloudFolderId,
                e.message ?: e.javaClass.simpleName
            )
            return
        }

        val boundCount = store.getAll(mapping.id).count { it.remoteId.isNotBlank() }
        // Empty/stub by-id that omits every bound kid must not mass-mark Agents no-resurrect.
        if (stillVisible.isEmpty() && candidates.isNotEmpty() && candidates.size >= boundCount)
            return

        for (meta in candidates) {
            if (meta.remoteId in stillVisible) continue
            val rebound = SyncMappedHiddenRemoteRebind.rebindIfHiddenLeftover(store, remote, mapping, meta)
            if (rebound.remoteId != meta.remoteId) continue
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
            // AT-NDR1-22: keep leftover local; persist no-resurrect, leftover LocalOnly, then drop the stale bind.
            SyncEngineNdr1.persistAgentsLeftoverNoResurrect(store, fs, mapping, meta)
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
                store.tombstones.persistHide(mapping.id, meta.relativePath, meta.remoteId, meta.isFolder)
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
