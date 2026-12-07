package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Decision BF1 / BF1-R — Cancel/Retry chrome helpers (offline). */
class CloudBigFolderOpControlTest {

    @Test
    fun isCancellableBusyStatus_trueForInFlightOps() {
        listOf(
            "Syncing…",
            "Uploading…",
            "Full sync queued…",
            "Waiting for sync lock…",
            "Force download…",
            "Force upload…",
            "Deleting…",
            "Deleting… 12/450",
            "Mapping…",
            "Mapped — syncing…"
        ).forEach { status ->
            assertThat(CloudBigFolderOpControl.isCancellableBusyStatus(status)).isTrue()
            assertThat(CloudBigFolderOpControl.isRetryableStatus(status)).isFalse()
        }
    }

    @Test
    fun isCancellableBusyStatus_falseWhenIdleOrCancelling() {
        listOf("Ready", "Soft Ready", "Cancelled", "Cancelling…", "", null).forEach { status ->
            assertThat(CloudBigFolderOpControl.isCancellableBusyStatus(status)).isFalse()
        }
    }

    @Test
    fun isRetryableStatus_trueAfterCancelOrFail() {
        listOf(
            "Cancelled",
            "Timed out waiting for sync lock.",
            "Something went wrong",
            "Sync failed",
            "Sync error"
        ).forEach { status ->
            assertThat(CloudBigFolderOpControl.isRetryableStatus(status)).isTrue()
            assertThat(CloudBigFolderOpControl.isCancellableBusyStatus(status)).isFalse()
        }
    }

    @Test
    fun softBlockBusyMessage_mentionsCancelAndMap() {
        assertThat(CloudBigFolderOpControl.SOFT_BLOCK_BUSY).contains("Cancel")
        assertThat(CloudBigFolderOpControl.SOFT_BLOCK_BUSY).contains("Map")
    }

    @Test
    fun shouldUseProgressiveDelete_aboveThreshold() {
        assertThat(CloudBigFolderOpControl.shouldUseProgressiveDelete(1)).isFalse()
        assertThat(
            CloudBigFolderOpControl.shouldUseProgressiveDelete(
                CloudBigFolderOpControl.PROGRESSIVE_DELETE_KNOWN_THRESHOLD
            )
        ).isFalse()
        assertThat(
            CloudBigFolderOpControl.shouldUseProgressiveDelete(
                CloudBigFolderOpControl.PROGRESSIVE_DELETE_KNOWN_THRESHOLD + 1
            )
        ).isTrue()
    }

    @Test
    fun formatDeletingProgress_showsCounts() {
        assertThat(CloudBigFolderOpControl.formatDeletingProgress(0, 0)).isEqualTo("Deleting…")
        assertThat(CloudBigFolderOpControl.formatDeletingProgress(3, 10)).isEqualTo("Deleting… 3/10")
    }
}
