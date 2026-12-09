package ru.protolink.communicator.sync.engine

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job

/**
 * CDC1 — process-wide abort set for in-flight Cloud byte upload/download by remote id.
 * Delete confirm registers known deleted ids; SyncEngine skips aborted work and cancels linked Jobs
 * (NFR-SYNC-1 soft-continue for siblings). Distinct from BF1 SyncFlight.cancelUserCloudOp.
 */
object CloudTransferAbortGate {
    private val aborted = ConcurrentHashMap<String, Boolean>()
    private val itemJobs = ConcurrentHashMap<String, Job>()

    fun normalizeId(remoteId: String): String =
        remoteId.replace("-", "").lowercase()

    /** Mark ids aborted and cancel any linked in-flight item Jobs (CDC1 at Delete confirm). */
    fun abortTransfers(remoteIds: Iterable<String>) {
        for (raw in remoteIds) {
            val id = normalizeId(raw)
            if (id.isEmpty()) continue
            aborted[id] = true
            itemJobs[id]?.cancel(CancellationException("CDC1: transfer aborted"))
        }
    }

    fun isAborted(remoteId: String): Boolean {
        val id = normalizeId(remoteId)
        return id.isNotEmpty() && aborted.containsKey(id)
    }

    /**
     * Bind current coroutine Job to [remoteId] so [abortTransfers] can cancel mid-HTTP.
     * Call from transfer scopes; clears on [endItem].
     */
    suspend fun beginItem(remoteId: String) {
        val id = normalizeId(remoteId)
        if (id.isEmpty()) return
        val job = currentCoroutineContext().job
        itemJobs[id] = job
        if (aborted.containsKey(id)) {
            job.cancel(CancellationException("CDC1: already aborted"))
        }
    }

    fun endItem(remoteId: String) {
        val id = normalizeId(remoteId)
        if (id.isEmpty()) return
        itemJobs.remove(id)
    }

    fun clearAborted(remoteIds: Iterable<String>) {
        for (raw in remoteIds) {
            aborted.remove(normalizeId(raw))
        }
    }

    /** Test-only: clear singleton leftovers between unit tests. */
    fun resetForTests() {
        aborted.clear()
        itemJobs.clear()
    }

    class TransferAbortedException(val remoteId: String) :
        CancellationException("CDC1: transfer aborted for $remoteId")
}
