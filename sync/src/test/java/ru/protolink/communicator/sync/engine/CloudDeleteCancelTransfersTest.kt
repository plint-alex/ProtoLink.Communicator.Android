package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import ru.protolink.communicator.sync.fakes.InMemoryFileSystem
import ru.protolink.communicator.sync.model.CloudItemSyncStatus

/** CDC1 offline: abort gate + incomplete partial discard. */
class CloudDeleteCancelTransfersTest {
    @Before
    fun setUp() {
        CloudTransferAbortGate.resetForTests()
    }

    @After
    fun tearDown() {
        CloudTransferAbortGate.resetForTests()
    }

    @Test
    fun abortTransfers_marksIds() {
        val id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        assertThat(CloudTransferAbortGate.isAborted(id)).isFalse()
        CloudTransferAbortGate.abortTransfers(listOf(id))
        assertThat(CloudTransferAbortGate.isAborted(id)).isTrue()
        assertThat(CloudTransferAbortGate.isAborted(id.replace("-", ""))).isTrue()
    }

    @Test
    fun shouldSkipTransfer_whenAborted() {
        val id = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        assertThat(
            CloudDeleteCancelTransfers.shouldSkipTransfer(id) { false }
        ).isFalse()
        assertThat(
            CloudDeleteCancelTransfers.shouldSkipTransfer(id) { it == id }
        ).isTrue()
    }

    @Test
    fun shouldDiscardIncompletePartial_onlyTransferringWithLocalFile() {
        assertThat(
            CloudDeleteCancelTransfers.shouldDiscardIncompletePartial(
                isFolder = false,
                syncPhase = CloudItemSyncStatus.PhaseTransferring,
                localFileExists = false
            )
        ).isFalse()
        assertThat(
            CloudDeleteCancelTransfers.shouldDiscardIncompletePartial(
                isFolder = false,
                syncPhase = CloudItemSyncStatus.PhaseTransferring,
                localFileExists = true
            )
        ).isTrue()
        assertThat(
            CloudDeleteCancelTransfers.shouldDiscardIncompletePartial(
                isFolder = false,
                syncPhase = CloudItemSyncStatus.PhaseSynced,
                localFileExists = true
            )
        ).isFalse()
    }

    @Test
    fun discardIncompletePartials_deletesOnlyAbortedTransferring_leavesSibling() {
        val fs = InMemoryFileSystem()
        val root = "mem://cdc1"
        fs.writeFile(root, "partial.bin", byteArrayOf(1, 2, 3))
        fs.writeFile(root, "sibling.bin", byteArrayOf(9, 9))
        val abortedId = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val siblingId = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
        val discarded = CloudDeleteCancelTransfers.discardIncompletePartialsForIds(
            fs,
            root,
            listOf(
                CloudDeleteCancelTransfers.MetaRow(
                    abortedId, "partial.bin", false, CloudItemSyncStatus.PhaseTransferring
                ),
                CloudDeleteCancelTransfers.MetaRow(
                    siblingId, "sibling.bin", false, CloudItemSyncStatus.PhaseTransferring
                ),
                CloudDeleteCancelTransfers.MetaRow(
                    abortedId, "complete.txt", false, CloudItemSyncStatus.PhaseSynced
                )
            ),
            setOf(abortedId)
        )
        assertThat(discarded).contains("partial.bin")
        assertThat(fs.exists(root, "partial.bin")).isFalse()
        assertThat(fs.exists(root, "sibling.bin")).isTrue()
    }

    @Test
    fun clearAborted_allowsFutureTransfers() {
        val id = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee"
        CloudTransferAbortGate.abortTransfers(listOf(id))
        CloudTransferAbortGate.clearAborted(listOf(id))
        assertThat(CloudTransferAbortGate.isAborted(id)).isFalse()
    }
}
