package ru.protolink.communicator.syncadapt

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import ru.protolink.communicator.data.MappingStore
import ru.protolink.communicator.sync.engine.MappedSyncResumeCursorStore
import ru.protolink.communicator.sync.engine.SyncEngine
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.MetadataStore
import java.util.concurrent.TimeUnit

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val mappingStore: MappingStore,
    private val metadataStore: MetadataStore,
    private val remote: ApiRemoteCloud,
    private val localFs: SafLocalFileSystem
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val mappings = mappingStore.load().map {
            SyncMapping(
                id = it.cloudFolderId.replace("-", ""),
                cloudFolderId = it.cloudFolderId,
                localRootPath = it.localPath,
                cloudFolderName = it.cloudFolderName
            )
        }
        if (mappings.isEmpty()) {
            Log.i(TAG, "No mappings; skip")
            return Result.success()
        }
        if (SyncFlight.forcePreferred.get()) {
            SyncFlight.deferredFull.set(true)
            Log.i(TAG, "Skip; Force preferred (deferred full)")
            return Result.success()
        }
        if (!SyncFlight.mutex.tryLock()) {
            SyncFlight.deferredFull.set(true)
            Log.i(TAG, "Skip; another sync is already running (deferred full)")
            return Result.success()
        }
        // Do not bind this worker Job as exclusive — Force preempt must cancel detached work
        // inside runDeferringToForce, not the mutex owner (1.0.65 structured-join stall).
        var handoffDeferred = false
        return try {
            // Win DrainDeferred: Exchange deferred→0 then reconcile. Worker entry is itself a
            // full pass claim — set deferred so the loop runs ≥1 (parity with requestFullSync).
            SyncFlight.deferredFull.set(true)
            var passes = 0
            while (
                passes < 2 &&
                    SyncFlight.deferredFull.getAndSet(false) &&
                    !SyncFlight.forcePreferred.get()
            ) {
                Log.i(TAG, "Reconcile ${mappings.size} mapping(s)")
                val result = SyncFlight.runDeferringToForce {
                    SyncEngine(
                        metadataStore,
                        localFs,
                        remote,
                        resumeStore = MappedSyncResumeCursorStore.forDir(applicationContext.filesDir)
                    ).reconcileAll(mappings)
                }
                if (result == null) {
                    Log.i(TAG, "Reconcile yielded to Force")
                    break
                }
                Log.i(TAG, "Done local=${result.localChanges} remote=${result.remoteChanges}")
                passes++
            }
            // Soft-cap may leave Sync/UI deferredFull — Win never unlocks with Exchange set.
            handoffDeferred = SyncDeferredDrain.shouldHandoffDeferred(
                SyncFlight.deferredFull.get(),
                SyncFlight.forcePreferred.get()
            )
            Result.success()
        } catch (e: CancellationException) {
            Log.i(TAG, "Reconcile cancelled (Force preempt)")
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Sync failed", e)
            Result.retry()
        } finally {
            SyncFlight.mutex.unlock()
            // Re-enter via one-shot worker so UI Sync coalesce is not orphaned while interval
            // AutoPush skips deferredFull (1.0.123 DOWNLOAD_API_ONLY_NOT_ON_SAF class).
            if (handoffDeferred && !SyncFlight.forcePreferred.get()) {
                runNow(applicationContext)
            }
        }
    }

    companion object {
        private const val TAG = "ProtoLinkSync"
        private const val UNIQUE_PERIODIC = "protolink-cloud-sync"
        private const val UNIQUE_ONESHOT = "protolink-cloud-sync-now"

        fun enqueue(context: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC)
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_ONESHOT)
            Log.i(TAG, "Cancelled periodic/oneshot WorkManager sync")
        }

        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_ONESHOT,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>().build()
            )
        }
    }
}
