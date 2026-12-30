package ru.protolink.communicator.sync.engine

/**
 * SFC1 — ordinary Sync under a map settles local descendants to Both (or honest unfinished).
 * Bounded multi-pass so missing-parent / listing-fail Skips can unlock after parents land;
 * stagnant RemainingUnset stays LocalOnly for UAM1/CMS1 honesty (not fake Synced).
 */
object SyncFolderCompleteSettle {
    /** Max ApplyLocal passes per mapping per Sync/Push (depth unlock + one listing retry). */
    const val MaxLocalSettlePasses = 8

    data class PassResult(
        val applied: Int,
        val remainingUnsetLocal: Int,
        val retriableSkips: Int
    )

    /**
     * Paths that already carry a Cloud RemoteId. Unbound LocalOnly inventory rows
     * must not count as settled leftover binds.
     */
    fun boundMetaRelativePaths(meta: Iterable<ru.protolink.communicator.sync.model.SyncItemMeta>): List<String> =
        meta.filter { SyncMetaRemoteIdUniqueness.isBound(it.remoteId) }.map { it.relativePath }

    /** Count snap paths that still lack sync-meta after a pass (lasting LocalOnly candidates). */
    fun countUnsetLocalPaths(
        localRelativePaths: Iterable<String>,
        metaRelativePaths: Iterable<String>
    ): Int {
        val meta = HashSet<String>()
        for (m in metaRelativePaths) {
            val n = PathUtil.normalize(m)
            if (n.isNotEmpty()) meta.add(n)
        }
        var unset = 0
        for (p in localRelativePaths) {
            val n = PathUtil.normalize(p)
            if (n.isEmpty()) continue
            if (n !in meta) unset++
        }
        return unset
    }

    /**
     * After a settle pass, run another when work applied (children may unlock) or once when
     * retriable Skips remain (missing parent / sibling listing fail). WouldCollapse-only
     * residue does not loop — honest LocalOnly / UAM1.
     */
    fun shouldRunAnotherPass(nextPassIndex: Int, last: PassResult): Boolean {
        if (last.remainingUnsetLocal <= 0) return false
        if (nextPassIndex >= MaxLocalSettlePasses) return false
        if (last.applied > 0) return true
        if (last.retriableSkips > 0 && nextPassIndex == 1) return true
        return false
    }
}
