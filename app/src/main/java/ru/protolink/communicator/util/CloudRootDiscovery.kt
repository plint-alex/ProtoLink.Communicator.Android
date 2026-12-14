package ru.protolink.communicator.util

/**
 * Extra CloudRoot discovery when kind-parent AND(root,folder,me) + under-user Code=CloudRoot
 * miss the healthy My Cloud (live AT-FPI1-5: only self-parented ghosts a57f/b53b/5c33;
 * healthy 8aec… parents User_Test_1 / Protolink.ru but has no kind-parent edge and is absent
 * from under-user child pages despite MainParentId=user).
 *
 * Anchors: local mapping folder ids (IdsToFindParents / MainParent chain), else a short
 * owned-folder sample (AND folder-kind + me) climbed via MainParentId.
 */
object CloudRootDiscovery {
    /** API budget for owned-folder sample + climb seeds. */
    const val OWNED_FOLDER_ANCHOR_MAX = 30

    /** Mapping cloud-folder ids to probe for ancestor CloudRoot. */
    fun mappingAnchorIds(mappingCloudFolderIds: Iterable<String>): List<String> =
        mappingCloudFolderIds
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }

    /**
     * Climb owned-folder anchors when kind/under-user (and optional map absorb) still have
     * no non-self-parented CloudRoot — self-parented ghosts only cannot host account maps.
     */
    fun shouldClimbOwnedFolderAnchors(roots: List<CloudRootSelection.Candidate>): Boolean {
        if (roots.isEmpty()) return true
        return roots.none { CloudRootSelection.isNonSelfParentedCloudRoot(it.id, it.mainParentId) }
    }

    /**
     * Seeds for MainParent climb: entity ids plus their MainParentId when present
     * (one hop toward CloudRoot without an extra GetEntities).
     */
    fun climbSeedIds(
        entityIds: Iterable<String>,
        mainParentIdByEntityId: Map<String, String?> = emptyMap()
    ): List<String> {
        val out = LinkedHashSet<String>()
        for (raw in entityIds) {
            val id = raw.trim()
            if (id.isEmpty()) continue
            out.add(id)
            val mp = mainParentIdByEntityId[id]?.trim().orEmpty()
                .ifEmpty { mainParentIdByEntityId[id.lowercase()]?.trim().orEmpty() }
            if (mp.isNotEmpty()) out.add(mp)
        }
        return out.take(OWNED_FOLDER_ANCHOR_MAX)
    }
}
