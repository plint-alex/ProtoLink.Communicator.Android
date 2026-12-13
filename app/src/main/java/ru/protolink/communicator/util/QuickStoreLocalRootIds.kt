package ru.protolink.communicator.util

/**
 * QSL1 / QSN1 / QSR1: synthetic Quick store ids for Notes SAF roots (no SyncMappings).
 * Distinct from CML1 provisionalLocalId under maps.
 */
object QuickStoreLocalRootIds {
    private const val ROOT_PREFIX = "qsl1-root:"
    private const val CHILD_PREFIX = "qsl1-child:"

    /** QSR1: synthetic Folders browse hub when My Cloud is unset (unsigned / cold). */
    const val BROWSE_HUB_ID = "qsl1-browse-hub"

    fun isBrowseHubId(id: String?): Boolean =
        !id.isNullOrBlank() && id.equals(BROWSE_HUB_ID, ignoreCase = true)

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

    /** QSL1 browse ids / QSR1 hub are not Api entities — skip GetEntities listing/hydrate. */
    fun shouldSkipApiListing(id: String?): Boolean = isLocalBrowseId(id) || isBrowseHubId(id)

    /**
     * QSR1: every configured Notes root (deduped) — paint as siblings even when LastOpen is one.
     */
    fun configuredRoots(notesRoots: Iterable<String?>): List<String> {
        val list = ArrayList<String>()
        val seen = HashSet<String>()
        for (raw in notesRoots) {
            val full = NotesRootSettings.tryNormalize(raw) ?: continue
            val key = LocalUriCoverage.tryNormalize(full) ?: continue
            if (key.isEmpty() || !seen.add(key.lowercase())) continue
            list.add(full)
        }
        return list
    }

    /**
     * Notes roots that are not covered by any SyncMappings localPath (Add ≠ Map).
     * QSN1 ASAP seed material — settings + mappings only; no status/Api.
     */
    fun unmappedRoots(
        notesRoots: Iterable<String?>,
        mappingLocalRoots: Iterable<String?>
    ): List<String> {
        val list = ArrayList<String>()
        for (full in configuredRoots(notesRoots)) {
            if (LocalUriCoverage.isCoveredByAnyMappingRoot(full, mappingLocalRoots)) continue
            list.add(full)
        }
        return list
    }
}
