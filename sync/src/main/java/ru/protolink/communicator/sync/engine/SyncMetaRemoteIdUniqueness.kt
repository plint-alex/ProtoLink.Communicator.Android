package ru.protolink.communicator.sync.engine

import ru.protolink.communicator.sync.model.SyncItemMeta

/**
 * Guard: one RemoteId must not back multiple RelativePaths in the same mapping
 * (Win Soft Ready RemoteId collapse / same-name sibling mint class).
 */
object SyncMetaRemoteIdUniqueness {

    /**
     * True when [remoteId] is already stored for a different relative path under [mappingId].
     */
    fun wouldCollapse(
        existing: Iterable<SyncItemMeta>,
        mappingId: String,
        relativePath: String,
        remoteId: String
    ): Boolean {
        if (remoteId.isBlank() || mappingId.isBlank()) return false
        val path = PathUtil.normalize(relativePath)
        for (m in existing) {
            if (!m.remoteId.equals(remoteId, ignoreCase = true)) continue
            if (!m.mappingId.equals(mappingId, ignoreCase = true)) continue
            if (PathUtil.normalize(m.relativePath) != path) return true
        }
        return false
    }

    /**
     * Parent for a local create/rename/ForcePush: empty parent path → map root;
     * non-empty missing parent → null (caller must skip — do not hoist under map root,
     * which flattens nested disk folders to Cloud root and can PreferExisting-match
     * a same-named sibling under the wrong parent). Win SyncMetaRemoteIdUniqueness parity.
     */
    fun resolveCreateParentId(
        mapRootId: String,
        parentPath: String,
        pendingOrMetaParentId: String?
    ): String? {
        if (PathUtil.normalize(parentPath).isEmpty()) {
            return mapRootId.takeIf { it.isNotBlank() }
        }
        return pendingOrMetaParentId?.takeIf { it.isNotBlank() }
    }
}
