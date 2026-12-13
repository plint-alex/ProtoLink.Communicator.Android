package ru.protolink.communicator.util

/**
 * QFR1: Rename on Quick store / Cloud Folders tree — sanitize + can-rename gates.
 * Durable persist is AddValue(NAME) and/or local SAF move under maps / Notes roots.
 */
object CloudFolderRename {
    private val invalidNameChars = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

    /** Invalid filename chars → `_`; trim; empty when blank. */
    fun sanitizeFolderName(name: String?): String {
        if (name.isNullOrBlank()) return ""
        var s = name.trim()
        for (c in invalidNameChars) {
            s = s.replace(c, '_')
        }
        return s.trim()
    }

    fun namesEqual(a: String?, b: String?): Boolean =
        (a ?: "").trim().equals((b ?: "").trim(), ignoreCase = true)

    /**
     * Writable folder only — not virtual / BrowseHub / My Cloud / known CloudRoot.
     * Write gate matches delete (SWM read-only → false).
     */
    fun canRenameFolder(
        isFolder: Boolean,
        isVirtualEntry: Boolean,
        itemId: String?,
        allowsWrite: Boolean,
        myCloudRootId: String?,
        knownCloudRootIds: Set<String>
    ): Boolean {
        if (!isFolder) return false
        val id = itemId?.trim().orEmpty()
        if (id.isEmpty()) return false
        if (isVirtualEntry || CloudVirtualNodes.isVirtual(id)) return false
        if (QuickStoreLocalRootIds.isBrowseHubId(id)) return false
        val my = myCloudRootId?.trim().orEmpty()
        if (my.isNotEmpty() && id.equals(my, ignoreCase = true)) return false
        if (knownCloudRootIds.any { it.equals(id, ignoreCase = true) }) return false
        return allowsWrite
    }

    /** Parent-relative sibling after rename; null when blank or same leaf. */
    fun siblingRelative(oldRelative: String?, newName: String): String? {
        val name = newName.trim()
        if (name.isEmpty()) return null
        val old = (oldRelative ?: "").trim().trim('/')
        if (old.isEmpty()) {
            // Mapped root itself — relative stays empty; caller renames root URI display separately.
            return null
        }
        val slash = old.lastIndexOf('/')
        val parent = if (slash >= 0) old.substring(0, slash) else ""
        val leaf = if (slash >= 0) old.substring(slash + 1) else old
        if (leaf.equals(name, ignoreCase = true)) return null
        return if (parent.isEmpty()) name else "$parent/$name"
    }
}
