package ru.protolink.communicator.util

/**
 * QSL1: synthetic Quick store ids for unmapped Notes SAF roots (no SyncMappings).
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
}
