package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.protolink.communicator.data.CloudListingDiskCache
import java.io.File
import java.util.UUID

/** FXC1 Android: expand/collapse UI-only; Refresh paints local DB including stored LocalOnly. */
class FolderTreeExpandCollapseRefreshLocalFxc1Test {
    @Test
    fun policy_expandAndRefresh_stayLocalOnly() {
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.ExpandLoadsChildren).isFalse()
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.ExpandRereadsLocalDb).isFalse()
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.ExpandStartsSync).isFalse()
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.RefreshStartsLiveFill).isFalse()
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.RefreshScansDisk).isFalse()
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.RefreshStartsSync).isFalse()
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.ListingPersistKeepsProvisionalLocalOnly).isTrue()
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.NameOpenKeepsExistingNav).isTrue()
    }

    @Test
    fun toggleFolderTreeExpand_doesNotEnsureOrReload() {
        val src = readRepoFile("ui", "MainViewModel.kt")
        val toggle = extractFun(src, "toggleFolderTreeExpand")
        assertThat(toggle).doesNotContain("ensureFolderTreeChildrenLoaded")
        assertThat(toggle).doesNotContain("getEntities")
        assertThat(toggle).doesNotContain("mappedSafFolderStoreKids")
        assertThat(toggle).doesNotContain("tryApplyFolderTreeChildrenFromLocalStore")
        assertThat(toggle).doesNotContain("loadCloudFolder")
        assertThat(toggle).doesNotContain("listMappedLocalDiskChildren")
        assertThat(toggle).contains("collapseBranch")
        assertThat(toggle).contains("folderTreeExpanded.add")
    }

    @Test
    fun refreshIcon_paintsLocalDb_doesNotLoadCloudFolder() {
        val screens = readRepoFile("ui", "Screens.kt")
        assertThat(screens).contains("vm.refreshCurrentFolderFromLocalDb()")
        assertThat(screens).doesNotContain(
            "state.breadcrumb.lastOrNull()?.first?.let { vm.loadCloudFolder(it) }"
        )

        val vm = readRepoFile("ui", "MainViewModel.kt")
        val paint = extractFun(vm, "refreshCurrentFolderFromLocalDb")
        assertThat(paint).doesNotContain("getEntities")
        assertThat(paint).doesNotContain("fillListingFromLiveInBackground")
        assertThat(paint).doesNotContain("loadCloudFolder")
        assertThat(paint).doesNotContain("refreshFolderTree")
        assertThat(paint).doesNotContain("applyMappedLocalUnion")
        assertThat(paint).doesNotContain("mappedSafFolderStoreKids")
        assertThat(paint).doesNotContain("listMappedLocalDiskChildren")
        assertThat(paint).contains("buildFxc1StoredListing")
        val stored = extractFun(vm, "buildFxc1StoredListing")
        assertThat(stored).contains("unionStoredListing")
        assertThat(stored).contains("collectFxc1StoredMetaChildren")
        assertThat(stored).doesNotContain("getEntities")
        assertThat(stored).doesNotContain("applyMappedLocalUnion")
        assertThat(stored).doesNotContain("mappedSafFolderStoreKids")
        val meta = extractFun(vm, "collectFxc1StoredMetaChildren")
        assertThat(meta).contains("isDirectChildRelativePath")
        assertThat(meta).doesNotContain("listMappedLocalDiskChildren")
    }

    @Test
    fun persistCloudListingDiskAsap_keepsProvisionalLocalOnly() {
        val vm = readRepoFile("ui", "MainViewModel.kt")
        val persist = extractFun(vm, "persistCloudListingDiskAsap")
        assertThat(persist).doesNotContain("!it.isLocalProvisional")
        assertThat(persist).doesNotContain("isProvisionalLocalId")
        assertThat(persist).contains("shouldPersistListingItem")
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.shouldPersistListingItem(false, false)).isTrue()
        assertThat(FolderTreeExpandCollapseRefreshLocalFxc1.shouldPersistListingItem(true, false)).isFalse()
    }

    @Test
    fun unionStoredListing_keepsMappedAndCombinedLocalOnlyIncludingFiles() {
        val cloudFolder = UUID.randomUUID().toString()
        val leftoverFolder = CloudInteractiveListing.provisionalLocalId("Agents")
        val leftoverFile = CloudInteractiveListing.provisionalLocalId("Agents/readme.txt")
        val utc = 1_704_196_800_000L

        val union = FolderTreeExpandCollapseRefreshLocalFxc1.unionStoredListing(
            listingCache = listOf(
                FolderTreeExpandCollapseRefreshLocalFxc1.StoredListingRow(
                    id = cloudFolder,
                    name = "CloudKid",
                    isFolder = true,
                    presence = "CloudOnly",
                    updateTimeUtcMillis = utc
                )
            ),
            boundMeta = emptyList(),
            storedLocalOnly = listOf(
                FolderTreeExpandCollapseRefreshLocalFxc1.StoredListingRow(
                    id = leftoverFolder,
                    name = "Agents",
                    isFolder = true,
                    presence = "LocalOnly",
                    isLocalProvisional = true,
                    relativePath = "Agents",
                    updateTimeUtcMillis = utc
                ),
                FolderTreeExpandCollapseRefreshLocalFxc1.StoredListingRow(
                    id = leftoverFile,
                    name = "readme.txt",
                    isFolder = false,
                    presence = "LocalOnly",
                    isLocalProvisional = true,
                    relativePath = "Agents/readme.txt",
                    updateTimeUtcMillis = utc
                )
            )
        )

        assertThat(union.any { it.id == cloudFolder }).isTrue()
        assertThat(union.any { it.id == leftoverFolder && it.isFolder }).isTrue()
        assertThat(union.any { it.id == leftoverFile && !it.isFolder }).isTrue()
    }

    @Test
    fun listingCache_roundTripsProvisionalLocalOnly() {
        val dir = File(
            System.getProperty("java.io.tmpdir"),
            "pl-fxc1-cache-${UUID.randomUUID()}"
        )
        dir.mkdirs()
        try {
            val cache = CloudListingDiskCache(dir)
            val folder = UUID.randomUUID().toString()
            val localId = CloudInteractiveListing.provisionalLocalId("leftover.txt")
            cache.saveAsap(
                folder,
                listOf(
                    CloudListingDiskCache.CachedListingItem(
                        id = localId,
                        name = "leftover.txt",
                        isFolder = false,
                        mimeType = "text/plain",
                        updateTimeUtcMillis = 200L,
                        presence = "LocalOnly",
                        isLocalProvisional = true,
                        localRelativePath = "leftover.txt"
                    )
                )
            )
            val loaded = cache.tryLoad(folder)
            assertThat(loaded).hasSize(1)
            assertThat(loaded[0].id).isEqualTo(localId)
            assertThat(loaded[0].presence).isEqualTo("LocalOnly")
            assertThat(loaded[0].isLocalProvisional).isTrue()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun storedMetaChildren_includeUnboundLocalOnlyByParentPath() {
        assertThat(
            FolderTreeExpandCollapseRefreshLocalFxc1.isDirectChildRelativePath(
                "User_Test_1/leftover.txt",
                "User_Test_1"
            )
        ).isTrue()
        assertThat(
            FolderTreeExpandCollapseRefreshLocalFxc1.isUnboundLocalOnly("")
        ).isTrue()
        assertThat(
            FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId("User_Test_1/leftover.txt", "")
        ).isEqualTo(CloudInteractiveListing.provisionalLocalId("User_Test_1/leftover.txt"))
        assertThat(
            FolderTreeExpandCollapseRefreshLocalFxc1.canMatchStoredChildrenByParentPath(
                isMappingRoot = false,
                parentRelativePath = ""
            )
        ).isFalse()
        assertThat(
            FolderTreeExpandCollapseRefreshLocalFxc1.canMatchStoredChildrenByParentPath(
                isMappingRoot = true,
                parentRelativePath = ""
            )
        ).isTrue()
    }

    @Test
    fun refresh_doesNotYankNavOrSafAfterLocalDbPaint() {
        val vm = readRepoFile("ui", "MainViewModel.kt")
        val paint = extractFun(vm, "refreshCurrentFolderFromLocalDb")
        assertThat(paint).contains("currentFolderId = folderId")
        assertThat(paint).contains("dropSiblingMappedRootKids")
        assertThat(paint).doesNotContain("ensureQuickStoreFolderTree")
        assertThat(paint).doesNotContain("tryOpenLastOpenFromListingDisk")
        assertThat(paint).doesNotContain("ensureCloudRoot")
        assertThat(paint).doesNotContain("detectFolderTreeContentKind")

        val ensure = extractFun(vm, "ensureQuickStoreFolderTree")
        assertThat(ensure).contains("shouldSkipQuickStoreNavYank")
        val skipAt = ensure.indexOf("shouldSkipQuickStoreNavYank")
        val lastOpenAt = ensure.indexOf("tryOpenLastOpenFromListingDisk")
        val cloudRootAt = ensure.indexOf("ensureCloudRoot")
        assertThat(skipAt).isAtLeast(0)
        assertThat(lastOpenAt).isGreaterThan(skipAt)
        assertThat(cloudRootAt).isGreaterThan(skipAt)

        val prefetch = extractFun(vm, "prefetchFolderTreeContentKind")
        assertThat(prefetch).contains("fxc1RefreshPaintActive")
        assertThat(prefetch).contains("detectMappedFolderTreeContentKindFromStore")

        val owns = extractFun(vm, "mappingOwnsSyn1Folder")
        assertThat(owns).contains("isProvisionalLocalId")
        assertThat(owns).contains("storedLocalOnlyId")

        val treeKids = extractFun(vm, "folderTreeMetaFolderKids")
        assertThat(treeKids).doesNotContain("parentProvisional || knowParentPath")
        assertThat(treeKids).contains("knowParentPath")
    }

    @Test
    fun localOnlyRefresh_dropsSiblingMappedRootKids() {
        val localOnly = CloudInteractiveListing.provisionalLocalId("fxc1_storeonly_folder_test")
        val nested = CloudInteractiveListing.provisionalLocalId(
            "fxc1_storeonly_folder_test/fxc1_nested_file_test.txt"
        )
        val siblingMap = "a0378af2-0fea-4c4e-8810-bccba579512f"
        val kept = FolderTreeExpandCollapseRefreshLocalFxc1.dropSiblingMappedRootKids(
            currentFolderId = localOnly,
            listingIds = listOf(nested, siblingMap, "atmap-root"),
            mappedRootIds = listOf(siblingMap, "atmap-root"),
            myCloudRootId = "my-cloud"
        )
        assertThat(kept).containsExactlyElementsIn(listOf(nested))
        assertThat(
            FolderTreeExpandCollapseRefreshLocalFxc1.shouldSkipQuickStoreNavYank(localOnly, false)
        ).isTrue()
        assertThat(
            FolderTreeExpandCollapseRefreshLocalFxc1.shouldSkipQuickStoreNavYank(null, false)
        ).isFalse()
        assertThat(
            FolderTreeExpandCollapseRefreshLocalFxc1.mappingOwnsProvisionalLocalOnly(
                folderId = localOnly,
                storedLocalOnlyIds = listOf(localOnly)
            )
        ).isTrue()
    }

    @Test
    fun nameOpen_staysLoadCloudFolder() {
        val vm = readRepoFile("ui", "MainViewModel.kt")
        val open = extractFun(vm, "openCloudFolderTreeRow")
        assertThat(open).contains("loadCloudFolder")
        val nav = extractFun(vm, "cloudNavigateTo")
        assertThat(nav).contains("loadCloudFolder")
        val load = extractFun(vm, "loadCloudFolder")
        assertThat(load).contains("isSyn1MappedFolderNav")
        assertThat(load).contains("paintMappedFolderFromLocalDb")
    }

    @Test
    fun fti1_incrementalPatchStays() {
        val src = readRepoFile("ui", "MainViewModel.kt")
        val core = extractFun(src, "rebuildFolderTreeRowsCore")
        assertThat(core).contains("FolderTreeRowPatch.reconcileById")
    }

    private fun readRepoFile(vararg parts: String): String {
        val rel = parts.joinToString(File.separator)
        val candidates = listOf(
            File("src/main/java/ru/protolink/communicator/$rel"),
            File("app/src/main/java/ru/protolink/communicator/$rel"),
            File("../app/src/main/java/ru/protolink/communicator/$rel")
        )
        val hit = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $rel from ${File(".").absolutePath}")
        return hit.readText()
    }

    private fun extractFun(src: String, name: String): String {
        val markers = listOf("fun $name(", "private fun $name(", "private suspend fun $name(")
        val start = markers.map { src.indexOf(it) }.firstOrNull { it >= 0 } ?: -1
        check(start >= 0) { "missing $name" }
        val brace = src.indexOf('{', start)
        check(brace > start)
        var depth = 0
        for (i in brace until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return src.substring(start, i + 1)
                }
            }
        }
        error("unclosed $name")
    }
}
