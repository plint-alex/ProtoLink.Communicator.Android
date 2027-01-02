package ru.protolink.communicator.sync.engine

import ru.protolink.communicator.sync.ports.SyncTombstone
import ru.protolink.communicator.sync.ports.SyncTombstoneStore
import java.util.concurrent.ConcurrentHashMap

/** In-memory NDR1 tombstones for unit tests. Production persist is Room `sync_tombstone`. */
class InMemorySyncTombstoneStore : SyncTombstoneStore {
    private val rows = ConcurrentHashMap<String, SyncTombstone>()

    override fun persistDelete(mappingId: String, relativePath: String, remoteId: String, isFolder: Boolean) =
        persist(mappingId, relativePath, remoteId, isFolder, SyncTombstone.KIND_DELETE)

    override fun persistHide(mappingId: String, relativePath: String, remoteId: String, isFolder: Boolean) =
        persist(mappingId, relativePath, remoteId, isFolder, SyncTombstone.KIND_HIDE)

    override fun persistNoResurrect(mappingId: String, relativePath: String, remoteId: String, isFolder: Boolean) =
        persist(mappingId, relativePath, remoteId, isFolder, SyncTombstone.KIND_NO_RESURRECT)

    override fun contains(mappingId: String, relativePath: String?, remoteId: String): Boolean =
        find(mappingId, relativePath, remoteId) != null

    override fun isUnderTombstone(mappingId: String, relativePath: String?): Boolean {
        val path = PathUtil.normalize(relativePath ?: "")
        for (row in rows.values) {
            if (!sameMapping(row.mappingId, mappingId)) continue
            val root = PathUtil.normalize(row.relativePath)
            if (path.equals(root, ignoreCase = true)) return true
            if (root.isNotEmpty() && path.startsWith("$root/", ignoreCase = true)) return true
        }
        return false
    }

    override fun kindOf(mappingId: String, relativePath: String?, remoteId: String): String? =
        find(mappingId, relativePath, remoteId)?.kind

    override fun isHideTombstone(mappingId: String, relativePath: String?, remoteId: String): Boolean =
        kindOf(mappingId, relativePath, remoteId).equals(SyncTombstone.KIND_HIDE, ignoreCase = true)

    override fun blocksAddEntity(mappingId: String, relativePath: String?): Boolean =
        contains(mappingId, relativePath, "") || isUnderTombstone(mappingId, relativePath)

    override fun liftPath(mappingId: String, relativePath: String?) {
        val path = PathUtil.normalize(relativePath ?: "")
        rows.entries.removeIf {
            sameMapping(it.value.mappingId, mappingId) &&
                PathUtil.normalize(it.value.relativePath).equals(path, ignoreCase = true)
        }
    }

    override fun liftRemoteId(remoteId: String) {
        if (remoteId.isBlank()) return
        val want = normalizeId(remoteId)
        rows.entries.removeIf { normalizeId(it.value.remoteId) == want }
    }

    override fun clearMapping(mappingId: String) {
        if (mappingId.isBlank()) return
        rows.entries.removeIf { sameMapping(it.value.mappingId, mappingId) }
    }

    override fun snapshot(): List<SyncTombstone> = rows.values.toList()

    private fun persist(
        mappingId: String,
        relativePath: String,
        remoteId: String,
        isFolder: Boolean,
        kind: String
    ) {
        if (remoteId.isBlank() && relativePath.isBlank()) return
        val path = PathUtil.normalize(relativePath)
        rows.entries.removeIf { row ->
            sameMapping(row.value.mappingId, mappingId) &&
                (
                    (remoteId.isNotBlank() && normalizeId(row.value.remoteId) == normalizeId(remoteId)) ||
                        PathUtil.normalize(row.value.relativePath).equals(path, ignoreCase = true)
                    )
        }
        rows[key(mappingId, path)] = SyncTombstone(mappingId, path, remoteId, isFolder, kind)
    }

    private fun find(mappingId: String, relativePath: String?, remoteId: String): SyncTombstone? {
        val path = PathUtil.normalize(relativePath ?: "")
        rows[key(mappingId, path)]?.let { return it }
        if (remoteId.isBlank()) return null
        val want = normalizeId(remoteId)
        return rows.values.firstOrNull {
            sameMapping(it.mappingId, mappingId) && normalizeId(it.remoteId) == want
        }
    }

    private fun key(mappingId: String, path: String) = "$mappingId|$path"

    private fun sameMapping(a: String, b: String) = a.equals(b, ignoreCase = true)

    private fun normalizeId(id: String) = id.replace("-", "").lowercase()
}
