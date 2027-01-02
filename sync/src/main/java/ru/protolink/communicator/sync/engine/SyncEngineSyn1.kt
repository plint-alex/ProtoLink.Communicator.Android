package ru.protolink.communicator.sync.engine

import ru.protolink.communicator.sync.model.CloudItemSyncStatus
import ru.protolink.communicator.sync.model.FsEntry
import ru.protolink.communicator.sync.model.LocalChange
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.LocalFileSystem
import ru.protolink.communicator.sync.ports.MetadataStore
import ru.protolink.communicator.sync.ports.RemoteCloud
import java.time.Instant

/**
 * SYN1: background local scan writes local facts + local change time;
 * recorded local deletes Cloud-follow before metadata / FileBytes of a from-start pass.
 * Missing mapped path soft-fails and continues (NFR-SYNC-1).
 */
internal object SyncEngineSyn1 {
    fun observedLocalUpdateTime(entry: FsEntry): Instant =
        entry.lastWrite ?: Instant.now()

    fun inventoryLocalIntoStore(
        store: MetadataStore,
        mapping: SyncMapping,
        snap: List<FsEntry>
    ) {
        val onDisk = snap
            .groupBy { PathUtil.normalize(it.relativePath) }
            .mapValues { it.value.first() }
        val existing = store.getAll(mapping.id)
        val byPath = existing
            .groupBy { PathUtil.normalize(it.relativePath) }
            .mapValues { it.value.first() }

        for (item in existing) {
            if (SyncMetaRemoteIdUniqueness.isBound(item.remoteId)) continue
            val path = PathUtil.normalize(item.relativePath)
            if (path.isNotEmpty() && !onDisk.containsKey(path)) {
                store.delete(mapping.id, path)
            }
        }

        for (fs in onDisk.values) {
            val path = PathUtil.normalize(fs.relativePath)
            if (path.isEmpty()) continue
            val observed = observedLocalUpdateTime(fs)
            val boundRow = byPath[path]
            if (boundRow != null) {
                if (boundRow.localUpdateTime != observed) {
                    store.upsert(boundRow.copy(localUpdateTime = observed))
                }
                continue
            }

            val parentPath = PathUtil.parentOf(path)
            val parentRemoteId = if (parentPath.isEmpty()) {
                mapping.cloudFolderId
            } else {
                byPath[PathUtil.normalize(parentPath)]
                    ?.remoteId
                    ?.takeIf { SyncMetaRemoteIdUniqueness.isBound(it) }
                    .orEmpty()
            }
            store.upsert(
                SyncItemMeta(
                    mappingId = mapping.id,
                    remoteId = "",
                    parentRemoteId = parentRemoteId,
                    relativePath = path,
                    isFolder = fs.isFolder,
                    sizeBytes = fs.sizeBytes,
                    contentHash = "",
                    localUpdateTime = observed
                )
            )
        }
    }

    suspend fun followLocalDeletesToRemote(
        store: MetadataStore,
        fs: LocalFileSystem,
        remote: RemoteCloud,
        mapping: SyncMapping,
        snap: List<FsEntry>,
        localClassifier: LocalChangeClassifier
    ) {
        val meta = store.getAll(mapping.id)
        val changes = localClassifier.classify(snap, meta)
        val alreadyDeleted = linkedSetOf<String>()
        val removes = changes.filterIsInstance<LocalChange.Removed>()
            .sortedByDescending { it.meta.relativePath.count { c -> c == '/' } }

        for (rm in removes) {
            if (CloudItemSyncStatus.isAwaitingLocalBytes(rm.meta.syncPhase)) continue
            val removedPath = PathUtil.normalize(rm.meta.relativePath)
            if (!SyncMetaRemoteIdUniqueness.isBound(rm.meta.remoteId)) {
                store.delete(mapping.id, rm.meta.relativePath)
                continue
            }
            if (store.getAll(mapping.id).any { row ->
                    row.remoteId == rm.meta.remoteId &&
                        PathUtil.normalize(row.relativePath) != removedPath &&
                        fs.exists(mapping.localRootPath, row.relativePath)
                }
            ) {
                store.delete(mapping.id, rm.meta.relativePath)
                continue
            }
            if (AgentsRoleQueuePaths.localSiblingQueueLeafExists(rm.meta.relativePath) {
                    fs.exists(mapping.localRootPath, it)
                }
            ) {
                store.delete(mapping.id, rm.meta.relativePath)
                continue
            }
            if (SyncEngineNdr1.hasSamePassRenameDest(changes, rm)) continue

            val landed = SyncEngineNdr1.isLandedMissingLocal(fs, mapping, rm.meta) ||
                SyncEngineNdr1.isDurableTombstoned(store, mapping, rm.meta.relativePath, rm.meta.remoteId)
            if (!landed) continue
            // Never-landed Cloud folders can be bound by a cancelled walk.
            if (rm.meta.isFolder &&
                rm.meta.localUpdateTime == null &&
                store.getLastSyncUtc(mapping.id) == null &&
                !SyncEngineNdr1.isDurableTombstoned(store, mapping, rm.meta.relativePath, rm.meta.remoteId)
            ) {
                continue
            }

            SyncEngineNdr1.persistDeleteThenDropBind(store, mapping, rm.meta, dropDescendants = rm.meta.isFolder)
            val remoteKey = rm.meta.remoteId.replace("-", "").lowercase()
            if (!alreadyDeleted.add(remoteKey)) continue
            try {
                remote.delete(rm.meta.remoteId)
            } catch (_: Exception) {
                // NDR1 tombstone already blocks rematerialize if Cloud follow soft-fails.
            }
        }
    }
}
