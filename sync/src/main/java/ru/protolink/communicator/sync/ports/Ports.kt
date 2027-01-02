package ru.protolink.communicator.sync.ports

import ru.protolink.communicator.sync.model.FsEntry
import ru.protolink.communicator.sync.model.RemoteEntry
import ru.protolink.communicator.sync.model.SyncItemMeta
import java.time.Instant

interface MetadataStore {
    fun getAll(mappingId: String): List<SyncItemMeta>
    fun getAllRemoteIds(): Set<String>
    fun findByRemoteId(remoteId: String): SyncItemMeta?
    fun upsert(item: SyncItemMeta)
    fun delete(mappingId: String, relativePath: String)
    fun deleteByRemoteId(remoteId: String)
    /**
     * Drop sync-meta rows whose remoteId is in [remoteIds] (case-/dash-insensitive).
     * Win JsonSyncMetadataStore.RemoveByRemoteIds — Soft Ready must not resurrect
     * soft-hidden Cloud entities after E10 folder delete.
     */
    fun removeByRemoteIds(remoteIds: Collection<String>): Int {
        var n = 0
        for (id in remoteIds) {
            if (id.isBlank()) continue
            deleteByRemoteId(id)
            n++
        }
        return n
    }
    fun getLastSyncUtc(mappingId: String): Instant?
    fun setLastSyncUtc(mappingId: String, time: Instant)
    fun clearMapping(mappingId: String)
    /** NDR1 durable tombstones. Present binds stay [getAll] / sync_meta. */
    val tombstones: SyncTombstoneStore
    /** Drop omitted Cloud kids from listing-cache so leftover LocalOnly is not painted Both. */
    fun dropListingCacheRemoteIds(remoteIds: Collection<String>) {}
}

/**
 * NDR1 durable tombstone collection. Android persist is Room `sync_tombstone`.
 * Session [ru.protolink.communicator.sync.engine.MappedHideLocalTombstones] is not this store.
 */
interface SyncTombstoneStore {
    fun persistDelete(mappingId: String, relativePath: String, remoteId: String, isFolder: Boolean)
    fun persistHide(mappingId: String, relativePath: String, remoteId: String, isFolder: Boolean)
    fun persistNoResurrect(mappingId: String, relativePath: String, remoteId: String, isFolder: Boolean)
    fun contains(mappingId: String, relativePath: String?, remoteId: String): Boolean
    fun isUnderTombstone(mappingId: String, relativePath: String?): Boolean
    fun kindOf(mappingId: String, relativePath: String?, remoteId: String): String?
    fun isHideTombstone(mappingId: String, relativePath: String?, remoteId: String): Boolean
    fun blocksAddEntity(mappingId: String, relativePath: String?): Boolean
    fun liftPath(mappingId: String, relativePath: String?)
    fun liftRemoteId(remoteId: String)
    fun clearMapping(mappingId: String)
    fun snapshot(): List<SyncTombstone>
}

data class SyncTombstone(
    val mappingId: String,
    val relativePath: String,
    val remoteId: String,
    val isFolder: Boolean,
    val kind: String
) {
    companion object {
        const val KIND_DELETE = "delete"
        const val KIND_HIDE = "hide"
        const val KIND_NO_RESURRECT = "no-resurrect"
    }
}

interface LocalFileSystem {
    /**
     * Tree snapshot under [rootPath].
     * Win SnapshotFs([computeContentHashes], [skipRelativePath]): reconcile ApplyLocal uses
     * false (size/structure only — content already verified in ApplyCompare); interval push
     * uses true so same-size edits still classify as Updated. Default true preserves
     * Force/push callers. [skipRelativePath] omits matching paths (AutoPush Agents exclude).
     */
    fun snapshot(
        rootPath: String,
        computeContentHashes: Boolean = true,
        skipRelativePath: ((String) -> Boolean)? = null
    ): List<FsEntry>

    /**
     * SPS1: visit the current relative folder as the local snapshot walks.
     * Default emits after the 3-arg snapshot so existing fakes keep compiling.
     */
    fun snapshot(
        rootPath: String,
        computeContentHashes: Boolean,
        skipRelativePath: ((String) -> Boolean)?,
        onVisitFolder: ((String) -> Unit)?
    ): List<FsEntry> {
        val entries = snapshot(rootPath, computeContentHashes, skipRelativePath)
        if (onVisitFolder != null) {
            onVisitFolder("")
            val seen = mutableSetOf("")
            for (e in entries) {
                val rel = if (e.isFolder) {
                    e.relativePath.replace('\\', '/').trim('/')
                } else {
                    val n = e.relativePath.replace('\\', '/').trim('/')
                    val i = n.lastIndexOf('/')
                    if (i < 0) "" else n.substring(0, i)
                }
                if (seen.add(rel)) onVisitFolder(rel)
            }
        }
        return entries
    }
    /**
     * Immediate children only (no recursion, no content hash). Empty [relativePath] = root.
     * Force uses this for early per-parent ghost prune without a full hashed snapshot.
     */
    fun listImmediate(rootPath: String, relativePath: String = ""): List<FsEntry>
    fun createDirectory(rootPath: String, relativePath: String)
    fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray)
    fun readFile(rootPath: String, relativePath: String): ByteArray
    fun delete(rootPath: String, relativePath: String, isFolder: Boolean)
    fun move(rootPath: String, fromRelative: String, toRelative: String, isFolder: Boolean)
    fun exists(rootPath: String, relativePath: String): Boolean

    /**
     * Byte length of a local file, or null if missing / not a file.
     * Win ApplyCompare uses File.Exists + FileInfo.Length — not a full-tree snapshot.
     * Default reads bytes (fine for unit fakes); production SAF overrides with cheap length.
     */
    fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
        runCatching {
            if (!exists(rootPath, relativePath)) return null
            readFile(rootPath, relativePath).size.toLong()
        }.getOrNull()

    /**
     * SLK1: false when the mapped file is present but unreadable (chmod 000 / EACCES).
     * Default true keeps unit fakes on the size+hash fast path.
     */
    fun canReadMappedFile(rootPath: String, relativePath: String): Boolean = true
}

/** One row for [RemoteCloud.addEntities] (Win CloudBatchCreate.PlannedItem). */
data class RemoteCreateItem(
    val tempId: String,
    val parentId: String,
    val name: String,
    val isFolder: Boolean
)

interface RemoteCloud {
    /**
     * List CloudFolder/CloudFile children. [includeValues]=false is structure-only
     * (ids+codes; names may be synthetic) for warm WalkRemote — Win values-light parity.
     */
    suspend fun listChildrenPaged(parentId: String, includeValues: Boolean = true): List<RemoteEntry>

    /**
     * List children of many parents in one GetEntities call (API ParentIdsMatchAny=OR).
     * Each [RemoteEntry.parentId] is the matched folder (MainParentId). Default falls back
     * to sequential [listChildrenPaged] so unit fakes / old servers keep working.
     */
    suspend fun listChildrenOfParents(
        parentIds: List<String>,
        includeValues: Boolean = true
    ): List<RemoteEntry> =
        parentIds.flatMap { listChildrenPaged(it, includeValues) }

    /**
     * Resolve entities by id (API Ids). Force inventory uses this after a structure-only
     * parent walk to load display names in batches — avoids IncludeValues×folder cold walk.
     */
    suspend fun getEntitiesByIds(ids: List<String>, includeValues: Boolean = true): List<RemoteEntry>

    suspend fun addFolder(parentId: String, name: String): String
    suspend fun addFile(parentId: String, name: String, bytes: ByteArray, mimeType: String): String

    /**
     * Batch create entity shells (CloudFolder / CloudFile) via AddEntities.
     * Parents-before-children; [RemoteCreateItem.tempId] becomes persisted Entity.Id.
     * File bytes are uploaded separately via [uploadFile]. Default: sequential [addFolder]
     * (empty file shells use addFolder-equivalent create without bytes) for unit fakes.
     */
    suspend fun addEntities(items: List<RemoteCreateItem>): List<String> {
        val ids = ArrayList<String>(items.size)
        for (item in items) {
            ids += if (item.isFolder) {
                addFolder(item.parentId, item.name)
            } else {
                // Shell only — caller uploads bytes. Fake/default still needs a node id.
                addFile(item.parentId, item.name, ByteArray(0), "application/octet-stream")
            }
        }
        return ids
    }

    suspend fun uploadFile(entityId: String, name: String, bytes: ByteArray, mimeType: String)
    suspend fun downloadFile(entityId: String): ByteArray?
    suspend fun fileSize(entityId: String): Long?
    suspend fun rename(entityId: String, newName: String)
    suspend fun move(entityId: String, oldParentId: String, newParentId: String)
    suspend fun delete(entityId: String)
}
