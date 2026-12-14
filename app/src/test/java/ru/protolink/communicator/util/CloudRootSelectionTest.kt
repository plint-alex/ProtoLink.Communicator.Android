package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.protolink.communicator.data.CloudCodes

/** Offline Win-parity CloudRootSelection + richness pick for ANDROID_SOFTREADY_EMPTY_LISTING. */
class CloudRootSelectionTest {
    private val healthy = "8aec679c-a389-46b9-8105-8a5b238ee979"
    private val userId = "a52b6095-7952-4535-90a1-ce8bdaf7f9c7"
    private val drive = "3e5a2d6e-27ca-4c8b-89e6-e3cb253c05d6"
    private val emptyTwin = "ba9266e9-ac45-46f3-9b6d-cdde2f4e2d35"
    private val newestGhost = "5c33e350-fedd-4385-97c0-7bae3d2c2c68"

    @Test
    fun pickCanonical_singleRoot_returnsIt() {
        val roots = listOf(CloudRootSelection.Candidate(healthy, "2024-01-01T00:00:00"))
        assertThat(CloudRootSelection.pickCanonical(roots)).isEqualTo(healthy)
    }

    @Test
    fun pickCanonical_prefersNonMappedWhenDuplicate() {
        val roots = listOf(
            CloudRootSelection.Candidate(drive, "2023-01-01T00:00:00"),
            CloudRootSelection.Candidate(healthy, "2024-06-01T00:00:00")
        )
        assertThat(CloudRootSelection.pickCanonical(roots, setOf(drive))).isEqualTo(healthy)
    }

    @Test
    fun pickCanonical_whenMappingsEmpty_prefersLastOpenOverEarliestDrive() {
        val roots = listOf(
            CloudRootSelection.Candidate(drive, "2023-01-01T00:00:00"),
            CloudRootSelection.Candidate(healthy, "2024-06-01T00:00:00")
        )
        assertThat(CloudRootSelection.pickCanonical(roots, emptySet())).isEqualTo(drive)
        assertThat(CloudRootSelection.pickCanonical(roots, emptySet(), preferredId = healthy))
            .isEqualTo(healthy)
    }

    @Test
    fun pickCanonicalPreferringRichness_emptyFirstPageTwinLosesToHealthyKids() {
        val roots = listOf(
            CloudRootSelection.Candidate(emptyTwin, "2026-11-18T13:58:53", emptyTwin),
            CloudRootSelection.Candidate(healthy, "2024-06-01T00:00:00", userId),
            CloudRootSelection.Candidate(drive, "2023-01-01T00:00:00", drive)
        )
        val counts = mapOf(
            emptyTwin.lowercase() to 0,
            healthy.lowercase() to 4,
            drive.lowercase() to 0
        )
        assertThat(
            CloudRootSelection.pickCanonicalPreferringRichness(
                roots,
                mappedCloudFolderIds = emptySet(),
                preferredId = null,
                folderChildCountByRemoteId = counts
            )
        ).isEqualTo(healthy)
    }

    @Test
    fun pickCanonicalPreferringRichness_emptyPreferredLosesToRicher() {
        val roots = listOf(
            CloudRootSelection.Candidate(emptyTwin, "2026-11-18T13:58:53", emptyTwin),
            CloudRootSelection.Candidate(healthy, "2024-06-01T00:00:00", userId),
            CloudRootSelection.Candidate(drive, "2023-01-01T00:00:00", drive)
        )
        val counts = mapOf(
            emptyTwin.lowercase() to 0,
            drive.lowercase() to 0,
            healthy.lowercase() to 8
        )
        assertThat(
            CloudRootSelection.pickCanonicalPreferringRichness(
                roots,
                preferredId = drive,
                folderChildCountByRemoteId = counts
            )
        ).isEqualTo(healthy)
    }

    @Test
    fun pickCanonicalPreferringRichness_sparsePreferredLosesToRicher() {
        // AT-FPI1-5: LastOpen sparse twin (1 junk kid) must not block healthy My Cloud.
        val roots = listOf(
            CloudRootSelection.Candidate(drive, "2023-01-01T00:00:00", drive),
            CloudRootSelection.Candidate(healthy, "2024-06-01T00:00:00", userId)
        )
        val counts = mapOf(drive.lowercase() to 2, healthy.lowercase() to 8)
        assertThat(
            CloudRootSelection.pickCanonicalPreferringRichness(
                roots,
                preferredId = drive,
                folderChildCountByRemoteId = counts
            )
        ).isEqualTo(healthy)
    }

    @Test
    fun pickCanonicalPreferringRichness_keepsPreferredWhenTiedOrRicher() {
        val roots = listOf(
            CloudRootSelection.Candidate(drive, "2023-01-01T00:00:00", drive),
            CloudRootSelection.Candidate(healthy, "2024-06-01T00:00:00", userId)
        )
        val tied = mapOf(drive.lowercase() to 8, healthy.lowercase() to 8)
        assertThat(
            CloudRootSelection.pickCanonicalPreferringRichness(
                roots,
                preferredId = drive,
                folderChildCountByRemoteId = tied
            )
        ).isEqualTo(drive)
        val preferredRicher = mapOf(drive.lowercase() to 10, healthy.lowercase() to 8)
        assertThat(
            CloudRootSelection.pickCanonicalPreferringRichness(
                roots,
                preferredId = drive,
                folderChildCountByRemoteId = preferredRicher
            )
        ).isEqualTo(drive)
    }

    @Test
    fun pickCanonicalPreferringRichness_incompleteProbeDropsSparseLastOpen() {
        // AT-FPI1-5 residual after 1.2.16: probe omit healthy (no key) must not CountOf=0 and
        // keep sparse LastOpen (1 kid) — Ready heal then returns healed==listed.
        val roots = listOf(
            CloudRootSelection.Candidate(drive, "2023-01-01T00:00:00", drive),
            CloudRootSelection.Candidate(healthy, "2024-06-01T00:00:00", userId)
        )
        val incomplete = mapOf(drive.lowercase() to 1) // healthy omitted
        assertThat(
            CloudRootSelection.pickCanonicalPreferringRichness(
                roots,
                preferredId = drive,
                folderChildCountByRemoteId = incomplete
            )
        ).isEqualTo(healthy)
    }

    @Test
    fun pickCanonicalPreferringRichness_allZeroPrefersNonSelfParentedOverEmptyLastOpenGhost() {
        // Live 2026-12-04: probes all 0 / LastOpen=5c33 ghost — must not stick; pick 8aec.
        val roots = listOf(
            CloudRootSelection.Candidate(newestGhost, "2026-11-26T13:27:44", newestGhost),
            CloudRootSelection.Candidate(emptyTwin, "2026-11-18T13:58:53", emptyTwin),
            CloudRootSelection.Candidate(healthy, "2026-09-05T16:54:56", userId),
            CloudRootSelection.Candidate(drive, "2026-02-28T16:35:14", drive)
        )
        val counts = mapOf(
            newestGhost.lowercase() to 0,
            emptyTwin.lowercase() to 0,
            healthy.lowercase() to 0,
            drive.lowercase() to 0
        )
        assertThat(
            CloudRootSelection.pickCanonicalPreferringRichness(
                roots,
                preferredId = newestGhost,
                folderChildCountByRemoteId = counts
            )
        ).isEqualTo(healthy)
    }

    @Test
    fun pickCanonicalPreferringRichness_noCountsPrefersNonSelfParented() {
        val roots = listOf(
            CloudRootSelection.Candidate(newestGhost, "2026-11-26T13:27:44", newestGhost),
            CloudRootSelection.Candidate(healthy, "2026-09-05T16:54:56", userId)
        )
        assertThat(
            CloudRootSelection.pickCanonicalPreferringRichness(
                roots,
                preferredId = newestGhost,
                folderChildCountByRemoteId = emptyMap()
            )
        ).isEqualTo(healthy)
    }

    @Test
    fun resolvePreferredCloudRootId_prefersLastOpenOverStaleMyCloud() {
        val known = setOf(healthy, drive)
        assertThat(
            CloudRootSelection.resolvePreferredCloudRootId(known, healthy, drive)
        ).isEqualTo(healthy)
        assertThat(
            CloudRootSelection.resolvePreferredCloudRootId(known, "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", drive)
        ).isEqualTo(drive)
    }

    @Test
    fun pickWizardCreateParentRoot_prefersNonSelfOwnedNotNewestGhost() {
        val roots = listOf(
            CloudRootSelection.Candidate(drive, "2026-02-28T16:35:14", drive),
            CloudRootSelection.Candidate(healthy, "2026-09-05T16:54:56", userId),
            CloudRootSelection.Candidate(newestGhost, "2026-11-26T13:27:44", newestGhost)
        )
        assertThat(CloudRootSelection.pickWizardCreateParentRoot(roots)).isEqualTo(healthy)
    }

    @Test
    fun pickWizardCreateParentRoot_richnessAmongOwned() {
        val roots = listOf(
            CloudRootSelection.Candidate(healthy, "2026-09-05T16:54:56", userId),
            CloudRootSelection.Candidate(newestGhost, "2026-11-26T13:27:44", newestGhost)
        )
        val counts = mapOf(healthy.lowercase() to 2, newestGhost.lowercase() to 0)
        assertThat(
            CloudRootSelection.pickWizardCreateParentRoot(roots, folderChildCountByRemoteId = counts)
        ).isEqualTo(healthy)
    }

    @Test
    fun shouldRefuseMapping_cloudRootCodeOrKnownId() {
        assertThat(CloudRootSelection.shouldRefuseMapping(CloudCodes.CLOUD_ROOT, "x")).isTrue()
        assertThat(CloudRootSelection.shouldRefuseMapping(CloudCodes.CLOUD_FOLDER, "x")).isFalse()
        assertThat(
            CloudRootSelection.shouldRefuseMapping(null, drive, setOf(drive))
        ).isTrue()
    }

    @Test
    fun shouldSkipLastOpenCloudRoot_onlyNonCanonicalWhenDuplicates() {
        assertThat(
            CloudRootSelection.shouldSkipLastOpenCloudRoot(
                CloudCodes.CLOUD_ROOT, drive, healthy, cloudRootCountUnderUser = 2
            )
        ).isTrue()
        assertThat(
            CloudRootSelection.shouldSkipLastOpenCloudRoot(
                CloudCodes.CLOUD_ROOT, healthy, healthy, cloudRootCountUnderUser = 2
            )
        ).isFalse()
        assertThat(
            CloudRootSelection.shouldSkipLastOpenCloudRoot(
                CloudCodes.CLOUD_ROOT, drive, healthy, cloudRootCountUnderUser = 1
            )
        ).isFalse()
    }

    @Test
    fun shouldHealEmptyCloudRootListing_whenRicherSiblingExists() {
        assertThat(
            CloudRootSelection.shouldHealEmptyCloudRootListing(
                listedFolderId = newestGhost,
                listedItemCount = 0,
                knownCloudRootIds = setOf(newestGhost, healthy),
                richerCanonicalId = healthy
            )
        ).isTrue()
        assertThat(
            CloudRootSelection.shouldHealEmptyCloudRootListing(
                listedFolderId = healthy,
                listedItemCount = 0,
                knownCloudRootIds = setOf(newestGhost, healthy),
                richerCanonicalId = healthy
            )
        ).isFalse()
        // AT-FPI1-5: sparse twin (count>0) still heals when richer canonical differs.
        assertThat(
            CloudRootSelection.shouldHealEmptyCloudRootListing(
                listedFolderId = newestGhost,
                listedItemCount = 2,
                knownCloudRootIds = setOf(newestGhost, healthy),
                richerCanonicalId = healthy
            )
        ).isTrue()
        assertThat(
            CloudRootSelection.shouldHealEmptyCloudRootListing(
                listedFolderId = newestGhost,
                listedItemCount = 1,
                knownCloudRootIds = setOf(newestGhost),
                richerCanonicalId = healthy
            )
        ).isFalse()
    }
}
