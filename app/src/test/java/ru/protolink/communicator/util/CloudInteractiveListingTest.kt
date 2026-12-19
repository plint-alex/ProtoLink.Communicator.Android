package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import com.google.gson.JsonPrimitive
import org.junit.Test
import ru.protolink.communicator.data.CloudCodes
import ru.protolink.communicator.data.api.EntityDto
import ru.protolink.communicator.data.api.EntityValueDto
import ru.protolink.communicator.sync.model.SyncItemMeta
import java.time.Instant

/**
 * Win-parity CloudInteractiveListing — listing diverge FAIL class
 * (only-web structural folders never painted; heal twin junk count).
 */
class CloudInteractiveListingTest {

    private val nameType = CloudCodes.NAME_TYPE_ID

    private fun named(id: String, code: String, name: String, update: String? = null) = EntityDto(
        id = id,
        code = code,
        updateTime = update,
        values = listOf(
            EntityValueDto(
                value = JsonPrimitive(name),
                parents = listOf(nameType)
            )
        )
    )

    @Test
    fun resolveRowName_prefersNameSlot() {
        val e = named("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", CloudCodes.CLOUD_FOLDER, "dev ops")
        assertThat(CloudInteractiveListing.resolveRowName(e)).isEqualTo("dev ops")
    }

    @Test
    fun resolveRowName_usesSyncMetaLeafWhenSynthetic() {
        val id = "321b20bd-8c27-4621-beb1-c8dd63bdaa50"
        val e = EntityDto(id = id, code = CloudCodes.CLOUD_FOLDER, values = null)
        val synthetic = EntityMeta.fallbackName(id, CloudCodes.CLOUD_FOLDER)
        assertThat(CloudInteractiveListing.isSyntheticDisplayName(e, synthetic)).isTrue()
        val name = CloudInteractiveListing.resolveRowName(e) { remote ->
            if (remote.equals(id, ignoreCase = true)) "dev ops" else null
        }
        assertThat(name).isEqualTo("dev ops")
    }

    @Test
    fun resolveRowName_fallsBackToShortPlaceholder_whenNoValuesOrMeta_csf1() {
        val id = "99999999-8888-7777-6666-555555555555"
        val e = EntityDto(id = id, code = CloudCodes.CLOUD_FOLDER, values = null)
        val name = CloudInteractiveListing.resolveRowName(e) { null }
        assertThat(name).isEqualTo(CloudInteractiveListing.unresolvedFolderUiPlaceholder(id))
        assertThat(CloudInteractiveListing.isSyntheticDisplayName(e, name)).isFalse()
        assertThat(CloudInteractiveListing.isSyntheticFolderUiLabel(id, name)).isFalse()
        assertThat(name.lowercase()).doesNotContain("folder-")
    }

    @Test
    fun sanitizeFolderUiName_rejectsSyntheticAndBareGuid_csf1() {
        val id = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val placeholder = CloudInteractiveListing.unresolvedFolderUiPlaceholder(id)
        assertThat(CloudInteractiveListing.sanitizeFolderUiName(id, "Docs")).isEqualTo("Docs")
        assertThat(
            CloudInteractiveListing.sanitizeFolderUiName(id, "folder-${id.replace("-", "")}")
        ).isEqualTo(placeholder)
        assertThat(CloudInteractiveListing.sanitizeFolderUiName(id, id)).isEqualTo(placeholder)
        assertThat(
            CloudInteractiveListing.sanitizeFolderUiName(id, id.replace("-", ""))
        ).isEqualTo(placeholder)
        assertThat(
            CloudInteractiveListing.isSyntheticFolderUiLabel(
                id,
                "folder-${id.replace("-", "")}"
            )
        ).isTrue()
        assertThat(CloudInteractiveListing.isSyntheticFolderUiLabel(id, id)).isTrue()
    }

    @Test
    fun resolveRowName_fileStillUsesSynthetic_whenNoValuesOrMeta() {
        val id = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
        val e = EntityDto(id = id, code = CloudCodes.CLOUD_FILE, values = null)
        val name = CloudInteractiveListing.resolveRowName(e) { null }
        assertThat(name).isEqualTo("file-${id.replace("-", "")}")
        assertThat(CloudInteractiveListing.isSyntheticDisplayName(e, name)).isTrue()
    }

    @Test
    fun listingComparator_foldersFirstThenNewerThenName() {
        data class Row(val folder: Boolean, val t: Long, val n: String)
        val rows = listOf(
            Row(false, 100, "z.txt"),
            Row(true, 50, "films"),
            Row(true, 80, "ef commands"),
            Row(true, 80, "docusign"),
            Row(false, 200, "a.txt")
        )
        val sorted = rows.sortedWith(
            CloudInteractiveListing.listingComparator({ it.folder }, { it.t }, { it.n })
        )
        assertThat(sorted.map { it.n }).containsExactly(
            "docusign", "ef commands", "films", "a.txt", "z.txt"
        ).inOrder()
    }

    @Test
    fun buildSoftReadyRows_filtersParentAndOrdersFoldersFirst() {
        val folder = "898c1453-4034-4b9f-96f6-430b4ceca476"
        val kids = listOf(
            SyncItemMeta("m", "f1", folder, "z.txt", false, 1, Instant.parse("2026-11-18T12:00:00Z")),
            SyncItemMeta("m", "d1", folder, "dev ops", true, 0, Instant.parse("2026-11-17T02:44:38Z")),
            SyncItemMeta("m", "d2", folder, "ef commands", true, 0, Instant.parse("2026-11-17T02:44:39Z")),
            SyncItemMeta("m", "other", "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb", "skip", true, 0, null)
        )
        val rows = CloudInteractiveListing.buildSoftReadyRows(folder, kids, maxRows = 80)
        assertThat(rows.map { it.name }).containsExactly("ef commands", "dev ops", "z.txt").inOrder()
        assertThat(rows).hasSize(3)
    }

    @Test
    fun dedupeById_keepsFirst() {
        val items = listOf("A" to 1, "a" to 2, "b" to 3)
        val deduped = CloudInteractiveListing.dedupeById(items) { it.first }
        assertThat(deduped.map { it.second }).containsExactly(1, 3).inOrder()
    }

    @Test
    fun folderChildCount_ignoresCloudFiles() {
        val kids = listOf(
            named("1", CloudCodes.CLOUD_FOLDER, "dev ops"),
            named("2", CloudCodes.CLOUD_FOLDER, "docusign"),
            named("3", CloudCodes.CLOUD_FILE, "junk.txt"),
            named("4", CloudCodes.CLOUD_FILE, "more.txt")
        )
        assertThat(CloudInteractiveListing.folderChildCount(kids)).isEqualTo(2)
    }

    @Test
    fun folderChildCount_prefersFolderRichCanonicalOverJunkTwin() {
        // Live: twin 0bc549dd ~132 files vs 898c1453 ~24 folders — raw .size wrongly picks twin.
        val twinKids = (1..132).map {
            named("t$it", CloudCodes.CLOUD_FILE, "junk-$it.txt")
        }
        val canonicalKids = (1..24).map {
            named("c$it", CloudCodes.CLOUD_FOLDER, "folder-$it")
        } + (1..21).map {
            named("f$it", CloudCodes.CLOUD_FILE, "file-$it.txt")
        }
        assertThat(CloudInteractiveListing.folderChildCount(twinKids)).isEqualTo(0)
        assertThat(CloudInteractiveListing.folderChildCount(canonicalKids)).isEqualTo(24)
        assertThat(CloudInteractiveListing.folderChildCount(canonicalKids))
            .isGreaterThan(CloudInteractiveListing.folderChildCount(twinKids))
    }

    @Test
    fun interactiveListing_pagesCoverMyNotesFolderScale() {
        // FAIL: MaxPages=1 Take=80 dropped structural folders past API CreationTime page.
        assertThat(CloudInteractiveListing.PAGE_SIZE).isEqualTo(80)
        assertThat(CloudInteractiveListing.MAX_PAGES).isEqualTo(5)
        assertThat(CloudInteractiveListing.MAX_ROWS).isEqualTo(400)
        assertThat(CloudInteractiveListing.MAX_ROWS).isAtLeast(115)
    }

    @Test
    fun multiPageFetch_thenFoldersFirst_keepsStructuralFoldersPastFirst80() {
        // Simulate API OrderBy CreationTime (newest files first) across 2×80 pages.
        val files = (1..86).map { i ->
            named(
                "f%08d-aaaa-4aaa-8aaa-aaaaaaaaaaaa".format(i),
                CloudCodes.CLOUD_FILE,
                "junk-$i.txt",
                update = "2026-11-19T15:00:%02dZ".format(i % 60)
            )
        }
        val folders = listOf("dev ops", "docusign", "ef commands", "films").mapIndexed { i, n ->
            named(
                "d%08d-bbbb-4bbb-8bbb-bbbbbbbbbbbb".format(i + 1),
                CloudCodes.CLOUD_FOLDER,
                n,
                update = "2026-11-17T02:44:%02dZ".format(i)
            )
        }
        val apiOrder = files + folders // first page = 80 files; folders on page 2
        val page1 = apiOrder.take(CloudInteractiveListing.PAGE_SIZE)
        val page2 = apiOrder.drop(CloudInteractiveListing.PAGE_SIZE)
            .take(CloudInteractiveListing.PAGE_SIZE)
        assertThat(page1.none { it.code == CloudCodes.CLOUD_FOLDER }).isTrue()
        val fetched = page1 + page2
        data class Row(val id: String, val name: String, val folder: Boolean, val t: Long)
        val painted = fetched.map {
            Row(
                it.id,
                CloudInteractiveListing.resolveRowName(it),
                it.code == CloudCodes.CLOUD_FOLDER,
                parseUpdateMillis(it.updateTime)
            )
        }.sortedWith(
            CloudInteractiveListing.listingComparator({ it.folder }, { it.t }, { it.name })
        )
        assertThat(painted.map { it.name }).containsAtLeast("dev ops", "docusign", "ef commands", "films")
        assertThat(painted.count { it.folder }).isEqualTo(4)
        // Truncated first page alone would have dropped all folders:
        assertThat(page1.map { CloudInteractiveListing.resolveRowName(it) })
            .containsNoneOf("dev ops", "docusign", "ef commands")
    }

    @Test
    fun mergeHydrateById_keepsLightFoldersWhenHydrateShorter() {
        data class Row(val id: String, val name: String)
        val light = listOf(
            Row("d1", "dev ops"),
            Row("d2", "docusign"),
            Row("f1", "file-1")
        )
        val hydrated = listOf(Row("f1", "file-1-named"), Row("d1", "dev ops"))
        val merged = CloudInteractiveListing.mergeHydrateById(
            light,
            hydrated,
            id = { it.id },
            merge = { _, h -> h }
        )
        assertThat(merged.map { it.name }).containsExactly("dev ops", "docusign", "file-1-named").inOrder()
    }

    @Test
    fun healRichnessScore_nearCloneJunkTwinLosesToCanonical() {
        // Live ADY-LX9: twin ≈29 folders + 86 dumps vs 898 ≈28 folders + 25 files.
        val twin = CloudInteractiveListing.healRichnessScore(29, 86)
        val canonical = CloudInteractiveListing.healRichnessScore(28, 25)
        assertThat(canonical).isGreaterThan(twin)
        assertThat(CloudInteractiveListing.healRichnessScore(24, 0))
            .isGreaterThan(CloudInteractiveListing.healRichnessScore(0, 132))
    }

    @Test
    fun preferApiOrSoftReady_emptyBrowseUsesSoftReadyStructural() {
        // CLOUD_BROWSE_EMPTY_DESPITE_API_KIDS: values-light empty / timeout while Api has kids —
        // Soft Ready meta for canonical 898 must paint structural folders (not lasting 0 items).
        val folder = "898c1453-4034-4b9f-96f6-430b4ceca476"
        val soft = CloudInteractiveListing.buildSoftReadyRows(
            folderRemoteId = folder,
            children = listOf(
                SyncItemMeta("m", "d1", folder, "dev ops", true, 0, Instant.parse("2026-11-17T02:44:38Z")),
                SyncItemMeta("m", "d2", folder, "docusign", true, 0, Instant.parse("2026-11-17T02:44:39Z")),
                SyncItemMeta("m", "d3", folder, "ef commands", true, 0, Instant.parse("2026-11-17T02:44:40Z"))
            ),
            maxRows = CloudInteractiveListing.MAX_ROWS
        )
        val painted = CloudInteractiveListing.preferApiOrSoftReady(emptyList(), soft)
        assertThat(painted.map { it.name }).containsAtLeast("dev ops", "docusign", "ef commands")
        assertThat(CloudInteractiveListing.preferApiOrSoftReady(soft.take(1), soft)).hasSize(1)
        // AT-FPI1-5: sparse Api under CloudRoot keeps richer Soft Ready maps.
        val sparseApi = soft.take(1)
        val richerSoft = CloudInteractiveListing.preferApiOrSoftReady(
            sparseApi,
            soft,
            preferRicherSoftWhenApiSparse = true
        )
        assertThat(richerSoft).hasSize(soft.size)
        assertThat(
            CloudInteractiveListing.preferApiOrSoftReady(
                sparseApi,
                soft,
                preferRicherSoftWhenApiSparse = false
            )
        ).hasSize(1)
    }

    @Test
    fun buildSoftReadyRowsFromMappings_cloudRootPaintsMappedFolders() {
        // AT-CTV1 Android: empty My Cloud GetEntities must Soft Ready map kids (Locations already show).
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val notes = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val atmap = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val rows = CloudInteractiveListing.buildSoftReadyRowsFromMappings(
            folderRemoteId = myCloud,
            mappings = listOf(notes to "ProtoLinkNotes", atmap to "ATMAP3existingtest"),
            knownCloudRootIds = setOf(myCloud),
            maxRows = CloudInteractiveListing.MAX_ROWS,
            myCloudRootId = myCloud,
            folderCode = "CloudRoot"
        )
        assertThat(rows.map { it.name }).containsExactly("ATMAP3existingtest", "ProtoLinkNotes").inOrder()
        assertThat(rows.all { it.isFolder }).isTrue()
        assertThat(
            CloudInteractiveListing.buildSoftReadyRowsFromMappings(
                folderRemoteId = notes,
                mappings = listOf(notes to "ProtoLinkNotes"),
                knownCloudRootIds = setOf(myCloud),
                maxRows = 80,
                myCloudRootId = myCloud
            )
        ).isEmpty()
    }

    @Test
    fun isCloudRootForMappingSoftReady_myCloudAndKnown() {
        val my = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        assertThat(
            CloudInteractiveListing.isCloudRootForMappingSoftReady(my, setOf(my), my, null)
        ).isTrue()
        assertThat(
            CloudInteractiveListing.isCloudRootForMappingSoftReady(
                "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                setOf(my),
                my,
                null
            )
        ).isFalse()
        assertThat(
            CloudInteractiveListing.isCloudRootForMappingSoftReady(
                "cccccccc-cccc-4ccc-8ccc-cccccccccccc",
                emptySet(),
                null,
                "CloudRoot"
            )
        ).isTrue()
    }

    @Test
    fun shouldApplyListingResult_rejectsStaleOrNavigatedAway() {
        assertThat(
            CloudInteractiveListing.shouldApplyListingResult(1, 2, "898", "898")
        ).isFalse()
        assertThat(
            CloudInteractiveListing.shouldApplyListingResult(1, 1, "other", "898")
        ).isFalse()
        assertThat(
            CloudInteractiveListing.shouldApplyListingResult(3, 3, "898", "898")
        ).isTrue()
    }

    @Test
    fun mergeHydrateUnionById_softReadyGainsApiKids() {
        data class Row(val id: String, val name: String)
        val softReady = listOf(Row("d1", "dev ops"), Row("d2", "docusign"))
        val hydrated = listOf(
            Row("d1", "dev ops"),
            Row("d2", "docusign"),
            Row("d3", "ef commands"),
            Row("f1", "note.txt")
        )
        val merged = CloudInteractiveListing.mergeHydrateUnionById(
            softReady,
            hydrated,
            id = { it.id },
            merge = { _, h -> h }
        )
        assertThat(merged.map { it.name })
            .containsAtLeast("dev ops", "docusign", "ef commands", "note.txt")
        // Shorter hydrate must not drop soft-ready-only folders:
        val partial = CloudInteractiveListing.mergeHydrateUnionById(
            softReady,
            listOf(Row("d1", "dev ops")),
            id = { it.id },
            merge = { _, h -> h }
        )
        assertThat(partial.map { it.name }).containsExactly("dev ops", "docusign").inOrder()
    }

    @Test
    fun looksLikeHubChromeListing_detectsHubSiblingsNotMappedKids() {
        // Live FAIL: MyNotesFolder crumb + 5 hub rows (Моё облако/Фото/Shared/Recent).
        val hubIds = listOf(
            "cloud-root-id",
            "photos-lib-id",
            CloudVirtualNodes.SHARED_WITH_ME_ID,
            CloudVirtualNodes.SHARED_BY_ME_ID,
            CloudVirtualNodes.RECENT_ID
        )
        assertThat(
            CloudInteractiveListing.looksLikeHubChromeListing(hubIds, CloudVirtualNodes::isVirtual)
        ).isTrue()
        val mappedKids = listOf("d1", "d2", "d3", "f1", "f2", "f3", "f4")
        assertThat(
            CloudInteractiveListing.looksLikeHubChromeListing(mappedKids, CloudVirtualNodes::isVirtual)
        ).isFalse()
    }

    @Test
    fun withoutVirtualHubRows_andHydrate_doesNotKeepHubChromeAsMappedKids() {
        // CLOUD_BROWSE_HUB_CHROME_INSTEAD_OF_MAP_KIDS: hydrate must not union hub chrome
        // left in state with Api kids — detect hub shape and discard light entirely
        // (My Cloud/Photos are non-virtual; strip-virtual alone leaves them).
        data class Row(val id: String, val name: String)
        val staleHub = listOf(
            Row("cloud-root", "Моё облако"),
            Row("photos", "Фото"),
            Row(CloudVirtualNodes.SHARED_WITH_ME_ID, "Доступные мне"),
            Row(CloudVirtualNodes.SHARED_BY_ME_ID, "Я поделился"),
            Row(CloudVirtualNodes.RECENT_ID, "Недавние")
        )
        assertThat(
            CloudInteractiveListing.looksLikeHubChromeListing(
                staleHub.map { it.id },
                CloudVirtualNodes::isVirtual
            )
        ).isTrue()
        val light = if (CloudInteractiveListing.looksLikeHubChromeListing(
                staleHub.map { it.id },
                CloudVirtualNodes::isVirtual
            )
        ) {
            emptyList()
        } else {
            CloudInteractiveListing.withoutVirtualHubRows(
                staleHub,
                id = { it.id },
                isVirtual = CloudVirtualNodes::isVirtual
            )
        }
        val hydrated = listOf(
            Row("d1", "dev ops"),
            Row("d2", "docusign"),
            Row("d3", "ef commands")
        )
        val merged = CloudInteractiveListing.mergeHydrateUnionById(
            light,
            hydrated,
            id = { it.id },
            merge = { _, h -> h }
        )
        assertThat(merged.map { it.name })
            .containsExactly("dev ops", "docusign", "ef commands").inOrder()
        assertThat(merged.map { it.name })
            .containsNoneOf("Моё облако", "Фото", "Доступные мне", "Я поделился", "Недавние")
        assertThat(
            CloudInteractiveListing.looksLikeHubChromeListing(
                merged.map { it.id },
                CloudVirtualNodes::isVirtual
            )
        ).isFalse()
    }

    @Test
    fun softReadyNavigate_replacesHubChromeWithMappedStructural() {
        // beginFolderListingLoad Soft Ready: hub chrome must not last after open map 898.
        val folder = "898c1453-4034-4b9f-96f6-430b4ceca476"
        val hubIds = listOf(
            "cloud-root",
            CloudVirtualNodes.SHARED_WITH_ME_ID,
            CloudVirtualNodes.SHARED_BY_ME_ID,
            CloudVirtualNodes.RECENT_ID
        )
        assertThat(
            CloudInteractiveListing.looksLikeHubChromeListing(hubIds, CloudVirtualNodes::isVirtual)
        ).isTrue()
        val soft = CloudInteractiveListing.buildSoftReadyRows(
            folderRemoteId = folder,
            children = listOf(
                SyncItemMeta("m", "d1", folder, "dev ops", true, 0, Instant.parse("2026-11-17T02:44:38Z")),
                SyncItemMeta("m", "d2", folder, "docusign", true, 0, Instant.parse("2026-11-17T02:44:39Z")),
                SyncItemMeta("m", "d3", folder, "ef commands", true, 0, Instant.parse("2026-11-17T02:44:40Z"))
            ),
            maxRows = CloudInteractiveListing.MAX_ROWS
        )
        // Soft Ready replaces hub (prefer Soft when navigating before Api Ready).
        val painted = CloudInteractiveListing.preferApiOrSoftReady(emptyList(), soft)
        assertThat(painted.map { it.name }).containsAtLeast("dev ops", "docusign", "ef commands")
        assertThat(
            CloudInteractiveListing.looksLikeHubChromeListing(
                painted.map { it.id },
                CloudVirtualNodes::isVirtual
            )
        ).isFalse()
    }

    @Test
    fun mergeMappedLocalUnion_localOnly_cloudOnly_both() {
        data class Row(val name: String, val isFolder: Boolean)
        val cloud = listOf(
            Row("both.txt", false),
            Row("cloud-only.md", false),
            Row("SharedFolder", true)
        )
        val local = listOf(
            CloudInteractiveListing.LocalDiskChild("both.txt", false),
            CloudInteractiveListing.LocalDiskChild("local-only.bin", false),
            CloudInteractiveListing.LocalDiskChild("LocalFolder", true)
        )
        val merged = CloudInteractiveListing.mergeMappedLocalUnion(
            cloudRows = cloud,
            nameOf = { it.name },
            isFolderOf = { it.isFolder },
            localChildren = local
        )
        assertThat(merged).hasSize(5)
        assertThat(
            merged.any {
                it.leafName == "both.txt" &&
                    it.presence == CloudInteractiveListing.CloudPresenceKind.Both &&
                    it.cloudRow != null &&
                    it.local != null
            }
        ).isTrue()
        assertThat(
            merged.any {
                it.leafName == "cloud-only.md" &&
                    it.presence == CloudInteractiveListing.CloudPresenceKind.CloudOnly
            }
        ).isTrue()
        assertThat(
            merged.any {
                it.leafName == "local-only.bin" &&
                    it.presence == CloudInteractiveListing.CloudPresenceKind.LocalOnly &&
                    it.cloudRow == null
            }
        ).isTrue()
        assertThat(
            merged.any {
                it.leafName == "LocalFolder" &&
                    it.isFolder &&
                    it.presence == CloudInteractiveListing.CloudPresenceKind.LocalOnly
            }
        ).isTrue()
    }

    @Test
    fun provisionalLocalId_stableAndDetectable() {
        val a = CloudInteractiveListing.provisionalLocalId("Protolink.ru/docs")
        val b = CloudInteractiveListing.provisionalLocalId("Protolink.ru\\docs")
        assertThat(a).isEqualTo(b)
        assertThat(CloudInteractiveListing.isProvisionalLocalId(a)).isTrue()
        assertThat(CloudInteractiveListing.isProvisionalLocalId("898c1453-4034-4b9f-96f6-430b4ceca476"))
            .isFalse()
        assertThat(CloudInteractiveListing.presenceGlyph(CloudInteractiveListing.CloudPresenceKind.LocalOnly))
            .isEqualTo("⌂")
        assertThat(CloudInteractiveListing.presenceLabel(CloudInteractiveListing.CloudPresenceKind.CloudOnly))
            .isEqualTo("Cloud only")
    }

    @Test
    fun folderTreeChrome_fpi1_fourDistinctStates() {
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                underSyncMap = false
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Local)
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                underSyncMap = false
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Cloud)
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.Both,
                underSyncMap = true
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Mapped)
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                underSyncMap = true
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                underSyncMap = true
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)

        assertThat(
            CloudInteractiveListing.folderTreeChromeLabel(
                CloudInteractiveListing.FolderTreeChromeKind.Local
            )
        ).isEqualTo("Local")
        assertThat(
            CloudInteractiveListing.folderTreeChromeLabel(
                CloudInteractiveListing.FolderTreeChromeKind.Cloud
            )
        ).isEqualTo("Cloud")
        assertThat(
            CloudInteractiveListing.folderTreeChromeLabel(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped
            )
        ).isEqualTo("Mapped")
        assertThat(
            CloudInteractiveListing.folderTreeChromeLabel(
                CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced
            )
        ).isEqualTo("Mapped · not synced")

        assertThat(
            CloudInteractiveListing.folderTreeChromeGlyph(
                CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced
            )
        ).isEqualTo("⇅")
        assertThat(
            CloudInteractiveListing.folderTreeChromeLabel(
                CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced
            )
        ).isNotEqualTo(
            CloudInteractiveListing.folderTreeChromeLabel(
                CloudInteractiveListing.FolderTreeChromeKind.Local
            )
        )
    }

    @Test
    fun folderTreeChrome_snl1_propagateUnderMapAndParentRollup() {
        // Soft Ready leak: LocalOnly kid under Mapped parent without stamped underMap.
        val depths = listOf(0, 1, 1)
        val stamped = listOf(true, false, false)
        val under = CloudInteractiveListing.propagateUnderSyncMapByDepth(depths, stamped)
        assertThat(under[0]).isTrue()
        assertThat(under[1]).isTrue()
        assertThat(under[2]).isTrue()

        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                under[1]
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)

        val base = listOf(
            CloudInteractiveListing.FolderTreeChromeKind.Mapped,
            CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced,
            CloudInteractiveListing.FolderTreeChromeKind.Mapped
        )
        val rolled = CloudInteractiveListing.applyFolderTreeChromeRollup(depths, base)
        assertThat(rolled[0]).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)
        assertThat(rolled[1]).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)
        assertThat(rolled[2]).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Mapped)

        // AT-SNL1-4: unmapped Local parent with Local kids stays Local.
        assertThat(
            CloudInteractiveListing.rollupFolderTreeChrome(
                CloudInteractiveListing.FolderTreeChromeKind.Local,
                listOf(
                    CloudInteractiveListing.FolderTreeChromeKind.Local,
                    CloudInteractiveListing.FolderTreeChromeKind.Local
                )
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Local)

        // Synced parent with only Mapped kids stays Mapped.
        assertThat(
            CloudInteractiveListing.rollupFolderTreeChrome(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                listOf(
                    CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                    CloudInteractiveListing.FolderTreeChromeKind.Mapped
                )
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Mapped)

        // AT-FTM1-8 / MQI1: Mapped + Unknown kid → Unknown (not green).
        assertThat(
            CloudInteractiveListing.rollupFolderTreeChrome(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                listOf(
                    CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                    CloudInteractiveListing.FolderTreeChromeKind.Unknown
                )
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Unknown)

        // MQI1: Unknown wins over debt when both present.
        assertThat(
            CloudInteractiveListing.rollupFolderTreeChrome(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                listOf(
                    CloudInteractiveListing.FolderTreeChromeKind.Unknown,
                    CloudInteractiveListing.FolderTreeChromeKind.Local
                )
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Unknown)

        // CLOSED SNL1: Mapped + MappedNotSynced kid → MappedNotSynced.
        assertThat(
            CloudInteractiveListing.rollupFolderTreeChrome(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                listOf(
                    CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                    CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced
                )
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)
    }

    @Test
    fun folderTreeContentGlyph_rsc1_noStatusMarksDistinctShapes() {
        val note = CloudInteractiveListing.folderTreeContentGlyph(
            CloudInteractiveListing.FolderContentKind.Note
        )
        val mixed = CloudInteractiveListing.folderTreeContentGlyph(
            CloudInteractiveListing.FolderContentKind.NoteMixed
        )
        val plain = CloudInteractiveListing.folderTreeContentGlyph(
            CloudInteractiveListing.FolderContentKind.Plain
        )

        assertThat(note).isEqualTo("📄")
        assertThat(mixed).isEqualTo("📑")
        assertThat(plain).isEqualTo("📁")
        assertThat(setOf(note, mixed, plain)).hasSize(3)

        for (g in listOf(note, mixed, plain)) {
            assertThat(g).doesNotContain("⌂")
            assertThat(g).doesNotContain("☁")
            assertThat(g).doesNotContain("⇄")
            assertThat(g).doesNotContain("⇅")
        }

        val kinds = listOf(
            CloudInteractiveListing.FolderTreeChromeKind.Local,
            CloudInteractiveListing.FolderTreeChromeKind.Cloud,
            CloudInteractiveListing.FolderTreeChromeKind.Mapped,
            CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced,
            CloudInteractiveListing.FolderTreeChromeKind.Unknown
        )
        for (kind in kinds) {
            val plainFor = CloudInteractiveListing.folderTreePlainGlyphFor(kind)
            assertThat(plainFor).isEqualTo(CloudInteractiveListing.FOLDER_TREE_PLAIN_GLYPH)
            assertThat(plainFor).doesNotContain("⌂")
            assertThat(plainFor).doesNotContain("☁")
            assertThat(plainFor).doesNotContain("⇄")
            assertThat(plainFor).doesNotContain("⇅")
        }
    }

    @Test
    fun folderTreeStatusArgb_rsc1_colorMapDistinct() {
        assertThat(
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.Local,
                darkChrome = false
            )
        ).isEqualTo(CloudInteractiveListing.FOLDER_TREE_STATUS_LOCAL_ARGB)
        assertThat(
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.Cloud,
                darkChrome = false
            )
        ).isEqualTo(CloudInteractiveListing.FOLDER_TREE_STATUS_CLOUD_LIGHT_ARGB)
        assertThat(
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.Cloud,
                darkChrome = true
            )
        ).isEqualTo(CloudInteractiveListing.FOLDER_TREE_STATUS_CLOUD_DARK_ARGB)
        assertThat(
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                darkChrome = false
            )
        ).isEqualTo(CloudInteractiveListing.FOLDER_TREE_STATUS_MAPPED_ARGB)
        assertThat(
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced,
                darkChrome = false
            )
        ).isEqualTo(CloudInteractiveListing.FOLDER_TREE_STATUS_MAPPED_NOT_SYNCED_ARGB)

        val light = setOf(
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.Local, false
            ),
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.Cloud, false
            ),
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped, false
            ),
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced, false
            )
        )
        assertThat(light).hasSize(4)
    }

    @Test
    fun annotateCloudRootListingPresence_asc1_mappedAndLocalNotMuteCloud() {
        val mapped = CloudInteractiveListing.annotateCloudRootListingPresence(
            isMappedRoot = true,
            isLocalBrowse = false
        )
        // FSC1 Soft Ready Soft Only: SyncMapping Soft Ready Soft Only = Mapped (Both).
        assertThat(mapped.first).isEqualTo(CloudInteractiveListing.CloudPresenceKind.Both)
        assertThat(mapped.second).isTrue()
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(mapped.first, mapped.second)
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Mapped)
        assertThat(
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                darkChrome = false
            )
        ).isEqualTo(CloudInteractiveListing.FOLDER_TREE_STATUS_MAPPED_ARGB)
        // FTM1: under-map Unknown still Incomplete gray (not premature Mapped).
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.Unknown,
                underSyncMap = true
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Unknown)

        val local = CloudInteractiveListing.annotateCloudRootListingPresence(
            isMappedRoot = false,
            isLocalBrowse = true
        )
        assertThat(local.first).isEqualTo(CloudInteractiveListing.CloudPresenceKind.LocalOnly)
        assertThat(local.second).isFalse()
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(local.first, local.second)
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Local)
        assertThat(
            CloudInteractiveListing.folderTreeStatusArgb(
                CloudInteractiveListing.FolderTreeChromeKind.Local,
                darkChrome = false
            )
        ).isEqualTo(CloudInteractiveListing.FOLDER_TREE_STATUS_LOCAL_ARGB)

        val cloud = CloudInteractiveListing.annotateCloudRootListingPresence(
            isMappedRoot = false,
            isLocalBrowse = false
        )
        assertThat(cloud.first).isEqualTo(CloudInteractiveListing.CloudPresenceKind.CloudOnly)
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(cloud.first, cloud.second)
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Cloud)

        // CCB1: Cloud blue #1E88E5 (chip fill + solid); outline cooler blue; ≠ Unknown mute gray.
        assertThat(CloudInteractiveListing.FOLDER_TREE_STATUS_CLOUD_LIGHT_FILL_ARGB)
            .isNotEqualTo(CloudInteractiveListing.FOLDER_TREE_STATUS_UNKNOWN_ARGB)
        assertThat(CloudInteractiveListing.FOLDER_TREE_STATUS_CLOUD_LIGHT_OUTLINE_ARGB)
            .isNotEqualTo(CloudInteractiveListing.FOLDER_TREE_STATUS_UNKNOWN_ARGB)
        assertThat(CloudInteractiveListing.FOLDER_TREE_STATUS_CLOUD_ARGB)
            .isEqualTo(0xFF1E88E5.toInt())
        assertThat(CloudInteractiveListing.FOLDER_TREE_STATUS_CLOUD_LIGHT_ARGB)
            .isEqualTo(0xFF1E88E5.toInt())
        assertThat(CloudInteractiveListing.FOLDER_TREE_STATUS_CLOUD_DARK_ARGB)
            .isEqualTo(0xFF1E88E5.toInt())
        assertThat(CloudInteractiveListing.FOLDER_TREE_STATUS_CLOUD_LIGHT_FILL_ARGB)
            .isEqualTo(0xFF1E88E5.toInt())
        assertThat(CloudInteractiveListing.FOLDER_TREE_STATUS_CLOUD_LIGHT_OUTLINE_ARGB)
            .isEqualTo(0xFF1565C0.toInt())
        assertThat(CloudInteractiveListing.softReadyPresenceForMappedRoot())
            .isEqualTo(CloudInteractiveListing.CloudPresenceKind.Both)
    }

    @Test
    fun coalesceFolderTreePresence_asc1_bothNotWipedByCloudOnly() {
        assertThat(
            CloudInteractiveListing.coalesceFolderTreePresence(
                CloudInteractiveListing.CloudPresenceKind.Both,
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                isLocalBrowseId = false
            )
        ).isEqualTo(CloudInteractiveListing.CloudPresenceKind.Both)
    }

    @Test
    fun folderContentKind_rsc1_mapsQuickStoreDecide() {
        assertThat(
            CloudInteractiveListing.folderContentKindFromQuickStoreMode(
                ru.protolink.communicator.navigation.QuickStoreNotesPaneMode.NotesOnly
            )
        ).isEqualTo(CloudInteractiveListing.FolderContentKind.Note)
        assertThat(
            CloudInteractiveListing.folderContentKindFromQuickStoreMode(
                ru.protolink.communicator.navigation.QuickStoreNotesPaneMode.Both
            )
        ).isEqualTo(CloudInteractiveListing.FolderContentKind.NoteMixed)
        assertThat(
            CloudInteractiveListing.folderContentKindFromQuickStoreMode(
                ru.protolink.communicator.navigation.QuickStoreNotesPaneMode.HideNotes
            )
        ).isEqualTo(CloudInteractiveListing.FolderContentKind.Plain)

        assertThat(
            CloudInteractiveListing.folderTreeContentAutomationName(
                CloudInteractiveListing.FolderContentKind.Note,
                CloudInteractiveListing.FolderTreeChromeKind.Local
            )
        ).isEqualTo("Note · Local")
        assertThat(
            CloudInteractiveListing.folderTreeContentAutomationName(
                CloudInteractiveListing.FolderContentKind.Plain,
                CloudInteractiveListing.FolderTreeChromeKind.Unknown
            )
        ).isEqualTo("Folder")
    }

    @Test
    fun coalesceFolderTreePresence_fpi2_localNeverCloud() {
        assertThat(
            CloudInteractiveListing.coalesceFolderTreePresence(
                CloudInteractiveListing.CloudPresenceKind.Unknown,
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                isLocalBrowseId = true
            )
        ).isEqualTo(CloudInteractiveListing.CloudPresenceKind.LocalOnly)

        assertThat(
            CloudInteractiveListing.coalesceFolderTreePresence(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                isLocalBrowseId = false
            )
        ).isEqualTo(CloudInteractiveListing.CloudPresenceKind.LocalOnly)

        assertThat(
            CloudInteractiveListing.coalesceFolderTreePresence(
                CloudInteractiveListing.CloudPresenceKind.Unknown,
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                isLocalBrowseId = false
            )
        ).isEqualTo(CloudInteractiveListing.CloudPresenceKind.CloudOnly)

        assertThat(
            CloudInteractiveListing.infoPresenceLabel(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                underSyncMap = false
            )
        ).isEqualTo("Local")
        assertThat(
            CloudInteractiveListing.infoPresenceLabel(
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                underSyncMap = false
            )
        ).isEqualTo("Cloud")
        assertThat(
            CloudInteractiveListing.infoPresenceLabel(
                CloudInteractiveListing.CloudPresenceKind.Both,
                underSyncMap = true
            )
        ).isEqualTo("Mapped")
    }

    @Test
    fun needsSyncAttention_uam1_localOnlyUnderMapOnly() {
        assertThat(
            CloudInteractiveListing.needsSyncAttention(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                underSyncMap = true
            )
        ).isTrue()
        assertThat(
            CloudInteractiveListing.needsSyncAttention(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                underSyncMap = false
            )
        ).isFalse()
        assertThat(
            CloudInteractiveListing.needsSyncAttention(
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                underSyncMap = true
            )
        ).isFalse()
        assertThat(
            CloudInteractiveListing.needsSyncAttention(
                CloudInteractiveListing.CloudPresenceKind.Both,
                underSyncMap = true
            )
        ).isFalse()
        assertThat(CloudInteractiveListing.SYNC_ATTENTION_GLYPH).isEqualTo("!")
        assertThat(CloudInteractiveListing.SYNC_ATTENTION_AUTOMATION_NAME).isEqualTo("Needs sync")
        assertThat(CloudInteractiveListing.SYNC_ATTENTION_TOOLTIP)
            .contains("missing from cloud")
    }

    @Test
    fun showSyncAttentionForResolvedChrome_lna1_localNeverBangs() {
        // Local chrome + any debt/rollup flag ⇒ no bang (AT-UAM1-8).
        assertThat(
            CloudInteractiveListing.showSyncAttentionForResolvedChrome(
                CloudInteractiveListing.FolderTreeChromeKind.Local,
                attentionAfterRollup = true
            )
        ).isFalse()
        assertThat(
            CloudInteractiveListing.showSyncAttentionForResolvedChrome(
                CloudInteractiveListing.FolderTreeChromeKind.Local,
                attentionAfterRollup = false
            )
        ).isFalse()

        // LocalOnly-under-map paints MappedNotSynced — bang still allowed (CLOSED UAM1).
        assertThat(
            CloudInteractiveListing.showSyncAttentionForResolvedChrome(
                CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced,
                attentionAfterRollup = true
            )
        ).isTrue()
        assertThat(
            CloudInteractiveListing.showSyncAttentionForResolvedChrome(
                CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced,
                attentionAfterRollup = false
            )
        ).isFalse()

        assertThat(
            CloudInteractiveListing.showSyncAttentionForResolvedChrome(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                attentionAfterRollup = true
            )
        ).isTrue()

        val localChrome = CloudInteractiveListing.resolveFolderTreeChrome(
            CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            underSyncMap = false
        )
        assertThat(localChrome).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Local)
        val debtFlag = CloudInteractiveListing.needsSyncAttention(
            CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            underSyncMap = true
        )
        assertThat(debtFlag).isTrue()
        assertThat(
            CloudInteractiveListing.showSyncAttentionForResolvedChrome(localChrome, debtFlag)
        ).isFalse()

        val underMapChrome = CloudInteractiveListing.resolveFolderTreeChrome(
            CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            underSyncMap = true
        )
        assertThat(underMapChrome)
            .isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)
        assertThat(
            CloudInteractiveListing.showSyncAttentionForResolvedChrome(underMapChrome, debtFlag)
        ).isTrue()
    }

    @Test
    fun hasLocalOnlyFileDebt_uam1_ignoresFoldersAndMatchedFiles() {
        val locals = listOf(
            CloudInteractiveListing.LocalDiskChild("notes", isFolder = true),
            CloudInteractiveListing.LocalDiskChild("a.txt", isFolder = false),
            CloudInteractiveListing.LocalDiskChild("b.txt", isFolder = false)
        )
        assertThat(
            CloudInteractiveListing.hasLocalOnlyFileDebt(locals, listOf("a.txt", "b.txt", "notes"))
        ).isFalse()
        assertThat(
            CloudInteractiveListing.hasLocalOnlyFileDebt(locals, listOf("a.txt", "notes"))
        ).isTrue()
        assertThat(
            CloudInteractiveListing.hasLocalOnlyFileDebt(emptyList(), listOf("a.txt"))
        ).isFalse()
        assertThat(
            CloudInteractiveListing.hasLocalOnlyFileDebt(
                listOf(CloudInteractiveListing.LocalDiskChild("kid", isFolder = true)),
                cloudLeafNames = null
            )
        ).isFalse()
    }

    @Test
    fun applySyncAttentionRollup_uam1_fileDebtAndAncestorOr() {
        val depths = listOf(0, 1, 1)
        val rolled = CloudInteractiveListing.applySyncAttentionRollup(
            depths,
            listOf(false, true, false)
        )
        assertThat(rolled[0]).isTrue()
        assertThat(rolled[1]).isTrue()
        assertThat(rolled[2]).isFalse()

        val fileDebtOnly = CloudInteractiveListing.applySyncAttentionRollup(
            depths,
            listOf(true, false, false)
        )
        assertThat(fileDebtOnly[0]).isTrue()
        assertThat(fileDebtOnly[1]).isFalse()
        assertThat(fileDebtOnly[2]).isFalse()

        // AT-UAM1-3: LocalOnly folder kid self-debt/NeedsSyncAttention must bang the kid row
        // (ancestor-only debt left visible kids clear on 1.2.32).
        val treeSelf = CloudInteractiveListing.applySyncAttentionRollup(
            depths,
            listOf(true, true, false)
        )
        assertThat(treeSelf[0]).isTrue()
        assertThat(treeSelf[1]).isTrue()
        assertThat(treeSelf[2]).isFalse()

        val none = CloudInteractiveListing.applySyncAttentionRollup(
            depths,
            listOf(false, false, false)
        )
        assertThat(none[0]).isFalse()
        assertThat(none[1]).isFalse()
        assertThat(none[2]).isFalse()
    }

    @Test
    fun hasCachedDescendantSyncAttention_uam1_collapsedKids() {
        val parent = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
        val kidDebt = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
        val kidClear = "cccccccc-cccc-cccc-cccc-cccccccccccc"
        val children = mapOf(parent to listOf(kidDebt, kidClear))

        assertThat(
            CloudInteractiveListing.hasCachedDescendantSyncAttention(
                rootId = parent,
                childrenOf = { children[it] },
                nodeHasSelfAttention = { it.equals(kidDebt, ignoreCase = true) }
            )
        ).isTrue()
        assertThat(
            CloudInteractiveListing.hasCachedDescendantSyncAttention(
                rootId = parent,
                childrenOf = { children[it] },
                nodeHasSelfAttention = { false }
            )
        ).isFalse()
        assertThat(
            CloudInteractiveListing.hasCachedDescendantSyncAttention(
                rootId = "",
                childrenOf = { emptyList() },
                nodeHasSelfAttention = { true }
            )
        ).isFalse()
    }

    @Test
    fun applyCachedChromeRollupIfMapped_fsc1_collapsedEqualsExpanded() {
        // AT-FSC1-1/3: Mapped parent with LocalOnly-under-map kid in cache but not in visible
        // DFS (collapsed) must still paint MappedNotSynced — same as expanded visible rollup.
        val parent = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
        val localDebt = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
        val syncedKid = "cccccccc-cccc-cccc-cccc-cccccccccccc"
        val children = mapOf(parent to listOf(localDebt, syncedKid))
        val presence = mapOf(
            parent to CloudInteractiveListing.CloudPresenceKind.Both,
            localDebt to CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            syncedKid to CloudInteractiveListing.CloudPresenceKind.Both
        )
        val baseChromeOf: (String) -> CloudInteractiveListing.FolderTreeChromeKind = { id ->
            val p = presence[id] ?: CloudInteractiveListing.CloudPresenceKind.Unknown
            CloudInteractiveListing.resolveFolderTreeChrome(p, underSyncMap = true)
        }

        assertThat(
            CloudInteractiveListing.applyCachedChromeRollupIfMapped(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                parent,
                { children[it] },
                baseChromeOf
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)

        val depths = listOf(0, 1, 1)
        val base = listOf(
            CloudInteractiveListing.FolderTreeChromeKind.Mapped,
            CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced,
            CloudInteractiveListing.FolderTreeChromeKind.Mapped
        )
        val visibleRolled = CloudInteractiveListing.applyFolderTreeChromeRollup(depths, base)
        assertThat(visibleRolled[0])
            .isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)
        assertThat(
            CloudInteractiveListing.applyCachedChromeRollupIfMapped(
                visibleRolled[0],
                parent,
                { children[it] },
                baseChromeOf
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.MappedNotSynced)

        assertThat(
            CloudInteractiveListing.applyCachedChromeRollupIfMapped(
                CloudInteractiveListing.FolderTreeChromeKind.Mapped,
                parent,
                { listOf(syncedKid) },
                baseChromeOf
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Mapped)

        // AT-FSC1-2: SyncMapping Soft Ready Both → Mapped without Ensure*.
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.Both,
                underSyncMap = true
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Mapped)
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                underSyncMap = false
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Local)

        // FSC1 Soft Ready Soft Only Mapped + FTM1 under-map Unknown→gray (Incomplete kids).
        assertThat(CloudInteractiveListing.softReadyMappedRootChrome())
            .isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Mapped)
        assertThat(
            CloudInteractiveListing.resolveFolderTreeChrome(
                CloudInteractiveListing.CloudPresenceKind.Unknown,
                underSyncMap = true
            )
        ).isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Unknown)
        assertThat(
            CloudInteractiveListing.shouldPinMyCloudForSoftReadyTreeSeed(
                resolvedTreeRootId = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                myCloudRootId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                mappingCount = 1
            )
        ).isTrue()
        assertThat(
            CloudInteractiveListing.shouldPinMyCloudForSoftReadyTreeSeed(
                resolvedTreeRootId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                myCloudRootId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                mappingCount = 1
            )
        ).isFalse()
        assertThat(
            CloudInteractiveListing.shouldPinMyCloudForSoftReadyTreeSeed(
                resolvedTreeRootId = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                myCloudRootId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                mappingCount = 0
            )
        ).isFalse()

        // FSC1 Soft Ready Soft Only: empty Soft Ready cloud must not invent LocalOnly debt
        // (empty ∪ local → MappedNotSynced) over SyncMapping Mapped green.
        assertThat(CloudInteractiveListing.shouldSoftReadyUnionLocalUnderMapKids(0)).isFalse()
        assertThat(CloudInteractiveListing.shouldSoftReadyUnionLocalUnderMapKids(1)).isTrue()
        assertThat(CloudInteractiveListing.shouldSoftReadyUnionLocalUnderMapKids(3)).isTrue()
        // Soft Only remint2: softReadyPresence Soft Only Mapped stays Both (not Incomplete gray).
        assertThat(CloudInteractiveListing.softReadyPresenceForMappedRoot())
            .isEqualTo(CloudInteractiveListing.CloudPresenceKind.Both)
        assertThat(CloudInteractiveListing.softReadyMappedRootChrome())
            .isEqualTo(CloudInteractiveListing.FolderTreeChromeKind.Mapped)
    }

    @Test
    fun mergeMappedLocalFolderTreeKids_localOnly_cloudOnly_both_ignoresFiles() {
        val bothId = "11111111-2222-3333-4444-555555555555"
        val cloudId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val cloud = listOf(
            bothId to "SharedFolder",
            cloudId to "CloudOnlyFolder"
        )
        val local = listOf(
            CloudInteractiveListing.LocalDiskChild("SharedFolder", true),
            CloudInteractiveListing.LocalDiskChild("LocalOnlyFolder", true),
            CloudInteractiveListing.LocalDiskChild("local-only.bin", false)
        )
        val merged = CloudInteractiveListing.mergeMappedLocalFolderTreeKids(
            cloudFolderKids = cloud,
            localChildren = local,
            mapRelPrefix = "map-root"
        )
        assertThat(merged).hasSize(3)
        assertThat(
            merged.any {
                it.id == bothId &&
                    it.name == "SharedFolder" &&
                    it.presence == CloudInteractiveListing.CloudPresenceKind.Both
            }
        ).isTrue()
        assertThat(
            merged.any {
                it.id == cloudId &&
                    it.name == "CloudOnlyFolder" &&
                    it.presence == CloudInteractiveListing.CloudPresenceKind.CloudOnly
            }
        ).isTrue()
        val localOnly = merged.single { it.name == "LocalOnlyFolder" }
        assertThat(localOnly.presence)
            .isEqualTo(CloudInteractiveListing.CloudPresenceKind.LocalOnly)
        assertThat(CloudInteractiveListing.isProvisionalLocalId(localOnly.id)).isTrue()
        assertThat(localOnly.localRelativePath).isEqualTo("map-root/LocalOnlyFolder")
        assertThat(merged.none { it.name == "local-only.bin" }).isTrue()
    }

    @Test
    fun dedupeCloudFolderKidsByLeafName_ftd1_prefersApiOverProvisional() {
        val provisional = CloudInteractiveListing.provisionalLocalId("map/Agents")
        val apiId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val deduped = CloudInteractiveListing.dedupeCloudFolderKidsByLeafName(
            listOf(
                provisional to "Agents",
                apiId to "agents",
                "11111111-2222-3333-4444-555555555555" to "Other"
            )
        )
        assertThat(deduped).hasSize(2)
        assertThat(deduped.single { it.second.equals("Agents", ignoreCase = true) }.first)
            .isEqualTo(apiId)
        assertThat(deduped.none { it.first == provisional }).isTrue()
    }

    @Test
    fun mergeMappedLocalUnion_ftd1_contentsProvisionalPlusApiSameLeaf_oneRow() {
        // Live Android gap: mergeHydrateUnionById keeps provisional LocalOnly + Api by id;
        // contents union must still emit one leaf (PNG at_uam1_* twin under User_Test_1).
        data class Row(val id: String, val name: String, val isFolder: Boolean)
        val provisional = CloudInteractiveListing.provisionalLocalId(
            "User_Test_1/at_uam1_localonly_folder_test"
        )
        val apiId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val cloud = listOf(
            Row(provisional, "at_uam1_localonly_folder_test", true),
            Row(apiId, "at_uam1_localonly_folder_test", true),
            Row("11111111-2222-3333-4444-555555555555", "OtherFolder", true)
        )
        val local = listOf(
            CloudInteractiveListing.LocalDiskChild("at_uam1_localonly_folder_test", true),
            CloudInteractiveListing.LocalDiskChild("OtherFolder", true)
        )
        val merged = CloudInteractiveListing.mergeMappedLocalUnion(
            cloudRows = cloud,
            nameOf = { it.name },
            isFolderOf = { it.isFolder },
            localChildren = local,
            idOf = { it.id }
        )
        assertThat(merged).hasSize(2)
        val twinLeaf = merged.single { it.leafName == "at_uam1_localonly_folder_test" }
        assertThat(twinLeaf.presence)
            .isEqualTo(CloudInteractiveListing.CloudPresenceKind.Both)
        assertThat(twinLeaf.cloudRow?.id).isEqualTo(apiId)
        assertThat(merged.count { it.leafName == "at_uam1_localonly_folder_test" }).isEqualTo(1)
    }

    @Test
    fun dedupeCloudRowsByLeafName_ftd1_hydrateTwinPrefersApi() {
        data class Row(val id: String, val name: String)
        val provisional = CloudInteractiveListing.provisionalLocalId("map/debt")
        val apiId = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff"
        val deduped = CloudInteractiveListing.dedupeCloudRowsByLeafName(
            listOf(
                Row(provisional, "at_uam1_file_debt_test"),
                Row(apiId, "at_uam1_file_debt_test")
            ),
            nameOf = { it.name },
            idOf = { it.id }
        )
        assertThat(deduped).hasSize(1)
        assertThat(deduped[0].id).isEqualTo(apiId)
    }

    @Test
    fun mergeMappedLocalFolderTreeKids_ftd1_provisionalPlusApiSameLeaf_oneRow() {
        val provisional = CloudInteractiveListing.provisionalLocalId("map/Agents")
        val apiId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val merged = CloudInteractiveListing.mergeMappedLocalFolderTreeKids(
            cloudFolderKids = listOf(provisional to "Agents", apiId to "Agents"),
            localChildren = listOf(
                CloudInteractiveListing.LocalDiskChild("Agents", true)
            ),
            mapRelPrefix = "map"
        )
        assertThat(merged).hasSize(1)
        assertThat(merged[0].id).isEqualTo(apiId)
        assertThat(merged[0].name).isEqualTo("Agents")
        assertThat(merged[0].presence)
            .isEqualTo(CloudInteractiveListing.CloudPresenceKind.Both)
    }

    @Test
    fun mergeMappedLocalFolderTreeKids_ftd1_localOnlyStillOnce() {
        val merged = CloudInteractiveListing.mergeMappedLocalFolderTreeKids(
            cloudFolderKids = emptyList(),
            localChildren = listOf(
                CloudInteractiveListing.LocalDiskChild("UnsyncedNest", true)
            ),
            mapRelPrefix = "User_Test_1"
        )
        assertThat(merged).hasSize(1)
        assertThat(merged[0].name).isEqualTo("UnsyncedNest")
        assertThat(merged[0].presence)
            .isEqualTo(CloudInteractiveListing.CloudPresenceKind.LocalOnly)
        assertThat(CloudInteractiveListing.isProvisionalLocalId(merged[0].id)).isTrue()
    }

    @Test
    fun fillMissingCloudInventoryRows_ftd2_emptyLiveListingKeepsCacheCloudIds() {
        data class Row(val id: String, val name: String, val isFolder: Boolean)
        val cache = listOf(
            Row("ba38ca2c-47e4-477a-9b94-21a6edf5e768", "at_fic1_leaf_files_only_test", true),
            Row("f2ec9b84-a044-4e31-86e8-f0d7141ba9cd", "child_user_test_1", true)
        )
        val filled = CloudInteractiveListing.fillMissingCloudInventoryRows(
            emptyList<Row>(),
            cache,
            nameOf = { it.name },
            isFolderOf = { it.isFolder }
        )
        assertThat(filled).hasSize(2)
        assertThat(filled.map { it.name }).contains("at_fic1_leaf_files_only_test")
        assertThat(filled.none { CloudInteractiveListing.isProvisionalLocalId(it.id) }).isTrue()
    }

    @Test
    fun fillMissingCloudInventoryRows_ftd2_doesNotDuplicateLiveLeaf() {
        data class Row(val id: String, val name: String, val isFolder: Boolean)
        val liveId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val filled = CloudInteractiveListing.fillMissingCloudInventoryRows(
            listOf(Row(liveId, "roles", true)),
            listOf(
                Row("bbbbbbbb-cccc-dddd-eeee-ffffffffffff", "roles", true),
                Row("cccccccc-dddd-eeee-ffff-000000000000", "docs", true)
            ),
            nameOf = { it.name },
            isFolderOf = { it.isFolder }
        )
        assertThat(filled).hasSize(2)
        assertThat(filled.single { it.name == "roles" }.id).isEqualTo(liveId)
        assertThat(filled.map { it.name }).contains("docs")
    }

    private fun parseUpdateMillis(update: String?): Long {
        if (update.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(update).toEpochMilli() }.getOrDefault(0L)
    }
}
