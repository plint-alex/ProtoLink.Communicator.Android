package ru.protolink.communicator.util

import ru.protolink.communicator.data.CloudCodes

/**
 * Win-parity multi-CloudRoot pick (Windows Navigation.CloudRootSelection).
 *
 * Live FAIL ANDROID_SOFTREADY_EMPTY_LISTING / CLOUD_LISTING_DIVERGE_FOLDER_SET: under-user
 * GetEntities buries healthy CloudRoot (kids present) while empty self-parented ghosts
 * (MainParentId=Id) mint via create-on-incomplete-page or wizard-newest and stick as My Cloud.
 * Callers must page under-user + merge kind-parent roots, then pick here — never firstOrNull
 * on a single page and never crown newest empty twin.
 */
object CloudRootSelection {
    data class Candidate(
        val id: String,
        val creationTime: String? = null,
        /** Api MainParentId — user-owned My Cloud has MainParentId=user; ghosts often self. */
        val mainParentId: String? = null
    )

    /**
     * True when [mainParentId] names a real parent other than the root itself
     * (canonical My Cloud under the user — not a self-parented Drive/ghost twin).
     */
    fun isNonSelfParentedCloudRoot(rootId: String, mainParentId: String?): Boolean {
        val mp = mainParentId?.trim().orEmpty()
        if (mp.isEmpty()) return false
        return !mp.equals(rootId.trim(), ignoreCase = true)
    }

    /**
     * Prefer a CloudRoot that is not a sync-mapping target; then earliest creationTime; then id.
     * When [preferredId] is among the preferred pool, keep it (LastOpen / prior My Cloud —
     * required when mappings are empty so earliest CreationTime does not crown a bloated Drive).
     */
    fun pickCanonical(
        roots: List<Candidate>,
        mappedCloudFolderIds: Set<String> = emptySet(),
        preferredId: String? = null
    ): String? {
        val pool = preferredPool(roots, mappedCloudFolderIds) ?: return null
        val pref = preferredId?.trim().orEmpty()
        if (pref.isNotEmpty() && pool.any { it.id.equals(pref, ignoreCase = true) }) {
            return pool.first { it.id.equals(pref, ignoreCase = true) }.id
        }
        return pool
            .sortedWith(earliestCreationThenId)
            .first()
            .id
    }

    /** Ready/Soft Ready heal treats this many folder kids as sparse (AT-FPI1-5 twin). */
    const val SPARSE_CLOUD_ROOT_CHILD_MAX = 3

    /**
     * Same pool as [pickCanonical], but prefer the root with the most CloudFolder/CloudRoot
     * children so an empty/sparse first-page twin / keep-data LastOpen cannot become My Cloud
     * while Api kids live under another CloudRoot.
     *
     * Preferred (LastOpen) is kept only when nothing else is strictly richer by folder-child
     * count — empty **or sparse** preferred loses to a richer pool member
     * (ANDROID_SOFTREADY_EMPTY_LISTING / AT-FPI1-5 qfr1childtest sparse twin).
     * Incomplete probes (sibling omitted from the count map) must **not** treat missing as 0
     * and keep a sparse LastOpen — that re-FAIL class left Soft Ready on the twin after tip
     * 1.2.16. When counts are unavailable/incomplete/all-zero, prefer non-self-parented
     * (MainParentId≠Id) over self-parented ghosts so sticky empty LastOpen cannot crown
     * 5c33/ba92/3e5a over 8aec.
     */
    fun pickCanonicalPreferringRichness(
        roots: List<Candidate>,
        mappedCloudFolderIds: Set<String> = emptySet(),
        preferredId: String? = null,
        folderChildCountByRemoteId: Map<String, Int> = emptyMap()
    ): String? {
        val pool = preferredPool(roots, mappedCloudFolderIds) ?: return null
        val pref = preferredId?.trim().orEmpty()
        val prefInPool = pref.isNotEmpty() && pool.any { it.id.equals(pref, ignoreCase = true) }
        val hasCounts = folderChildCountByRemoteId.isNotEmpty()
        val countsComplete = hasCounts &&
            pool.all { folderChildCountByRemoteId.containsKey(it.id.lowercase()) }
        if (prefInPool) {
            if (!countsComplete) {
                // No counts, or probe omitted a sibling (omit≠0): sparse LastOpen must not stick.
                val prefCount = folderChildCountByRemoteId[pref.lowercase()] ?: 0
                val dropSparsePreferred =
                    !hasCounts || prefCount <= SPARSE_CLOUD_ROOT_CHILD_MAX
                return preferNonSelfThenEarliest(
                    pool,
                    preferredId = if (dropSparsePreferred) null else pref
                ).id
            }
            val prefCount = folderChildCountByRemoteId[pref.lowercase()] ?: 0
            val maxOther = pool
                .filterNot { it.id.equals(pref, ignoreCase = true) }
                .maxOfOrNull { folderChildCountByRemoteId[it.id.lowercase()] ?: 0 }
                ?: 0
            if (maxOther > prefCount) {
                // Empty or sparse preferred + richer sibling → fall through to richness sort.
            } else if (prefCount > 0 || maxOther < prefCount) {
                // Preferred tied-or-richer with real kids — keep LastOpen.
                return pool.first { it.id.equals(pref, ignoreCase = true) }.id
            } else {
                // All measured zero / tie — do not keep empty self-parented LastOpen ghost.
                return preferNonSelfThenEarliest(pool, preferredId = pref).id
            }
        }
        if (!countsComplete) {
            return preferNonSelfThenEarliest(pool, preferredId = null).id
        }
        return pool
            .sortedWith(
                compareByDescending<Candidate> {
                    folderChildCountByRemoteId[it.id.lowercase()] ?: 0
                }
                    .thenByDescending { isNonSelfParentedCloudRoot(it.id, it.mainParentId) }
                    .thenBy { creationSortKey(it.creationTime) }
                    .thenBy { it.id.lowercase() }
            )
            .first()
            .id
    }

    /** Preferred My Cloud id: LastOpen when it is a known CloudRoot, else current in-memory. */
    fun resolvePreferredCloudRootId(
        knownCloudRootIds: Set<String>,
        lastOpenCloudEntityId: String?,
        currentMyCloudRootId: String?
    ): String? {
        if (knownCloudRootIds.isEmpty()) return null
        val known = knownCloudRootIds.map { it.lowercase() }.toHashSet()
        val last = lastOpenCloudEntityId?.trim().orEmpty()
        if (last.isNotEmpty() && known.contains(last.lowercase())) return last
        val cur = currentMyCloudRootId?.trim().orEmpty()
        if (cur.isNotEmpty() && known.contains(cur.lowercase())) return cur
        return null
    }

    /**
     * Parent CloudRoot for E6 create-then-map. Does **not** use LastOpen / newest.
     * When any candidate is non-self-parented, restrict to that pool (Win tip 1.1.25 AT-MAP-2);
     * then richness, then earliest. Newest-empty ghosts must never overwrite My Cloud.
     */
    fun pickWizardCreateParentRoot(
        roots: List<Candidate>,
        mappedCloudFolderIds: Set<String> = emptySet(),
        folderChildCountByRemoteId: Map<String, Int> = emptyMap(),
        retainedCanonicalId: String? = null
    ): String? {
        val cleaned = preferredPool(roots, mappedCloudFolderIds) ?: return null
        var pool = cleaned
        val owned = pool.filter { isNonSelfParentedCloudRoot(it.id, it.mainParentId) }
        if (owned.isNotEmpty()) {
            pool = owned
            return pool
                .sortedWith(
                    compareByDescending<Candidate> {
                        folderChildCountByRemoteId[it.id.lowercase()] ?: 0
                    }
                        .thenBy { creationSortKey(it.creationTime) }
                        .thenBy { it.id.lowercase() }
                )
                .first()
                .id
        }
        // Legacy: no MainParentId on candidates — earliest + optional retained heal.
        val earliest = pool.sortedWith(earliestCreationThenId).first().id
        val retained = retainedCanonicalId?.trim().orEmpty()
        if (retained.isEmpty() ||
            retained.equals(earliest, ignoreCase = true) ||
            pool.none { it.id.equals(retained, ignoreCase = true) }
        ) {
            return earliest
        }
        if (!folderChildCountByRemoteId.containsKey(earliest.lowercase())) return earliest
        val earliestCount = folderChildCountByRemoteId[earliest.lowercase()] ?: 0
        if (earliestCount == 0) return earliest
        val retainedCount = folderChildCountByRemoteId[retained.lowercase()]
        if (retainedCount != null && retainedCount > earliestCount) return retained
        return earliest
    }

    fun isCloudRootCode(code: String?): Boolean =
        code.equals(CloudCodes.CLOUD_ROOT, ignoreCase = true)

    fun isKnownCloudRoot(cloudFolderId: String, knownCloudRootIds: Set<String>?): Boolean {
        if (cloudFolderId.isBlank() || knownCloudRootIds.isNullOrEmpty()) return false
        val key = cloudFolderId.lowercase()
        return knownCloudRootIds.any { it.equals(key, ignoreCase = true) }
    }

    fun shouldRefuseMapping(
        cloudEntityCode: String?,
        cloudFolderId: String,
        knownCloudRootIds: Set<String>? = null
    ): Boolean = isCloudRootCode(cloudEntityCode) || isKnownCloudRoot(cloudFolderId, knownCloudRootIds)

    fun shouldSkipLastOpenCloudRoot(
        entityCode: String?,
        entityId: String,
        canonicalCloudRootId: String?,
        cloudRootCountUnderUser: Int
    ): Boolean {
        if (cloudRootCountUnderUser <= 1) return false
        if (!isCloudRootCode(entityCode)) return false
        val canonical = canonicalCloudRootId?.trim().orEmpty()
        if (canonical.isEmpty()) return false
        return !entityId.equals(canonical, ignoreCase = true)
    }

    fun shouldFallbackToHubAfterListingFailure(
        listedFolderId: String,
        knownCloudRootIds: Set<String>?
    ): Boolean = isKnownCloudRoot(listedFolderId, knownCloudRootIds)

    /**
     * After Ready paint on a known CloudRoot while duplicates exist, re-resolve may move
     * My Cloud off an empty **or sparse** twin (CLOUD_LISTING_DIVERGE_FOLDER_SET / AT-FPI1-5).
     * [listedItemCount] is retained for callers/logs; heal is driven by richer ≠ listed.
     */
    fun shouldHealEmptyCloudRootListing(
        listedFolderId: String,
        listedItemCount: Int,
        knownCloudRootIds: Set<String>,
        richerCanonicalId: String?
    ): Boolean {
        if (listedItemCount < 0) return false
        if (knownCloudRootIds.size <= 1) return false
        if (!isKnownCloudRoot(listedFolderId, knownCloudRootIds)) return false
        val richer = richerCanonicalId?.trim().orEmpty()
        if (richer.isEmpty()) return false
        return !richer.equals(listedFolderId, ignoreCase = true)
    }

    private fun preferNonSelfThenEarliest(
        pool: List<Candidate>,
        preferredId: String?
    ): Candidate {
        val owned = pool.filter { isNonSelfParentedCloudRoot(it.id, it.mainParentId) }
        val use = if (owned.isNotEmpty()) owned else pool
        val pref = preferredId?.trim().orEmpty()
        if (pref.isNotEmpty() &&
            use.any { it.id.equals(pref, ignoreCase = true) } &&
            (owned.isEmpty() || isNonSelfParentedCloudRoot(
                pref,
                use.first { it.id.equals(pref, ignoreCase = true) }.mainParentId
            ))
        ) {
            return use.first { it.id.equals(pref, ignoreCase = true) }
        }
        return use.sortedWith(earliestCreationThenId).first()
    }

    private fun preferredPool(
        roots: List<Candidate>,
        mappedCloudFolderIds: Set<String>
    ): List<Candidate>? {
        val cleaned = roots.mapNotNull { c ->
            val id = c.id.trim()
            if (id.isEmpty()) null else c.copy(id = id)
        }
        if (cleaned.isEmpty()) return null
        val mapped = mappedCloudFolderIds.map { it.lowercase() }.toHashSet()
        val nonMapped = cleaned.filter { it.id.lowercase() !in mapped }
        return if (nonMapped.isNotEmpty()) nonMapped else cleaned
    }

    private val earliestCreationThenId: Comparator<Candidate> =
        compareBy<Candidate> { creationSortKey(it.creationTime) }
            .thenBy { it.id.lowercase() }

    /** Empty / blank sorts last so unknown times do not crown junk over dated roots. */
    private fun creationSortKey(creationTime: String?): String {
        val t = creationTime?.trim().orEmpty()
        return if (t.isEmpty()) "\uFFFF" else t
    }
}
