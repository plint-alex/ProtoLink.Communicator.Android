package ru.protolink.communicator.util

/**
 * FTD2: Combined look paints one row when local and cloud copies are the same folder.
 * Drops QSL1 / CML1 local twins; never collapses two real Cloud same-name siblings.
 * Combined look stays identity over the coalesced set; Local/Cloud filters stay LCO2.
 */
object CombinedFolderDedupe {
    fun isLocalTwinId(id: String?): Boolean =
        QuickStoreLocalRootIds.isLocalBrowseId(id) ||
            CloudInteractiveListing.isProvisionalLocalId(id.orEmpty())

    /**
     * Drop mapped QSL1 twins, then coalesce local-twin + Cloud same-leaf folder rows.
     * Files and two Cloud ids that share a leaf stay.
     */
    fun <T> coalesceCombinedSiblings(
        rows: List<T>?,
        idOf: (T) -> String,
        nameOf: (T) -> String,
        isFolderOf: (T) -> Boolean,
        shouldDropMappedLocalBrowse: ((String) -> Boolean)? = null,
        coalesceLocalTwinSameLeaf: Boolean = true
    ): List<T> {
        if (rows.isNullOrEmpty()) return rows.orEmpty()

        val kept = ArrayList<T>(rows.size)
        for (row in rows) {
            val id = idOf(row)
            if (shouldDropMappedLocalBrowse?.invoke(id) == true) continue
            kept.add(row)
        }
        if (!coalesceLocalTwinSameLeaf || kept.size <= 1) return kept

        val cloudLeaves = HashSet<String>()
        for (row in kept) {
            if (!isFolderOf(row)) continue
            val id = idOf(row)
            if (id.isBlank() || isLocalTwinId(id)) continue
            val leaf = nameOf(row).trim()
            if (leaf.isNotEmpty()) cloudLeaves.add(leaf.lowercase())
        }
        if (cloudLeaves.isEmpty()) return kept

        val coalesced = ArrayList<T>(kept.size)
        for (row in kept) {
            if (!isFolderOf(row)) {
                coalesced.add(row)
                continue
            }
            val id = idOf(row)
            if (!isLocalTwinId(id)) {
                coalesced.add(row)
                continue
            }
            val leaf = nameOf(row).trim()
            if (leaf.isNotEmpty() && cloudLeaves.contains(leaf.lowercase())) continue
            coalesced.add(row)
        }
        return coalesced
    }

    fun coalesceCombinedFolderKids(
        kids: List<CloudFolderTree.Node>?,
        shouldDropMappedLocalBrowse: ((String) -> Boolean)? = null,
        coalesceLocalTwinSameLeaf: Boolean = true
    ): List<CloudFolderTree.Node> =
        coalesceCombinedSiblings(
            kids,
            idOf = { it.id },
            nameOf = { it.name },
            isFolderOf = { true },
            shouldDropMappedLocalBrowse = shouldDropMappedLocalBrowse,
            coalesceLocalTwinSameLeaf = coalesceLocalTwinSameLeaf
        )
}
