package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Decision BF1 — Cancel/Retry chrome helpers (offline). */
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
            "Deleting…"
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
    fun softBlockBusyMessage_mentionsCancel() {
        assertThat(CloudBigFolderOpControl.SOFT_BLOCK_BUSY).contains("Cancel")
    }
}
