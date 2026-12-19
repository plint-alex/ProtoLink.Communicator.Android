package ru.protolink.communicator.util

import ru.protolink.communicator.data.CloudCodes
import ru.protolink.communicator.data.CloudEntityClassify
import ru.protolink.communicator.data.api.EntityDto
import ru.protolink.communicator.sync.model.SyncItemMeta

/**
 * Win-parity interactive Cloud folder listing policy
 * (Windows Services.Cloud.CloudInteractiveListing).
 *
 * First paint: values-light + smaller Take; names from Values when present else sync-meta leaf
 * else (CSF1) short non-guid folder placeholder — never lasting folder-{id} in Cloud chrome.
 * Files still use file-{id} from [EntityMeta.displayName]. Sort folders first → updateTime desc → name.
 */
object CloudInteractiveListing {
    /** Win CloudApiService.InteractiveListingPageSize. */
    const val PAGE_SIZE = 80

    /**
     * Win CloudApiService.InteractiveListingMaxPages.
     * Live FAIL CLOUD_LISTING_DIVERGE_FOLDER_SET: MaxPages=1 Take=80 truncated twin
     * MyNotesFolder (115 kids) on API CreationTime order (files first) — client folders-first
     * sort never saw structural CloudFolders past the page. 5×80 covers MyNotesFolder-scale
     * (≤~380) without unbounded Drive walk.
     */
    const val MAX_PAGES = 5

    /** Soft-ready / paint budget for one interactive folder load. */
    const val MAX_ROWS = PAGE_SIZE * MAX_PAGES

    fun leafName(relativePath: String): String {
        val n = relativePath.replace('\\', '/').trim('/')
        if (n.isEmpty()) return ""
        val i = n.lastIndexOf('/')
        return if (i < 0) n else n.substring(i + 1)
    }

    fun isSyntheticDisplayName(entity: EntityDto, displayName: String): Boolean {
        if (EntityMeta.isSyntheticCloudFileDisplayName(entity, displayName)) return true
        return CloudEntityClassify.isFolder(entity.typeEntityId, entity.code) &&
            !CloudEntityClassify.isCloudRootCode(entity.code) &&
            displayName.equals(EntityMeta.fallbackName(entity.id, CloudCodes.CLOUD_FOLDER), ignoreCase = true)
    }

    /**
     * Short non-guid UI stand-in when Name/Code/sync-meta are missing (CSF1).
     * Same 8-hex leaf Soft Ready uses when RelativePath is empty.
     */
    fun unresolvedFolderUiPlaceholder(folderId: String): String {
        val compact = folderId.replace("-", "").lowercase()
        return if (compact.isEmpty()) "Folder" else compact.take(8)
    }

    /**
     * True for Values-less folder-{id:N} or bare Guid-as-name matching [folderId] —
     * never lasting in Cloud chrome (CSF1).
     */
    fun isSyntheticFolderUiLabel(folderId: String, name: String?): Boolean {
        if (folderId.isBlank() || name.isNullOrBlank()) return false
        val t = name.trim()
        val compact = folderId.replace("-", "")
        if (t.equals("folder-$compact", ignoreCase = true)) return true
        val bare = t.replace("-", "")
        return bare.equals(compact, ignoreCase = true) &&
            (t.contains('-') || bare.length == 32)
    }

    /**
     * Path-strip / header / crumb sanitizer: keep human names; replace synthetic folder
     * labels with [unresolvedFolderUiPlaceholder].
     */
    fun sanitizeFolderUiName(folderId: String, name: String?): String {
        if (name.isNullOrBlank()) return unresolvedFolderUiPlaceholder(folderId)
        val t = name.trim()
        return if (isSyntheticFolderUiLabel(folderId, t)) {
            unresolvedFolderUiPlaceholder(folderId)
        } else {
            t
        }
    }

    /**
     * True when [name] is the CSF1 short placeholder (not a lasting human Name).
     * Hydrate must not push this into the Folders tree as a “human” name.
     */
    fun isUnresolvedFolderPlaceholder(folderId: String, name: String?): Boolean =
        !name.isNullOrBlank() &&
            name.trim().equals(unresolvedFolderUiPlaceholder(folderId), ignoreCase = true)

    /**
     * Values-light alternate name: sync-meta leaf, then mapping CloudFolderName,
     * then a non-synthetic UI name already known (listing hydrate).
     */
    fun resolveAlternateFolderName(
        remoteId: String,
        syncMetaLeafName: String?,
        mappingCloudFolderName: String?,
        knownUiName: String? = null
    ): String? {
        syncMetaLeafName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        mappingCloudFolderName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        if (!knownUiName.isNullOrBlank() &&
            !isSyntheticFolderUiLabel(remoteId, knownUiName) &&
            !isUnresolvedFolderPlaceholder(remoteId, knownUiName)
        ) {
            return knownUiName.trim()
        }
        return null
    }

    /**
     * Prefer Values name; else sync-meta / mapping alternate; else for folders a short
     * non-guid placeholder (CSF1 — never lasting folder-{id} in Cloud UI). Files still use
     * file-{id} from [EntityMeta.displayName].
     * [syncMetaLeafNameByRemoteId] may be null (unmapped / no meta).
     */
    fun resolveRowName(
        entity: EntityDto,
        syncMetaLeafNameByRemoteId: ((String) -> String?)? = null
    ): String {
        val fromValues = EntityMeta.displayName(entity)
        if (!isSyntheticDisplayName(entity, fromValues)) return fromValues
        val fromMeta = syncMetaLeafNameByRemoteId?.invoke(entity.id)?.trim()?.takeIf { it.isNotEmpty() }
        if (!fromMeta.isNullOrBlank()) return fromMeta
        // CSF1: Cloud chrome must not lasting-paint folder-{guid}. Sync still uses EntityMeta.
        if (CloudEntityClassify.isFolder(entity.typeEntityId, entity.code) &&
            !CloudEntityClassify.isCloudRootCode(entity.code)
        ) {
            return unresolvedFolderUiPlaceholder(entity.id)
        }
        return fromValues
    }

    data class SoftReadyRow(
        val id: String,
        val name: String,
        val isFolder: Boolean,
        val updateTimeMillis: Long
    )

    /**
     * Soft Ready rows from sync-meta children of [folderRemoteId] (mapped Notes).
     * Empty when meta absent — caller still needs GetEntities for unmapped folders.
     */
    fun buildSoftReadyRows(
        folderRemoteId: String,
        children: Iterable<SyncItemMeta>,
        maxRows: Int
    ): List<SoftReadyRow> {
        if (folderRemoteId.isBlank() || maxRows < 1) return emptyList()
        return children
            .asSequence()
            .filter {
                it.parentRemoteId.equals(folderRemoteId, ignoreCase = true) &&
                    it.remoteId.isNotBlank()
            }
            .map { c ->
                SoftReadyRow(
                    id = c.remoteId,
                    name = leafName(c.relativePath).ifBlank { c.remoteId.replace("-", "").take(8) },
                    isFolder = c.isFolder,
                    updateTimeMillis = c.remoteUpdateTime?.toEpochMilli() ?: 0L
                )
            }
            .sortedWith(listingComparator({ it.isFolder }, { it.updateTimeMillis }, { it.name }))
            .take(maxRows)
            .toList()
    }

    /**
     * CloudRoot for mapping Soft Ready: known set, My Cloud id, or legacy Code=CloudRoot.
     * Win [IsCloudRootForMappingSoftReady] — known-only missed LastOpen Soft Ready when
     * kind-parent discover timed out under AutoPush.
     */
    fun isCloudRootForMappingSoftReady(
        folderRemoteId: String,
        knownCloudRootIds: Collection<String>?,
        myCloudRootId: String? = null,
        folderCode: String? = null
    ): Boolean {
        if (folderRemoteId.isBlank()) return false
        if (!myCloudRootId.isNullOrBlank() &&
            myCloudRootId.equals(folderRemoteId, ignoreCase = true)
        ) {
            return true
        }
        if (CloudEntityClassify.isCloudRootCode(folderCode)) return true
        return knownCloudRootIds?.any { it.equals(folderRemoteId, ignoreCase = true) } == true
    }

    /**
     * Soft Ready when sync-meta is empty under a CloudRoot: paint mapped folders so My Cloud
     * Soft Ready is not sticky-empty while Locations strip still shows maps
     * (Win [BuildSoftReadyRowsFromMappings] / AT-CTV1 Android empty-tree under QS1).
     */
    fun buildSoftReadyRowsFromMappings(
        folderRemoteId: String,
        mappings: Iterable<Pair<String, String>>,
        knownCloudRootIds: Collection<String>?,
        maxRows: Int,
        myCloudRootId: String? = null,
        folderCode: String? = null
    ): List<SoftReadyRow> {
        if (folderRemoteId.isBlank() || maxRows < 1) return emptyList()
        if (!isCloudRootForMappingSoftReady(
                folderRemoteId,
                knownCloudRootIds,
                myCloudRootId,
                folderCode
            )
        ) {
            return emptyList()
        }
        return mappings
            .asSequence()
            .filter { (id, _) ->
                id.isNotBlank() && !id.equals(folderRemoteId, ignoreCase = true)
            }
            .map { (id, name) ->
                SoftReadyRow(
                    id = id,
                    name = sanitizeFolderUiName(id, name),
                    isFolder = true,
                    updateTimeMillis = 0L
                )
            }
            .sortedBy { it.name.lowercase() }
            .take(maxRows)
            .toList()
    }

    /** Win list order: folders first, then newer UpdateTime, then name. */
    fun <T> listingComparator(
        isFolder: (T) -> Boolean,
        updateTimeMillis: (T) -> Long,
        name: (T) -> String
    ): Comparator<T> =
        compareByDescending<T> { isFolder(it) }
            .thenByDescending { updateTimeMillis(it) }
            .thenBy { name(it).lowercase() }

    /** Dedupe by id (case-insensitive); keep first occurrence. */
    fun <T> dedupeById(items: List<T>, id: (T) -> String): List<T> {
        if (items.size < 2) return items
        val seen = linkedSetOf<String>()
        val out = ArrayList<T>(items.size)
        for (item in items) {
            val key = id(item).lowercase()
            if (key.isEmpty() || !seen.add(key)) continue
            out.add(item)
        }
        return out
    }

    /** Count only folders/roots — junk CloudFiles must not win SameNamed heal. */
    fun folderChildCount(children: List<EntityDto>): Int =
        children.count { CloudEntityClassify.isFolder(it.typeEntityId, it.code) }

    /** CloudFile children only — used with [healRichnessScore] for near-clone junk twins. */
    fun fileChildCount(children: List<EntityDto>): Int =
        children.count { CloudEntityClassify.isFile(it.typeEntityId, it.code) }

    /**
     * SameNamed heal score: folders win, but junk-file bloat loses near-clone ties.
     * Live: twin 0bc549dd ≈29 folders + 86 dumps scored above 898c1453 ≈28+25 on
     * folderChildCount alone — owner contract requires 898.
     */
    fun healRichnessScore(folderCount: Int, fileCount: Int): Int {
        val folders = folderCount.coerceAtLeast(0)
        val files = fileCount.coerceAtLeast(0)
        return folders * 10 - files
    }

    /**
     * Overlay IncludeValues hydrate onto values-light rows by id — never drop light
     * CloudFolder rows when hydrate returns a shorter page (timeout / partial).
     */
    fun <T> mergeHydrateById(
        light: List<T>,
        hydrated: List<T>,
        id: (T) -> String,
        merge: (lightRow: T, hydratedRow: T) -> T
    ): List<T> {
        if (hydrated.isEmpty()) return light
        if (light.isEmpty()) return hydrated
        val byId = linkedMapOf<String, T>()
        for (row in hydrated) {
            val key = id(row).lowercase()
            if (key.isNotEmpty()) byId[key] = row
        }
        return light.map { row ->
            val key = id(row).lowercase()
            val h = byId[key] ?: return@map row
            merge(row, h)
        }
    }

    /**
     * Soft Ready / partial light + fuller hydrate: overlay matching ids, then append
     * hydrate-only rows (Win MergeListing reset:false). Never drops light-only rows when
     * hydrate is shorter; never leaves Soft Ready stuck when hydrate has Api kids.
     */
    fun <T> mergeHydrateUnionById(
        light: List<T>,
        hydrated: List<T>,
        id: (T) -> String,
        merge: (lightRow: T, hydratedRow: T) -> T
    ): List<T> {
        if (hydrated.isEmpty()) return light
        if (light.isEmpty()) return hydrated
        val overlaid = mergeHydrateById(light, hydrated, id, merge)
        val lightIds = overlaid.map { id(it).lowercase() }.filter { it.isNotEmpty() }.toHashSet()
        val extras = hydrated.filter { id(it).lowercase() !in lightIds }
        return if (extras.isEmpty()) overlaid else overlaid + extras
    }

    /**
     * CLOUD_BROWSE_EMPTY_DESPITE_API_KIDS: when values-light is empty (timeout / race /
     * cold map), Soft Ready sync-meta rows must paint if present — Win
     * TryApplySyncMetaSoftReady. API rows win when non-empty unless
     * [preferRicherSoftWhenApiSparse]: under a CloudRoot, sparse Api (≤[sparseMax]) must not
     * wipe richer Soft Ready map rows (AT-FPI1-5: 1× qfr1childtest vs User_Test_1 maps).
     */
    fun <T> preferApiOrSoftReady(
        apiRows: List<T>,
        softReadyRows: List<T>,
        preferRicherSoftWhenApiSparse: Boolean = false,
        sparseMax: Int = CloudRootSelection.SPARSE_CLOUD_ROOT_CHILD_MAX
    ): List<T> {
        if (apiRows.isEmpty()) return softReadyRows
        if (preferRicherSoftWhenApiSparse &&
            apiRows.size <= sparseMax &&
            softReadyRows.size > apiRows.size
        ) {
            return softReadyRows
        }
        return apiRows
    }

    /** CML1 presence: on disk only / on cloud only / both sides. */
    enum class CloudPresenceKind {
        Unknown,
        LocalOnly,
        CloudOnly,
        Both
    }

    /**
     * FPI1 Folders-tree human chrome (distinct from CML1 browse short labels).
     * Local / Cloud / Mapped / Mapped-but-not-synced.
     */
    enum class FolderTreeChromeKind {
        Unknown,
        Local,
        Cloud,
        Mapped,
        MappedNotSynced
    }

    /** Immediate local-disk / SAF child under a mapped folder (CML1). */
    data class LocalDiskChild(
        val leafName: String,
        val isFolder: Boolean,
        val lastWriteEpochMs: Long = 0L
    )

    /** One union row after matching cloud kids ∪ local disk kids by leaf name. */
    data class MappedUnionMatch<T>(
        val leafName: String,
        val isFolder: Boolean,
        val presence: CloudPresenceKind,
        val cloudRow: T?,
        val local: LocalDiskChild?
    )

    fun presenceLabel(presence: CloudPresenceKind): String = when (presence) {
        CloudPresenceKind.LocalOnly -> "Local only"
        CloudPresenceKind.CloudOnly -> "Cloud only"
        CloudPresenceKind.Both -> "On disk + cloud"
        CloudPresenceKind.Unknown -> ""
    }

    fun presenceGlyph(presence: CloudPresenceKind): String = when (presence) {
        CloudPresenceKind.LocalOnly -> "⌂"
        CloudPresenceKind.CloudOnly -> "☁"
        CloudPresenceKind.Both -> "⇄"
        CloudPresenceKind.Unknown -> ""
    }

    /**
     * FPI1/FTM1: map CML1 presence + under-SyncMapping into Folders-tree chrome.
     * Unmapped LocalOnly → Local; unmapped CloudOnly → Cloud; under map Both → Mapped;
     * under map LocalOnly/CloudOnly → MappedNotSynced.
     * FTM1: under map Unknown → Unknown (gray) — never premature Mapped green.
     * SNL1: under map never returns Local (LocalOnly → MappedNotSynced).
     */
    fun resolveFolderTreeChrome(
        presence: CloudPresenceKind,
        underSyncMap: Boolean
    ): FolderTreeChromeKind {
        if (underSyncMap) {
            return when (presence) {
                CloudPresenceKind.Both -> FolderTreeChromeKind.Mapped
                CloudPresenceKind.LocalOnly,
                CloudPresenceKind.CloudOnly -> FolderTreeChromeKind.MappedNotSynced
                CloudPresenceKind.Unknown -> FolderTreeChromeKind.Unknown
            }
        }
        return when (presence) {
            CloudPresenceKind.LocalOnly -> FolderTreeChromeKind.Local
            CloudPresenceKind.CloudOnly -> FolderTreeChromeKind.Cloud
            CloudPresenceKind.Both -> FolderTreeChromeKind.Mapped
            CloudPresenceKind.Unknown -> FolderTreeChromeKind.Unknown
        }
    }

    /**
     * UAM1: LocalOnly under a SyncMapping / mapped subtree = must sync (upload debt).
     * Distinct from FPI1 MappedNotSynced chrome (which also covers CloudOnly download pending).
     */
    fun needsSyncAttention(presence: CloudPresenceKind, underSyncMap: Boolean): Boolean =
        underSyncMap && presence == CloudPresenceKind.LocalOnly

    /**
     * LNA1 / AT-UAM1-8: resolved Local (yellow) chrome must never show UAM1 bang — even when
     * debtIds / rollup / provisional races would otherwise set attention. Bang remains only for
     * LocalOnly-under-map (MappedNotSynced debt) per CLOSED UAM1.
     */
    fun showSyncAttentionForResolvedChrome(
        chrome: FolderTreeChromeKind,
        attentionAfterRollup: Boolean
    ): Boolean = attentionAfterRollup && chrome != FolderTreeChromeKind.Local

    /** UAM1 trailing attention glyph (tree + contents). */
    const val SYNC_ATTENTION_GLYPH: String = "!"

    /** UAM1 contentDescription / a11y short name. */
    const val SYNC_ATTENTION_AUTOMATION_NAME: String = "Needs sync"

    /** UAM1 tooltip / a11y long form. */
    const val SYNC_ATTENTION_TOOLTIP: String =
        "Not synced — on disk, missing from cloud"

    /**
     * UAM1: true when any local-disk *file* has no cloud leaf match (LocalOnly file debt).
     * Folders ignored — SNL1/FPI1 chrome covers folder kids. NFR-SYNC-1 soft empty → false.
     */
    fun hasLocalOnlyFileDebt(
        localChildren: List<LocalDiskChild>,
        cloudLeafNames: Iterable<String>?
    ): Boolean {
        if (localChildren.isEmpty()) return false
        val cloud = HashSet<String>()
        if (cloudLeafNames != null) {
            for (name in cloudLeafNames) {
                val leaf = name.trim()
                if (leaf.isNotEmpty()) cloud.add(leaf.lowercase())
            }
        }
        for (local in localChildren) {
            if (local.isFolder) continue
            if (local.leafName.isBlank()) continue
            if (!cloud.contains(local.leafName.lowercase())) return true
        }
        return false
    }

    /**
     * UAM1: bottom-up OR of self attention (incl. file-debt) onto ancestors (immediate kids = depth+1).
     */
    fun applySyncAttentionRollup(
        depths: List<Int>,
        selfAttention: List<Boolean>
    ): BooleanArray {
        require(depths.size == selfAttention.size) {
            "depths and selfAttention length mismatch."
        }
        val result = BooleanArray(selfAttention.size) { selfAttention[it] }
        for (i in result.indices.reversed()) {
            if (result[i]) continue
            val d = depths[i]
            var j = i + 1
            while (j < result.size) {
                if (depths[j] <= d) break
                if (depths[j] == d + 1 && result[j]) {
                    result[i] = true
                    break
                }
                j++
            }
        }
        return result
    }

    /**
     * UAM1: walk cached (possibly collapsed) kids — true when any descendant has self attention.
     * Visible DFS rollup alone misses debt under collapsed Mapped ancestors (AT-UAM1-4).
     */
    fun hasCachedDescendantSyncAttention(
        rootId: String,
        childrenOf: (String) -> Iterable<String>?,
        nodeHasSelfAttention: (String) -> Boolean,
        maxNodes: Int = 4096
    ): Boolean {
        if (rootId.isBlank() || maxNodes <= 0) return false
        val stack = ArrayDeque<String>()
        childrenOf(rootId)?.forEach { kid ->
            if (kid.isNotBlank()) stack.addLast(kid)
        }
        var seen = 0
        while (stack.isNotEmpty() && seen < maxNodes) {
            seen++
            val id = stack.removeLast()
            if (nodeHasSelfAttention(id)) return true
            childrenOf(id)?.forEach { kid ->
                if (kid.isNotBlank()) stack.addLast(kid)
            }
        }
        return false
    }

    /**
     * FSC1: walk cached (possibly collapsed) kids — true when any descendant base chrome
     * would roll a Mapped parent to MappedNotSynced (Local / MappedNotSynced / Cloud).
     * Visible DFS [applyFolderTreeChromeRollup] alone misses collapsed debt (AT-FSC1-1/3).
     */
    fun hasCachedDescendantNotSyncedChrome(
        rootId: String,
        childrenOf: (String) -> Iterable<String>?,
        nodeBaseChrome: (String) -> FolderTreeChromeKind,
        maxNodes: Int = 4096
    ): Boolean {
        if (rootId.isBlank() || maxNodes <= 0) return false
        val stack = ArrayDeque<String>()
        childrenOf(rootId)?.forEach { kid ->
            if (kid.isNotBlank()) stack.addLast(kid)
        }
        var seen = 0
        while (stack.isNotEmpty() && seen < maxNodes) {
            seen++
            val id = stack.removeLast()
            val chrome = nodeBaseChrome(id)
            if (chrome == FolderTreeChromeKind.Local ||
                chrome == FolderTreeChromeKind.MappedNotSynced ||
                chrome == FolderTreeChromeKind.Cloud
            ) {
                return true
            }
            childrenOf(id)?.forEach { kid ->
                if (kid.isNotBlank()) stack.addLast(kid)
            }
        }
        return false
    }

    /**
     * FSC1 + MQI1: after visible rollup, Mapped parents still fold collapsed cache chrome.
     * Unknown descendants demote to Unknown (gray); debt demotes to MappedNotSynced.
     * Non-Mapped kinds unchanged.
     */
    fun applyCachedChromeRollupIfMapped(
        visibleRolled: FolderTreeChromeKind,
        rowId: String,
        childrenOf: (String) -> Iterable<String>?,
        nodeBaseChrome: (String) -> FolderTreeChromeKind
    ): FolderTreeChromeKind {
        if (visibleRolled != FolderTreeChromeKind.Mapped) return visibleRolled
        if (hasCachedDescendantUnknownChrome(rowId, childrenOf, nodeBaseChrome)) {
            return FolderTreeChromeKind.Unknown
        }
        return if (hasCachedDescendantNotSyncedChrome(rowId, childrenOf, nodeBaseChrome)) {
            FolderTreeChromeKind.MappedNotSynced
        } else {
            visibleRolled
        }
    }

    /**
     * MQI1: walk cached (possibly collapsed) kids — true when any descendant base chrome is Unknown.
     */
    fun hasCachedDescendantUnknownChrome(
        rootId: String,
        childrenOf: (String) -> Iterable<String>?,
        nodeBaseChrome: (String) -> FolderTreeChromeKind,
        maxNodes: Int = 4096
    ): Boolean {
        if (rootId.isBlank() || maxNodes <= 0) return false
        val stack = ArrayDeque<String>()
        childrenOf(rootId)?.forEach { kid ->
            if (kid.isNotBlank()) stack.addLast(kid)
        }
        var seen = 0
        while (stack.isNotEmpty() && seen < maxNodes) {
            seen++
            val id = stack.removeLast()
            if (nodeBaseChrome(id) == FolderTreeChromeKind.Unknown) return true
            childrenOf(id)?.forEach { kid ->
                if (kid.isNotBlank()) stack.addLast(kid)
            }
        }
        return false
    }

    /**
     * SNL1 + MQI1: Mapped parent with Unknown kids paints Unknown (gray Incomplete);
     * else any not-synced child (Local / MappedNotSynced / Cloud) paints MappedNotSynced.
     * Other parent kinds unchanged (QSL1 Local stays Local).
     */
    fun rollupFolderTreeChrome(
        parent: FolderTreeChromeKind,
        children: Iterable<FolderTreeChromeKind>
    ): FolderTreeChromeKind {
        if (parent != FolderTreeChromeKind.Mapped) return parent
        var hasUnknown = false
        var hasDebt = false
        for (child in children) {
            when (child) {
                FolderTreeChromeKind.Unknown -> hasUnknown = true
                FolderTreeChromeKind.Local,
                FolderTreeChromeKind.MappedNotSynced,
                FolderTreeChromeKind.Cloud -> hasDebt = true
                else -> Unit
            }
            if (hasUnknown && hasDebt) break
        }
        if (hasUnknown) return FolderTreeChromeKind.Unknown
        if (hasDebt) return FolderTreeChromeKind.MappedNotSynced
        return parent
    }

    /**
     * SNL1: DFS-visible rows inherit UnderSyncMap from the nearest ancestor (depth−1).
     * Soft Ready / stamp leaks that miss nested map kids still never paint Local under Mapped.
     */
    fun propagateUnderSyncMapByDepth(
        depths: List<Int>,
        stampedUnderMap: List<Boolean>
    ): BooleanArray {
        require(depths.size == stampedUnderMap.size) {
            "depths and stampedUnderMap length mismatch."
        }
        val result = BooleanArray(depths.size)
        if (depths.isEmpty()) return result
        var maxDepth = 0
        for (d in depths) if (d > maxDepth) maxDepth = d
        val underAtDepth = BooleanArray(maxDepth + 1)
        for (i in depths.indices) {
            var d = depths[i]
            if (d < 0) d = 0
            if (d > maxDepth) d = maxDepth
            val inherited = d > 0 && underAtDepth[d - 1]
            result[i] = stampedUnderMap[i] || inherited
            underAtDepth[d] = result[i]
        }
        return result
    }

    /**
     * SNL1: bottom-up rollup on a DFS-visible flat tree (immediate kids = depth+1).
     */
    fun applyFolderTreeChromeRollup(
        depths: List<Int>,
        baseChrome: List<FolderTreeChromeKind>
    ): List<FolderTreeChromeKind> {
        require(depths.size == baseChrome.size) {
            "depths and baseChrome length mismatch."
        }
        val result = baseChrome.toMutableList()
        for (i in result.indices.reversed()) {
            val d = depths[i]
            val kids = ArrayList<FolderTreeChromeKind>()
            var j = i + 1
            while (j < result.size) {
                if (depths[j] <= d) break
                if (depths[j] == d + 1) kids.add(result[j])
                j++
            }
            result[i] = rollupFolderTreeChrome(result[i], kids)
        }
        return result
    }

    fun folderTreeChromeGlyph(chrome: FolderTreeChromeKind): String = when (chrome) {
        FolderTreeChromeKind.Local -> "⌂"
        FolderTreeChromeKind.Cloud -> "☁"
        FolderTreeChromeKind.Mapped -> "⇄"
        FolderTreeChromeKind.MappedNotSynced -> "⇅"
        FolderTreeChromeKind.Unknown -> ""
    }

    fun folderTreeChromeLabel(chrome: FolderTreeChromeKind): String = when (chrome) {
        FolderTreeChromeKind.Local -> "Local"
        FolderTreeChromeKind.Cloud -> "Cloud"
        FolderTreeChromeKind.Mapped -> "Mapped"
        FolderTreeChromeKind.MappedNotSynced -> "Mapped · not synced"
        FolderTreeChromeKind.Unknown -> ""
    }

    /**
     * RSC1 content-type for Folders-tree leading glyph (shape). Maps QS1 pane Decide:
     * NotesOnly→Note, Both→NoteMixed, HideNotes→Plain.
     */
    enum class FolderContentKind {
        Plain,
        Note,
        NoteMixed
    }

    /** RSC1 / RSI1 plain folder silhouette (non-note / missing path soft default). */
    const val FOLDER_TREE_PLAIN_GLYPH: String = "📁"

    /** RSC1 note-only content glyph (Material Description maps to this kind). */
    const val FOLDER_TREE_NOTE_GLYPH: String = "📄"

    /** RSC1 note + sibling files content glyph (Material FolderCopy maps to this kind). */
    const val FOLDER_TREE_NOTE_MIXED_GLYPH: String = "📑"

    /** FTC1/RSC1/CCB1 paint tokens (ARGB packed Int). Cloud = locked blue #1E88E5. */
    const val FOLDER_TREE_STATUS_LOCAL_ARGB: Int = 0xFFF0C000.toInt()
    /** CCB1 locked Cloud blue (light + dark chrome). */
    const val FOLDER_TREE_STATUS_CLOUD_ARGB: Int = 0xFF1E88E5.toInt()
    const val FOLDER_TREE_STATUS_CLOUD_DARK_ARGB: Int = FOLDER_TREE_STATUS_CLOUD_ARGB
    /**
     * CCB1 ASC1 light Soft Ready Cloud chip fill (blue). White glyph on blue chip for contrast.
     */
    const val FOLDER_TREE_STATUS_CLOUD_LIGHT_FILL_ARGB: Int = FOLDER_TREE_STATUS_CLOUD_ARGB
    /** CCB1 Cloud chip outline on light tree (cooler blue family, not slate/gray). */
    const val FOLDER_TREE_STATUS_CLOUD_LIGHT_OUTLINE_ARGB: Int = 0xFF1565C0.toInt()
    /** Solid Cloud token (Win Soft / offline equality); same CCB1 blue. */
    const val FOLDER_TREE_STATUS_CLOUD_LIGHT_ARGB: Int = FOLDER_TREE_STATUS_CLOUD_ARGB
    const val FOLDER_TREE_STATUS_MAPPED_ARGB: Int = 0xFF43A047.toInt()
    const val FOLDER_TREE_STATUS_MAPPED_NOT_SYNCED_ARGB: Int = 0xFFE53935.toInt()
    const val FOLDER_TREE_STATUS_UNKNOWN_ARGB: Int = 0xFF8E8E8E.toInt()

    /**
     * RSC1/CCB1: map FPI1 chrome → status ARGB. Cloud is blue #1E88E5 on light and dark tree.
     * ASC1 Android light Cloud: prefer [FOLDER_TREE_STATUS_CLOUD_LIGHT_FILL_ARGB] + outline in UI.
     */
    fun folderTreeStatusArgb(chrome: FolderTreeChromeKind, darkChrome: Boolean): Int = when (chrome) {
        FolderTreeChromeKind.Local -> FOLDER_TREE_STATUS_LOCAL_ARGB
        // CCB1: light/dark aliases both resolve to locked blue; keep chrome branch for Soft Ready call sites.
        FolderTreeChromeKind.Cloud ->
            if (darkChrome) FOLDER_TREE_STATUS_CLOUD_DARK_ARGB
            else FOLDER_TREE_STATUS_CLOUD_LIGHT_ARGB
        FolderTreeChromeKind.Mapped -> FOLDER_TREE_STATUS_MAPPED_ARGB
        FolderTreeChromeKind.MappedNotSynced -> FOLDER_TREE_STATUS_MAPPED_NOT_SYNCED_ARGB
        FolderTreeChromeKind.Unknown -> FOLDER_TREE_STATUS_UNKNOWN_ARGB
    }

    /**
     * FSC1 Soft Ready Soft Only + FTM1 complete: SyncMapping Soft Ready Soft Only presence is Both
     * (Mapped green). Incomplete/Unknown under-map kids still paint gray via resolveFolderTreeChrome.
     * Distinct from ASC1 mute CloudOnly wipe — Soft Ready Soft Only roots must not stay Unknown.
     */
    fun softReadyPresenceForMappedRoot(): CloudPresenceKind = CloudPresenceKind.Both

    /**
     * FSC1 Soft Ready Soft Only: SyncMapping Soft Ready Soft Only chrome = Mapped green (AT-FSC1-2).
     * Complements FTM1 Incomplete gray for under-map Unknown kids only.
     */
    fun softReadyMappedRootChrome(): FolderTreeChromeKind =
        resolveFolderTreeChrome(softReadyPresenceForMappedRoot(), underSyncMap = true)

    /**
     * FSC1 Soft Ready Soft Only: empty Soft Ready cloud inventory must not invent
     * LocalOnly-under-map debt (empty ∪ local → all LocalOnly → MappedNotSynced red)
     * over SyncMapping Mapped green. Non-empty Soft Ready meta may union honestly
     * (AT-FSC1-2 Soft Only lasting Y+G; debt red only when Soft Ready cloud kids known).
     */
    fun shouldSoftReadyUnionLocalUnderMapKids(softReadyCloudFolderKidCount: Int): Boolean =
        softReadyCloudFolderKidCount > 0

    /**
     * FSC1 Soft Ready Soft Only: force My Cloud as tree root when resolve picked a nested
     * mapped leaf (otherwise Soft Ready Soft Only leaves Folders tree empty).
     */
    fun shouldPinMyCloudForSoftReadyTreeSeed(
        resolvedTreeRootId: String?,
        myCloudRootId: String?,
        mappingCount: Int
    ): Boolean {
        if (mappingCount <= 0) return false
        if (myCloudRootId.isNullOrBlank() || resolvedTreeRootId.isNullOrBlank()) return false
        return !resolvedTreeRootId.equals(myCloudRootId, ignoreCase = true)
    }

    /**
     * ASC1/FSC1 Soft Ready Soft Only: annotate CloudRoot listing rows. SyncMapping Soft Ready Soft
     * Only roots keep Mapped (Both); Local browse stays Local; unmapped CloudOnly. Under-map
     * Unknown kids still gray via resolveFolderTreeChrome (FTM1 Incomplete).
     */
    fun annotateCloudRootListingPresence(
        isMappedRoot: Boolean,
        isLocalBrowse: Boolean
    ): Pair<CloudPresenceKind, Boolean> = when {
        isLocalBrowse -> CloudPresenceKind.LocalOnly to false
        isMappedRoot -> softReadyPresenceForMappedRoot() to true
        else -> CloudPresenceKind.CloudOnly to false
    }

    /** RSC1: QS1 pane mode → lasting content kind (AT-RSC1-3). */
    fun folderContentKindFromQuickStoreMode(
        mode: ru.protolink.communicator.navigation.QuickStoreNotesPaneMode
    ): FolderContentKind = when (mode) {
        ru.protolink.communicator.navigation.QuickStoreNotesPaneMode.NotesOnly ->
            FolderContentKind.Note
        ru.protolink.communicator.navigation.QuickStoreNotesPaneMode.Both ->
            FolderContentKind.NoteMixed
        else -> FolderContentKind.Plain
    }

    /** RSC1 content glyph for the one leading slot (no FPI1 status marks). */
    fun folderTreeContentGlyph(content: FolderContentKind): String = when (content) {
        FolderContentKind.Note -> FOLDER_TREE_NOTE_GLYPH
        FolderContentKind.NoteMixed -> FOLDER_TREE_NOTE_MIXED_GLYPH
        FolderContentKind.Plain -> FOLDER_TREE_PLAIN_GLYPH
    }

    fun folderContentLabel(content: FolderContentKind): String = when (content) {
        FolderContentKind.Note -> "Note"
        FolderContentKind.NoteMixed -> "Note + files"
        FolderContentKind.Plain -> "Folder"
    }

    /** RSC1 accessible name: content kind + FPI1 status when known (AT-RSC1-6). */
    fun folderTreeContentAutomationName(
        content: FolderContentKind,
        chrome: FolderTreeChromeKind
    ): String {
        val contentLabel = folderContentLabel(content)
        val status = folderTreeChromeLabel(chrome)
        return if (status.isEmpty()) contentLabel else "$contentLabel · $status"
    }

    /**
     * RSI1 residual: content glyphs must never include lasting status marks for any chrome kind.
     */
    @Suppress("UNUSED_PARAMETER")
    fun folderTreePlainGlyphFor(chrome: FolderTreeChromeKind): String =
        FOLDER_TREE_PLAIN_GLYPH

    /**
     * FPI2/ASC1: coalesce Folders-tree presence stamps. True local-browse (QSL1) always LocalOnly;
     * Soft Ready / listing must never overwrite LocalOnly → CloudOnly; Soft Ready Mapped (Both)
     * must not be wiped to mute CloudOnly by a later sparse Api stamp.
     */
    fun coalesceFolderTreePresence(
        existing: CloudPresenceKind,
        incoming: CloudPresenceKind,
        isLocalBrowseId: Boolean
    ): CloudPresenceKind {
        if (isLocalBrowseId) return CloudPresenceKind.LocalOnly
        if (incoming == CloudPresenceKind.Unknown) {
            return if (existing == CloudPresenceKind.Unknown) CloudPresenceKind.Unknown else existing
        }
        if (existing == CloudPresenceKind.LocalOnly &&
            incoming == CloudPresenceKind.CloudOnly
        ) {
            return CloudPresenceKind.LocalOnly
        }
        // ASC1: Soft Ready map roots stamp Both — keep Mapped green across sparse CloudOnly hydrate.
        if (existing == CloudPresenceKind.Both &&
            incoming == CloudPresenceKind.CloudOnly
        ) {
            return CloudPresenceKind.Both
        }
        return incoming
    }

    /** FPI2 Info popup Presence fact — FPI1 chrome vocabulary when known. */
    fun infoPresenceLabel(presence: CloudPresenceKind, underSyncMap: Boolean): String {
        val chrome = resolveFolderTreeChrome(presence, underSyncMap)
        return folderTreeChromeLabel(chrome)
    }

    /**
     * Deterministic provisional UI id for a local-only child (relative path under the map).
     * Must not be posted as CreateEntity.
     */
    fun provisionalLocalId(relativePathUnderMap: String): String {
        val norm = relativePathUnderMap.replace('\\', '/').trim('/').lowercase()
        val digest = java.security.MessageDigest.getInstance("SHA-1")
            .digest("cml1:$norm".toByteArray(Charsets.UTF_8))
        // Fixed CML1 marker + 14 hash bytes → UUID-shaped string.
        val bytes = ByteArray(16)
        System.arraycopy(digest, 0, bytes, 0, 16)
        bytes[0] = 0xC1.toByte()
        bytes[1] = 0x01
        fun hex(b: Byte) = "%02x".format(b)
        return buildString(36) {
            append(hex(bytes[0])); append(hex(bytes[1])); append(hex(bytes[2])); append(hex(bytes[3]))
            append('-')
            append(hex(bytes[4])); append(hex(bytes[5]))
            append('-')
            append(hex(bytes[6])); append(hex(bytes[7]))
            append('-')
            append(hex(bytes[8])); append(hex(bytes[9]))
            append('-')
            for (i in 10 until 16) append(hex(bytes[i]))
        }
    }

    fun isProvisionalLocalId(id: String): Boolean {
        if (id.isBlank()) return false
        val compact = id.replace("-", "").lowercase()
        return compact.length >= 4 && compact.startsWith("c101")
    }

    /**
     * FTD1 contents: one cloud/Soft Ready/hydrate row per leaf name (ignoreCase).
     * Prefer non-provisional Api id when provisional + Api share a leaf (Android
     * mergeHydrateUnionById keeps both by id — without this, applyMappedLocalUnion
     * double-paints the same under-map LocalOnly leftover). First wins among same class.
     */
    fun <T> dedupeCloudRowsByLeafName(
        cloudRows: List<T>,
        nameOf: (T) -> String,
        idOf: (T) -> String
    ): List<T> {
        if (cloudRows.size <= 1) return cloudRows

        val byLeaf = linkedMapOf<String, T>()
        val idByLeaf = linkedMapOf<String, String>()
        for (row in cloudRows) {
            val leaf = nameOf(row).trim()
            if (leaf.isEmpty()) continue
            val key = leaf.lowercase()
            val existing = byLeaf[key]
            if (existing == null) {
                byLeaf[key] = row
                idByLeaf[key] = idOf(row)
                continue
            }
            val existingId = idByLeaf[key].orEmpty()
            val newId = idOf(row)
            if (isProvisionalLocalId(existingId) && !isProvisionalLocalId(newId)) {
                byLeaf[key] = row
                idByLeaf[key] = newId
            }
        }

        val result = ArrayList<T>(byLeaf.size)
        val emitted = hashSetOf<String>()
        for (row in cloudRows) {
            val leaf = nameOf(row).trim()
            if (leaf.isEmpty()) continue
            val key = leaf.lowercase()
            if (!emitted.add(key)) continue
            byLeaf[key]?.let { result.add(it) }
        }
        return result
    }

    /**
     * CML1: union cloud/graph children with local-disk children by leaf name (case-insensitive).
     * Unmapped callers pass empty local → presence stays Unknown only when both empty;
     * when local empty and cloud non-empty each row is CloudOnly (caller may clear when unmapped).
     * FTD1: cloud/Soft Ready/hydrate kids are leaf-name deduped (prefer Api over provisional)
     * before emitting matches — contents parity with Folders-tree [dedupeCloudFolderKidsByLeafName].
     */
    fun <T> mergeMappedLocalUnion(
        cloudRows: List<T>,
        nameOf: (T) -> String,
        isFolderOf: (T) -> Boolean,
        localChildren: List<LocalDiskChild>,
        idOf: ((T) -> String)? = null
    ): List<MappedUnionMatch<T>> {
        if (cloudRows.isEmpty() && localChildren.isEmpty()) return emptyList()

        val dedupedCloud = if (idOf != null) {
            dedupeCloudRowsByLeafName(cloudRows, nameOf, idOf)
        } else {
            // No id → first-wins by leaf (still collapses Soft Ready / hydrate twins).
            dedupeCloudRowsByLeafName(cloudRows, nameOf) { "" }
        }

        val localByName = linkedMapOf<String, LocalDiskChild>()
        for (local in localChildren) {
            val key = local.leafName.trim()
            if (key.isEmpty()) continue
            localByName.putIfAbsent(key.lowercase(), local)
        }

        val matchedLocal = hashSetOf<String>()
        val result = ArrayList<MappedUnionMatch<T>>(dedupedCloud.size + localByName.size)

        for (cloud in dedupedCloud) {
            val leaf = nameOf(cloud).trim()
            if (leaf.isEmpty()) continue
            val isFolder = isFolderOf(cloud)
            val local = localByName[leaf.lowercase()]
            if (local != null) {
                matchedLocal.add(leaf.lowercase())
                result.add(
                    MappedUnionMatch(
                        leafName = leaf,
                        isFolder = isFolder,
                        presence = CloudPresenceKind.Both,
                        cloudRow = cloud,
                        local = local
                    )
                )
            } else {
                result.add(
                    MappedUnionMatch(
                        leafName = leaf,
                        isFolder = isFolder,
                        presence = CloudPresenceKind.CloudOnly,
                        cloudRow = cloud,
                        local = null
                    )
                )
            }
        }

        for ((key, local) in localByName) {
            if (key in matchedLocal) continue
            result.add(
                MappedUnionMatch(
                    leafName = local.leafName,
                    isFolder = local.isFolder,
                    presence = CloudPresenceKind.LocalOnly,
                    cloudRow = null,
                    local = local
                )
            )
        }

        return result.sortedWith(
            compareByDescending<MappedUnionMatch<T>> { it.isFolder }
                .thenByDescending { it.local?.lastWriteEpochMs ?: 0L }
                .thenBy { it.leafName.lowercase() }
        )
    }

    /** CTV1: one Folders-tree child after mapped local∪cloud folder merge (files ignored). */
    data class FolderTreeUnionRow(
        val id: String,
        val name: String,
        val presence: CloudPresenceKind,
        val localRelativePath: String?
    )

    /**
     * FTD1: one cloud folder kid per leaf name (ignoreCase). Prefer non-provisional Api id
     * when provisional + Api share a leaf; first wins among same class.
     */
    fun dedupeCloudFolderKidsByLeafName(
        cloudFolderKids: List<Pair<String, String>>
    ): List<Pair<String, String>> {
        if (cloudFolderKids.size <= 1) return cloudFolderKids

        val byLeaf = linkedMapOf<String, Pair<String, String>>()
        for ((id, rawName) in cloudFolderKids) {
            val leaf = rawName.trim()
            if (leaf.isEmpty()) continue
            val key = leaf.lowercase()
            val existing = byLeaf[key]
            if (existing == null) {
                byLeaf[key] = id to leaf
                continue
            }
            // Prefer Api id over provisional twin for the same leaf.
            if (isProvisionalLocalId(existing.first) && !isProvisionalLocalId(id)) {
                byLeaf[key] = id to leaf
            }
        }

        // Preserve first-seen leaf order from input.
        val result = ArrayList<Pair<String, String>>(byLeaf.size)
        val emitted = hashSetOf<String>()
        for ((_, rawName) in cloudFolderKids) {
            val leaf = rawName.trim()
            if (leaf.isEmpty()) continue
            val key = leaf.lowercase()
            if (!emitted.add(key)) continue
            byLeaf[key]?.let { result.add(it) }
        }
        return result
    }

    /**
     * CTV1: union GetEntities folder kids with local-disk/SAF *folders* under a mapping.
     * Local-only → provisional UI id by relative path (same CML1 marker). Unmapped callers
     * must skip this helper (E8 / Unknown). File local kids are ignored (tree is folders-only).
     * FTD1: cloud kids are leaf-name deduped (prefer Api over provisional) before union.
     */
    fun mergeMappedLocalFolderTreeKids(
        cloudFolderKids: List<Pair<String, String>>,
        localChildren: List<LocalDiskChild>,
        mapRelPrefix: String
    ): List<FolderTreeUnionRow> {
        val folderLocals = localChildren.filter { it.isFolder }
        val dedupedCloud = dedupeCloudFolderKidsByLeafName(cloudFolderKids)
        if (dedupedCloud.isEmpty() && folderLocals.isEmpty()) return emptyList()

        data class CloudFolderRow(val id: String, val name: String)
        val matches = mergeMappedLocalUnion(
            cloudRows = dedupedCloud.map { CloudFolderRow(it.first, it.second) },
            nameOf = { it.name },
            isFolderOf = { true },
            localChildren = folderLocals,
            idOf = { it.id }
        )

        val prefix = mapRelPrefix.replace('\\', '/').trim('/')
        return matches.mapNotNull { m ->
            if (!m.isFolder) return@mapNotNull null
            if (m.presence == CloudPresenceKind.LocalOnly) {
                val local = m.local ?: return@mapNotNull null
                val rel = if (prefix.isEmpty()) local.leafName else "$prefix/${local.leafName}"
                FolderTreeUnionRow(
                    id = provisionalLocalId(rel),
                    name = local.leafName,
                    presence = CloudPresenceKind.LocalOnly,
                    localRelativePath = rel
                )
            } else {
                val cloud = m.cloudRow ?: return@mapNotNull null
                FolderTreeUnionRow(
                    id = cloud.id,
                    name = cloud.name,
                    presence = m.presence,
                    localRelativePath = null
                )
            }
        }
    }

    /**
     * CLOUD_BROWSE_HUB_CHROME_INSTEAD_OF_MAP_KIDS: hub listing always includes ≥3 virtual
     * siblings (Shared with me / Shared by me / Recent) and ≤6 rows total. Mapped folder
     * kids must never match this shape.
     */
    fun looksLikeHubChromeListing(
        itemIds: List<String>,
        isVirtual: (String) -> Boolean
    ): Boolean {
        if (itemIds.isEmpty()) return false
        val virtualCount = itemIds.count { id -> id.isNotBlank() && isVirtual(id) }
        return virtualCount >= 3 && itemIds.size <= 6
    }

    /** Drop virtual hub siblings so they cannot linger as mapped-folder kids. */
    fun <T> withoutVirtualHubRows(
        items: List<T>,
        id: (T) -> String,
        isVirtual: (String) -> Boolean
    ): List<T> = items.filterNot { row ->
        val rowId = id(row)
        rowId.isNotBlank() && isVirtual(rowId)
    }

    /**
     * Win CloudViewModel listingLoadGeneration: stale Refresh / navigate-away must not
     * apply (including empty) over a newer in-flight load.
     */
    fun shouldApplyListingResult(
        loadGen: Int,
        currentGen: Int,
        listedFolderId: String?,
        folderId: String
    ): Boolean {
        if (loadGen != currentGen) return false
        if (folderId.isBlank()) return false
        return listedFolderId != null && listedFolderId.equals(folderId, ignoreCase = true)
    }

    /**
     * FTD2: mapped listing must keep Cloud inventory ids when Api/Soft Ready is empty
     * or disk-first. Append inventory rows whose leaf is missing so CML1 union stamps Both
     * and Cloud look does not hide LocalOnly provisional twins.
     */
    fun <T> fillMissingCloudInventoryRows(
        current: List<T>?,
        inventory: Iterable<T>?,
        nameOf: (T) -> String,
        isFolderOf: (T) -> Boolean
    ): List<T> {
        val merged = current?.toMutableList() ?: mutableListOf()
        if (inventory == null) return merged
        val seen = HashSet<String>()
        for (row in merged) {
            val leaf = nameOf(row).trim()
            if (leaf.isEmpty()) continue
            seen.add((if (isFolderOf(row)) "d:" else "f:") + leaf.lowercase())
        }
        for (row in inventory) {
            val leaf = nameOf(row).trim()
            if (leaf.isEmpty()) continue
            val key = (if (isFolderOf(row)) "d:" else "f:") + leaf.lowercase()
            if (!seen.add(key)) continue
            merged.add(row)
        }
        return merged
    }
}
