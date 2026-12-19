package ru.protolink.communicator.util

/**
 * LCO2 presence projection onto CML1 [CloudInteractiveListing.CloudPresenceKind].
 * Local omits CloudOnly (+ Unknown); Cloud omits LocalOnly (+ Unknown); Combined = full union.
 * Projection only — does not rewrite SyncEngine / Soft Ready state.
 */
object CloudLookFilter {
    fun isVisible(
        presence: CloudInteractiveListing.CloudPresenceKind,
        mode: FolderLookMode
    ): Boolean = when (mode) {
        FolderLookMode.Local -> isLocalPresent(presence)
        FolderLookMode.Cloud -> isCloudPresent(presence)
        FolderLookMode.Combined -> true
    }

    fun isLocalPresent(presence: CloudInteractiveListing.CloudPresenceKind): Boolean =
        presence == CloudInteractiveListing.CloudPresenceKind.LocalOnly ||
            presence == CloudInteractiveListing.CloudPresenceKind.Both

    fun isCloudPresent(presence: CloudInteractiveListing.CloudPresenceKind): Boolean =
        presence == CloudInteractiveListing.CloudPresenceKind.CloudOnly ||
            presence == CloudInteractiveListing.CloudPresenceKind.Both

    /**
     * LCO2/FTD2: contents look must agree with the Folders tree. Listing Unknown
     * falls back to tree presence so Local/Cloud looks do not empty mapped kids.
     */
    fun resolveLookPresence(
        listingPresence: CloudInteractiveListing.CloudPresenceKind,
        treePresence: CloudInteractiveListing.CloudPresenceKind?
    ): CloudInteractiveListing.CloudPresenceKind {
        if (listingPresence != CloudInteractiveListing.CloudPresenceKind.Unknown) {
            return listingPresence
        }
        if (treePresence != null &&
            treePresence != CloudInteractiveListing.CloudPresenceKind.Unknown
        ) {
            return treePresence
        }
        return listingPresence
    }

    fun <T> projectItems(
        items: List<T>,
        mode: FolderLookMode,
        presenceOf: (T) -> CloudInteractiveListing.CloudPresenceKind
    ): List<T> {
        if (mode == FolderLookMode.Combined) return items
        return items.filter { isVisible(presenceOf(it), mode) }
    }
}
