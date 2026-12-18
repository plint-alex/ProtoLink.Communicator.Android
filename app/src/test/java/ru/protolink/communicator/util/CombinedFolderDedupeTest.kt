package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CombinedFolderDedupeTest {
    @Test
    fun coalesceCombinedFolderKids_ftd2_dropsMappedQsl1TwinWhenCloudPresent() {
        val mapped = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val qsl1 = QuickStoreLocalRootIds.rootId("content://tree/User_Test_1")
        val unmapped = QuickStoreLocalRootIds.rootId("content://tree/MyNotesFolder")
        val kids = listOf(
            CloudFolderTree.Node(mapped, "User_Test_1"),
            CloudFolderTree.Node(qsl1, "User_Test_1"),
            CloudFolderTree.Node(unmapped, "MyNotesFolder")
        )

        val coalesced = CombinedFolderDedupe.coalesceCombinedFolderKids(
            kids,
            shouldDropMappedLocalBrowse = { it == qsl1 }
        )

        assertThat(coalesced).hasSize(2)
        assertThat(coalesced.map { it.id }).contains(mapped)
        assertThat(coalesced.map { it.id }).contains(unmapped)
        assertThat(coalesced.map { it.id }).doesNotContain(qsl1)
    }

    @Test
    fun coalesceCombinedFolderKids_ftd2_underMapLocalTwinSameLeaf_keepsCloudId() {
        val cloud = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val provisional = CloudInteractiveListing.provisionalLocalId("User_Test_1/roles")
        val localOnly = CloudInteractiveListing.provisionalLocalId("User_Test_1/local-only")
        val kids = listOf(
            CloudFolderTree.Node(provisional, "roles"),
            CloudFolderTree.Node(cloud, "roles"),
            CloudFolderTree.Node(localOnly, "local-only")
        )

        val coalesced = CombinedFolderDedupe.coalesceCombinedFolderKids(kids)

        assertThat(coalesced).hasSize(2)
        assertThat(coalesced.any { it.id == cloud && it.name == "roles" }).isTrue()
        assertThat(coalesced.map { it.id }).doesNotContain(provisional)
        assertThat(coalesced.any { it.name == "local-only" }).isTrue()
    }

    @Test
    fun coalesceCombinedFolderKids_ftd2_keepsTwoCloudSameNameSiblings() {
        val a = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeee1"
        val b = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeee2"
        val kids = listOf(
            CloudFolderTree.Node(a, "dup"),
            CloudFolderTree.Node(b, "dup")
        )

        val coalesced = CombinedFolderDedupe.coalesceCombinedFolderKids(kids)

        assertThat(coalesced).hasSize(2)
        assertThat(coalesced.map { it.id }).containsExactly(a, b)
    }

    @Test
    fun coalesceCombinedFolderKids_ftd2_unmappedLocalStaysWhenNoCloudTwin() {
        val unmapped = QuickStoreLocalRootIds.rootId("content://tree/MyNotesFolder")
        val kids = listOf(CloudFolderTree.Node(unmapped, "MyNotesFolder"))

        val coalesced = CombinedFolderDedupe.coalesceCombinedFolderKids(kids)

        assertThat(coalesced).hasSize(1)
        assertThat(coalesced[0].id).isEqualTo(unmapped)
    }

    @Test
    fun coalesceCombinedSiblings_ftd2_contentsLeafOnce_filesPassThrough() {
        data class Row(val id: String, val name: String, val folder: Boolean)
        val cloudFolder = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val qsl1 = QuickStoreLocalRootIds.rootId("content://tree/User_Test_1")
        val file = "bbbbbbbb-cccc-dddd-eeee-ffffffffffff"
        val rows = listOf(
            Row(cloudFolder, "User_Test_1", true),
            Row(qsl1, "User_Test_1", true),
            Row(file, "User_Test_1", false)
        )

        val coalesced = CombinedFolderDedupe.coalesceCombinedSiblings(
            rows,
            idOf = { it.id },
            nameOf = { it.name },
            isFolderOf = { it.folder }
        )

        assertThat(coalesced).hasSize(2)
        assertThat(coalesced.map { it.id }).contains(cloudFolder)
        assertThat(coalesced.map { it.id }).contains(file)
        assertThat(coalesced.map { it.id }).doesNotContain(qsl1)
    }

    @Test
    fun combinedLook_staysIdentityOverCoalescedSet() {
        val mapped = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val qsl1 = QuickStoreLocalRootIds.rootId("content://tree/User_Test_1")
        val kids = CombinedFolderDedupe.coalesceCombinedFolderKids(
            listOf(
                CloudFolderTree.Node(mapped, "User_Test_1"),
                CloudFolderTree.Node(qsl1, "User_Test_1")
            ),
            shouldDropMappedLocalBrowse = { it == qsl1 }
        )

        assertThat(kids).hasSize(1)
        assertThat(kids[0].id).isEqualTo(mapped)
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.Both,
                FolderLookMode.Combined
            )
        ).isTrue()
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                FolderLookMode.Local
            )
        ).isFalse()
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                FolderLookMode.Cloud
            )
        ).isFalse()
    }
}
