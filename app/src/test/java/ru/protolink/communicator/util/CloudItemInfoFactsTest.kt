package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CloudItemInfoFactsTest {
    @Test
    fun rows_areFactsOnly_noActionLabels() {
        val rows = CloudItemInfoFacts.rows(
            CloudItemInfoFacts.Snapshot(
                title = "Docs",
                presenceLabel = "Mapped",
                syncLabel = "Synced",
                idText = "11111111-1111-1111-1111-111111111111",
                childCountText = "3 items",
                sizeText = "12 KB",
                mappingPath = "/storage/Docs",
                shareHint = "Browse only"
            )
        )
        assertThat(rows).hasSize(7)
        assertThat(rows.map { it.label }).containsExactly(
            "Presence", "Sync", "Contents", "Size", "Synced mapping", "Id", "Note"
        ).inOrder()
        assertThat(rows.map { it.label }).containsNoneOf(
            "Open", "Download", "Share", "Map", "Cancel", "Retry"
        )
    }

    @Test
    fun rows_localPresence_notIdOnly_fpi2() {
        val rows = CloudItemInfoFacts.rows(
            CloudItemInfoFacts.Snapshot(
                title = "Notes",
                presenceLabel = "Local",
                idText = "51510100-0000-0000-0000-000000000001"
            )
        )
        assertThat(rows.map { it.label }).containsExactly("Presence", "Id").inOrder()
        assertThat(rows[0].value).isEqualTo("Local")
    }

    @Test
    fun rows_skipBlank() {
        val rows = CloudItemInfoFacts.rows(
            CloudItemInfoFacts.Snapshot(title = "X", syncLabel = "  ", idText = null)
        )
        assertThat(rows).isEmpty()
    }
}
