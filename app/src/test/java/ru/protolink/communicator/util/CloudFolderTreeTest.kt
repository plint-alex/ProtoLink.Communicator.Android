package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.protolink.communicator.data.CloudCodes

class CloudFolderTreeTest {
    @Test
    fun pickTreeRootId_prefersPhotosLibraryWhenOnTrail() {
        val hub = CloudVirtualNodes.HUB_ID
        val root = "11111111-1111-4111-8111-111111111111"
        val lib = "22222222-2222-4222-8222-222222222222"
        val day = "33333333-3333-4333-8333-333333333333"
        val crumbs = listOf(
            hub to null,
            root to CloudCodes.CLOUD_ROOT,
            lib to CloudCodes.CLOUD_FOLDER,
            day to CloudCodes.CLOUD_FOLDER
        )
        assertThat(
            CloudFolderTree.pickTreeRootId(crumbs, lib, CloudVirtualNodes::isVirtual)
        ).isEqualTo(lib)
    }

    @Test
    fun pickTreeRootId_prefersCloudRootWithoutPhotos() {
        val hub = CloudVirtualNodes.HUB_ID
        val root = "11111111-1111-4111-8111-111111111111"
        val folder = "22222222-2222-4222-8222-222222222222"
        val crumbs = listOf(
            hub to null,
            root to CloudCodes.CLOUD_ROOT,
            folder to CloudCodes.CLOUD_FOLDER
        )
        assertThat(
            CloudFolderTree.pickTreeRootId(crumbs, photosLibraryId = null, CloudVirtualNodes::isVirtual)
        ).isEqualTo(root)
    }

    @Test
    fun flatten_depthAndSelection() {
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val a = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val b = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val map = mapOf(
            root to listOf(CloudFolderTree.Node(a, "A"), CloudFolderTree.Node(b, "B")),
            a to emptyList(),
            b to emptyList()
        )
        val rows = CloudFolderTree.flatten(
            CloudFolderTree.Node(root, "Root"),
            map,
            selectedId = b
        )
        assertThat(rows).hasSize(3)
        assertThat(rows[0].depth).isEqualTo(0)
        assertThat(rows[2].selected).isTrue()
        assertThat(rows[2].id).isEqualTo(b)
    }

    @Test
    fun selectedFolderId_fileUsesParent() {
        val file = "ffffffff-ffff-4fff-8fff-ffffffffffff"
        val parent = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee"
        assertThat(CloudFolderTree.selectedFolderId(true, file, parent)).isEqualTo(parent)
        assertThat(CloudFolderTree.selectedFolderId(false, file, parent)).isEqualTo(file)
    }

    /** AT-FVS1-6: nested open under collapsed parent → expand ancestors + child selected. */
    @Test
    fun expandSetForSelectedReveal_nestedUnderCollapsed_parentExpandedChildSelected() {
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val parent = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val child = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val map = mapOf(
            root to listOf(CloudFolderTree.Node(parent, "Parent")),
            parent to listOf(CloudFolderTree.Node(child, "Child"))
        )
        val trail = listOf(root, parent, child)
        val collapsed = setOf(root)
        val hidden = CloudFolderTree.projectVisible(
            root = CloudFolderTree.Node(root, "Root"),
            childrenByParent = map,
            expandedIds = collapsed,
            loadedParentIds = setOf(root, parent),
            selectedId = child
        )
        assertThat(hidden.map { it.id }).doesNotContain(child)

        val expand = CloudFolderTree.expandSetForSelectedReveal(trail, map, child, root)
        assertThat(expand).contains(root)
        assertThat(expand).contains(parent)
        assertThat(expand).doesNotContain(child)

        val rows = CloudFolderTree.projectVisible(
            root = CloudFolderTree.Node(root, "Root"),
            childrenByParent = map,
            expandedIds = expand,
            loadedParentIds = setOf(root, parent),
            selectedId = child
        )
        assertThat(rows.map { it.id }).contains(child)
        assertThat(rows.single { it.id == child }.selected).isTrue()
        assertThat(rows.single { it.id == parent }.isExpanded).isTrue()
    }

    @Test
    fun ancestorIdsToExpandForReveal_stopsAtSelected() {
        val a = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val b = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val c = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        assertThat(CloudFolderTree.ancestorIdsToExpandForReveal(listOf(a, b, c), c))
            .containsExactly(a, b)
            .inOrder()
        // Selected not on trail → expand full known trail (soft; map walk may refine).
        assertThat(
            CloudFolderTree.ancestorIdsToExpandForReveal(listOf(a, b), "dddddddd-dddd-4ddd-8ddd-dddddddddddd")
        ).containsExactly(a, b).inOrder()
        assertThat(CloudFolderTree.ancestorIdsToExpandForReveal(listOf(a, b), null)).isEmpty()
    }

    @Test
    fun projectVisible_startsCollapsed_hidesGrandchildren() {
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val grand = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val map = mapOf(
            root to listOf(CloudFolderTree.Node(child, "Child")),
            child to listOf(CloudFolderTree.Node(grand, "Grand"))
        )
        val rows = CloudFolderTree.projectVisible(
            root = CloudFolderTree.Node(root, "Root"),
            childrenByParent = map,
            expandedIds = setOf(root),
            loadedParentIds = setOf(root, child),
            selectedId = null
        )
        assertThat(rows.map { it.id }).containsExactly(root, child).inOrder()
        assertThat(rows[1].canExpand).isTrue()
        assertThat(rows[1].isExpanded).isFalse()
    }

    @Test
    fun projectVisible_expandRevealsChildren() {
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val grand = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val map = mapOf(
            root to listOf(CloudFolderTree.Node(child, "Child")),
            child to listOf(CloudFolderTree.Node(grand, "Grand"))
        )
        val rows = CloudFolderTree.projectVisible(
            root = CloudFolderTree.Node(root, "Root"),
            childrenByParent = map,
            expandedIds = setOf(root, child),
            loadedParentIds = setOf(root, child),
            selectedId = grand
        )
        assertThat(rows.map { it.id }).containsExactly(root, child, grand).inOrder()
        assertThat(rows[2].selected).isTrue()
    }

    @Test
    fun projectVisible_fnu1_unknownUnloadedIsNotExpandable() {
        // AT-FNU1-1/5: kids not stamped/loaded → canExpand=false (no lasting optimistic ▸).
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val map = mapOf(root to listOf(CloudFolderTree.Node(child, "Child")))
        val rows = CloudFolderTree.projectVisible(
            root = CloudFolderTree.Node(root, "Root"),
            childrenByParent = map,
            expandedIds = setOf(root),
            loadedParentIds = setOf(root),
            selectedId = null
        )
        assertThat(rows).hasSize(2)
        assertThat(rows[1].canExpand).isFalse()
        assertThat(rows[1].isExpanded).isFalse()
    }

    @Test
    fun projectVisible_loadedEmptyIsLeaf() {
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val map = mapOf(
            root to listOf(CloudFolderTree.Node(child, "Child")),
            child to emptyList()
        )
        val rows = CloudFolderTree.projectVisible(
            root = CloudFolderTree.Node(root, "Root"),
            childrenByParent = map,
            expandedIds = setOf(root),
            loadedParentIds = setOf(root, child),
            selectedId = null
        )
        assertThat(rows[1].canExpand).isFalse()
    }

    @Test
    fun projectVisible_fne1_knownEmptyUnloadedIsLeaf() {
        // AT-FNE1-4/5: stamped empty folder-kids → no lasting ▸ before Loaded.
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val map = mapOf(
            root to listOf(CloudFolderTree.Node(child, "Child")),
            child to emptyList()
        )
        val rows = CloudFolderTree.projectVisible(
            root = CloudFolderTree.Node(root, "Root"),
            childrenByParent = map,
            expandedIds = setOf(root),
            loadedParentIds = setOf(root),
            selectedId = null
        )
        assertThat(rows[1].canExpand).isFalse()
        assertThat(rows[1].isExpanded).isFalse()
    }

    @Test
    fun projectVisible_fne1_filesOnlyFixtureIsLeaf() {
        // AT-FNE1-2/5: files never enter tree kids → empty dict = leaf.
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val filesOnly = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val map = mapOf(
            root to listOf(CloudFolderTree.Node(filesOnly, "Photos")),
            filesOnly to emptyList()
        )
        val rows = CloudFolderTree.projectVisible(
            root = CloudFolderTree.Node(root, "Root"),
            childrenByParent = map,
            expandedIds = setOf(root),
            loadedParentIds = setOf(root, filesOnly),
            selectedId = null
        )
        assertThat(rows[1].canExpand).isFalse()
    }

    @Test
    fun projectVisible_fne1_knownFolderKidsStillExpandable() {
        // AT-FNE1-3: ≥1 child folder keeps affordance.
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val parent = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val kid = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val map = mapOf(
            root to listOf(CloudFolderTree.Node(parent, "Parent")),
            parent to listOf(CloudFolderTree.Node(kid, "Kid"))
        )
        val rows = CloudFolderTree.projectVisible(
            root = CloudFolderTree.Node(root, "Root"),
            childrenByParent = map,
            expandedIds = setOf(root),
            loadedParentIds = setOf(root, parent),
            selectedId = null
        )
        assertThat(rows[1].canExpand).isTrue()
        assertThat(rows[1].isExpanded).isFalse()
    }

    @Test
    fun collapseBranch_removesDescendants() {
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val grand = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val map = mapOf(
            root to listOf(CloudFolderTree.Node(child, "Child")),
            child to listOf(CloudFolderTree.Node(grand, "Grand"))
        )
        val expanded = mutableSetOf(root, child, grand)
        CloudFolderTree.collapseBranch(child, map, expanded)
        assertThat(expanded).containsExactly(root)
    }

    @Test
    fun buildAncestorTrail_walksDepthBackToRoot() {
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val a = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val b = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val rows = listOf(
            Triple(root, "Root", 0),
            Triple(a, "A", 1),
            Triple(b, "B", 2)
        )
        val trail = CloudFolderTree.buildAncestorTrail(rows, b)
        assertThat(trail.map { it.first }).containsExactly(root, a, b).inOrder()
        assertThat(trail.map { it.second }).containsExactly("Root", "A", "B").inOrder()
    }

    @Test
    fun buildAncestorTrail_unknownId_empty() {
        val rows = listOf(Triple("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "Root", 0))
        assertThat(
            CloudFolderTree.buildAncestorTrail(rows, "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")
        ).isEmpty()
    }

    @Test
    fun composeBreadcrumb_prefixesAboveTreeRoot() {
        val above = "zzzzzzzz-zzzz-4zzz-8zzz-zzzzzzzzzzzz" to "Above"
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val existing = listOf(above, root to "My Cloud", child to "Child")
        val tree = listOf(root to "My Cloud", child to "Child")
        val composed = CloudFolderTree.composeBreadcrumb(existing, tree)
        assertThat(composed).containsExactly(above, root to "My Cloud", child to "Child").inOrder()
    }

    @Test
    fun composeBreadcrumb_e9f_omitsHubPrefix() {
        val hub = CloudVirtualNodes.HUB_ID to "Cloud"
        val root = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val existing = listOf(hub, root to "My Cloud", child to "Child")
        val tree = listOf(root to "My Cloud", child to "Child")
        val composed = CloudFolderTree.composeBreadcrumb(
            existing,
            tree,
            omitPrefixId = CloudVirtualNodes::isVirtual
        )
        assertThat(composed).containsExactly(root to "My Cloud", child to "Child").inOrder()
        assertThat(composed.none { CloudBrowseRoot.isHubLanding(it.first) }).isTrue()
    }

    @Test
    fun pickTreeRootId_e9f_myCloudFirstCrumb_noHub() {
        val root = "11111111-1111-4111-8111-111111111111"
        val folder = "22222222-2222-4222-8222-222222222222"
        val crumbs = listOf(
            root to CloudCodes.CLOUD_ROOT,
            folder to CloudCodes.CLOUD_FOLDER
        )
        assertThat(
            CloudFolderTree.pickTreeRootId(crumbs, photosLibraryId = null, CloudVirtualNodes::isVirtual)
        ).isEqualTo(root)
    }

    @Test
    fun omitBrowseParentWrapper_onlyWhenTreeRootIsMyCloud() {
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val other = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        assertThat(CloudFolderTree.omitBrowseParentWrapper(myCloud, myCloud)).isTrue()
        assertThat(CloudFolderTree.omitBrowseParentWrapper(other, myCloud)).isFalse()
        assertThat(CloudFolderTree.omitBrowseParentWrapper(myCloud, null)).isFalse()
        assertThat(CloudFolderTree.omitBrowseParentWrapper(null, myCloud)).isFalse()
        assertThat(CloudFolderTree.omitBrowseParentWrapper("", myCloud)).isFalse()
        // Durable after nav: crumb CloudRoot id may drift from in-memory myCloudRootId.
        assertThat(
            CloudFolderTree.omitBrowseParentWrapper(
                other,
                myCloud,
                treeRootIsCloudRoot = true
            )
        ).isTrue()
        assertThat(
            CloudFolderTree.omitBrowseParentWrapper(
                other,
                myCloudRootId = null,
                knownCloudRootIds = listOf(other)
            )
        ).isTrue()
        // CFL1: EN/RU My Cloud label before canonical id — no lone wrapper flash.
        assertThat(
            CloudFolderTree.omitBrowseParentWrapper(
                other,
                myCloudRootId = null,
                treeRootName = "My Cloud"
            )
        ).isTrue()
        assertThat(
            CloudFolderTree.omitBrowseParentWrapper(
                other,
                myCloudRootId = null,
                treeRootName = "Моё облако"
            )
        ).isTrue()
        assertThat(
            CloudFolderTree.omitBrowseParentWrapper(
                other,
                myCloudRootId = null,
                treeRootName = "Notes"
            )
        ).isFalse()
    }

    @Test
    fun resolveFoldersTreeRootId_pinsMyCloudAfterChildSelectAndUp() {
        // AT-CE21…CE23 regression: omit must stay true when browse parent remains My Cloud.
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val afterChild = listOf(
            myCloud to CloudCodes.CLOUD_ROOT,
            child to CloudCodes.CLOUD_FOLDER
        )
        val afterUp = listOf(myCloud to CloudCodes.CLOUD_ROOT)

        val rootAfterChild = CloudFolderTree.resolveFoldersTreeRootId(
            afterChild,
            photosLibraryId = null,
            myCloudRootId = myCloud,
            isVirtual = CloudVirtualNodes::isVirtual
        )
        val rootAfterUp = CloudFolderTree.resolveFoldersTreeRootId(
            afterUp,
            photosLibraryId = null,
            myCloudRootId = myCloud,
            isVirtual = CloudVirtualNodes::isVirtual
        )
        assertThat(rootAfterChild).isEqualTo(myCloud)
        assertThat(rootAfterUp).isEqualTo(myCloud)
        assertThat(CloudFolderTree.omitBrowseParentWrapper(rootAfterChild, myCloud)).isTrue()
        assertThat(CloudFolderTree.omitBrowseParentWrapper(rootAfterUp, myCloud)).isTrue()

        val nestedOnly = listOf(child to CloudCodes.CLOUD_FOLDER)
        assertThat(
            CloudFolderTree.resolveFoldersTreeRootId(
                nestedOnly,
                photosLibraryId = null,
                myCloudRootId = myCloud,
                isVirtual = CloudVirtualNodes::isVirtual
            )
        ).isEqualTo(myCloud)
    }

    @Test
    fun resolveFoldersTreeRootId_photosTrailStaysClassicPick() {
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val lib = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val day = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
        val crumbs = listOf(
            myCloud to CloudCodes.CLOUD_ROOT,
            lib to CloudCodes.CLOUD_FOLDER,
            day to CloudCodes.CLOUD_FOLDER
        )
        assertThat(
            CloudFolderTree.resolveFoldersTreeRootId(
                crumbs,
                photosLibraryId = lib,
                myCloudRootId = myCloud,
                isVirtual = CloudVirtualNodes::isVirtual
            )
        ).isEqualTo(lib)
        assertThat(CloudFolderTree.omitBrowseParentWrapper(lib, myCloud)).isFalse()
    }

    @Test
    fun projectVisibleStackedChildren_afterNav_omitsWrapperEvenIfSelfChildEcho() {
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val a = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val b = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val map = mapOf(
            myCloud to listOf(
                CloudFolderTree.Node(myCloud, "Моё облако"),
                CloudFolderTree.Node(a, "A"),
                CloudFolderTree.Node(b, "B")
            ),
            a to emptyList(),
            b to emptyList()
        )
        val rows = CloudFolderTree.projectVisibleStackedChildren(
            browseParentId = myCloud,
            childrenByParent = map,
            expandedIds = setOf(myCloud),
            loadedParentIds = setOf(myCloud, a, b),
            selectedId = a
        )
        assertThat(rows.none { it.id.equals(myCloud, ignoreCase = true) }).isTrue()
        assertThat(rows).hasSize(2)
        assertThat(rows[0].depth).isEqualTo(0)
        assertThat(rows[1].depth).isEqualTo(0)
        assertThat(rows[0].selected).isTrue()
    }

    @Test
    fun projectVisibleStackedChildren_omitsWrapper_showsDepth0Roots() {
        // AT-CE21 / AT-CE22: no My Cloud row; ≥2 children as sequential depth-0 trees.
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val a = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val b = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val a1 = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
        val map = mapOf(
            myCloud to listOf(CloudFolderTree.Node(a, "Notes"), CloudFolderTree.Node(b, "Photos")),
            a to listOf(CloudFolderTree.Node(a1, "Nested")),
            b to emptyList()
        )
        val rows = CloudFolderTree.projectVisibleStackedChildren(
            browseParentId = myCloud,
            childrenByParent = map,
            expandedIds = setOf(myCloud),
            loadedParentIds = setOf(myCloud, b),
            selectedId = null
        )
        assertThat(rows).hasSize(2)
        assertThat(rows.none { it.id.equals(myCloud, ignoreCase = true) }).isTrue()
        assertThat(rows[0].id).isEqualTo(a)
        assertThat(rows[0].depth).isEqualTo(0)
        assertThat(rows[1].id).isEqualTo(b)
        assertThat(rows[1].depth).isEqualTo(0)
        assertThat(rows[0].canExpand).isTrue()
        assertThat(rows[1].canExpand).isFalse()
    }

    @Test
    fun projectVisibleStackedChildren_emptyOrUnloaded_noWrapperStub() {
        // AT-CE21 soft: Soft Ready / soft-fail must not paint lone My Cloud chrome.
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        assertThat(
            CloudFolderTree.projectVisibleStackedChildren(
                browseParentId = myCloud,
                childrenByParent = emptyMap(),
                expandedIds = setOf(myCloud),
                loadedParentIds = emptySet(),
                selectedId = myCloud
            )
        ).isEmpty()

        val emptyKids = mapOf(myCloud to emptyList<CloudFolderTree.Node>())
        assertThat(
            CloudFolderTree.projectVisibleStackedChildren(
                browseParentId = myCloud,
                childrenByParent = emptyKids,
                expandedIds = setOf(myCloud),
                loadedParentIds = setOf(myCloud),
                selectedId = myCloud
            )
        ).isEmpty()
    }

    @Test
    fun projectVisibleStackedChildren_expandStackedRoot_revealsGrandchildren() {
        // Soft AT-CE9/CE10 per stacked root.
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val a = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val a1 = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val map = mapOf(
            myCloud to listOf(CloudFolderTree.Node(a, "A")),
            a to listOf(CloudFolderTree.Node(a1, "A1")),
            a1 to emptyList()
        )
        val rows = CloudFolderTree.projectVisibleStackedChildren(
            browseParentId = myCloud,
            childrenByParent = map,
            expandedIds = setOf(a),
            loadedParentIds = setOf(myCloud, a, a1),
            selectedId = a1
        )
        assertThat(rows).hasSize(2)
        assertThat(rows.none { it.id.equals(myCloud, ignoreCase = true) }).isTrue()
        assertThat(rows[0].id).isEqualTo(a)
        assertThat(rows[0].depth).isEqualTo(0)
        assertThat(rows[0].isExpanded).isTrue()
        assertThat(rows[1].id).isEqualTo(a1)
        assertThat(rows[1].depth).isEqualTo(1)
        assertThat(rows[1].selected).isTrue()
    }

    @Test
    fun applyHumanNames_replacesSyntheticTreeLabel_andChildNode_csf1() {
        val parent = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val child = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val synthetic = "folder-${child.replace("-", "")}"
        val names = mutableMapOf(child to synthetic)
        val children = mutableMapOf(
            parent to listOf(CloudFolderTree.Node(child, synthetic))
        )
        assertThat(
            CloudFolderTree.applyHumanNames(names, children, listOf(child to "Docs"))
        ).isTrue()
        assertThat(names[child]).isEqualTo("Docs")
        assertThat(children[parent]!!.single().name).isEqualTo("Docs")
        assertThat(
            CloudFolderTree.applyHumanNames(names, children, listOf(child to "Docs"))
        ).isFalse()
        assertThat(
            CloudFolderTree.applyHumanNames(
                names,
                children,
                listOf("ffffffff-ffff-4fff-8fff-ffffffffffff" to "Ghost")
            )
        ).isFalse()
    }

    @Test
    fun keepChildrenAcrossRefresh_ctf1_sameRootKeepsChrome() {
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val other = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        assertThat(CloudFolderTree.keepChildrenAcrossRefresh(myCloud, myCloud)).isTrue()
        assertThat(CloudFolderTree.keepChildrenAcrossRefresh(myCloud.uppercase(), myCloud)).isTrue()
        assertThat(CloudFolderTree.keepChildrenAcrossRefresh(myCloud, other)).isFalse()
        assertThat(CloudFolderTree.keepChildrenAcrossRefresh(null, myCloud)).isFalse()
        assertThat(CloudFolderTree.keepChildrenAcrossRefresh(myCloud, null)).isFalse()
    }

    @Test
    fun expandSetForRefresh_ctf1_sameRootKeepsExpands() {
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val notes = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val prior = setOf(myCloud, notes)
        val kept = CloudFolderTree.expandSetForRefresh(myCloud, myCloud, prior)
        assertThat(kept).contains(myCloud)
        assertThat(kept).contains(notes)
        val fresh = CloudFolderTree.expandSetForRefresh(null, myCloud, prior)
        assertThat(fresh).containsExactly(myCloud)
        val flipped = CloudFolderTree.expandSetForRefresh(notes, myCloud, prior)
        assertThat(flipped).containsExactly(myCloud)
    }

    @Test
    fun preferIncomingFolderKidsOrKeepPrior_ctd1_emptyApiKeepsRealPrior() {
        val notes = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val prior = listOf(CloudFolderTree.Node(notes, "Notes"))
        val kept = CloudFolderTree.preferIncomingFolderKidsOrKeepPrior(prior, emptyList())
        assertThat(kept).isSameInstanceAs(prior)
        assertThat(kept).hasSize(1)
        assertThat(kept[0].id).isEqualTo(notes)

        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val map = mapOf(myCloud to kept)
        val rows = CloudFolderTree.projectVisibleStackedChildren(
            browseParentId = myCloud,
            childrenByParent = map,
            expandedIds = setOf(myCloud),
            loadedParentIds = setOf(myCloud),
            selectedId = null
        )
        assertThat(rows).hasSize(1)
        assertThat(rows[0].id).isEqualTo(notes)
    }

    @Test
    fun preferIncomingFolderKidsOrKeepPrior_ctd1_nonEmptyIncomingWins() {
        val softOnly = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val fromApi = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val prior = listOf(CloudFolderTree.Node(softOnly, "MyNotesFolder"))
        val incoming = listOf(CloudFolderTree.Node(fromApi, "User_Test_1"))
        val next = CloudFolderTree.preferIncomingFolderKidsOrKeepPrior(prior, incoming)
        assertThat(next).isSameInstanceAs(incoming)
        assertThat(next.none { it.id.equals(softOnly, ignoreCase = true) }).isTrue()
    }

    @Test
    fun shouldBlankExpandForFolderCap_mlc1_underMapNeverBlanks() {
        assertThat(
            CloudFolderTree.shouldBlankExpandForFolderCap(
                folderCount = CloudFolderTree.DEFAULT_MAX_FOLDERS,
                maxFolders = CloudFolderTree.DEFAULT_MAX_FOLDERS,
                parentUnderMap = false
            )
        ).isTrue()
        assertThat(
            CloudFolderTree.shouldBlankExpandForFolderCap(
                folderCount = CloudFolderTree.DEFAULT_MAX_FOLDERS,
                maxFolders = CloudFolderTree.DEFAULT_MAX_FOLDERS,
                parentUnderMap = true
            )
        ).isFalse()
        assertThat(
            CloudFolderTree.shouldBlankExpandForFolderCap(
                folderCount = 0,
                maxFolders = CloudFolderTree.DEFAULT_MAX_FOLDERS,
                parentUnderMap = false
            )
        ).isFalse()
    }

    @Test
    fun mergePriorProvisionalLocalOnlyKids_mlc1_reattachesMissingProvisional() {
        val provisional = CloudInteractiveListing.provisionalLocalId("roles/frontend-developer")
        val fromApi = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val prior = listOf(
            CloudFolderTree.Node(provisional, "frontend-developer"),
            CloudFolderTree.Node(fromApi, "User_Test_1")
        )
        val incoming = listOf(CloudFolderTree.Node(fromApi, "User_Test_1"))
        val merged = CloudFolderTree.mergePriorProvisionalLocalOnlyKids(
            prior,
            incoming,
            CloudInteractiveListing::isProvisionalLocalId
        )
        assertThat(merged).hasSize(2)
        assertThat(merged.any { it.id == provisional && it.name == "frontend-developer" }).isTrue()
        assertThat(merged.any { it.id.equals(fromApi, ignoreCase = true) }).isTrue()

        val unchanged = CloudFolderTree.mergePriorProvisionalLocalOnlyKids(
            prior,
            prior,
            CloudInteractiveListing::isProvisionalLocalId
        )
        assertThat(unchanged).isSameInstanceAs(prior)
    }

    @Test
    fun mergePriorProvisionalLocalOnlyKids_ftd1_sameLeafDifferentId_noTwin() {
        val provisional = CloudInteractiveListing.provisionalLocalId("map/Agents")
        val fromApi = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val prior = listOf(
            CloudFolderTree.Node(provisional, "Agents"),
            CloudFolderTree.Node(fromApi, "User_Test_1")
        )
        val incoming = listOf(
            CloudFolderTree.Node(fromApi, "User_Test_1"),
            CloudFolderTree.Node("11111111-2222-3333-4444-555555555555", "Agents")
        )

        val merged = CloudFolderTree.mergePriorProvisionalLocalOnlyKids(
            prior,
            incoming,
            CloudInteractiveListing::isProvisionalLocalId
        )

        assertThat(merged).hasSize(2)
        assertThat(merged.none { it.id == provisional }).isTrue()
        assertThat(merged.count { it.name.equals("Agents", ignoreCase = true) }).isEqualTo(1)
    }

    @Test
    fun mergePriorProvisionalLocalOnlyKids_ftd1_dualProvisionalsSameLeaf_oneRow() {
        val a = CloudInteractiveListing.provisionalLocalId("map/Agents")
        val b = CloudInteractiveListing.provisionalLocalId("other-prefix/Agents")
        assertThat(a).isNotEqualTo(b)
        val prior = listOf(
            CloudFolderTree.Node(a, "Agents"),
            CloudFolderTree.Node(b, "Agents")
        )

        val merged = CloudFolderTree.mergePriorProvisionalLocalOnlyKids(
            prior,
            emptyList(),
            CloudInteractiveListing::isProvisionalLocalId
        )

        assertThat(merged).hasSize(1)
        assertThat(merged[0].name).isEqualTo("Agents")
        assertThat(merged[0].id).isEqualTo(a)
    }

    @Test
    fun shouldSeedFolderTreeAsap_cts1_emptyOrLoadingOnly() {
        assertThat(CloudFolderTree.shouldSeedFolderTreeAsap(null)).isTrue()
        assertThat(CloudFolderTree.shouldSeedFolderTreeAsap(emptyList())).isTrue()
        assertThat(
            CloudFolderTree.shouldSeedFolderTreeAsap(
                listOf(CloudFolderTree.STARTUP_LOADING_PLACEHOLDER_ID)
            )
        ).isTrue()
        val notes = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        assertThat(CloudFolderTree.shouldSeedFolderTreeAsap(listOf(notes))).isFalse()
        assertThat(
            CloudFolderTree.shouldSeedFolderTreeAsap(
                listOf(CloudFolderTree.STARTUP_LOADING_PLACEHOLDER_ID, notes)
            )
        ).isFalse()
    }

    @Test
    fun buildFolderNodesFromListingRows_andMergeStacked_ctv1Seed() {
        val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val notes = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val atmap = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val fromMaps = CloudFolderTree.buildFolderNodesFromListingRows(
            listOf(
                Triple(notes, "ProtoLinkNotes", true),
                Triple(atmap, "ATMAP3existingtest", true),
                Triple("ffffffff-ffff-4fff-8fff-ffffffffffff", "skip.txt", false)
            )
        )
        assertThat(fromMaps.map { it.name })
            .containsExactly("ATMAP3existingtest", "ProtoLinkNotes")
            .inOrder()
        val merged = CloudFolderTree.mergeStackedFolderRoots(
            emptyList(),
            fromMaps,
            myCloud,
            setOf(myCloud)
        )
        assertThat(merged).hasSize(2)
        val rows = CloudFolderTree.projectVisibleStackedChildren(
            browseParentId = myCloud,
            childrenByParent = mapOf(myCloud to merged),
            expandedIds = setOf(myCloud),
            loadedParentIds = emptySet(),
            selectedId = null
        )
        assertThat(rows.map { it.id }).containsExactly(atmap, notes).inOrder()
        // FNU1: stacked roots with unknown kids → no lasting optimistic ▸.
        assertThat(rows.all { !it.canExpand }).isTrue()
    }
}
