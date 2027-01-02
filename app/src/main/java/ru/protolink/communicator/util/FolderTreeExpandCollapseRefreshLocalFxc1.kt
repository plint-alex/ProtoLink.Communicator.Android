package ru.protolink.communicator.util

/**
 * FXC1: Folders-tree expand/collapse only show or hide already-known children.
 * Refresh paints the current folder from the local DB only.
 */
object FolderTreeExpandCollapseRefreshLocalFxc1 {
    const val ExpandLoadsChildren = false
    const val ExpandRereadsLocalDb = false
    const val ExpandStartsSync = false
    const val RefreshStartsLiveFill = false
    const val RefreshScansDisk = false
    const val RefreshStartsSync = false
    const val ListingPersistKeepsProvisionalLocalOnly = true
    const val NameOpenKeepsExistingNav = true

    data class StoredListingRow(
        val id: String,
        val name: String,
        val isFolder: Boolean,
        val presence: String? = null,
        val isLocalProvisional: Boolean = false,
        val relativePath: String? = null,
        val updateTimeUtcMillis: Long = 0L,
        val mimeType: String? = null
    )

    /**
     * AT-FXC1-2: Refresh listing is listing-cache ∪ bound meta ∪ stored LocalOnly.
     * Leaf-name match keeps the listing-cache / bound row; unmatched LocalOnly stays.
     */
    fun unionStoredListing(
        listingCache: Iterable<StoredListingRow>?,
        boundMeta: Iterable<StoredListingRow>?,
        storedLocalOnly: Iterable<StoredListingRow>?
    ): List<StoredListingRow> {
        val result = ArrayList<StoredListingRow>()
        val seenIds = HashSet<String>()
        val seenLeaves = HashSet<String>()

        fun add(row: StoredListingRow, localOnly: Boolean) {
            if (row.id.isBlank() && !localOnly) return
            val idKey = row.id.replace("-", "").lowercase()
            if (row.id.isNotBlank() && !seenIds.add(idKey)) return
            val leaf = row.name.trim()
            val leafKey = leaf.lowercase()
            if (leaf.isNotBlank() && leafKey in seenLeaves && localOnly) return
            if (leaf.isNotBlank()) seenLeaves.add(leafKey)
            result.add(row)
        }

        for (row in listingCache ?: emptyList()) {
            add(row, row.isLocalProvisional || CloudInteractiveListing.isProvisionalLocalId(row.id))
        }
        for (row in boundMeta ?: emptyList()) {
            add(row, localOnly = false)
        }
        for (row in storedLocalOnly ?: emptyList()) {
            add(row, localOnly = true)
        }

        return result.sortedWith(
            compareByDescending<StoredListingRow> { it.isFolder }
                .thenByDescending { it.updateTimeUtcMillis }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        )
    }

    fun shouldPersistListingItem(isVirtualEntry: Boolean, isLocalBrowseId: Boolean): Boolean =
        !isVirtualEntry && !isLocalBrowseId

    fun storedLocalOnlyId(relativePath: String?, fallbackId: String): String {
        if (!relativePath.isNullOrBlank()) {
            return CloudInteractiveListing.provisionalLocalId(relativePath)
        }
        return fallbackId
    }

    fun parentRelativePath(relativePath: String): String {
        val n = relativePath.replace('\\', '/').trim('/')
        val i = n.lastIndexOf('/')
        return if (i < 0) "" else n.substring(0, i)
    }

    fun isDirectChildRelativePath(childRelativePath: String, parentRelativePath: String): Boolean {
        val child = childRelativePath.replace('\\', '/').trim('/')
        if (child.isEmpty()) return false
        return parentRelativePath(child).equals(
            parentRelativePath.replace('\\', '/').trim('/'),
            ignoreCase = true
        )
    }

    fun isUnboundLocalOnly(remoteId: String): Boolean =
        remoteId.isBlank() || CloudInteractiveListing.isProvisionalLocalId(remoteId)

    /** Path-match stored meta only when the current folder path is known. */
    fun canMatchStoredChildrenByParentPath(
        isMappingRoot: Boolean,
        parentRelativePath: String
    ): Boolean = isMappingRoot || parentRelativePath.isNotBlank()
}
