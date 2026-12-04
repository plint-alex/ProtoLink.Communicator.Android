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
}
