package ru.protolink.communicator.sync.engine

import ru.protolink.communicator.sync.model.FsEntry
import ru.protolink.communicator.sync.model.LocalChange
import ru.protolink.communicator.sync.model.RemoteChange
import ru.protolink.communicator.sync.model.RemoteEntry
import ru.protolink.communicator.sync.model.SyncItemMeta

object PathUtil {
    fun normalize(path: String): String =
        path.replace('\\', '/').trim('/').lowercase()

    fun parentOf(relativePath: String): String {
        val n = normalize(relativePath)
        val i = n.lastIndexOf('/')
        return if (i < 0) "" else n.substring(0, i)
    }

    fun nameOf(relativePath: String): String {
        val n = normalize(relativePath)
        val i = n.lastIndexOf('/')
        return if (i < 0) n else n.substring(i + 1)
    }

    fun join(parent: String, name: String): String {
        val p = normalize(parent)
        val n = name.replace('\\', '/').trim('/')
        return if (p.isEmpty()) n.lowercase() else "$p/${n.lowercase()}"
    }
}

/**
 * Classifies local FS vs metadata store (Phase L).
 * Rename requires a uniquely matching size among unpaired entries.
 */
class LocalChangeClassifier {
    fun classify(fs: List<FsEntry>, store: List<SyncItemMeta>): List<LocalChange> {
        val fsByPath = fs.associateBy { PathUtil.normalize(it.relativePath) }
        // Unbound LocalOnly inventory rows are not last-sync binds — still ApplyLocal Adds.
        val storeByPath = store
            .filter { SyncMetaRemoteIdUniqueness.isBound(it.remoteId) }
            .associateBy { PathUtil.normalize(it.relativePath) }

        val onlyFs = fsByPath.keys - storeByPath.keys
        val onlyStore = storeByPath.keys - fsByPath.keys
        val both = fsByPath.keys.intersect(storeByPath.keys)

        val unpairedFs = onlyFs.map { fsByPath.getValue(it) }.toMutableList()
        val unpairedStore = onlyStore.map { storeByPath.getValue(it) }.toMutableList()

        val changes = mutableListOf<LocalChange>()
        val usedFs = mutableSetOf<String>()
        val usedStore = mutableSetOf<String>()

        // Size frequency across unpaired for uniqueness
        val sizeCounts = mutableMapOf<Long, Int>()
        for (e in unpairedFs) sizeCounts[e.sizeBytes] = (sizeCounts[e.sizeBytes] ?: 0) + 1
        for (m in unpairedStore) sizeCounts[m.sizeBytes] = (sizeCounts[m.sizeBytes] ?: 0) + 1

        for (missing in unpairedStore.toList()) {
            if (usedStore.contains(PathUtil.normalize(missing.relativePath))) continue
            // Empty folders all size 0 → not unique when more than one
            val matches = unpairedFs.filter {
                !usedFs.contains(PathUtil.normalize(it.relativePath)) &&
                    it.isFolder == missing.isFolder &&
                    it.sizeBytes == missing.sizeBytes
            }
            val unique = matches.size == 1 && (sizeCounts[missing.sizeBytes] ?: 0) == 2
            // unique means exactly one fs and one store share that size (count==2)
            if (unique) {
                val neu = matches.first()
                val newPath = PathUtil.normalize(neu.relativePath)
                val oldPath = PathUtil.normalize(missing.relativePath)
                usedFs.add(newPath)
                usedStore.add(oldPath)
                // Folder rename must carry bound descendants. Size uniqueness otherwise
                // classifies nested evidence as Removed+Added; AutoPush empty walk then
                // DeleteEntity those Cloud kids while local meta keeps the old RemoteIds.
                if (missing.isFolder)
                    markDescendantsUsed(unpairedStore, unpairedFs, usedStore, usedFs, oldPath, newPath)
                changes.add(
                    LocalChange.Renamed(
                        meta = missing,
                        newRelativePath = newPath,
                        newParentRemoteId = missing.parentRemoteId,
                        newName = PathUtil.nameOf(neu.relativePath)
                    )
                )
            }
        }

        // MSC3 live PLRU: AgentTeam queue moves keep the same leaf name. Size uniqueness
        // fails when many task folders share index.html-sized trees, so pair by role+leaf.
        pairQueueTaskFolderMoves(unpairedStore, unpairedFs, usedStore, usedFs, changes)

        for (path in onlyFs) {
            if (usedFs.contains(path)) continue
            changes.add(LocalChange.Added(fsByPath.getValue(path)))
        }
        for (path in onlyStore) {
            if (usedStore.contains(path)) continue
            changes.add(LocalChange.Removed(storeByPath.getValue(path)))
        }
        for (path in both) {
            val f = fsByPath.getValue(path)
            val s = storeByPath.getValue(path)
            if (f.isFolder != s.isFolder) continue
            val sizeChanged = f.sizeBytes != s.sizeBytes
            val hashChanged = !f.isFolder &&
                ContentHashUtil.isLocalContentChanged(s.contentHash, f.contentHash)
            if (sizeChanged || hashChanged) {
                changes.add(LocalChange.Updated(s, f.sizeBytes))
            }
        }
        return changes
    }

    private fun pairQueueTaskFolderMoves(
        unpairedStore: List<SyncItemMeta>,
        unpairedFs: List<FsEntry>,
        usedStore: MutableSet<String>,
        usedFs: MutableSet<String>,
        changes: MutableList<LocalChange>
    ) {
        for (missing in unpairedStore) {
            if (!missing.isFolder) continue
            val oldPath = PathUtil.normalize(missing.relativePath)
            if (oldPath in usedStore) continue
            val parsed = AgentsRoleQueuePaths.tryParseQueueTaskFolder(oldPath) ?: continue

            val storePeers = unpairedStore.count { row ->
                row.isFolder &&
                    PathUtil.normalize(row.relativePath) !in usedStore &&
                    AgentsRoleQueuePaths.tryParseQueueTaskFolder(row.relativePath)?.let {
                        it.scopeKey == parsed.scopeKey && it.leaf == parsed.leaf
                    } == true
            }
            if (storePeers != 1) continue

            val fsMatches = unpairedFs.filter { entry ->
                entry.isFolder &&
                    PathUtil.normalize(entry.relativePath) !in usedFs &&
                    AgentsRoleQueuePaths.sameQueueTaskLeaf(oldPath, entry.relativePath)
            }
            if (fsMatches.size != 1) continue

            val neu = fsMatches.first()
            val newPath = PathUtil.normalize(neu.relativePath)
            usedStore.add(oldPath)
            usedFs.add(newPath)
            markDescendantsUsed(unpairedStore, unpairedFs, usedStore, usedFs, oldPath, newPath)
            changes.add(
                LocalChange.Renamed(
                    meta = missing,
                    newRelativePath = newPath,
                    newParentRemoteId = missing.parentRemoteId,
                    newName = PathUtil.nameOf(newPath)
                )
            )
        }
    }

    private fun markDescendantsUsed(
        unpairedStore: List<SyncItemMeta>,
        unpairedFs: List<FsEntry>,
        usedStore: MutableSet<String>,
        usedFs: MutableSet<String>,
        oldPrefix: String,
        newPrefix: String
    ) {
        val storeSuffixes = mutableSetOf<String>()
        for (row in unpairedStore) {
            val path = PathUtil.normalize(row.relativePath)
            if (!path.startsWith("$oldPrefix/")) continue
            usedStore.add(path)
            storeSuffixes.add(path.substring(oldPrefix.length))
        }
        // Only descendants that already had meta move with the folder. New nested
        // files (evidence written after the task folder bound) must stay Added.
        for (entry in unpairedFs) {
            val path = PathUtil.normalize(entry.relativePath)
            if (!path.startsWith("$newPrefix/")) continue
            if (path.substring(newPrefix.length) in storeSuffixes)
                usedFs.add(path)
        }
    }
}

/**
 * Classifies remote tree vs metadata store (Phase R).
 * [remoteById] is the full remote snapshot under all mapped roots (id → entry + absolute relative path within its mapping).
 * [dirtyLocalPaths] paths already changed this cycle — skip remote overwrite/delete for those.
 */
class RemoteChangeClassifier {
    data class RemoteLocated(
        val entry: RemoteEntry,
        val mappingId: String,
        val relativePath: String
    )

    fun classify(
        store: List<SyncItemMeta>,
        remoteLocated: List<RemoteLocated>,
        allStoreRemoteIds: Set<String>,
        dirtyLocalPaths: Set<String>
    ): List<RemoteChange> {
        val remoteById = remoteLocated.associateBy { it.entry.id }
        val storeById = store.associateBy { it.remoteId }
        val changes = mutableListOf<RemoteChange>()

        for (meta in store) {
            if (!SyncMetaRemoteIdUniqueness.isBound(meta.remoteId)) continue
            val dirty = dirtyLocalPaths.contains(PathUtil.normalize(meta.relativePath))
            val remote = remoteById[meta.remoteId]
            if (remote == null) {
                // Not in any mapped remote tree
                if (!dirty) changes.add(RemoteChange.Removed(meta))
                continue
            }
            if (remote.mappingId != meta.mappingId ||
                PathUtil.normalize(remote.relativePath) != PathUtil.normalize(meta.relativePath)
            ) {
                if (!dirty) {
                    changes.add(
                        RemoteChange.Renamed(
                            meta = meta,
                            remote = remote.entry,
                            newRelativePath = PathUtil.normalize(remote.relativePath)
                        )
                    )
                }
                continue
            }
            val remoteSize = remote.entry.sizeBytes
            val updateNewer = remote.entry.updateTime != null &&
                meta.remoteUpdateTime != null &&
                remote.entry.updateTime!! > meta.remoteUpdateTime
            val sizeDiffers = remoteSize != null && remoteSize != meta.sizeBytes
            if (!dirty && !meta.isFolder && (sizeDiffers || updateNewer) &&
                // local not dirty means FS size still equals store
                true
            ) {
                // Engine verifies FS size == store before download
                changes.add(RemoteChange.Updated(meta, remote.entry))
            }
        }

        for (located in remoteLocated) {
            if (located.entry.id in allStoreRemoteIds) continue
            // Only add into the mapping where it was found
            changes.add(RemoteChange.Added(located.entry, PathUtil.normalize(located.relativePath)))
        }

        return changes
    }
}
