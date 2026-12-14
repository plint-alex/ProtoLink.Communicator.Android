package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Offline AT-FPI1-5 residual: discover healthy CloudRoot when kind-parent is ghost-only. */
class CloudRootDiscoveryTest {
    private val healthy = "8aec679c-a389-46b9-8105-8a5b238ee979"
    private val userId = "a52b6095-7952-4535-90a1-ce8bdaf7f9c7"
    private val ghost = "5c33e350-fedd-4385-97c0-7bae3d2c2c68"
    private val mapFolder = "61d332d2-8bbb-4ee0-a2da-e5ddb667e153"

    @Test
    fun shouldClimbOwnedFolderAnchors_whenOnlySelfParentedGhosts() {
        val ghosts = listOf(
            CloudRootSelection.Candidate(ghost, "2026-11-26T13:27:44", ghost),
            CloudRootSelection.Candidate("a57f4c7b-ea78-47e0-bc32-1e5606f97af4", null, "a57f4c7b-ea78-47e0-bc32-1e5606f97af4")
        )
        assertThat(CloudRootDiscovery.shouldClimbOwnedFolderAnchors(ghosts)).isTrue()
    }

    @Test
    fun shouldClimbOwnedFolderAnchors_falseWhenHealthyNonSelfPresent() {
        val roots = listOf(
            CloudRootSelection.Candidate(ghost, "2026-11-26T13:27:44", ghost),
            CloudRootSelection.Candidate(healthy, "2026-09-05T16:54:56", userId)
        )
        assertThat(CloudRootDiscovery.shouldClimbOwnedFolderAnchors(roots)).isFalse()
    }

    @Test
    fun shouldClimbOwnedFolderAnchors_trueWhenEmpty() {
        assertThat(CloudRootDiscovery.shouldClimbOwnedFolderAnchors(emptyList())).isTrue()
    }

    @Test
    fun mappingAnchorIds_dedupesTrim() {
        assertThat(
            CloudRootDiscovery.mappingAnchorIds(listOf("  $mapFolder  ", mapFolder.uppercase(), ""))
        ).containsExactly(mapFolder)
    }

    @Test
    fun climbSeedIds_includesMainParentHop() {
        val child = "5075f826-29fb-43e7-9285-53fec11ecd4a"
        val seeds = CloudRootDiscovery.climbSeedIds(
            listOf(child),
            mapOf(child to mapFolder)
        )
        assertThat(seeds).containsExactly(child, mapFolder)
    }

    @Test
    fun pickAfterAbsorbHealthy_beatsSparseGhost() {
        // Live counts: ghosts 0/0/1 vs healthy 2 (User_Test_1 + Protolink.ru).
        val roots = listOf(
            CloudRootSelection.Candidate(ghost, "2026-11-26T13:27:44", ghost),
            CloudRootSelection.Candidate(healthy, "2026-09-05T16:54:56", userId)
        )
        val counts = mapOf(ghost.lowercase() to 1, healthy.lowercase() to 2)
        assertThat(
            CloudRootSelection.pickCanonicalPreferringRichness(
                roots,
                preferredId = ghost,
                folderChildCountByRemoteId = counts
            )
        ).isEqualTo(healthy)
    }
}
