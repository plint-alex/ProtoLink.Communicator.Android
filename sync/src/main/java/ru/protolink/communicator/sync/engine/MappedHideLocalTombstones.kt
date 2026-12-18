package ru.protolink.communicator.sync.engine

import java.util.concurrent.ConcurrentHashMap

/**
 * Session tombstones after mapped CloudFile hide prune (AT-MHC-2).
 * AutoPush must not AddEntity leftover disk for a path whose remote CloudFile was omitted.
 */
object MappedHideLocalTombstones {
    private val keys = ConcurrentHashMap.newKeySet<String>()

    fun remember(mappingId: String, relativePath: String) {
        keys.add(key(mappingId, relativePath))
    }

    fun isTombstoned(mappingId: String, relativePath: String): Boolean {
        val path = PathUtil.normalize(relativePath)
        if (path.isEmpty()) return false
        if (keys.contains(key(mappingId, path))) return true
        var parent = PathUtil.parentOf(path)
        while (parent.isNotEmpty()) {
            if (keys.contains(key(mappingId, parent))) return true
            parent = PathUtil.parentOf(parent)
        }
        return false
    }

    internal fun clearForTests() {
        keys.clear()
    }

    private fun key(mappingId: String, relativePath: String): String =
        mappingId + "|" + PathUtil.normalize(relativePath)
}
