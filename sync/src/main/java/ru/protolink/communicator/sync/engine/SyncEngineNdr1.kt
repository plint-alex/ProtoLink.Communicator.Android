package ru.protolink.communicator.sync.engine

import ru.protolink.communicator.sync.model.CloudItemSyncStatus
import ru.protolink.communicator.sync.model.LocalChange
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.LocalFileSystem
import ru.protolink.communicator.sync.ports.MetadataStore

/**
 * NDR1: intentional mapped local delete persists a durable tombstone and must not rematerialize.
 * Never-landed / Transferring first-materialize stays SLK1 / Cloud-only.
 */
internal object SyncEngineNdr1 {
    fun isLandedMissingLocal(
        fs: LocalFileSystem,
        mapping: SyncMapping,
        meta: SyncItemMeta
    ): Boolean {
        if (!SyncMetaRemoteIdUniqueness.isBound(meta.remoteId)) return false
        if (CloudItemSyncStatus.isAwaitingLocalBytes(meta.syncPhase)) return false
        if (fs.exists(mapping.localRootPath, meta.relativePath)) return false
        if (meta.isFolder) return true
        // Walk listing / first-materialize can bind a never-landed CloudFile with empty
        // hash and empty (legacy Synced) phase. That is not a previously landed delete.
        return meta.contentHash.isNotEmpty()
    }

    fun isDurableTombstoned(store: MetadataStore, mapping: SyncMapping, relativePath: String?, remoteId: String): Boolean {
        if (store.tombstones.contains(mapping.id, relativePath, remoteId)) return true
        return store.tombstones.isUnderTombstone(mapping.id, relativePath)
    }

    fun allowsStillVisibleRematerialize(
        store: MetadataStore,
        mapping: SyncMapping,
        relativePath: String?,
        remoteId: String
    ): Boolean = store.tombstones.isHideTombstone(mapping.id, relativePath, remoteId)

    fun blocksMappedMaterialize(
        store: MetadataStore,
        mapping: SyncMapping,
        relativePath: String?,
        remoteId: String
    ): Boolean {
        if (MappedHideLocalTombstones.isTombstoned(mapping.id, relativePath ?: "")) return true
        return isDurableTombstoned(store, mapping, relativePath, remoteId)
    }

    /**
     * Cloud listing still has the kid and a previously landed local is gone —
     * leave the path missing so ApplyLocal can record NDR1. Listing-omit +
     * stillVisible rematerialize stays MHC.
     */
    fun shouldSkipLandedMissingRematerialize(
        fs: LocalFileSystem,
        store: MetadataStore,
        mapping: SyncMapping,
        meta: SyncItemMeta,
        listingStillHasKid: Boolean
    ): Boolean {
        if (isDurableTombstoned(store, mapping, meta.relativePath, meta.remoteId)) return true
        return listingStillHasKid && isLandedMissingLocal(fs, mapping, meta)
    }

    fun persistDeleteThenDropBind(
        store: MetadataStore,
        mapping: SyncMapping,
        meta: SyncItemMeta,
        dropDescendants: Boolean
    ) {
        val relativePath = meta.relativePath
        val dropped = ArrayList<String>()
        store.tombstones.persistDelete(mapping.id, relativePath, meta.remoteId, meta.isFolder)
        if (SyncMetaRemoteIdUniqueness.isBound(meta.remoteId)) dropped.add(meta.remoteId)
        if (dropDescendants && meta.isFolder) {
            val prefix = PathUtil.normalize(relativePath).trimEnd('/')
            for (row in store.getAll(mapping.id)) {
                val path = PathUtil.normalize(row.relativePath)
                if (path == prefix || (prefix.isNotEmpty() && path.startsWith("$prefix/"))) {
                    store.tombstones.persistDelete(mapping.id, path, row.remoteId, row.isFolder)
                    if (SyncMetaRemoteIdUniqueness.isBound(row.remoteId)) dropped.add(row.remoteId)
                    store.delete(mapping.id, path)
                }
            }
        } else {
            store.delete(mapping.id, relativePath)
        }
        if (dropped.isNotEmpty()) store.dropListingCacheRemoteIds(dropped)
    }

    /**
     * AT-NDR1-22: Agents skip keeps leftover local. Persist no-resurrect, leftover
     * unbound LocalOnly, drop the stale bind and listing-cache Cloud kid.
     * Compaction stays off while leftover disk remains.
     */
    fun persistAgentsLeftoverNoResurrect(
        store: MetadataStore,
        fs: LocalFileSystem,
        mapping: SyncMapping,
        meta: SyncItemMeta
    ) {
        val prefix = PathUtil.normalize(meta.relativePath)
        val rows = store.getAll(mapping.id).filter { row ->
            val path = PathUtil.normalize(row.relativePath)
            path == prefix || (prefix.isNotEmpty() && path.startsWith("$prefix/"))
        }.ifEmpty { listOf(meta) }
        val droppedIds = ArrayList<String>()
        val leftover = ArrayList<SyncItemMeta>()
        for (row in rows) {
            if (SyncMetaRemoteIdUniqueness.isBound(row.remoteId)) {
                store.tombstones.persistNoResurrect(mapping.id, row.relativePath, row.remoteId, row.isFolder)
                droppedIds.add(row.remoteId)
            }
            val localStays = fs.exists(mapping.localRootPath, row.relativePath)
            store.delete(mapping.id, row.relativePath)
            if (!localStays) continue
            leftover.add(
                row.copy(
                    remoteId = "",
                    syncPhase = ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhaseSynced
                )
            )
        }
        for (row in leftover) store.upsert(row)
        if (droppedIds.isNotEmpty()) store.dropListingCacheRemoteIds(droppedIds)
    }

    fun isEmptyMappedInventory(boundCount: Int, listedCount: Int): Boolean =
        boundCount > 0 && listedCount == 0

    fun hasSamePassRenameDest(changes: List<LocalChange>, removed: LocalChange.Removed): Boolean {
        for (added in changes.filterIsInstance<LocalChange.Added>()) {
            if (added.entry.isFolder != removed.meta.isFolder) continue
            if (added.entry.sizeBytes != removed.meta.sizeBytes) continue
            return true
        }
        return false
    }
}
