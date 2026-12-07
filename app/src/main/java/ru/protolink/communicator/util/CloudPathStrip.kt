package ru.protolink.communicator.util

/**
 * CBR1: omit canonical My Cloud from the Cloud path-strip display.
 * Internal breadcrumb trail stays intact for Up / navigate-by-index / mapping;
 * returned entries keep [PathStripEntry.absoluteIndex] into the full trail.
 * SWM / SBM / Recent virtual heads are not My Cloud and stay painted.
 * Parity with Windows CloudFolderNavigation.ForPathStrip.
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
            else PathStripEntry(absoluteIndex = i, id = crumb.first, name = crumb.second)
        }
    }

    /** True when the head crumb is canonical My Cloud (by id, or EN/RU label when id unknown). */
    fun isMyCloudPathStripHead(
        head: Pair<String, String>,
        myCloudRootId: String?
    ): Boolean {
        if (!myCloudRootId.isNullOrBlank()) {
            return head.first.equals(myCloudRootId, ignoreCase = true)
        }
        return isCanonicalMyCloudLabel(head.second)
    }

    /** Canonical My Cloud display labels (EN / RU) used when root id is unresolved. */
    fun isCanonicalMyCloudLabel(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        return name.equals("My Cloud", ignoreCase = true) || name == "Моё облако"
    }
}
