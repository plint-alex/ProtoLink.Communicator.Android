package ru.protolink.communicator.sync.model

/**
 * CMS1 EN labels + phase tokens for sync-meta / Cloud chrome.
 * Facts only — Cancel/Retry stay on BF1/CSB2 strip, not Entity/info.
 */
object CloudItemSyncStatus {
    const val PendingMeta = "Pending meta"
    const val Transferring = "Transferring"
    const val Synced = "Synced"
    const val PendingDelete = "Pending delete"
    const val Failed = "Failed"

    const val PhasePendingMeta = "pending-meta"
    const val PhaseTransferring = "transferring"
    const val PhaseSynced = "synced"
    const val PhasePendingDelete = "pending-delete"
    const val PhaseFailed = "failed"

    fun labelForPhase(phase: String?): String = when {
        phase.isNullOrBlank() || phase.equals(PhaseSynced, ignoreCase = true) -> Synced
        phase.equals(PhasePendingMeta, ignoreCase = true) -> PendingMeta
        phase.equals(PhaseTransferring, ignoreCase = true) -> Transferring
        phase.equals(PhasePendingDelete, ignoreCase = true) -> PendingDelete
        phase.equals(PhaseFailed, ignoreCase = true) -> Failed
        else -> Synced
    }

    fun isFullySynced(phase: String?): Boolean =
        phase.isNullOrBlank() || phase.equals(PhaseSynced, ignoreCase = true)

    /**
     * Meta painted but local bytes not settled — must not Local Removed → DeleteEntity.
     * MSR1: sticky [PhaseFailed] re-awaits materialize/repair (same class as Transferring).
     */
    fun isAwaitingLocalBytes(phase: String?): Boolean =
        phase.equals(PhasePendingMeta, ignoreCase = true) ||
            phase.equals(PhaseTransferring, ignoreCase = true) ||
            phase.equals(PhaseFailed, ignoreCase = true)

    fun showsUnsyncedAffordance(phase: String?): Boolean = !isFullySynced(phase)

    fun badgeGlyph(phase: String?): String = when {
        isFullySynced(phase) -> "✓"
        phase.equals(PhasePendingDelete, ignoreCase = true) -> "⌫"
        phase.equals(PhaseFailed, ignoreCase = true) -> "!"
        else -> "⟳"
    }
}
