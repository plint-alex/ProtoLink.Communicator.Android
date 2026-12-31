package ru.protolink.communicator.util

/**
 * LDS1 / LFB1: resolve Folders-tree kids from listing-cache, sync metadata, and mapped SAF
 * so expand/nav does not wait on GetEntities when the local store already knows kids.
 * FNU1 unknown stays until at least one store source is present.
 */
object FolderTreeLocalStore {
    data class StoreKid(val id: String, val name: String, val isFolder: Boolean)

    data class ResolveResult(
        val known: Boolean,
        val folderKids: List<CloudFolderTree.Node>
    )

    /**
     * True when listing-cache, metadata, or known SAF folder kids can paint folder children
     * (including known-empty). False = store unknown — caller may GetEntities.
     * SAF directory alone with zero folder kids is not proof a cloud folder is empty.
     */
    fun tryResolveFolderKids(
        listingCachePresent: Boolean,
        listingKids: List<StoreKid>?,
        metaKnown: Boolean,
        metaKids: List<StoreKid>?,
        diskFolderKids: List<StoreKid>?
    ): ResolveResult {
        val diskHasFolders = !diskFolderKids.isNullOrEmpty()
        if (!listingCachePresent && !metaKnown && !diskHasFolders) {
            return ResolveResult(known = false, folderKids = emptyList())
        }

        val byId = LinkedHashMap<String, String>()
        addFolderKids(byId, listingKids)
        addFolderKids(byId, metaKids)
        addFolderKids(byId, diskFolderKids)

        val folderKids = byId.entries
            .map { CloudFolderTree.Node(it.key, it.value) }
            .sortedWith(
                compareBy<CloudFolderTree.Node, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
                    .thenBy { it.id }
            )
        return ResolveResult(known = true, folderKids = folderKids)
    }

    fun folderKidsFromListing(rows: Iterable<Triple<String, String, Boolean>>?): List<StoreKid> {
        if (rows == null) return emptyList()
        return rows
            .filter { it.third && it.first.isNotBlank() }
            .map { row ->
                StoreKid(
                    id = row.first,
                    name = row.second.trim().ifBlank { row.first.take(8) },
                    isFolder = true
                )
            }
    }

    fun idsMatch(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return a.replace("-", "").equals(b.replace("-", ""), ignoreCase = true)
    }

    private fun addFolderKids(byId: LinkedHashMap<String, String>, kids: List<StoreKid>?) {
        if (kids == null) return
        for (kid in kids) {
            if (!kid.isFolder || kid.id.isBlank()) continue
            if (CloudFolderTree.isStartupLoadingPlaceholder(kid.id)) continue
            if (byId.keys.any { idsMatch(it, kid.id) }) continue
            byId[kid.id] = kid.name.trim().ifBlank { kid.id.take(8) }
        }
    }
}
