package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** LCO2 offline presence projection (ports CLOSED LCO1 LookFilter semantics onto CML1). */
class CloudLookFilterTest {
    @Test
    fun local_look_hides_CloudOnly_keeps_LocalOnly_and_Both() {
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                FolderLookMode.Local
            )
        ).isTrue()
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.Both,
                FolderLookMode.Local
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
                CloudInteractiveListing.CloudPresenceKind.Unknown,
                FolderLookMode.Local
            )
        ).isFalse()
    }

    @Test
    fun cloud_look_hides_LocalOnly_and_Unknown_keeps_CloudOnly_and_Both() {
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                FolderLookMode.Cloud
            )
        ).isTrue()
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.Both,
                FolderLookMode.Cloud
            )
        ).isTrue()
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                FolderLookMode.Cloud
            )
        ).isFalse()
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.Unknown,
                FolderLookMode.Cloud
            )
        ).isFalse()
    }

    @Test
    fun combined_look_shows_union_including_Unknown() {
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                FolderLookMode.Combined
            )
        ).isTrue()
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                FolderLookMode.Combined
            )
        ).isTrue()
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.Both,
                FolderLookMode.Combined
            )
        ).isTrue()
        assertThat(
            CloudLookFilter.isVisible(
                CloudInteractiveListing.CloudPresenceKind.Unknown,
                FolderLookMode.Combined
            )
        ).isTrue()
    }

    @Test
    fun projectItems_filters_by_active_look() {
        data class Row(val name: String, val presence: CloudInteractiveListing.CloudPresenceKind)
        val items = listOf(
            Row("local-only.bin", CloudInteractiveListing.CloudPresenceKind.LocalOnly),
            Row("cloud-only.md", CloudInteractiveListing.CloudPresenceKind.CloudOnly),
            Row("both.txt", CloudInteractiveListing.CloudPresenceKind.Both),
            Row("pending", CloudInteractiveListing.CloudPresenceKind.Unknown)
        )

        val local = CloudLookFilter.projectItems(items, FolderLookMode.Local) { it.presence }
        assertThat(local).hasSize(2)
        assertThat(local.map { it.name }).doesNotContain("cloud-only.md")
        assertThat(local.map { it.name }).doesNotContain("pending")

        val cloud = CloudLookFilter.projectItems(items, FolderLookMode.Cloud) { it.presence }
        assertThat(cloud).hasSize(2)
        assertThat(cloud.map { it.name }).doesNotContain("local-only.bin")
        assertThat(cloud.map { it.name }).doesNotContain("pending")

        val combined = CloudLookFilter.projectItems(items, FolderLookMode.Combined) { it.presence }
        assertThat(combined).hasSize(4)
    }

    @Test
    fun resolveLookPresence_unknownListing_fallsBackToTreePresence() {
        assertThat(
            CloudLookFilter.resolveLookPresence(
                CloudInteractiveListing.CloudPresenceKind.Unknown,
                CloudInteractiveListing.CloudPresenceKind.Both
            )
        ).isEqualTo(CloudInteractiveListing.CloudPresenceKind.Both)
        assertThat(
            CloudLookFilter.resolveLookPresence(
                CloudInteractiveListing.CloudPresenceKind.CloudOnly,
                CloudInteractiveListing.CloudPresenceKind.Both
            )
        ).isEqualTo(CloudInteractiveListing.CloudPresenceKind.CloudOnly)
        data class LookRow(val name: String, val presence: CloudInteractiveListing.CloudPresenceKind)
        val local = CloudLookFilter.projectItems(
            listOf(LookRow("child", CloudInteractiveListing.CloudPresenceKind.Unknown)),
            FolderLookMode.Local
        ) {
            CloudLookFilter.resolveLookPresence(
                it.presence,
                CloudInteractiveListing.CloudPresenceKind.Both
            )
        }
        assertThat(local).hasSize(1)
    }

    @Test
    fun cloudLook_cloudGuidLocalOnlyStamp_keepsMappedKids() {
        assertThat(
            CloudLookFilter.resolveMappedLookPresence(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                cloudInventoryId = true
            )
        ).isEqualTo(CloudInteractiveListing.CloudPresenceKind.Both)
        assertThat(
            CloudLookFilter.resolveMappedLookPresence(
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                cloudInventoryId = false
            )
        ).isEqualTo(CloudInteractiveListing.CloudPresenceKind.LocalOnly)
        data class LookRow(
            val name: String,
            val presence: CloudInteractiveListing.CloudPresenceKind,
            val cloudId: Boolean
        )
        val items = listOf(
            LookRow("at_fic1_leaf", CloudInteractiveListing.CloudPresenceKind.LocalOnly, true),
            LookRow("at_ftd2_localonly", CloudInteractiveListing.CloudPresenceKind.LocalOnly, false)
        )
        val cloud = CloudLookFilter.projectItems(items, FolderLookMode.Cloud) {
            CloudLookFilter.resolveMappedLookPresence(
                it.presence,
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                it.cloudId
            )
        }
        assertThat(cloud).hasSize(1)
        assertThat(cloud[0].name).isEqualTo("at_fic1_leaf")
        val local = CloudLookFilter.projectItems(items, FolderLookMode.Local) {
            CloudLookFilter.resolveMappedLookPresence(
                it.presence,
                CloudInteractiveListing.CloudPresenceKind.LocalOnly,
                it.cloudId
            )
        }
        assertThat(local).hasSize(2)
    }

    @Test
    fun cloudLook_filledCacheCloudId_keepsMappedKidsAfterLocalOnlyStamp() {
        data class Row(val id: String, val name: String, val isFolder: Boolean)
        val filled = CloudInteractiveListing.fillMissingCloudInventoryRows(
            emptyList<Row>(),
            listOf(Row("ba38ca2c-47e4-477a-9b94-21a6edf5e768", "at_fic1_leaf_files_only_test", true)),
            nameOf = { it.name },
            isFolderOf = { it.isFolder }
        )
        assertThat(filled).hasSize(1)
        val presence = CloudLookFilter.resolveMappedLookPresence(
            CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            cloudInventoryId = !CloudInteractiveListing.isProvisionalLocalId(filled[0].id)
        )
        assertThat(CloudLookFilter.isVisible(presence, FolderLookMode.Cloud)).isTrue()
        assertThat(CloudInteractiveListing.isProvisionalLocalId(filled[0].id)).isFalse()
    }

    @Test
    fun cold_start_default_is_Combined() {
        assertThat(FolderLookMode.Combined).isNotEqualTo(FolderLookMode.Local)
        assertThat(FolderLookMode.entries.first { it == FolderLookMode.Combined })
            .isEqualTo(FolderLookMode.Combined)
    }
}
