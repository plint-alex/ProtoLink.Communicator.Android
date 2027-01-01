package ru.protolink.communicator.sync.engine

import kotlinx.coroutines.CancellationException
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.MetadataStore
import ru.protolink.communicator.sync.ports.RemoteCloud

/**
 * After Cloud recreate, sqlite may still bind a hidden leftover id while a live
 * same-path Cloud kid exists. GetEntities ids showHidden=false omits the leftover,
 * so VisibleConfirm must rebind to the live sibling before rematerialize or Force.
 */
internal object SyncMappedHiddenRemoteRebind {
    suspend fun rebindIfHiddenLeftover(
        store: MetadataStore,
        remote: RemoteCloud,
        mapping: SyncMapping,
        meta: SyncItemMeta
    ): SyncItemMeta {
        if (!SyncMetaRemoteIdUniqueness.isBound(meta.remoteId)) return meta
        val visible = try {
            SyncMappedVisibleConfirm.loadVisibleIds(remote, listOf(meta.remoteId))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return meta
        }
        if (meta.remoteId in visible) return meta

        val parentId = parentRemoteId(store, mapping, meta) ?: return meta
        val kids = try {
            remote.listChildrenPaged(parentId, includeValues = false)
                .filter { it.name.isNotBlank() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return meta
        }
        val live = SameNamedCloudSibling.preferExisting(
            parentId,
            PathUtil.nameOf(meta.relativePath),
            meta.isFolder,
            kids
        ) ?: return meta
        if (live.id.equals(meta.remoteId, ignoreCase = true)) return meta
        val liveVisible = try {
            SyncMappedVisibleConfirm.loadVisibleIds(remote, listOf(live.id))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return meta
        }
        if (live.id !in liveVisible) return meta
        if (SyncMetaRemoteIdUniqueness.wouldCollapse(
                store.getAll(mapping.id),
                mapping.id,
                meta.relativePath,
                live.id
            )
        ) {
            return meta
        }
        val rebound = meta.copy(
            remoteId = live.id,
            parentRemoteId = live.parentId.ifBlank { parentId }
        )
        store.upsert(rebound)
        return rebound
    }

    private fun parentRemoteId(
        store: MetadataStore,
        mapping: SyncMapping,
        meta: SyncItemMeta
    ): String? {
        val parentPath = PathUtil.parentOf(meta.relativePath)
        if (parentPath.isEmpty()) return mapping.cloudFolderId
        val folder = store.getAll(mapping.id).firstOrNull {
            PathUtil.normalize(it.relativePath) == PathUtil.normalize(parentPath) &&
                SyncMetaRemoteIdUniqueness.isBound(it.remoteId)
        }
        return folder?.remoteId ?: meta.parentRemoteId.takeIf { it.isNotBlank() }
    }
}
