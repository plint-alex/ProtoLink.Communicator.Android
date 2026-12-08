package ru.protolink.communicator.util

/**
 * CBR1 / CIT1 / CSF1 Cloud chrome display helpers.
 * Path-strip and Entity/info header omit canonical My Cloud; internal trails stay intact.
 * SWM / SBM / Recent virtual heads are not My Cloud and stay painted.
 * CSF1: never lasting folder-{guid} / bare Guid crumb or title text.
 * Parity with Windows CloudFolderNavigation.ForPathStrip / ForEntityHeaderTitle.
 */
object CloudPathStrip {
    data class PathStripEntry(
        val absoluteIndex: Int,
        val id: String,
        val name: String
    )

    fun forPathStrip(
        fullTrail: List<Pair<String, String>>,
        myCloudRootId: String?
    ): List<PathStripEntry> {
        if (fullTrail.isEmpty()) return emptyList()
        val start = if (isMyCloudPathStripHead(fullTrail[0], myCloudRootId)) 1 else 0
        if (start >= fullTrail.size) return emptyList()
        return fullTrail.mapIndexedNotNull { i, crumb ->
            if (i < start) null
            else PathStripEntry(
                absoluteIndex = i,
                id = crumb.first,
                // CSF1: never lasting folder-{guid} / bare Guid crumb text (keep crumb for nav).
                name = CloudInteractiveListing.sanitizeFolderUiName(crumb.first, crumb.second)
            )
        }
    }

    /**
     * CIT1: Entity/info header title — empty when the open entity is canonical My Cloud root.
     * Nested folders/files and SWM/SBM/Recent keep their names. Display omit only.
     * CSF1: never lasting folder-{guid} / bare Guid title — short non-guid placeholder.
     */
    fun forEntityHeaderTitle(
        entityId: String?,
        name: String?,
        myCloudRootId: String?
    ): String {
        if (isCanonicalMyCloudEntity(entityId, name, myCloudRootId)) return ""
        if (name.isNullOrBlank()) return ""
        if (entityId.isNullOrBlank() || CloudVirtualNodes.isVirtual(entityId)) return name
        return CloudInteractiveListing.sanitizeFolderUiName(entityId, name)
    }

    /** True when the head crumb is canonical My Cloud (by id, or EN/RU label when id unknown). */
    fun isMyCloudPathStripHead(
        head: Pair<String, String>,
        myCloudRootId: String?
    ): Boolean = isCanonicalMyCloudEntity(head.first, head.second, myCloudRootId)

    /**
     * Canonical private Cloud root by known id, else EN/RU My Cloud label when id unresolved.
     * Shared by CBR1 path-strip and CIT1 Entity/info title omit.
     */
    fun isCanonicalMyCloudEntity(
        entityId: String?,
        name: String?,
        myCloudRootId: String?
    ): Boolean {
        if (!myCloudRootId.isNullOrBlank()) {
            return !entityId.isNullOrBlank() && entityId.equals(myCloudRootId, ignoreCase = true)
        }
        return isCanonicalMyCloudLabel(name)
    }

    /** Canonical My Cloud display labels (EN / RU) used when root id is unresolved. */
    fun isCanonicalMyCloudLabel(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        return name.equals("My Cloud", ignoreCase = true) || name == "Моё облако"
    }
}
