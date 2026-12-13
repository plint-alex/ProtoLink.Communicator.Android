package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QuickStoreLocalRootIdsTest {
    @Test
    fun rootAndChild_ids_stable_and_marked() {
        val uri = "content://com.android.externalstorage.documents/tree/primary%3AQSL1"
        val root = QuickStoreLocalRootIds.rootId(uri)
        val child = QuickStoreLocalRootIds.childId(uri, "doc:1")
        assertThat(QuickStoreLocalRootIds.isLocalBrowseId(root)).isTrue()
        assertThat(QuickStoreLocalRootIds.isLocalBrowseId(child)).isTrue()
        assertThat(root).isNotEqualTo(child)
        assertThat(QuickStoreLocalRootIds.rootId(uri.uppercase())).isEqualTo(root)
        assertThat(QuickStoreLocalRootIds.isLocalBrowseId("api-guid")).isFalse()
        assertThat(QuickStoreLocalRootIds.isLocalRootId(root)).isTrue()
        assertThat(QuickStoreLocalRootIds.isLocalRootId(child)).isFalse()
        assertThat(QuickStoreLocalRootIds.shouldSkipApiListing(root)).isTrue()
    }

    @Test
    fun unmappedRoots_excludes_mapped_coverage() {
        val notesA = "content://com.android.externalstorage.documents/tree/primary%3ANotesA"
        val notesB = "content://com.android.externalstorage.documents/tree/primary%3ANotesB"
        val mapped = "content://com.android.externalstorage.documents/tree/primary%3ANotesB"
        val unmapped = QuickStoreLocalRootIds.unmappedRoots(
            listOf(notesA, notesB),
            listOf(mapped)
        )
        assertThat(unmapped).hasSize(1)
        assertThat(unmapped[0]).isEqualTo(NotesRootSettings.tryNormalize(notesA))
    }

    @Test
    fun configuredRoots_qsr1_includes_mapped_and_unmapped() {
        val notesA = "content://com.android.externalstorage.documents/tree/primary%3ANotesA"
        val notesB = "content://com.android.externalstorage.documents/tree/primary%3ANotesB"
        val configured = QuickStoreLocalRootIds.configuredRoots(listOf(notesA, notesB, notesA))
        assertThat(configured).hasSize(2)
        assertThat(QuickStoreLocalRootIds.isBrowseHubId(QuickStoreLocalRootIds.BROWSE_HUB_ID)).isTrue()
        assertThat(QuickStoreLocalRootIds.shouldSkipApiListing(QuickStoreLocalRootIds.BROWSE_HUB_ID)).isTrue()
        assertThat(
            CloudFolderTree.omitBrowseParentWrapper(
                treeRootId = QuickStoreLocalRootIds.BROWSE_HUB_ID,
                myCloudRootId = null
            )
        ).isTrue()
    }

    @Test
    fun mergeAdditionalFolderRoots_qsn1_notesJoinSoftReadySeed() {
        val mapId = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
        val notesUri = "content://com.android.externalstorage.documents/tree/primary%3AQsn1"
        val notesId = QuickStoreLocalRootIds.rootId(notesUri)
        val softOnly = listOf(CloudFolderTree.Node(mapId, "MappedFolder"))
        val merged = CloudFolderTree.mergeAdditionalFolderRoots(
            softOnly,
            listOf(notesId to "Qsn1Notes")
        )
        assertThat(merged).hasSize(2)
        assertThat(merged.any { it.id == mapId }).isTrue()
        assertThat(merged.any { it.id == notesId && it.name == "Qsn1Notes" }).isTrue()
        val again = CloudFolderTree.mergeAdditionalFolderRoots(
            merged,
            listOf(notesId to "Qsn1Notes")
        )
        assertThat(again).hasSize(2)
    }
}
