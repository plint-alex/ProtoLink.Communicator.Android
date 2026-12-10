package ru.protolink.communicator.sync.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CloudItemSyncStatusTest {
    @Test
    fun labelForPhase_exactEnLabels() {
        assertThat(CloudItemSyncStatus.labelForPhase(null)).isEqualTo("Synced")
        assertThat(CloudItemSyncStatus.labelForPhase("")).isEqualTo("Synced")
        assertThat(CloudItemSyncStatus.labelForPhase(CloudItemSyncStatus.PhaseTransferring))
            .isEqualTo("Transferring")
        assertThat(CloudItemSyncStatus.labelForPhase(CloudItemSyncStatus.PhasePendingDelete))
            .isEqualTo("Pending delete")
        assertThat(CloudItemSyncStatus.labelForPhase(CloudItemSyncStatus.PhaseFailed))
            .isEqualTo("Failed")
        assertThat(CloudItemSyncStatus.labelForPhase(CloudItemSyncStatus.PhasePendingMeta))
            .isEqualTo("Pending meta")
    }

    @Test
    fun isAwaitingLocalBytes_blocksLocalRemovedDeleteEntity() {
        assertThat(CloudItemSyncStatus.isAwaitingLocalBytes(CloudItemSyncStatus.PhaseTransferring))
            .isTrue()
        assertThat(CloudItemSyncStatus.isAwaitingLocalBytes(CloudItemSyncStatus.PhasePendingMeta))
            .isTrue()
        // MSR1: sticky Failed re-awaits materialize (same class as Transferring).
        assertThat(CloudItemSyncStatus.isAwaitingLocalBytes(CloudItemSyncStatus.PhaseFailed))
            .isTrue()
        assertThat(CloudItemSyncStatus.isAwaitingLocalBytes(CloudItemSyncStatus.PhaseSynced))
            .isFalse()
        assertThat(CloudItemSyncStatus.isAwaitingLocalBytes(""))
            .isFalse()
    }

    @Test
    fun showsUnsyncedAffordance_notForSynced() {
        assertThat(CloudItemSyncStatus.showsUnsyncedAffordance("")).isFalse()
        assertThat(CloudItemSyncStatus.showsUnsyncedAffordance(CloudItemSyncStatus.PhaseSynced))
            .isFalse()
        assertThat(CloudItemSyncStatus.showsUnsyncedAffordance(CloudItemSyncStatus.PhaseTransferring))
            .isTrue()
    }
}
