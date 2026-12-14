package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CloudItemInfoFactsTest {
    @Test
    fun rows_areFactsOnly_noActionLabels() {
        val rows = CloudItemInfoFacts.rows(
            CloudItemInfoFacts.Snapshot(
                title = "Docs",
                syncLabel = "Synced",
                idText = "11111111-1111-1111-1111-111111111111",
                childCountText = "3 items",
                sizeText = "12 KB",
                mappingPath = "/storage/Docs",
                shareHint = "Browse only"
            )
        )
        assertThat(rows).hasSize(6)
        assertThat(rows.map { it.label }).containsExactly(
            "Sync", "Id", "Contents", "Size", "Synced mapping", "Note"
        ).inOrder()
        assertThat(rows.map { it.label }).containsNoneOf(
            "Open", "Download", "Share", "Map", "Cancel", "Retry"
        )
    }

    @Test
    fun rows_skipBlank() {
        val rows = CloudItemInfoFacts.rows(
            CloudItemInfoFacts.Snapshot(title = "X", syncLabel = "  ", idText = null)
        )
        assertThat(rows).isEmpty()
    }
}
