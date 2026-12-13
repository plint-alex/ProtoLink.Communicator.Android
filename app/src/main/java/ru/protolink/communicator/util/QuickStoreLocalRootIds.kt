package ru.protolink.communicator.util

/**
 * QSL1 / QSN1: synthetic Quick store ids for unmapped Notes SAF roots (no SyncMappings).
 * Distinct from CML1 provisionalLocalId under maps.
 */
object QuickStoreLocalRootIds {
    private const val ROOT_PREFIX = "qsl1-root:"
    private const val CHILD_PREFIX = "qsl1-child:"

    fun rootId(treeUri: String): String =
        ROOT_PREFIX + treeUri.trim().lowercase()

    fun childId(treeUri: String, documentId: String): String =
        CHILD_PREFIX + treeUri.trim().lowercase() + "|" + documentId

    fun isLocalBrowseId(id: String?): Boolean {
        if (id.isNullOrBlank()) return false
        return id.startsWith(ROOT_PREFIX, ignoreCase = true) ||
            id.startsWith(CHILD_PREFIX, ignoreCase = true)
    }

    fun isLocalRootId(id: String?): Boolean {
        if (id.isNullOrBlank()) return false
        return id.startsWith(ROOT_PREFIX, ignoreCase = true)
    }

    /** QSL1 browse ids are not Api entities — skip GetEntities listing/hydrate. */
    fun shouldSkipApiListing(id: String?): Boolean = isLocalBrowseId(id)

    /**
     * Notes roots that are not covered by any SyncMappings localPath (Add ≠ Map).
     * QSN1 ASAP seed material — settings + mappings only; no status/Api.
     */
    fun unmappedRoots(
        notesRoots: Iterable<String?>,
        mappingLocalRoots: Iterable<String?>
    ): List<String> {
        val list = ArrayList<String>()
        val seen = HashSet<String>()
        for (raw in notesRoots) {
            val full = NotesRootSettings.tryNormalize(raw) ?: continue
            val key = LocalUriCoverage.tryNormalize(full) ?: continue
            if (key.isEmpty() || !seen.add(key.lowercase())) continue
            if (LocalUriCoverage.isCoveredByAnyMappingRoot(full, mappingLocalRoots)) continue
            list.add(full)
        }
        return list
    }
}
