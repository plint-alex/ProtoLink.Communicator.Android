package ru.protolink.communicator.sync.fakes

import ru.protolink.communicator.sync.engine.ContentHashUtil
import ru.protolink.communicator.sync.engine.PathUtil
import ru.protolink.communicator.sync.model.FsEntry
import ru.protolink.communicator.sync.model.RemoteEntry
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.engine.InMemorySyncTombstoneStore
import ru.protolink.communicator.sync.ports.LocalFileSystem
import ru.protolink.communicator.sync.ports.MetadataStore
import ru.protolink.communicator.sync.ports.RemoteCloud
import ru.protolink.communicator.sync.ports.RemoteCreateItem
import ru.protolink.communicator.sync.ports.SyncTombstoneStore
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class InMemoryMetadataStore : MetadataStore {
    private val items = ConcurrentHashMap<String, SyncItemMeta>() // key mappingId|path
    private val lastSync = ConcurrentHashMap<String, Instant>()
    override val tombstones: SyncTombstoneStore = InMemorySyncTombstoneStore()
    val droppedListingCacheIds = mutableListOf<String>()

    private fun key(mappingId: String, path: String) = "$mappingId|${PathUtil.normalize(path)}"

    override fun getAll(mappingId: String): List<SyncItemMeta> =
        items.values.filter { it.mappingId == mappingId }

    override fun getAllRemoteIds(): Set<String> = items.values.map { it.remoteId }.toSet()

    override fun findByRemoteId(remoteId: String): SyncItemMeta? =
        items.values.firstOrNull { it.remoteId == remoteId }

    override fun upsert(item: SyncItemMeta) {
        val n = item.copy(relativePath = PathUtil.normalize(item.relativePath))
        val prior = items[key(n.mappingId, n.relativePath)]
        val kept = if (n.localUpdateTime == null && prior?.localUpdateTime != null) {
            n.copy(localUpdateTime = prior.localUpdateTime)
        } else {
            n
        }
        items[key(kept.mappingId, kept.relativePath)] = kept
    }

    override fun delete(mappingId: String, relativePath: String) {
        items.remove(key(mappingId, relativePath))
    }

    override fun deleteByRemoteId(remoteId: String) {
        val want = remoteId.replace("-", "").lowercase()
        items.entries.removeIf {
            it.value.remoteId.replace("-", "").lowercase() == want
        }
    }

    override fun removeByRemoteIds(remoteIds: Collection<String>): Int {
        val want = remoteIds
            .map { it.replace("-", "").lowercase() }
            .filter { it.isNotEmpty() }
            .toHashSet()
        if (want.isEmpty()) return 0
        var n = 0
        val it = items.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.value.remoteId.replace("-", "").lowercase() in want) {
                it.remove()
                n++
            }
        }
        return n
    }

    override fun getLastSyncUtc(mappingId: String): Instant? = lastSync[mappingId]

    override fun setLastSyncUtc(mappingId: String, time: Instant) {
        lastSync[mappingId] = time
    }

    override fun clearMapping(mappingId: String) {
        items.entries.removeIf { it.value.mappingId == mappingId }
        lastSync.remove(mappingId)
        tombstones.clearMapping(mappingId)
    }

    override fun dropListingCacheRemoteIds(remoteIds: Collection<String>) {
        for (id in remoteIds) {
            if (id.isNotBlank()) droppedListingCacheIds.add(id)
        }
    }
}

/** In-memory FS. Folder sizeBytes = sum of descendant file lengths. */
class InMemoryFileSystem : LocalFileSystem {
    private val files = ConcurrentHashMap<String, ByteArray>() // root|rel -> bytes
    private val dirs = ConcurrentHashMap.newKeySet<String>() // root|rel
    private val lastWrites = ConcurrentHashMap<String, Instant>()
    private val roots = ConcurrentHashMap.newKeySet<String>()

    private fun rememberRoot(rootPath: String) {
        roots.add(rootPath.trimEnd('/', '\\'))
    }

    private fun k(root: String, rel: String) = "${root.trimEnd('/', '\\')}|${PathUtil.normalize(rel)}"

    override fun snapshot(
        rootPath: String,
        computeContentHashes: Boolean,
        skipRelativePath: ((String) -> Boolean)?
    ): List<FsEntry> = snapshot(rootPath, computeContentHashes, skipRelativePath, null)

    override fun snapshot(
        rootPath: String,
        computeContentHashes: Boolean,
        skipRelativePath: ((String) -> Boolean)?,
        onVisitFolder: ((String) -> Unit)?
    ): List<FsEntry> {
        onVisitFolder?.invoke("")
        rememberRoot(rootPath)
        val prefix = "${rootPath.trimEnd('/', '\\')}|"
        val fileRels = files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
        val dirRels = dirs.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.filter { it.isNotEmpty() }

        val result = mutableListOf<FsEntry>()
        for (rel in fileRels) {
            if (skipRelativePath?.invoke(PathUtil.normalize(rel)) == true) continue
            val bytes = files.getValue(prefix + rel)
            val hash = if (computeContentHashes) ContentHashUtil.sha256Hex(bytes) else ""
            result.add(FsEntry(rel, false, bytes.size.toLong(), hash, lastWrites[prefix + rel]))
        }
        for (rel in dirRels.sorted()) {
            if (skipRelativePath?.invoke(PathUtil.normalize(rel)) == true) continue
            onVisitFolder?.invoke(rel)
            val size = fileRels.filter { it == rel || it.startsWith("$rel/") }
                .filter { skipRelativePath?.invoke(PathUtil.normalize(it)) != true }
                .sumOf { files.getValue(prefix + it).size.toLong() }
            result.add(FsEntry(rel, true, size, lastWrite = lastWrites[prefix + rel]))
        }
        return result
    }

    override fun listImmediate(rootPath: String, relativePath: String): List<FsEntry> {
        val parent = PathUtil.normalize(relativePath)
        val prefix = "${rootPath.trimEnd('/', '\\')}|"
        val fileRels = files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
        val dirRels = dirs.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.filter { it.isNotEmpty() }
        fun isImmediate(rel: String): Boolean =
            PathUtil.normalize(PathUtil.parentOf(rel)) == parent
        val out = mutableListOf<FsEntry>()
        for (rel in fileRels.filter(::isImmediate)) {
            val bytes = files.getValue(prefix + rel)
            out.add(FsEntry(rel, false, bytes.size.toLong(), "", lastWrites[prefix + rel]))
        }
        for (rel in dirRels.filter(::isImmediate)) {
            out.add(FsEntry(rel, true, 0, lastWrite = lastWrites[prefix + rel]))
        }
        return out
    }

    override fun createDirectory(rootPath: String, relativePath: String) {
        val n = PathUtil.normalize(relativePath)
        if (n.isEmpty()) return
        rememberRoot(rootPath)
        var acc = ""
        for (part in n.split('/')) {
            acc = if (acc.isEmpty()) part else "$acc/$part"
            dirs.add(k(rootPath, acc))
            lastWrites[k(rootPath, acc)] = Instant.now()
        }
    }

    override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
        rememberRoot(rootPath)
        val parent = PathUtil.parentOf(relativePath)
        if (parent.isNotEmpty()) createDirectory(rootPath, parent)
        val key = k(rootPath, relativePath)
        files[key] = bytes
        lastWrites[key] = Instant.now()
    }

    override fun readFile(rootPath: String, relativePath: String): ByteArray =
        files[k(rootPath, relativePath)] ?: error("Missing file $relativePath")

    override fun delete(rootPath: String, relativePath: String, isFolder: Boolean) {
        val n = PathUtil.normalize(relativePath)
        val prefix = k(rootPath, n)
        if (isFolder) {
            files.keys.filter { it == prefix || it.startsWith("$prefix/") }.forEach {
                files.remove(it)
                lastWrites.remove(it)
            }
            dirs.filter { it == prefix || it.startsWith("$prefix/") }.forEach {
                dirs.remove(it)
                lastWrites.remove(it)
            }
        } else {
            files.remove(prefix)
            lastWrites.remove(prefix)
        }
    }

    override fun move(rootPath: String, fromRelative: String, toRelative: String, isFolder: Boolean) {
        val from = PathUtil.normalize(fromRelative)
        val to = PathUtil.normalize(toRelative)
        if (isFolder) {
            val fromKey = k(rootPath, from)
            val kids = files.filterKeys { it == fromKey || it.startsWith("$fromKey/") }
            for ((oldK, bytes) in kids) {
                val rel = oldK.substringAfter('|')
                val newRel = to + rel.removePrefix(from)
                writeFile(rootPath, newRel, bytes)
                files.remove(oldK)
            }
            val dirKids = dirs.filter { it == fromKey || it.startsWith("$fromKey/") }
            for (old in dirKids) {
                val rel = old.substringAfter('|')
                val newRel = to + rel.removePrefix(from)
                createDirectory(rootPath, newRel)
                dirs.remove(old)
            }
            createDirectory(rootPath, to)
            dirs.remove(fromKey)
        } else {
            val bytes = readFile(rootPath, from)
            writeFile(rootPath, to, bytes)
            files.remove(k(rootPath, from))
        }
    }

    override fun exists(rootPath: String, relativePath: String): Boolean {
        val n = PathUtil.normalize(relativePath)
        if (n.isEmpty()) {
            val root = rootPath.trimEnd('/', '\\')
            val prefix = "$root|"
            return roots.contains(root) ||
                files.keys.any { it.startsWith(prefix) } ||
                dirs.any { it.startsWith(prefix) }
        }
        val key = k(rootPath, relativePath)
        return files.containsKey(key) || dirs.contains(key)
    }

    override fun fileLengthBytes(rootPath: String, relativePath: String): Long? {
        val key = k(rootPath, relativePath)
        if (dirs.contains(key)) return null
        return files[key]?.size?.toLong()
    }

    fun seedRoot(rootPath: String) {
        rememberRoot(rootPath)
    }
}

class InMemoryRemoteCloud : RemoteCloud {
    data class Node(
        val id: String,
        var parentId: String,
        var name: String,
        val isFolder: Boolean,
        var bytes: ByteArray? = null,
        var updateTime: Instant = Instant.now()
    )

    private val nodes = ConcurrentHashMap<String, Node>()
    private val hidden = ConcurrentHashMap.newKeySet<String>()

    fun seedFolder(id: String, parentId: String, name: String) {
        nodes[id] = Node(id, parentId, name, true)
    }

    fun seedFile(id: String, parentId: String, name: String, bytes: ByteArray) {
        nodes[id] = Node(id, parentId, name, false, bytes)
    }

    /** Prod GetEntities ids showHidden=false and parent listing omit this id. */
    fun hide(id: String) {
        hidden.add(id)
    }

    fun get(id: String): Node? = nodes[id]

    fun childrenOf(parentId: String): List<Node> =
        nodes.values.filter { it.parentId == parentId && it.id !in hidden }

    override suspend fun listChildrenPaged(parentId: String, includeValues: Boolean): List<RemoteEntry> =
        childrenOf(parentId).map {
            RemoteEntry(
                id = it.id,
                parentId = it.parentId,
                name = it.name,
                isFolder = it.isFolder,
                sizeBytes = it.bytes?.size?.toLong(),
                updateTime = it.updateTime
            )
        }

    override suspend fun getEntitiesByIds(ids: List<String>, includeValues: Boolean): List<RemoteEntry> =
        ids.mapNotNull { id ->
            if (id in hidden) return@mapNotNull null
            val n = nodes[id] ?: return@mapNotNull null
            RemoteEntry(
                id = n.id,
                parentId = n.parentId,
                name = n.name,
                isFolder = n.isFolder,
                sizeBytes = n.bytes?.size?.toLong(),
                updateTime = n.updateTime
            )
        }

    override suspend fun addFolder(parentId: String, name: String): String {
        val id = UUID.randomUUID().toString()
        nodes[id] = Node(id, parentId, name, true)
        return id
    }

    override suspend fun addFile(parentId: String, name: String, bytes: ByteArray, mimeType: String): String {
        val id = UUID.randomUUID().toString()
        nodes[id] = Node(id, parentId, name, false, bytes)
        return id
    }

    /** Production AddEntities persists TempId as Entity.Id so same-pass children keep parent links. */
    override suspend fun addEntities(items: List<RemoteCreateItem>): List<String> {
        val ids = ArrayList<String>(items.size)
        for (item in items) {
            val id = item.tempId.ifBlank { UUID.randomUUID().toString() }
            nodes[id] = Node(
                id,
                item.parentId,
                item.name,
                item.isFolder,
                if (item.isFolder) null else ByteArray(0)
            )
            ids += id
        }
        return ids
    }

    override suspend fun uploadFile(entityId: String, name: String, bytes: ByteArray, mimeType: String) {
        val n = nodes[entityId] ?: error("missing $entityId")
        n.bytes = bytes
        n.name = name
        n.updateTime = Instant.now()
    }

    override suspend fun downloadFile(entityId: String): ByteArray? = nodes[entityId]?.bytes

    override suspend fun fileSize(entityId: String): Long? = nodes[entityId]?.bytes?.size?.toLong()

    override suspend fun rename(entityId: String, newName: String) {
        val n = nodes[entityId] ?: error("missing")
        n.name = newName
        n.updateTime = Instant.now()
    }

    override suspend fun move(entityId: String, oldParentId: String, newParentId: String) {
        val n = nodes[entityId] ?: error("missing")
        n.parentId = newParentId
        n.updateTime = Instant.now()
    }

    override suspend fun delete(entityId: String) {
        val toRemove = mutableListOf(entityId)
        var i = 0
        while (i < toRemove.size) {
            val id = toRemove[i++]
            toRemove.addAll(nodes.values.filter { it.parentId == id }.map { it.id })
        }
        toRemove.forEach { nodes.remove(it) }
    }
}
