package ru.protolink.communicator.util

import ru.protolink.communicator.data.CloudCodes
import ru.protolink.communicator.data.CloudEntityClassify

/**
 * Pure helpers for Communicator Cloud/Photos persistent folder tree (AT-PC1 / AT-PC8 / E9b).
 * Parity with Windows CloudFolderTree.
 */
object CloudFolderTree {
    const val DEFAULT_MAX_FOLDERS = 200
    const val DEFAULT_MAX_DEPTH = 12

    /**
     * CTS1: temporary depth-0 row under E9g My Cloud when Soft Ready / disk / mappings
     * have not yet painted real folder kids (explicit Loading chrome — never silent blank).
     * Stable id matches Win [StartupLoadingPlaceholderId].
     */
    const val STARTUP_LOADING_PLACEHOLDER_ID = "00000000-0000-4000-8000-00000000c751"

    fun isStartupLoadingPlaceholder(id: String?): Boolean =
        !id.isNullOrBlank() && id.equals(STARTUP_LOADING_PLACEHOLDER_ID, ignoreCase = true)

    data class Node(val id: String, val name: String)

    data class FlatRow(
        val id: String,
        val name: String,
        val depth: Int,
        val selected: Boolean
    )

    /** Visible tree row with expand state (E9b / AT-CE9…CE11). */
    data class VisibleRow(
        val id: String,
        val name: String,
        val depth: Int,
        val selected: Boolean,
        val isExpanded: Boolean,
        val canExpand: Boolean,
        val isLoading: Boolean
    )

    fun isFolderTreeCode(code: String?): Boolean =
        CloudEntityClassify.isFolder(typeEntityId = null, code = code)

    fun isFolderTreeEntity(typeEntityId: String?, code: String?): Boolean =
        CloudEntityClassify.isFolder(typeEntityId, code)

    /**
     * Tree root from breadcrumb: prefer CloudRoot id when present; else first non-virtual crumb;
     * when [photosLibraryId] is on the trail, prefer that (Photos chrome).
     */
    fun pickTreeRootId(
        crumbs: List<Pair<String, String?>>,
        photosLibraryId: String?,
        isVirtual: (String) -> Boolean
    ): String? {
        if (crumbs.isEmpty()) return null

        val lib = photosLibraryId?.takeIf { it.isNotBlank() }
        if (lib != null) {
            for ((id, _) in crumbs) {
                if (id.equals(lib, ignoreCase = true)) return lib
            }
        }

        for ((id, code) in crumbs) {
            if (isVirtual(id)) continue
            if (code == CloudCodes.CLOUD_ROOT) return id
        }

        for ((id, _) in crumbs) {
            if (!isVirtual(id)) return id
        }
        return null
    }

    /**
     * E9g durable Folders root: when canonical My Cloud is known and the trail is not Photos
     * chrome, keep the tree rooted at My Cloud so open-child / Up / nested LastOpen cannot
     * flip [omitBrowseParentWrapper] false via a drifted [pickTreeRootId] result.
     */
    fun resolveFoldersTreeRootId(
        crumbs: List<Pair<String, String?>>,
        photosLibraryId: String?,
        myCloudRootId: String?,
        isVirtual: (String) -> Boolean
    ): String? {
        val my = myCloudRootId?.takeIf { it.isNotBlank() }
        val lib = photosLibraryId?.takeIf { it.isNotBlank() }
        val onPhotos = lib != null && crumbs.any { it.first.equals(lib, ignoreCase = true) }
        // FTD2: nested/provisional LastOpen or crumbs that omitted My Cloud must still pin
        // the hub so omit-wrapper + zero kids cannot hide Folders tree / look tabs.
        if (my != null && !onPhotos) {
            return my
        }
        return pickTreeRootId(crumbs, photosLibraryId, isVirtual)
    }

    /** Highlight id: file mode uses containing folder; folder uses open entity. */
    fun selectedFolderId(
        isFileOpen: Boolean,
        openEntityId: String?,
        parentFolderId: String?
    ): String? = if (isFileOpen) parentFolderId else openEntityId

    /**
     * FVS1: breadcrumb ids that must be expanded so [selectedFolderId] becomes visible under
     * [projectVisible]. Stops at the selected id (does not expand it). Soft: empty → empty.
     */
    fun ancestorIdsToExpandForReveal(
        breadcrumbTrail: List<String>,
        selectedFolderId: String?
    ): List<String> {
        if (breadcrumbTrail.isEmpty() || selectedFolderId.isNullOrBlank()) return emptyList()
        val result = ArrayList<String>()
        for (id in breadcrumbTrail) {
            if (id.isBlank()) continue
            if (id.equals(selectedFolderId, ignoreCase = true)) break
            result.add(id)
        }
        return result
    }

    /**
     * FVS1: walk the children map upward from [selectedFolderId] to collect parent ids that must
     * be expanded for projectVisible reveal (stop at root / missing parent).
     */
    fun collectAncestorIdsFromChildrenMap(
        childrenByParent: Map<String, List<Node>>,
        selectedFolderId: String?,
        stopAtRootId: String? = null
    ): List<String> {
        if (childrenByParent.isEmpty() || selectedFolderId.isNullOrBlank()) return emptyList()
        val parentOf = LinkedHashMap<String, String>()
        for ((parent, kids) in childrenByParent) {
            for (kid in kids) {
                if (kid.id.isBlank() || kid.id.equals(parent, ignoreCase = true)) continue
                val key = kid.id.lowercase()
                if (!parentOf.containsKey(key)) parentOf[key] = parent
            }
        }
        val result = ArrayList<String>()
        val seen = HashSet<String>()
        var current: String = selectedFolderId
        while (true) {
            val parent = parentOf[current.lowercase()] ?: break
            if (parent.isBlank() || !seen.add(parent.lowercase())) break
            result.add(parent)
            if (!stopAtRootId.isNullOrBlank() && parent.equals(stopAtRootId, ignoreCase = true)) break
            current = parent
        }
        return result
    }

    /**
     * FVS1 offline: union breadcrumb + children-map ancestors into an expand set so a nested
     * selected folder becomes visible (parent expanded + child selected after projectVisible).
     */
    fun expandSetForSelectedReveal(
        breadcrumbTrail: List<String>?,
        childrenByParent: Map<String, List<Node>>?,
        selectedFolderId: String?,
        treeRootId: String? = null
    ): Set<String> {
        val set = LinkedHashSet<String>()
        if (selectedFolderId.isNullOrBlank()) return set
        if (breadcrumbTrail != null) {
            set.addAll(ancestorIdsToExpandForReveal(breadcrumbTrail, selectedFolderId))
        }
        if (childrenByParent != null) {
            set.addAll(
                collectAncestorIdsFromChildrenMap(childrenByParent, selectedFolderId, treeRootId)
            )
        }
        if (!treeRootId.isNullOrBlank()) set.add(treeRootId)
        return set
    }

    /**
     * Full DFS flatten (legacy / tests). Prefer [projectVisible] for E9b UI.
     */
    fun flatten(
        root: Node?,
        childrenByParent: Map<String, List<Node>>,
        selectedId: String?,
        maxDepth: Int = DEFAULT_MAX_DEPTH
    ): List<FlatRow> {
        if (root == null || root.id.isBlank()) return emptyList()
        val out = ArrayList<FlatRow>()
        fun walk(id: String, name: String, depth: Int) {
            if (depth > maxDepth) return
            val selected = selectedId != null && id.equals(selectedId, ignoreCase = true)
            out.add(FlatRow(id, name, depth, selected))
            if (depth >= maxDepth) return
            val kids = childrenByParent[id] ?: return
            for (k in kids) walk(k.id, k.name, depth + 1)
        }
        walk(root.id, root.name, 0)
        return out
    }

    /**
     * Project only expanded paths. FNE1: chevron only when folder-kids are known non-empty;
     * known-empty (dict stamp or loaded) is a leaf. FNU1: completely unknown unloaded is
     * pessimistic (no lasting ▸ / canExpand=false) until kids are known.
     */
    fun projectVisible(
        root: Node?,
        childrenByParent: Map<String, List<Node>>,
        expandedIds: Set<String>,
        loadedParentIds: Set<String>,
        selectedId: String?,
        loadingIds: Set<String> = emptySet(),
        maxDepth: Int = DEFAULT_MAX_DEPTH
    ): List<VisibleRow> {
        if (root == null || root.id.isBlank()) return emptyList()
        val out = ArrayList<VisibleRow>()
        fun walk(id: String, name: String, depth: Int) {
            if (depth > maxDepth) return
            val loaded = loadedParentIds.any { it.equals(id, ignoreCase = true) }
            val kidsEntry = childrenByParent.entries
                .firstOrNull { it.key.equals(id, ignoreCase = true) }
            val kids = kidsEntry?.value
            val kidsKnown = kidsEntry != null
            val hasKids = kids != null && kids.isNotEmpty()
            // FNE1 leaf honesty + FNU1: lasting ▸ only for known ≥1 child folders; unknown → false.
            val canExpand = if (kidsKnown || loaded) hasKids else false
            val isExpanded = canExpand && expandedIds.any { it.equals(id, ignoreCase = true) }
            val isLoading = loadingIds.any { it.equals(id, ignoreCase = true) }
            val selected = selectedId != null && id.equals(selectedId, ignoreCase = true)
            out.add(
                VisibleRow(
                    id = id,
                    name = name,
                    depth = depth,
                    selected = selected,
                    isExpanded = isExpanded,
                    canExpand = canExpand,
                    isLoading = isLoading
                )
            )
            if (!isExpanded || depth >= maxDepth || kids == null) return
            for (k in kids) walk(k.id, k.name, depth + 1)
        }
        walk(root.id, root.name, 0)
        return out
    }

    /**
     * E9g: omit browse-parent wrapper row; project its immediate folder children as sequential
     * depth-0 stacked trees (Notes E11a feel). Empty / unloaded children → no rows (no lone stub).
     */
    fun projectVisibleStackedChildren(
        browseParentId: String?,
        childrenByParent: Map<String, List<Node>>,
        expandedIds: Set<String>,
        loadedParentIds: Set<String>,
        selectedId: String?,
        loadingIds: Set<String> = emptySet(),
        maxDepth: Int = DEFAULT_MAX_DEPTH
    ): List<VisibleRow> {
        if (browseParentId.isNullOrBlank()) return emptyList()
        val stackedRoots = childrenByParent.entries
            .firstOrNull { it.key.equals(browseParentId, ignoreCase = true) }
            ?.value
        if (stackedRoots.isNullOrEmpty()) return emptyList()

        val out = ArrayList<VisibleRow>()
        for (stacked in stackedRoots) {
            // Never paint the browse parent as a stacked root (self-child / API echo).
            if (stacked.id.isBlank() || stacked.id.equals(browseParentId, ignoreCase = true)) continue
            out.addAll(
                projectVisible(
                    root = stacked,
                    childrenByParent = childrenByParent,
                    expandedIds = expandedIds,
                    loadedParentIds = loadedParentIds,
                    selectedId = selectedId,
                    loadingIds = loadingIds,
                    maxDepth = maxDepth
                )
            )
        }
        return out
    }

    /**
     * E9g / CFL1: Folders left panel omits the My Cloud / CloudRoot wrapper when it is the tree root.
     * [treeRootIsCloudRoot] / [knownCloudRootIds] keep omit true when crumb CloudRoot id drifts
     * from in-memory [myCloudRootId] after open-child / Up (AT-CE21 FAIL class).
     * [treeRootName] EN/RU My Cloud label covers cold/early paint before canonical id (CFL1-L).
     */
    fun omitBrowseParentWrapper(
        treeRootId: String?,
        myCloudRootId: String?,
        treeRootIsCloudRoot: Boolean = false,
        knownCloudRootIds: Collection<String> = emptyList(),
        treeRootName: String? = null
    ): Boolean {
        if (treeRootId.isNullOrBlank()) return false
        // QSR1: synthetic Quick store hub (unsigned / no My Cloud yet).
        if (QuickStoreLocalRootIds.isBrowseHubId(treeRootId)) return true
        if (!myCloudRootId.isNullOrBlank() && treeRootId.equals(myCloudRootId, ignoreCase = true)) {
            return true
        }
        if (treeRootIsCloudRoot) return true
        if (knownCloudRootIds.any { it.equals(treeRootId, ignoreCase = true) }) return true
        return isMyCloudDisplayLabel(treeRootName)
    }

    /** EN/RU My Cloud labels when canonical root id is still unresolved (CBR1/CIT1/CFL1). */
    fun isMyCloudDisplayLabel(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        return name.equals("My Cloud", ignoreCase = true) || name == "Моё облако"
    }

    /** Remove [folderId] and all known descendants from the expanded set. */
    fun collapseBranch(
        folderId: String,
        childrenByParent: Map<String, List<Node>>,
        expandedIds: MutableSet<String>
    ) {
        val key = expandedIds.firstOrNull { it.equals(folderId, ignoreCase = true) } ?: return
        expandedIds.remove(key)
        val kids = childrenByParent.entries
            .firstOrNull { it.key.equals(folderId, ignoreCase = true) }
            ?.value
            ?: return
        for (k in kids) collapseBranch(k.id, childrenByParent, expandedIds)
    }

    /**
     * Same-root mid-session refresh must keep prior children/names so ProjectVisible stays
     * populated while Loaded is cleared and Ensure re-fetches (Win KeepChildrenAcrossRefresh).
     * Hard-clearing children first made CTF1 MyNotesFolder flash on folder click.
     */
    fun keepChildrenAcrossRefresh(previousRootId: String?, newRootId: String?): Boolean {
        if (previousRootId.isNullOrBlank() || newRootId.isNullOrBlank()) return false
        return previousRootId.equals(newRootId, ignoreCase = true)
    }

    /**
     * CTD1: empty Api refresh must not wipe last-good folder kids (E9g zero rows → panel gone).
     * Non-empty incoming always wins (CTF1 Api drop of mapping Soft Ready orphans).
     */
    fun preferIncomingFolderKidsOrKeepPrior(
        priorKids: List<Node>?,
        incomingKids: List<Node>?
    ): List<Node> {
        val incoming = incomingKids.orEmpty()
        if (incoming.isNotEmpty()) return incoming
        val prior = priorKids.orEmpty()
        if (prior.any { it.id.isNotBlank() }) return prior
        return incoming
    }

    /**
     * MLC1: global folder cap must not blank a mapped under-map expand while disk may still
     * have kids. Unmapped / non-under-map parents may still early-empty at the cap.
     */
    fun shouldBlankExpandForFolderCap(
        folderCount: Int,
        maxFolders: Int,
        parentUnderMap: Boolean
    ): Boolean = folderCount >= maxFolders && !parentUnderMap

    /**
     * MLC1 Soft Ready honesty: PreferIncoming drops prior provisional LocalOnly kids when
     * Api/Soft Ready incoming is non-empty — reattach provisional ids still missing from
     * incoming (disk union also re-adds them; this covers missing LocalPath soft-fail).
     * FTD1: also skip reattach when incoming already has the same leaf name (or another
     * provisional with that name) — Guid-only keep-prior double-painted LocalOnly+cloud twins.
     */
    fun mergePriorProvisionalLocalOnlyKids(
        priorKids: List<Node>?,
        incomingKids: List<Node>?,
        isProvisionalLocalId: (String) -> Boolean
    ): List<Node> {
        val incoming = incomingKids.orEmpty()
        val prior = priorKids.orEmpty()
        if (prior.isEmpty()) return incoming
        val seenIds = incoming.map { it.id.lowercase() }.toMutableSet()
        val seenNames = incoming.mapNotNull { n ->
            n.name.trim().takeIf { it.isNotEmpty() }?.lowercase()
        }.toMutableSet()
        val extra = prior.filter { n ->
            if (n.id.isBlank() || isStartupLoadingPlaceholder(n.id) || !isProvisionalLocalId(n.id)) {
                return@filter false
            }
            if (!seenIds.add(n.id.lowercase())) return@filter false
            val leaf = n.name.trim()
            // FTD1: same leaf under parent already present (Api/Both/other provisional) → no twin.
            if (leaf.isNotEmpty() && !seenNames.add(leaf.lowercase())) return@filter false
            true
        }
        if (extra.isEmpty()) return incoming
        return incoming + extra.sortedBy { it.name.lowercase() }
    }

    /**
     * E9g Drive-twin / Soft Ready seed: union folder kids into the canonical browse-parent
     * stacked list. Skips empty ids, browse parent, known CloudRoot ids, duplicates, and
     * CTS1 Loading placeholder. Win [MergeStackedFolderRoots].
     */
    fun mergeStackedFolderRoots(
        canonicalKids: List<Node>?,
        twinOrphanKids: Iterable<Node>?,
        browseParentId: String,
        knownCloudRootIds: Collection<String>? = null
    ): List<Node> {
        if (browseParentId.isBlank()) return emptyList()
        val merged = ArrayList<Node>()
        val seen = linkedSetOf<String>()
        fun tryAdd(n: Node) {
            if (n.id.isBlank() || n.id.equals(browseParentId, ignoreCase = true)) return
            if (isStartupLoadingPlaceholder(n.id)) return
            if (knownCloudRootIds?.any { it.equals(n.id, ignoreCase = true) } == true) return
            val key = n.id.lowercase()
            if (!seen.add(key)) return
            merged.add(n)
        }
        canonicalKids?.forEach(::tryAdd)
        twinOrphanKids?.forEach(::tryAdd)
        return merged.sortedWith(
            compareBy({ it.name.lowercase() }, { it.id.lowercase() })
        )
    }

    /**
     * CTS1: folder Nodes for ASAP Folders paint from listing / Soft Ready rows (folders only).
     */
    fun buildFolderNodesFromListingRows(
        rows: Iterable<Triple<String, String, Boolean>>
    ): List<Node> {
        val nodes = ArrayList<Node>()
        val seen = linkedSetOf<String>()
        for ((id, name, isFolder) in rows) {
            if (!isFolder || id.isBlank() || isStartupLoadingPlaceholder(id)) continue
            val key = id.lowercase()
            if (!seen.add(key)) continue
            val label = name.trim().ifBlank { id.replace("-", "").take(8) }
            nodes.add(Node(id, label))
        }
        return nodes.sortedWith(
            compareBy({ it.name.lowercase() }, { it.id.lowercase() })
        )
    }

    /**
     * QSN1: append extra folder roots (e.g. unmapped Notes SAF trees) onto an ASAP / Soft Ready
     * seed without duplicates. Win CloudFolderTree.MergeAdditionalFolderRoots parity.
     */
    fun mergeAdditionalFolderRoots(
        baseKids: List<Node>?,
        additional: Iterable<Pair<String, String>>
    ): List<Node> {
        val merged = ArrayList(baseKids.orEmpty())
        val seen = merged.mapTo(HashSet()) { it.id.lowercase() }
        for ((id, name) in additional) {
            if (id.isBlank() || isStartupLoadingPlaceholder(id)) continue
            val key = id.lowercase()
            if (!seen.add(key)) continue
            val label = name.trim().ifBlank { id.replace("-", "").take(8) }
            merged.add(Node(id, label))
        }
        return merged
    }

    /** True when visible rows are only the CTS1 Loading placeholder (no real folders yet). */
    fun isOnlyStartupLoadingChrome(visibleIds: Iterable<String>?): Boolean {
        if (visibleIds == null) return false
        var any = false
        for (id in visibleIds) {
            any = true
            if (!isStartupLoadingPlaceholder(id)) return false
        }
        return any
    }

    /**
     * CTF1 / CTS1: Soft Ready / disk / mappings may seed the Folders tree only when chrome is
     * empty or Loading-only. Re-seeding after real rows already painted injects mapping Soft
     * Ready orphans that Api Refresh then drops — appear→disappear flicker on click.
     */
    fun shouldSeedFolderTreeAsap(visibleIds: Iterable<String>?): Boolean {
        if (visibleIds == null) return true
        for (id in visibleIds) {
            if (!isStartupLoadingPlaceholder(id)) return false
        }
        return true // empty or Loading-only
    }

    /**
     * Mid-session listing refresh: keep prior expands when the tree root is unchanged.
     * First paint / new root → only the new root (E9b collapse-from-start).
     */
    fun expandSetForRefresh(
        previousRootId: String?,
        newRootId: String,
        previousExpanded: Collection<String>?
    ): Set<String> {
        if (newRootId.isBlank()) return emptySet()
        if (!previousRootId.isNullOrBlank()
            && previousRootId.equals(newRootId, ignoreCase = true)
            && !previousExpanded.isNullOrEmpty()
        ) {
            val kept = previousExpanded.toMutableSet()
            kept.add(newRootId)
            return kept
        }
        return setOf(newRootId)
    }

    /**
     * Union a refresh baseline with expands committed while refresh awaited (lazy Toggle race).
     */
    fun unionExpandSets(
        baseline: Collection<String>?,
        live: Collection<String>?,
        rootId: String
    ): Set<String> {
        val set = linkedSetOf<String>()
        if (baseline != null) set.addAll(baseline)
        if (live != null) set.addAll(live)
        if (rootId.isNotBlank()) set.add(rootId)
        return set
    }

    /**
     * Walk flat tree rows (depth order) back from [selectedId] to the tree root.
     * Empty when the id is not in the rows. Parity with Windows CloudFolderNavigation.
     */
    fun buildAncestorTrail(
        rows: List<Triple<String, String, Int>>,
        selectedId: String
    ): List<Pair<String, String>> {
        if (rows.isEmpty() || selectedId.isBlank()) return emptyList()
        val idx = rows.indexOfFirst { it.first.equals(selectedId, ignoreCase = true) }
        if (idx < 0) return emptyList()
        val trail = ArrayList<Pair<String, String>>()
        var depth = rows[idx].third
        trail.add(rows[idx].first to rows[idx].second)
        var i = idx - 1
        while (i >= 0 && depth > 0) {
            if (rows[i].third == depth - 1) {
                trail.add(0, rows[i].first to rows[i].second)
                depth--
            }
            i--
        }
        return trail
    }

    /**
     * Prefix existing breadcrumb crumbs that sit above the tree root, then append the tree trail
     * (which starts at the tree root). Parity with Windows CloudFolderNavigation.ComposeBreadcrumb.
     * E9f: [omitPrefixId] skips virtual hub / Locations crumbs so Up never re-lands on hub.
     */
    fun composeBreadcrumb(
        existingCrumbs: List<Pair<String, String>>,
        treeAncestorsToSelected: List<Pair<String, String>>,
        omitPrefixId: ((String) -> Boolean)? = null
    ): List<Pair<String, String>> {
        if (treeAncestorsToSelected.isEmpty()) return existingCrumbs
        val treeRoot = treeAncestorsToSelected[0].first
        val prefix = ArrayList<Pair<String, String>>()
        for (c in existingCrumbs) {
            if (c.first.equals(treeRoot, ignoreCase = true)) break
            if (omitPrefixId?.invoke(c.first) == true) continue
            prefix.add(c)
        }
        prefix.addAll(treeAncestorsToSelected)
        return prefix
    }

    /**
     * After listing IncludeValues hydrate (or mapping Name resolve): replace synthetic
     * folder-{id} labels in the values-light tree cache so Folders tree catches up
     * without a wipe. Only updates ids already present in names or children. Win CSF1.
     */
    fun applyHumanNames(
        namesById: MutableMap<String, String>,
        childrenByParent: MutableMap<String, List<Node>>,
        humanNames: Iterable<Pair<String, String>>
    ): Boolean {
        val map = linkedMapOf<String, String>()
        for ((id, name) in humanNames) {
            if (id.isBlank() || name.isBlank()) continue
            map[id] = name.trim()
        }
        if (map.isEmpty()) return false

        var changed = false
        for ((id, name) in map) {
            val inNames = namesById.keys.any { it.equals(id, ignoreCase = true) }
            var inChildren = false
            if (!inNames) {
                for (kids in childrenByParent.values) {
                    if (kids.any { it.id.equals(id, ignoreCase = true) }) {
                        inChildren = true
                        break
                    }
                }
            }
            if (!inNames && !inChildren) continue
            val existingKey = namesById.keys.firstOrNull { it.equals(id, ignoreCase = true) }
            if (existingKey != null && namesById[existingKey] == name) continue
            if (existingKey != null) {
                namesById[existingKey] = name
            } else {
                namesById[id] = name
            }
            changed = true
        }
        if (!changed) return false

        for (parentId in childrenByParent.keys.toList()) {
            val kids = childrenByParent[parentId] ?: continue
            if (kids.isEmpty()) continue
            var next: ArrayList<Node>? = null
            for (i in kids.indices) {
                val k = kids[i]
                val n = map.entries.firstOrNull { it.key.equals(k.id, ignoreCase = true) }?.value
                    ?: continue
                if (k.name == n) continue
                if (next == null) next = ArrayList(kids)
                next[i] = Node(k.id, n)
            }
            if (next != null) childrenByParent[parentId] = next
        }
        return true
    }
}
