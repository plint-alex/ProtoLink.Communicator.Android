package ru.protolink.communicator.sync.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import ru.protolink.communicator.sync.model.CloudItemSyncStatus
import ru.protolink.communicator.sync.model.FsEntry
import ru.protolink.communicator.sync.model.LocalChange
import ru.protolink.communicator.sync.model.RemoteChange
import ru.protolink.communicator.sync.model.RemoteEntry
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.LocalFileSystem
import ru.protolink.communicator.sync.ports.MetadataStore
import ru.protolink.communicator.sync.ports.RemoteCloud
import ru.protolink.communicator.sync.ports.RemoteCreateItem
import java.time.Instant
import kotlin.coroutines.coroutineContext

class SyncEngine(
    private val store: MetadataStore,
    fs: LocalFileSystem,
    private val remote: RemoteCloud,
    private val localClassifier: LocalChangeClassifier = LocalChangeClassifier(),
    private val remoteClassifier: RemoteChangeClassifier = RemoteChangeClassifier(),
    private val onLiveStatus: ((MappedSyncLiveStatus) -> Unit)? = null,
    private val onLockedDeferred: ((String) -> Unit)? = null,
    resumeStore: MappedSyncResumeCursorStore = MappedSyncResumeCursorStore.memory()
) {
    private val deferredLocked = linkedSetOf<String>()
    private var lastLiveStatus: MappedSyncLiveStatus? = null
    private val fs: LocalFileSystem = MappedLockedRetryingFs(fs) { path, _ -> onMappedLockWait(path) }
    private var activityMapping: SyncMapping? = null
    private var activityStep: MappedSyncPipelineStep = MappedSyncPipelineStep.LocalStore
    private val resume = MappedSyncResumeSession(resumeStore)
    /** Full mapping list for this Sync/AutoPush pass so subset needFull/rematerialize still sees FileBytes siblings. */
    private var syncPassMappings: List<SyncMapping> = emptyList()

    /** SRC1: flush the in-flight mapped-root cursor (shutdown / Cancel / Force). */
    fun flushResumeCursor() = resume.flush()

    private fun beginRootCursor(mapping: SyncMapping) {
        resume.begin(mapping.id)
        resume.dropGonePaths { cursorPathBelongsToMapping(mapping, it) }
    }

    private fun cursorPathBelongsToMapping(mapping: SyncMapping, relativePath: String): Boolean {
        val path = PathUtil.normalize(relativePath)
        if (path.isEmpty()) return true
        if (fs.exists(mapping.localRootPath, path)) return true
        val prefix = "$path/"
        return store.getAll(mapping.id).any {
            val rel = PathUtil.normalize(it.relativePath)
            rel == path || rel.startsWith(prefix)
        }
    }

    private fun fileBytesResumeRelativePath(mapping: SyncMapping): String {
        val cursor = if (resume.owns(mapping.id)) {
            resume.active
        } else {
            resume.store.tryGetUnsettled(mapping.id)
        } ?: return ""
        if (cursor.complete || cursor.step != MappedSyncPipelineStep.FileBytes) return ""
        val rel = PathUtil.normalize(cursor.relativePath)
        if (rel.isNotEmpty()) return rel
        return PathUtil.parentOf(cursor.item)
    }

    private fun bindActivity(mapping: SyncMapping, step: MappedSyncPipelineStep) {
        activityMapping = mapping
        activityStep = step
        val relativePath = if (step == MappedSyncPipelineStep.FileBytes) {
            fileBytesResumeRelativePath(mapping)
        } else {
            ""
        }
        if (step == MappedSyncPipelineStep.FileBytes && relativePath.isNotEmpty()) {
            resume.markFileBytesRelativePath(mapping.id, relativePath)
        }
        emitLive(mapping, step, fileName = null, MappedSyncByteDirection.None, relativePath)
    }

    private fun emitWalkFolder(mapping: SyncMapping, relativePath: String?) {
        val incoming = PathUtil.normalize(relativePath ?: "")
        val painted = if (activityStep == MappedSyncPipelineStep.FileBytes && incoming.isEmpty()) {
            fileBytesResumeRelativePath(mapping).ifBlank { incoming }
        } else {
            relativePath
        }
        if (activityStep == MappedSyncPipelineStep.FileBytes) {
            resume.markFileBytesRelativePath(mapping.id, painted ?: "")
        }
        emitLive(
            mapping,
            activityStep,
            fileName = null,
            MappedSyncByteDirection.None,
            painted
        )
    }

    private fun emitWalkFolder(relativePath: String?) {
        val mapping = activityMapping ?: return
        emitWalkFolder(mapping, relativePath)
    }

    private fun reportByteActivity(relativePath: String, direction: MappedSyncByteDirection) {
        val mapping = activityMapping ?: return
        if (relativePath.isBlank()) return
        val trimmed = relativePath.replace('\\', '/').trim('/')
        val slash = trimmed.lastIndexOf('/')
        val fileName = if (slash < 0) trimmed else trimmed.substring(slash + 1)
        val parent = if (slash < 0) "" else trimmed.substring(0, slash)
        activityStep = MappedSyncPipelineStep.FileBytes
        resume.markItemEntered(mapping.id, trimmed)
        emitLive(mapping, MappedSyncPipelineStep.FileBytes, fileName, direction, parent)
    }

    private fun emitLive(
        mapping: SyncMapping,
        step: MappedSyncPipelineStep,
        fileName: String?,
        direction: MappedSyncByteDirection,
        relativePath: String?
    ) {
        val live = MappedSyncLiveStatus(
            MappedSyncStatusFormat.folderLabel(mapping),
            step,
            fileName,
            direction,
            MappedSyncStatusFormat.displayRelativePath(relativePath)
        )
        lastLiveStatus = live
        try {
            onLiveStatus?.invoke(live)
        } catch (_: Exception) {
        }
    }

    private fun onMappedLockWait(relativePath: String) {
        val name = SyncLockedFile.fileName(relativePath)
        val previous = lastLiveStatus
        val live = if (previous != null) {
            previous.copy(lockedFileName = name)
        } else {
            val mapping = activityMapping ?: return
            MappedSyncLiveStatus(
                MappedSyncStatusFormat.folderLabel(mapping),
                MappedSyncPipelineStep.FileBytes,
                name,
                MappedSyncByteDirection.None,
                "",
                name
            )
        }
        lastLiveStatus = live
        try {
            onLiveStatus?.invoke(live)
        } catch (_: Exception) {
        }
    }

    private fun beginLockedIoPass() {
        deferredLocked.clear()
    }

    private fun deferLockedMappedFile(phase: String, relativePath: String, ex: Throwable) {
        val path = PathUtil.normalize(relativePath)
        deferredLocked.add(path.ifEmpty { relativePath })
        SyncLockedFile.logDeferred(phase, relativePath, ex)
        val name = SyncLockedFile.fileName(relativePath)
        try {
            onLockedDeferred?.invoke(name)
        } catch (_: Exception) {
        }
    }

    /** Missing-path or deferred lock on mapped byte IO. Other exceptions stay with the caller. */
    private fun trySoftFailMappedByteIo(phase: String, relativePath: String, ex: Throwable): Boolean {
        if (SyncMissingLocalPath.isMissing(ex)) {
            SyncMissingLocalPath.log(phase, relativePath, relativePath, ex)
            return true
        }
        if (SyncLockedFile.isLocked(ex)) {
            deferLockedMappedFile(phase, relativePath, ex)
            return true
        }
        return false
    }

    private fun snapshotMappedFs(
        mapping: SyncMapping,
        computeContentHashes: Boolean,
        skipRelativePath: ((String) -> Boolean)? = null
    ): List<FsEntry> = fs.snapshot(
        mapping.localRootPath,
        computeContentHashes,
        skipRelativePath,
        onVisitFolder = { emitWalkFolder(mapping, it) }
    )

    /**
     * SYN1: local scan writes observed local facts and LocalUpdateTime.
     * Last-sync SizeBytes / ContentHash stay the Compare baseline.
     * Missing mapped path soft-fails and continues (NFR-SYNC-1).
     */
    private fun mappedRootPresent(mapping: SyncMapping): Boolean =
        fs.exists(mapping.localRootPath, "")

    private fun inventoryLocalIntoStore(mapping: SyncMapping) {
        if (!mappedRootPresent(mapping)) {
            SyncMissingLocalPath.log("InventoryLocalIntoStore", "", mapping.localRootPath)
            return
        }
        val snap = try {
            snapshotMappedFs(mapping, computeContentHashes = false)
        } catch (e: Exception) {
            if (!SyncMissingLocalPath.isMissing(e)) throw e
            SyncMissingLocalPath.log("InventoryLocalIntoStore", mapping.localRootPath, mapping.cloudFolderId, e)
            return
        }
        SyncEngineSyn1.inventoryLocalIntoStore(store, mapping, snap)
    }

    /** SYN1: after the local DB records a local delete, Cloud-follow before metadata. */
    private suspend fun followLocalDeletesToRemote(mapping: SyncMapping) {
        if (!mappedRootPresent(mapping)) {
            SyncMissingLocalPath.log("FollowLocalDeletesToRemote", "", mapping.localRootPath)
            return
        }
        val snap = try {
            snapshotMappedFs(mapping, computeContentHashes = false)
        } catch (e: Exception) {
            if (!SyncMissingLocalPath.isMissing(e)) throw e
            SyncMissingLocalPath.log("FollowLocalDeletesToRemote", mapping.localRootPath, mapping.cloudFolderId, e)
            return
        }
        SyncEngineSyn1.followLocalDeletesToRemote(store, fs, remote, mapping, snap, localClassifier)
    }

    /**
     * AT-SLK1-2: empty dest restores cloud bytes. Do not upload 0 B over a non-empty remote.
     * Write lock still sleep-retries via MappedLockedRetryingFs.
     */
    private suspend fun restoreEmptyMappedDest(
        mapping: SyncMapping,
        meta: SyncItemMeta,
        path: String,
        dirty: MutableSet<String>
    ): Boolean {
        val cloud = downloadFile(meta.remoteId, meta.relativePath)
        if (cloud == null || cloud.isEmpty()) return false
        try {
            fs.writeFile(mapping.localRootPath, meta.relativePath, cloud)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (!SyncLockedFile.isLocked(e)) throw e
            // chmod 000 dest still on media is lock — do not rematerialize while locked.
            // Leftover-owner chmod 660 can fail canRead while length stays 0 — rematerialize.
            if (isMappedDestChmod000Lock(mapping, meta.relativePath)) throw e
            // MediaProvider can still deny the existing dest document after chmod 660.
            // True-missing rematerialize lands because the leaf is gone — delete then create.
            fs.delete(mapping.localRootPath, meta.relativePath, false)
            fs.writeFile(mapping.localRootPath, meta.relativePath, cloud)
        }
        store.upsert(
            meta.copy(
                sizeBytes = cloud.size.toLong(),
                contentHash = ContentHashUtil.sha256Hex(cloud),
                remoteUpdateTime = Instant.now()
            )
        )
        dirty.add(path)
        return true
    }

    /**
     * AT-SLK1-2: a present 0 B dest with non-empty meta is unfinished download.
     * AutoPush rematerialize used to skip it because the empty file still exists.
     */
    private suspend fun restoreEmptyMappedDestsIfNeeded(
        mapping: SyncMapping,
        dirty: MutableSet<String>
    ): Int {
        var restored = 0
        for (meta in store.getAll(mapping.id)) {
            coroutineContext.ensureActive()
            if (meta.isFolder || meta.sizeBytes <= 0L) continue
            if (!SyncMetaRemoteIdUniqueness.isBound(meta.remoteId)) continue
            if (!fs.exists(mapping.localRootPath, meta.relativePath)) continue
            val path = PathUtil.normalize(meta.relativePath)
            if (activityStep == MappedSyncPipelineStep.FileBytes &&
                resume.active?.step == MappedSyncPipelineStep.FileBytes
            ) {
                emitWalkFolder(mapping, PathUtil.parentOf(path))
            }
            val len = try {
                fs.fileLengthBytes(mapping.localRootPath, meta.relativePath)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (trySoftFailMappedByteIo("RestoreEmptyMappedDest", path, e)) continue
                throw e
            }
            if (len != 0L) continue
            try {
                if (restoreEmptyMappedDest(mapping, meta, path, dirty)) restored++
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!trySoftFailMappedByteIo("RestoreEmptyMappedDest", path, e)) throw e
            }
        }
        return restored
    }

    /**
     * chmod 000 dest still on media: length throws or dest is unreadable and not a
     * present 0 B leftover-owner file. Present empty dest after chmod 660 is restore.
     */
    private fun isMappedDestChmod000Lock(mapping: SyncMapping, relativePath: String): Boolean {
        return try {
            val len = fs.fileLengthBytes(mapping.localRootPath, relativePath)
            if (len == 0L && fs.exists(mapping.localRootPath, relativePath)) return false
            !fs.canReadMappedFile(mapping.localRootPath, relativePath)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            SyncLockedFile.isLocked(e)
        }
    }

    /** CDC1: honor Delete-confirm abort gate on getFile (soft-null; siblings continue). */
    private suspend fun downloadFile(entityId: String, relativePath: String = ""): ByteArray? {
        reportByteActivity(relativePath, MappedSyncByteDirection.Download)
        if (CloudTransferAbortGate.isAborted(entityId)) return null
        CloudTransferAbortGate.beginItem(entityId)
        try {
            return remote.downloadFile(entityId)
        } catch (e: CancellationException) {
            if (CloudTransferAbortGate.isAborted(entityId)) return null
            throw e
        } finally {
            CloudTransferAbortGate.endItem(entityId)
        }
    }

    /** CDC1: honor Delete-confirm abort gate on AddFile upload (no-op when aborted). */
    private suspend fun uploadFile(
        entityId: String,
        name: String,
        bytes: ByteArray,
        mimeType: String,
        relativePath: String = ""
    ) {
        reportByteActivity(relativePath.ifBlank { name }, MappedSyncByteDirection.Upload)
        if (CloudTransferAbortGate.isAborted(entityId)) return
        CloudTransferAbortGate.beginItem(entityId)
        try {
            remote.uploadFile(entityId, name, bytes, mimeType)
        } catch (e: CancellationException) {
            if (CloudTransferAbortGate.isAborted(entityId)) return
            throw e
        } finally {
            CloudTransferAbortGate.endItem(entityId)
        }
    }

    companion object {
        /**
         * Per-item getFile budget (Win RemoteDownloadBudget 45s). One hung download must not
         * keep ApplyCompare / ApplyRemote open past the daily-use LastSync window.
         */
        var remoteDownloadBudgetMs: Long = 45_000L

        /**
         * Map-root GetEntities lag after Api AddEntity (1.0.124–125 DOWNLOAD SAF miss /
         * idle chrome on c01a45a2). Coalesce-only Sync starts Walk immediately; tip 1.0.121
         * waitForLane accidentally delayed listing enough for the plant to appear. Win
         * RequestFullSync scheduling has similar natural delay — not an Android-only Sync
         * path. Tip 1.0.125 used 750ms once (still miss). Tip 1.0.126: ~2s lag + optional
         * second re-list when the first adds no new root ids. Tests may set 0.
         */
        var mapRootRelistLagMs: Long = 2_000L

        /** Max map-root IncludeValues re-lists before deep BFS (AddEntity→list lag). */
        const val MAP_ROOT_RELIST_MAX_ATTEMPTS = 2

        /**
         * Parallel GetEntities for folder walk. Align with Windows
         * GetEntitiesThrottlingHandler.SyncLaneConcurrency (24). Must pair with OkHttp
         * maxRequestsPerHost ≥ this (default 5 capped live Force to ~140–180 GE/min).
         */
        const val WALK_REMOTE_CONCURRENCY = 24

        /**
         * Ids IncludeValues batch size for Force name resolve.
         * Live 1.0.53: concurrent batches of 200 hit HTTP 504 Gateway Time-out (~90s).
         * 1.0.54 used 25 (safe but too slow — mid-name GE past 28m). 50 stays under the
         * gateway budget while cutting name-pass wall ~2× vs 25.
         */
        const val FORCE_NAME_BATCH = 50

        /**
         * Parallel Ids IncludeValues name resolve. Keep below [WALK_REMOTE_CONCURRENCY]:
         * 24×200 Values smashed Api/gateway (ForceIdsNames 504 class). 1.0.54 used 2 and
         * never reached downloadFile on ~15–20k edges (~10 ids/s). 8 × batch 50 ≈80 ids/s
         * keeps half-split on 5xx (NFR-SYNC-1).
         */
        const val FORCE_NAME_CONCURRENCY = 8

        /**
         * Force structure inventory: parents per GetEntities ParentIdsMatchAny call.
         * Cuts GE count ~batch vs 1/folder (live ~3.5k×RTT was still mid-walk at 30m).
         */
        const val FORCE_PARENT_BATCH = 48

        /**
         * Parallel getFile / mkdir materialize within a Force wave. Live 1.0.56 was sequential
         * (~12 files/min with SAF listChildren gaps) and never reached Force-complete in ~25m.
         * Align with name concurrency; OkHttp maxRequestsPerHost already ≥ walk (24).
         */
        const val FORCE_DOWNLOAD_CONCURRENCY = 8

        /** Force inventory GetEntities attempts (transient HTTP 5xx). */
        const val FORCE_INVENTORY_MAX_ATTEMPTS = SyncInventoryFetch.MAX_ATTEMPTS

        /** Win SyncMappedHidePrune.AutoPushMaxBoundItems: UT1-sized maps walk on AutoPush. */
        const val AUTOPUSH_MATERIALIZE_MAX_BOUND_ITEMS = 500

        /**
         * Lower = materialize / deepen earlier (AC fill folders before wide sibling trees).
         * Any path segment matches — live `protolink.ru/agents/…` must not stay prio-2 behind
         * hundreds of mapping-root screenshots.
         */
        fun forcePathPriority(relativePath: String): Int {
            val parts = PathUtil.normalize(relativePath).lowercase()
                .split('/')
                .filter { it.isNotEmpty() }
            if (parts.any { it == "films" || it == "agentteamverify" }) return 0
            if (parts.any { it == "agents" || it.contains("test") }) return 1
            return 2
        }

        /**
         * Live 1.0.62 FAIL: Force getFile'd the entire MyNotesFolder (protolink.ru/agents→741+
         * and still incomplete at ~24m). Daily-use Force must finish: always download AC (prio 0);
         * elsewhere only Notes leaf pages (index.html) — structure+register the rest (binaries,
         * evidence dumps) so Force-complete + prune land without unbounded blob getFile.
         */
        fun forceShouldDownloadFile(relativePath: String): Boolean {
            if (forcePathPriority(relativePath) == 0) return true
            val name = PathUtil.nameOf(relativePath).lowercase()
            return name == "index.html" || name == "index.htm"
        }
    }
    data class Result(
        val localChanges: Int,
        val remoteChanges: Int
    )

    suspend fun reconcileAll(
        mappings: List<SyncMapping>
    ): Result {
        val ownsPass = beginSyncPass(mappings)
        try {
        beginLockedIoPass()
        var localCount = 0
        var remoteCount = 0

        val bootstrapOrder = orderMappingsUnfinishedFirst(mappings)
        // SRC1 leftover cursor must be observed before SYN1 inventory beginRootCursor,
        // otherwise a from-start pass looks unfinished and walk/apply interleaves per map.
        val resumeUniverseAtStart = if (syncPassMappings.isNotEmpty()) syncPassMappings else mappings
        val resumePass = resumeUniverseAtStart.any { resume.isUnsettled(it.id) }
        // SYN1: from-start mapped pass scans local SAF and writes local facts +
        // local change time, then Cloud-follows recorded local deletes, before
        // Cloud metadata of that pass. SRC1 unfinished FileBytes resume stays.
        for (mapping in bootstrapOrder) {
            coroutineContext.ensureActive()
            if (shouldDeferSiblingWhileFileBytesUnfinished(mapping, mappings)) continue
            try {
                beginRootCursor(mapping)
                if (!resume.resumeSkipsLocalInventory() && !resume.resumeSkipsCloudWalk()) {
                    bindActivity(mapping, MappedSyncPipelineStep.LocalStore)
                    inventoryLocalIntoStore(mapping)
                    followLocalDeletesToRemote(mapping)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!SyncMissingLocalPath.isMissing(e)) throw e
                SyncMissingLocalPath.log("ReconcileAll.LocalStore", mapping.localRootPath, mapping.cloudFolderId, e)
            }
        }
        for (mapping in bootstrapOrder) {
            coroutineContext.ensureActive()
            if (shouldDeferSiblingWhileFileBytesUnfinished(mapping, mappings)) continue
            try {
                bindActivity(mapping, MappedSyncPipelineStep.CloudMeta)
                val bound = store.getAll(mapping.id).filter { SyncMetaRemoteIdUniqueness.isBound(it.remoteId) }
                // Empty / folders-only bound inventory → pull remote files.
                // SYN1 unbound LocalOnly scan rows are not a warm remote bind.
                if (bound.isEmpty() || bound.none { !it.isFolder }) {
                    bootstrapFromRemote(mapping)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!SyncMissingLocalPath.isMissing(e)) throw e
                SyncMissingLocalPath.log("ReconcileAll.Bootstrap", mapping.localRootPath, mapping.cloudFolderId, e)
            }
        }

        // Build remote trees once. Progressive Walk materializes Api-only kids as soon as a
        // folder listing discovers them (Force wave parity) so phone GE×~1k folders cannot
        // starve ApplyRemote past the Sync wait (1.0.118 DOWNLOAD_API_ONLY_NOT_ON_SAF late SAF).
        val remoteLocated = mutableListOf<RemoteChangeClassifier.RemoteLocated>()
        val progressiveDirty = mutableSetOf<String>()
        val ordered = orderMappingsUnfinishedFirst(mappings)
        rematerializeSmallMapsMissingLocals(ordered)
        val byId = mappings.associateBy { it.id }
        // SRC1: per-mapping cursor. Completed passes walk every mapping first so cross-map
        // remote moves stay visible to Apply. Resume of an unfinished FileBytes root finishes
        // that root before a sibling cloud meta or local walk. Subset needFull still uses the
        // pass universe so a folders-only sibling cannot walk while ProtoLinkNotes FileBytes
        // stays unfinished.
        if (resumePass) {
            for (mapping in ordered) {
                if (shouldDeferSiblingWhileFileBytesUnfinished(mapping, mappings)) continue
                reconstructRemoteFromStore(mapping, remoteLocated)
            }
            for (mapping in ordered) {
                coroutineContext.ensureActive()
                if (shouldDeferSiblingWhileFileBytesUnfinished(mapping, mappings)) continue
                val wasUnsettled = resume.isUnsettled(mapping.id)
                walkMappedRootForReconcile(mapping, remoteLocated, progressiveDirty)
                val applied = applyMappedRootForReconcile(mapping, byId, remoteLocated, progressiveDirty)
                localCount += applied.first
                remoteCount += applied.second
                if (wasUnsettled && resume.isUnsettled(mapping.id)) break
            }
        } else {
            for (mapping in ordered) {
                walkMappedRootForReconcile(mapping, remoteLocated, progressiveDirty)
            }
            for (mapping in ordered) {
                val applied = applyMappedRootForReconcile(mapping, byId, remoteLocated, progressiveDirty)
                localCount += applied.first
                remoteCount += applied.second
            }
        }
        return Result(localCount, remoteCount)
        } finally {
            endSyncPass(ownsPass)
        }
    }

    private fun orderMappingsUnfinishedFirst(mappings: List<SyncMapping>): List<SyncMapping> =
        mappings.sortedBy { mapping ->
            when {
                isFileBytesUnsettled(mapping.id) -> 0
                resume.isUnsettled(mapping.id) -> 1
                else -> 2
            }
        }

    private fun isFileBytesUnsettled(mappingId: String): Boolean =
        resume.store.tryGetUnsettled(mappingId)?.step == MappedSyncPipelineStep.FileBytes

    private fun beginSyncPass(mappings: List<SyncMapping>): Boolean {
        if (syncPassMappings.isNotEmpty()) return false
        syncPassMappings = mappings
        return true
    }

    private fun endSyncPass(owned: Boolean) {
        if (owned) syncPassMappings = emptyList()
    }

    private fun shouldDeferSiblingWhileFileBytesUnfinished(
        mapping: SyncMapping,
        mappings: List<SyncMapping>
    ): Boolean {
        if (isFileBytesUnsettled(mapping.id)) return false
        val universe = if (syncPassMappings.isNotEmpty()) syncPassMappings else mappings
        return universe.any { isFileBytesUnsettled(it.id) }
    }

    private fun dropRemoteLocated(
        mapping: SyncMapping,
        remoteLocated: MutableList<RemoteChangeClassifier.RemoteLocated>
    ) {
        remoteLocated.removeAll { it.mappingId == mapping.id }
    }

    private suspend fun walkMappedRootForReconcile(
        mapping: SyncMapping,
        remoteLocated: MutableList<RemoteChangeClassifier.RemoteLocated>,
        progressiveDirty: MutableSet<String>
    ) {
        coroutineContext.ensureActive()
        try {
            beginRootCursor(mapping)
            bindActivity(mapping, MappedSyncPipelineStep.CloudMeta)
            SyncMappedHidePrune.pruneHiddenMappedById(store, fs, remote, mapping)
            dropRemoteLocated(mapping, remoteLocated)
            if (!resume.resumeSkipsCloudWalk()) {
                resume.setStep(
                    MappedSyncPipelineStep.CloudMeta,
                    resume.active?.relativePath ?: ""
                )
                walkRemote(mapping, "", remoteLocated, progressiveDirty = progressiveDirty)
                SyncMappedHidePrune.pruneOmittedHiddenAfterWalk(store, fs, remote, mapping, remoteLocated)
                resume.setStep(MappedSyncPipelineStep.FileBytes, relativePath = "", item = "")
            } else {
                reconstructRemoteFromStore(mapping, remoteLocated)
                emitWalkFolder(resume.active?.relativePath)
            }
        } catch (e: CancellationException) {
            resume.flush()
            throw e
        } catch (e: Exception) {
            resume.flush()
            if (!SyncMissingLocalPath.isMissing(e)) throw e
            SyncMissingLocalPath.log("ReconcileAll.WalkRemote", mapping.localRootPath, mapping.cloudFolderId, e)
        }
    }

    private suspend fun applyMappedRootForReconcile(
        mapping: SyncMapping,
        byId: Map<String, SyncMapping>,
        enrichedRemote: MutableList<RemoteChangeClassifier.RemoteLocated>,
        progressiveDirty: MutableSet<String>
    ): Pair<Int, Int> {
        coroutineContext.ensureActive()
        var localCount = 0
        var remoteCount = 0
        try {
            beginRootCursor(mapping)
            if (resume.resumeSkipsLocalInventory()) {
                bindActivity(mapping, resume.active?.step ?: MappedSyncPipelineStep.FileBytes)
                val storedItem = resume.active?.item.orEmpty()
                val storedRel = resume.active?.relativePath.orEmpty()
                emitWalkFolder(
                    mapping,
                    storedRel.ifBlank { PathUtil.parentOf(storedItem) }
                )
            } else {
                bindActivity(mapping, MappedSyncPipelineStep.LocalStore)
            }
            val dirty = progressiveDirty
                .filter { norm ->
                    enrichedRemote.any {
                        it.mappingId == mapping.id && PathUtil.normalize(it.relativePath) == norm
                    }
                }
                .toMutableSet()
            val (writes, reads) = applyComparePhase(mapping, enrichedRemote, dirty)
            localCount += writes
            remoteCount += reads
            remoteCount += applyRemotePhase(
                mapping,
                byId,
                enrichedRemote.filter { it.mappingId == mapping.id },
                enrichedRemote,
                dirty
            )
            materializeTransferringFiles(mapping)
            val remoteForMapping = enrichedRemote.filter { it.mappingId == mapping.id }
            localCount += applyLocalUntilSettled(
                mapping,
                dirty,
                skipSizeUpdates = true,
                remoteForMapping
            )
            resume.markComplete()
            val stamped = stampLastSyncIfSettled(mapping)
            if (stamped) resume.complete(mapping.id) else resume.markIncomplete()
        } catch (e: CancellationException) {
            resume.flush()
            throw e
        } catch (e: Exception) {
            resume.flush()
            if (!SyncMissingLocalPath.isMissing(e)) throw e
            SyncMissingLocalPath.log("ReconcileAll.Apply", mapping.localRootPath, mapping.cloudFolderId, e)
        }
        return localCount to remoteCount
    }

    /**
     * AT-MHC: prune hidden mapped CloudFiles by GetEntities-by-id before leftover sibling Push.
     * AutoPush LastSync is not hide-prune proof; this pass does not stamp LastSync.
     */
    suspend fun pruneHiddenMappedCloudFiles(mappings: List<SyncMapping>) {
        for (mapping in mappings) {
            coroutineContext.ensureActive()
            SyncMappedHidePrune.pruneHiddenMappedById(store, fs, remote, mapping)
        }
    }

    /**
     * Upload local FS changes vs meta only (no remote walk / download).
     * Mappings with empty metadata are fully reconciled first (never blind-create remote entities).
     */
    suspend fun pushLocalChanges(mappings: List<SyncMapping>): Int {
        val ownsPass = beginSyncPass(mappings)
        try {
        beginLockedIoPass()
        // Empty OR folders-only (partial mkdir bootstrap) → full reconcile before push.
        val needFull = mappings.filter {
            val bound = store.getAll(it.id).filter { m -> SyncMetaRemoteIdUniqueness.isBound(m.remoteId) }
            bound.isEmpty() || bound.none { m -> !m.isFolder }
        }
        val ready = mappings.filter {
            val bound = store.getAll(it.id).filter { m -> SyncMetaRemoteIdUniqueness.isBound(m.remoteId) }
            bound.isNotEmpty() && bound.any { m -> !m.isFolder }
        }
        if (needFull.isNotEmpty()) {
            reconcileAll(needFull)
        }
        val orderedReady = orderMappingsUnfinishedFirst(ready)
        rematerializeSmallMapsMissingLocals(orderedReady)
        var applied = 0
        val byId = mappings.associateBy { it.id }
        for (mapping in orderedReady) {
            coroutineContext.ensureActive()
            if (shouldDeferSiblingWhileFileBytesUnfinished(mapping, mappings)) continue
            val wasUnsettled = resume.isUnsettled(mapping.id)
            try {
            beginRootCursor(mapping)
            bindActivity(
                mapping,
                resume.active?.step ?: MappedSyncPipelineStep.CloudMeta
            )
            val dirty = mutableSetOf<String>()
            // Live mapped LastSync is often AutoPush. Cloud-only kids must land here.
            // Cloud-listed missing locals rematerialize before ApplyLocal so a gone
            // local kid is not DeleteEntity.
            val remoteLocated = materializeMappedCloudKidsForAutoPush(mapping, byId, dirty)
            // MSC3: AutoPush uploads every mapped path including Agents queue churn.
            // SFC1: bounded multi-pass so nested Adds settle without Force.
            applied += applyLocalUntilSettled(
                mapping,
                dirty,
                skipSizeUpdates = false,
                remoteInMapping = remoteLocated.filter { it.mappingId == mapping.id }
            )
            resume.markComplete()
            val stamped = stampLastSyncIfSettled(mapping)
            if (stamped) resume.complete(mapping.id) else resume.markIncomplete()
            } catch (e: CancellationException) {
                resume.flush()
                throw e
            }
            if (wasUnsettled && resume.isUnsettled(mapping.id)) break
        }
        return applied
        } finally {
            endSyncPass(ownsPass)
        }
    }

    /**
     * AutoPush LastSync on a warm mapped root used to skip the Cloud walk, so Cloud-only
     * kids never landed. Small maps walk and materialize Adds, then rematerialize Cloud-listed
     * missing locals. Large maps only rematerialize awaiting-local-bytes rows. Walk failure
     * continues into ApplyLocal.
     */
    private suspend fun materializeMappedCloudKidsForAutoPush(
        mapping: SyncMapping,
        mappingsById: Map<String, SyncMapping>,
        dirty: MutableSet<String>
    ): List<RemoteChangeClassifier.RemoteLocated> {
        materializeTransferringFiles(mapping)
        val boundCount = store.getAll(mapping.id).count { it.remoteId.isNotBlank() }
        if (boundCount > AUTOPUSH_MATERIALIZE_MAX_BOUND_ITEMS) return emptyList()

        val remoteLocated = mutableListOf<RemoteChangeClassifier.RemoteLocated>()
        try {
            if (!resume.resumeSkipsCloudWalk()) {
                walkRemote(mapping, "", remoteLocated, progressiveMaterialize = true, progressiveDirty = dirty)
            } else {
                reconstructRemoteFromStore(mapping, remoteLocated)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SyncRemoteDownload.logMaterializeFailed(
                "AutoPush.WalkRemote",
                mapping.localRootPath,
                mapping.cloudFolderId,
                e.message ?: e.javaClass.simpleName
            )
            return remoteLocated
        }

        applyRemotePhase(
            mapping,
            mappingsById,
            remoteLocated.filter { it.mappingId == mapping.id },
            remoteLocated,
            dirty,
            autoPushMaterializeOnly = true
        )
        materializeTransferringFiles(mapping)
        return remoteLocated
    }

    /**
     * Bound Cloud-visible kids whose local bytes are gone rematerialize even when a
     * sibling large-map FileBytes walk holds the Sync lane. SRC1 still defers the
     * sibling cloud-meta / local walk. Failed unrestorable rows stay on the owning
     * root pass.
     */
    private suspend fun rematerializeSmallMapsMissingLocals(mappings: List<SyncMapping>) {
        for (mapping in mappings) {
            coroutineContext.ensureActive()
            if (resume.isUnsettled(mapping.id)) beginRootCursor(mapping)
            bindActivity(mapping, MappedSyncPipelineStep.FileBytes)
            var bound = store.getAll(mapping.id).filter { SyncMetaRemoteIdUniqueness.isBound(it.remoteId) }
            if (bound.size > AUTOPUSH_MATERIALIZE_MAX_BOUND_ITEMS) continue
            for (row in bound) {
                val rebound = SyncMappedHiddenRemoteRebind.rebindIfHiddenLeftover(
                    store, remote, mapping, row
                )
                SyncMappedHiddenRemoteRebind.stampMissingDestAsLiveKidFirstMaterialize(
                    store, fs, mapping, row, rebound
                )
            }
            bound = store.getAll(mapping.id).filter { SyncMetaRemoteIdUniqueness.isBound(it.remoteId) }
            val missing = bound.filter { row ->
                !row.syncPhase.equals(CloudItemSyncStatus.PhaseFailed, ignoreCase = true) &&
                    !fs.exists(mapping.localRootPath, row.relativePath) &&
                    !SyncEngineNdr1.shouldSkipLandedMissingRematerialize(
                        fs, store, mapping, row, listingStillHasKid = true
                    )
            }
            val dirty = mutableSetOf<String>()
            if (missing.isNotEmpty()) {
                val visible = try {
                    SyncMappedVisibleConfirm.loadVisibleIds(remote, missing.map { it.remoteId })
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    SyncRemoteDownload.logMaterializeFailed(
                        "RematerializeSmallMaps.VisibleConfirm",
                        mapping.localRootPath,
                        mapping.cloudFolderId,
                        e.message ?: e.javaClass.simpleName
                    )
                    restoreEmptyMappedDestsIfNeeded(mapping, dirty)
                    continue
                }
                for (row in missing) {
                    if (row.remoteId !in visible) continue
                    rematerializeMappedLocal(mapping, row, dirty)
                }
            }
            // Present 0 B dest with non-empty meta is unfinished — same pass as true-missing.
            restoreEmptyMappedDestsIfNeeded(mapping, dirty)
            if (missing.isNotEmpty()) materializeTransferringFiles(mapping)
        }
    }

    private suspend fun cloudStillVisible(remoteId: String): Boolean {
        if (!SyncMetaRemoteIdUniqueness.isBound(remoteId)) return false
        return try {
            remoteId in SyncMappedVisibleConfirm.loadVisibleIds(remote, listOf(remoteId))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            SyncRemoteDownload.logMaterializeFailed(
                "ApplyLocalPhase.VisibleConfirm",
                remoteId,
                remoteId,
                e.message ?: e.javaClass.simpleName
            )
            true
        }
    }

    /**
     * Formerly filled sizeBytes via Content-Length. OpenResty serves getFile chunked
     * (no Content-Length); probing every file stalled mapped sync. Return as-is —
     * Decide uses UpdateTime + ContentHash instead.
     */
    private suspend fun enrichRemoteSizes(
        located: List<RemoteChangeClassifier.RemoteLocated>
    ): List<RemoteChangeClassifier.RemoteLocated> = located

    /**
     * For files present in meta + remote (+ local if any): compare size/time and Write or Read.
     * @return Pair(writeCount, readCount)
     */
    private suspend fun applyComparePhase(
        mapping: SyncMapping,
        allRemote: List<RemoteChangeClassifier.RemoteLocated>,
        dirty: MutableSet<String>
    ): Pair<Int, Int> {
        // Win ApplyCompare: do not SnapshotFs here — per-meta Exists + Length only.
        // Full-tree snapshot on ~10k MyNotesFolder starved ApplyRemote (Api-only download miss).
        val remoteById = allRemote.associateBy { it.entry.id }
        var writes = 0
        var reads = 0

        for (meta in store.getAll(mapping.id)) {
            // Force SyncFlight cancel must abort mid-phase (live 1.0.64: phase-boundary-only
            // ensureActive left mutex held >120s on MyNotesFolder → FORCE_SYNC_LOCK_TIMEOUT).
            coroutineContext.ensureActive()
            if (meta.isFolder) continue
            val path = PathUtil.normalize(meta.relativePath)
            val located = remoteById[meta.remoteId] ?: continue
            if (located.mappingId != mapping.id) continue
            if (PathUtil.normalize(located.relativePath) != path) continue

            if (resume.shouldSkipSettledItem(mapping.id, path)) continue
            resume.markItemEntered(mapping.id, path)

            var localSize = try {
                fs.fileLengthBytes(mapping.localRootPath, path)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (trySoftFailMappedByteIo("ApplyComparePhase", path, e)) continue
                throw e
            }
            val localReadable = fs.canReadMappedFile(mapping.localRootPath, path)

            // chmod 000 / EACCES can make File.exists false so length is null. Probe read
            // (lock sleep-retry) before treating the path as user-deleted.
            if (localSize == null) {
                val probed = try {
                    fs.readFile(mapping.localRootPath, path)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (SyncMissingLocalPath.isMissing(e)) {
                        resume.markItemSettled(mapping.id, path)
                        continue
                    }
                    if (trySoftFailMappedByteIo("ApplyComparePhase", path, e)) continue
                    throw e
                }
                localSize = probed.size.toLong()
            }
            val mappedSize = checkNotNull(localSize)

            // Empty / tiny stubs: prefer remote when cloud likely has real content.
            // 0 B dest with a non-empty baseline restores even when MediaProvider still
            // denies read after chmod lift (AT-SLK1-2). Unreadable non-empty lock still
            // hash/read sleep-retries — do not treat that as an empty stub.
            val emptyDestNeedsCloud = mappedSize == 0L && meta.sizeBytes > 0L
            if (emptyDestNeedsCloud ||
                (localReadable &&
                    (mappedSize == 0L || (mappedSize < 64L && (located.entry.sizeBytes ?: 0L) > mappedSize)))
            ) {
                if (emptyDestNeedsCloud) {
                    try {
                        if (restoreEmptyMappedDest(mapping, meta, path, dirty)) reads++
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (trySoftFailMappedByteIo("ApplyComparePhase", path, e)) {
                            continue
                        }
                        throw e
                    }
                    resume.markItemSettled(mapping.id, path)
                    continue
                }
                val bytes = downloadFile(meta.remoteId, meta.relativePath)
                if (bytes != null && bytes.isNotEmpty()) {
                    try {
                        fs.writeFile(mapping.localRootPath, meta.relativePath, bytes)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (trySoftFailMappedByteIo("ApplyComparePhase", path, e)) {
                            continue
                        }
                        throw e
                    }
                    store.upsert(
                        meta.copy(
                            sizeBytes = bytes.size.toLong(),
                            contentHash = ContentHashUtil.sha256Hex(bytes),
                            remoteUpdateTime = located.entry.updateTime ?: Instant.now()
                        )
                    )
                    dirty.add(path)
                    reads++
                }
                resume.markItemSettled(mapping.id, path)
                continue
            }

            // Size+baseline+listing fast path: avoid SHA-256 of every unchanged file (Win 1.0.75).
            // Unreadable mapped bytes must still hash/read so SLK1 can sleep-retry.
            if (localReadable &&
                ContentHashUtil.canSkipCompareWithoutHash(
                    mappedSize,
                    meta.sizeBytes,
                    meta.contentHash,
                    located.entry.updateTime,
                    meta.remoteUpdateTime
                )
            ) {
                resume.markItemSettled(mapping.id, path)
                continue
            }

            val localHash = try {
                ContentHashUtil.trySha256Hex {
                    fs.readFile(mapping.localRootPath, path)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (trySoftFailMappedByteIo("ApplyComparePhase", path, e)) continue
                throw e
            }
            if (localHash == null) {
                SyncMissingLocalPath.log("ApplyComparePhase", path, path)
                continue
            }

            // Unchanged local + remote listing not newer → skip getFile (Win CanSkipRemoteContentDownload).
            if (ContentHashUtil.canSkipRemoteContentDownload(
                    localHash,
                    meta.contentHash,
                    located.entry.updateTime,
                    meta.remoteUpdateTime
                )
            ) {
                continue
            }

            // Always download remote bytes and compare hashes. Never forge remoteHash from
            // meta or upload when remote content is unknown.
            // null = failed/not-found → soft-fail this item; isEmpty() is legitimate empty content.
            val remoteBytes = downloadFile(meta.remoteId, meta.relativePath)
            if (remoteBytes == null) {
                SyncRemoteDownload.logFailed("ApplyComparePhase", path, meta.remoteId)
                continue
            }

            val remoteHash = ContentHashUtil.sha256Hex(remoteBytes)
            try {
                when (
                    ContentHashUtil.decideByHash(
                        localHash,
                        remoteHash,
                        meta.contentHash,
                        located.entry.updateTime,
                        meta.remoteUpdateTime
                    )
                ) {
                    SyncDirectionDecide.Action.Write -> {
                        val name = PathUtil.nameOf(meta.relativePath)
                        val localBytes = fs.readFile(mapping.localRootPath, path)
                        // MSR1 / NFR-SYNC-1: empty-local refuse must soft-fail continue — never
                        // SyncException-abort the whole Compare pass (siblings keep converging).
                        if (localBytes.isEmpty() && (located.entry.sizeBytes ?: 0L) > 0L) {
                            android.util.Log.w(
                                "ProtoLinkSync",
                                "soft-fail empty local over non-empty remote: $path"
                            )
                        } else {
                            uploadFile(meta.remoteId, name, localBytes, mimeOf(name), meta.relativePath)
                            store.upsert(
                                meta.copy(
                                    sizeBytes = localBytes.size.toLong(),
                                    contentHash = localHash,
                                    remoteUpdateTime = Instant.now()
                                )
                            )
                            dirty.add(path)
                            writes++
                        }
                    }
                    SyncDirectionDecide.Action.Read -> {
                        fs.writeFile(mapping.localRootPath, meta.relativePath, remoteBytes)
                        store.upsert(
                            meta.copy(
                                sizeBytes = remoteBytes.size.toLong(),
                                contentHash = remoteHash,
                                remoteUpdateTime = located.entry.updateTime ?: Instant.now()
                            )
                        )
                        dirty.add(path)
                        reads++
                    }
                    SyncDirectionDecide.Action.Skip -> {
                        store.upsert(
                            meta.copy(
                                contentHash = localHash,
                                remoteUpdateTime = located.entry.updateTime ?: meta.remoteUpdateTime
                            )
                        )
                    }
                }
                resume.markItemSettled(mapping.id, path)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!trySoftFailMappedByteIo("ApplyComparePhase", path, e)) {
                    throw e
                }
            }
        }
        return writes to reads
    }

    /**
     * CMS1: seed sync-meta from remote listing before getFile, then pull missing bytes.
     * Per-item size/hash must NOT call [LocalFileSystem.snapshot] (full-tree walk + hash) —
     * that is O(n²) on large/polluted Notes roots and dies after mkdir-only stubs (Win hashes
     * only the written file). Match Windows SeedInventory + MaterializeTransferring.
     */
    private suspend fun bootstrapFromRemote(mapping: SyncMapping) {
        val located = mutableListOf<RemoteChangeClassifier.RemoteLocated>()
        // Cold bootstrap: progressive materialize during Walk would race mkdir+getFile with
        // the bootstrap body below — inventory only here (includeValues via empty meta).
        walkRemote(mapping, "", located, progressiveMaterialize = false)
        val enriched = enrichRemoteSizes(located)
        val boundAtBootstrap = store.getAll(mapping.id)
        for (loc in enriched.sortedBy { it.relativePath.count { c -> c == '/' } }) {
            coroutineContext.ensureActive()
            if (store.tombstones.isUnderTombstone(mapping.id, loc.relativePath) ||
                store.tombstones.contains(mapping.id, loc.relativePath, loc.entry.id)
            ) {
                continue
            }
            val boundRow = boundAtBootstrap.firstOrNull { row ->
                row.remoteId == loc.entry.id ||
                    PathUtil.normalize(row.relativePath) == PathUtil.normalize(loc.relativePath)
            }
            // Folders-only bootstrap must not rematerialize a previously landed missing
            // bind — leave it gone so ApplyLocal can persist NDR1.
            if (boundRow != null && SyncEngineNdr1.isLandedMissingLocal(fs, mapping, boundRow)) {
                continue
            }
            var fileBytes: ByteArray
            try {
                if (loc.entry.isFolder) {
                    if (!fs.exists(mapping.localRootPath, loc.relativePath)) {
                        fs.createDirectory(mapping.localRootPath, loc.relativePath)
                    }
                    store.upsert(
                        SyncItemMeta(
                            mappingId = mapping.id,
                            remoteId = loc.entry.id,
                            parentRemoteId = loc.entry.parentId,
                            relativePath = loc.relativePath,
                            isFolder = true,
                            sizeBytes = 0L,
                            contentHash = "",
                            remoteUpdateTime = loc.entry.updateTime,
                            syncPhase = CloudItemSyncStatus.PhaseSynced
                        )
                    )
                    continue
                }

                val missing = !fs.exists(mapping.localRootPath, loc.relativePath)
                // CMS1 + SMP1 Phase 3: Transferring meta before getFile; missing bytes via
                // materializeTransferringFiles after all folder meta (Win SeedInventory parity).
                if (missing) {
                    store.upsert(
                        SyncItemMeta(
                            mappingId = mapping.id,
                            remoteId = loc.entry.id,
                            parentRemoteId = loc.entry.parentId,
                            relativePath = loc.relativePath,
                            isFolder = false,
                            sizeBytes = loc.entry.sizeBytes ?: 0L,
                            contentHash = "",
                            remoteUpdateTime = loc.entry.updateTime,
                            syncPhase = CloudItemSyncStatus.PhaseTransferring
                        )
                    )
                    continue
                }

                // Existing local: hash-reconcile against cloud (bootstrap baseline).
                val remoteBytes = downloadFile(loc.entry.id, loc.relativePath)
                // CDC1: Delete aborted this id — leave Transferring/Pending; do not paint Failed.
                if (CloudTransferAbortGate.isAborted(loc.entry.id)) {
                    if (missing &&
                        CloudDeleteCancelTransfers.shouldDiscardIncompletePartial(
                            isFolder = false,
                            syncPhase = CloudItemSyncStatus.PhaseTransferring,
                            localFileExists = fs.exists(mapping.localRootPath, loc.relativePath)
                        )
                    ) {
                        runCatching {
                            fs.delete(mapping.localRootPath, loc.relativePath, isFolder = false)
                        }
                    }
                    continue
                }
                if (remoteBytes != null && remoteBytes.isNotEmpty()) {
                    if (missing) {
                        fs.writeFile(mapping.localRootPath, loc.relativePath, remoteBytes)
                        fileBytes = remoteBytes
                    } else {
                        val localBytes = fs.readFile(mapping.localRootPath, loc.relativePath)
                        val localHash = ContentHashUtil.sha256Hex(localBytes)
                        val remoteHash = ContentHashUtil.sha256Hex(remoteBytes)
                        if (!localHash.equals(remoteHash, ignoreCase = true)) {
                            fs.writeFile(mapping.localRootPath, loc.relativePath, remoteBytes)
                            fileBytes = remoteBytes
                        } else {
                            fileBytes = localBytes
                        }
                    }
                } else if (missing) {
                    if (remoteBytes == null) {
                        SyncRemoteDownload.logFailed(
                            "BootstrapFromRemote", loc.relativePath, loc.entry.id
                        )
                        store.upsert(
                            SyncItemMeta(
                                mappingId = mapping.id,
                                remoteId = loc.entry.id,
                                parentRemoteId = loc.entry.parentId,
                                relativePath = loc.relativePath,
                                isFolder = false,
                                sizeBytes = loc.entry.sizeBytes ?: 0L,
                                contentHash = "",
                                remoteUpdateTime = loc.entry.updateTime,
                                syncPhase = CloudItemSyncStatus.PhaseFailed
                            )
                        )
                    }
                    continue
                } else {
                    fileBytes = try {
                        fs.readFile(mapping.localRootPath, loc.relativePath)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (trySoftFailMappedByteIo("BootstrapFromRemote", loc.relativePath, e)) continue
                        throw e
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (SyncLockedFile.isLocked(e)) {
                    deferLockedMappedFile("BootstrapFromRemote", loc.relativePath, e)
                    continue
                }
                SyncRemoteDownload.logMaterializeFailed(
                    "BootstrapFromRemote",
                    loc.relativePath,
                    loc.entry.id,
                    e.message ?: e.javaClass.simpleName
                )
                if (!loc.entry.isFolder) {
                    store.upsert(
                        SyncItemMeta(
                            mappingId = mapping.id,
                            remoteId = loc.entry.id,
                            parentRemoteId = loc.entry.parentId,
                            relativePath = loc.relativePath,
                            isFolder = false,
                            sizeBytes = loc.entry.sizeBytes ?: 0L,
                            contentHash = "",
                            remoteUpdateTime = loc.entry.updateTime,
                            syncPhase = CloudItemSyncStatus.PhaseFailed
                        )
                    )
                }
                continue
            }
            val fsSize = if (loc.entry.isFolder) 0L else fileBytes.size.toLong()
            val hash = if (loc.entry.isFolder) {
                ""
            } else {
                ContentHashUtil.sha256Hex(fileBytes)
            }
            store.upsert(
                SyncItemMeta(
                    mappingId = mapping.id,
                    remoteId = loc.entry.id,
                    parentRemoteId = loc.entry.parentId,
                    relativePath = loc.relativePath,
                    isFolder = loc.entry.isFolder,
                    sizeBytes = fsSize,
                    contentHash = hash,
                    remoteUpdateTime = loc.entry.updateTime,
                    syncPhase = CloudItemSyncStatus.PhaseSynced
                )
            )
        }
        recomputeFolderSizes(mapping)
    }

    private fun recomputeFolderSizes(mapping: SyncMapping) {
        // Size rollup only — Win SnapshotFs(computeContentHashes: false) for folder sizes.
        val snap = snapshotMappedFs(mapping, computeContentHashes = false)
            .associateBy { PathUtil.normalize(it.relativePath) }
        for (item in store.getAll(mapping.id).filter { it.isFolder }) {
            val fsSize = snap[PathUtil.normalize(item.relativePath)]?.sizeBytes ?: item.sizeBytes
            if (fsSize != item.sizeBytes) store.upsert(item.copy(sizeBytes = fsSize))
        }
    }

    /** SFC1: ApplyLocal until nested Adds settle or progress stops (bounded). */
    private suspend fun applyLocalUntilSettled(
        mapping: SyncMapping,
        dirty: MutableSet<String>,
        skipSizeUpdates: Boolean,
        remoteInMapping: List<RemoteChangeClassifier.RemoteLocated> = emptyList()
    ): Int {
        var totalApplied = 0
        for (pass in 0 until SyncFolderCompleteSettle.MaxLocalSettlePasses) {
            coroutineContext.ensureActive()
            val last = applyLocalPhase(
                mapping,
                dirty,
                skipSizeUpdates,
                remoteInMapping
            )
            totalApplied += last.applied
            if (!SyncFolderCompleteSettle.shouldRunAnotherPass(pass + 1, last)) break
        }
        return totalApplied
    }

    private suspend fun applyLocalPhase(
        mapping: SyncMapping,
        dirty: MutableSet<String>,
        skipSizeUpdates: Boolean,
        remoteInMapping: List<RemoteChangeClassifier.RemoteLocated> = emptyList()
    ): SyncFolderCompleteSettle.PassResult {
        // Win ApplyLocal: reconcile → size/structure only; push → hash for same-size Updated.
        // MSC3: snapshot every mapped path (Agents queues + docs included).
        // Size/structure snapshot. Full Sync Compare owns content hashes.
        // Same-size local edits classify on the next ordinary Sync hash compare.
        if (!resume.resumeSkipsLocalInventory()) {
            bindActivity(mapping, MappedSyncPipelineStep.LocalStore)
        } else {
            bindActivity(mapping, resume.active?.step ?: MappedSyncPipelineStep.FileBytes)
        }
        restoreEmptyMappedDestsIfNeeded(mapping, dirty)
        val snap = snapshotMappedFs(
            mapping,
            computeContentHashes = false
        )
        val meta = store.getAll(mapping.id)
        val changes = localClassifier.classify(snap, meta)
        var applied = 0
        var retriableSkips = 0
        val remoteByPath = remoteInMapping.associateBy { PathUtil.normalize(it.relativePath) }
        // Parent→children cache for match-before-create (push / walk miss).
        val siblingCache = mutableMapOf<String, List<RemoteEntry>>()

        // Win ApplyLocal Added: parents before children (shallowest-first) so resolveParentId
        // finds freshly upserted folder meta. Deepest-first was leftover from removed PruneCloudAbsent.
        val adds = changes.filterIsInstance<LocalChange.Added>()
            .sortedBy { it.entry.relativePath.count { c -> c == '/' } }
        // Buffer same-pass Creates → one AddEntities when planting parent+children (Win parity).
        val pendingCreates = mutableListOf<PendingLocalCreate>()
        val pendingCreatesByPath = mutableMapOf<String, String>()
        val pendingCreateIds = mutableSetOf<String>()
        val renames = changes.filterIsInstance<LocalChange.Renamed>()
            .sortedWith(compareBy({ if (it.meta.isFolder) 0 else 1 }, { PathUtil.normalize(it.newRelativePath).count { c -> c == '/' } }))
        val updates = changes.filterIsInstance<LocalChange.Updated>()
        val removes = changes.filterIsInstance<LocalChange.Removed>()
            .sortedByDescending { it.meta.relativePath.count { c -> c == '/' } }

        for (r in renames) {
            coroutineContext.ensureActive()
            val newParentPath = PathUtil.parentOf(r.newRelativePath)
            // Missing nested parent meta → skip (do not hoist under map root / flatten-to-root).
            val newParentId = SyncMetaRemoteIdUniqueness.resolveCreateParentId(
                mapping.cloudFolderId,
                newParentPath,
                resolveParentId(mapping, newParentPath)
            )
            if (newParentId == null) {
                android.util.Log.w(
                    "ProtoLinkSync",
                    "skip rename ${r.meta.relativePath} → ${r.newRelativePath}: missing parent '$newParentPath'"
                )
                continue
            }
            if (newParentId != r.meta.parentRemoteId) {
                remote.move(r.meta.remoteId, r.meta.parentRemoteId, newParentId)
            }
            if (PathUtil.nameOf(r.meta.relativePath) != r.newName) {
                remote.rename(r.meta.remoteId, r.newName)
            }
            store.delete(mapping.id, r.meta.relativePath)
            store.upsert(
                r.meta.copy(
                    parentRemoteId = newParentId,
                    relativePath = r.newRelativePath
                )
            )
            if (r.meta.isFolder)
                rewriteDescendantMetaPaths(mapping, r.meta.relativePath, r.newRelativePath, dirty)
            dirty.add(r.newRelativePath)
            dirty.add(PathUtil.normalize(r.meta.relativePath))
            applied++
        }

        for (a in adds) {
            coroutineContext.ensureActive()
            val path = PathUtil.normalize(a.entry.relativePath)
            // AT-MHC-2: leftover disk after mapped CloudFile hide must not AddEntity.
            if (MappedHideLocalTombstones.isTombstoned(mapping.id, path)) continue
            if (store.tombstones.blocksAddEntity(mapping.id, path)) continue
            val existingRemote = remoteByPath[path]
            // PreferExisting/path matched a sibling, but meta already maps that RemoteId
            // elsewhere — refuse create (null-and-fallthrough minted same-name siblings).
            // MSR1: ghost meta (local path gone) is released so adopt can proceed.
            if (existingRemote != null &&
                SyncMetaRemoteIdUniqueness.wouldCollapse(
                    store.getAll(mapping.id), mapping.id, path, existingRemote.entry.id
                ) &&
                !tryReleaseGhostRemoteIdConflict(mapping, path, existingRemote.entry.id)
            ) {
                android.util.Log.w(
                    "ProtoLinkSync",
                    "skip adopt+create $path: RemoteId ${existingRemote.entry.id} already backs another path"
                )
                continue
            }
            // Meta incomplete but cloud already has this path: adopt id (and upload local edits).
            // Creating a duplicate aborts sync; skipping entirely never uploads Android Saves.
            if (existingRemote != null) {
                val name = PathUtil.nameOf(a.entry.relativePath)
                if (a.entry.isFolder) {
                    store.upsert(
                        SyncItemMeta(
                            mappingId = mapping.id,
                            remoteId = existingRemote.entry.id,
                            parentRemoteId = existingRemote.entry.parentId,
                            relativePath = path,
                            isFolder = true,
                            sizeBytes = a.entry.sizeBytes,
                            remoteUpdateTime = existingRemote.entry.updateTime
                        )
                    )
                } else {
                    val bytes = try {
                        fs.readFile(mapping.localRootPath, a.entry.relativePath)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (trySoftFailMappedByteIo("ApplyLocalPhase.Added", path, e)) {
                            continue
                        }
                        throw e
                    }
                    val remoteSize = existingRemote.entry.sizeBytes
                    val localLooksStub =
                        bytes.isEmpty() || (bytes.size < 64 && remoteSize != null && remoteSize > bytes.size)
                    if (localLooksStub) {
                        val cloud = downloadFile(existingRemote.entry.id, a.entry.relativePath)
                        if (cloud != null && cloud.isNotEmpty()) {
                            try {
                                fs.writeFile(mapping.localRootPath, a.entry.relativePath, cloud)
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                if (trySoftFailMappedByteIo("ApplyLocalPhase.Added", path, e)) {
                                    continue
                                }
                                throw e
                            }
                            store.upsert(
                                SyncItemMeta(
                                    mappingId = mapping.id,
                                    remoteId = existingRemote.entry.id,
                                    parentRemoteId = existingRemote.entry.parentId,
                                    relativePath = path,
                                    isFolder = false,
                                    sizeBytes = cloud.size.toLong(),
                                    contentHash = ContentHashUtil.sha256Hex(cloud),
                                    remoteUpdateTime = existingRemote.entry.updateTime ?: Instant.now()
                                )
                            )
                            dirty.add(path)
                            applied++
                        }
                        continue
                    }
                    // Adopt existing remote id: converge by content hash (never upload because size unknown).
                    // null = failed/not-found → soft-fail this item; isEmpty() is legitimate empty content.
                    val cloud = downloadFile(existingRemote.entry.id, a.entry.relativePath)
                    if (cloud == null) {
                        SyncRemoteDownload.logFailed(
                            "ApplyLocalPhase.Added", path, existingRemote.entry.id
                        )
                        continue
                    }
                    val localHash = ContentHashUtil.sha256Hex(bytes)
                    val remoteHash = ContentHashUtil.sha256Hex(cloud)
                    try {
                        when (
                            ContentHashUtil.decideByHash(
                                localHash, remoteHash, metaHash = null,
                                existingRemote.entry.updateTime, metaUpdateTime = null
                            )
                        ) {
                            SyncDirectionDecide.Action.Write -> {
                                uploadFile(existingRemote.entry.id, name, bytes, mimeOf(name), a.entry.relativePath)
                                store.upsert(
                                    SyncItemMeta(
                                        mappingId = mapping.id,
                                        remoteId = existingRemote.entry.id,
                                        parentRemoteId = existingRemote.entry.parentId,
                                        relativePath = path,
                                        isFolder = false,
                                        sizeBytes = bytes.size.toLong(),
                                        contentHash = localHash,
                                        remoteUpdateTime = Instant.now()
                                    )
                                )
                            }
                            SyncDirectionDecide.Action.Read,
                            SyncDirectionDecide.Action.Skip -> {
                                // Read / Skip → adopt cloud when hashes differ (cloud-wins).
                                if (!localHash.equals(remoteHash, ignoreCase = true)) {
                                    fs.writeFile(mapping.localRootPath, a.entry.relativePath, cloud)
                                }
                                store.upsert(
                                    SyncItemMeta(
                                        mappingId = mapping.id,
                                        remoteId = existingRemote.entry.id,
                                        parentRemoteId = existingRemote.entry.parentId,
                                        relativePath = path,
                                        isFolder = false,
                                        sizeBytes = cloud.size.toLong(),
                                        contentHash = remoteHash,
                                        remoteUpdateTime = existingRemote.entry.updateTime
                                            ?: Instant.now()
                                    )
                                )
                            }
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (trySoftFailMappedByteIo("ApplyLocalPhase.Added", path, e)) {
                            continue
                        }
                        throw e
                    }
                }
                dirty.add(path)
                applied++
                continue
            }
            // Win reference (ApplyLocal Added): local-only path → create/upload (or soft-fail
            // sibling listing). Never recursive-delete solely because remote walk missed the path
            // (ADR sync-simple-win-reference). Force Download still uses pruneLocalAbsentFromRemote.
            val parentPath = PathUtil.parentOf(a.entry.relativePath)
            val parentPathNorm = PathUtil.normalize(parentPath)
            val parentResolved = pendingCreatesByPath[parentPathNorm]
                ?: resolveParentId(mapping, parentPath)
            val parentId = SyncMetaRemoteIdUniqueness.resolveCreateParentId(
                mapping.cloudFolderId, parentPath, parentResolved
            )
            if (parentId == null) {
                // Missing parent meta — do not hoist under map root (flatten-to-root / wrong PreferExisting).
                // SFC1: retriable — later settle pass may unlock after parent Create/Adopt.
                android.util.Log.w(
                    "ProtoLinkSync",
                    "skip create $path: missing parent '$parentPath'"
                )
                retriableSkips++
                continue
            }
            val name = PathUtil.nameOf(a.entry.relativePath)
            val (reuse, listingOk) = if (
                pendingCreatesByPath.containsKey(parentPathNorm) || parentId in pendingCreateIds
            ) {
                // New parent in this pass — skip live list (id not on server yet).
                val kids = siblingCache.entries
                    .firstOrNull { it.key.equals(parentId, ignoreCase = true) }
                    ?.value
                    .orEmpty()
                SameNamedCloudSibling.preferExisting(parentId, name, a.entry.isFolder, kids) to true
            } else {
                resolveExistingSibling(
                    parentId, name, a.entry.isFolder, remoteInMapping, siblingCache
                )
            }
            val collapseReuse = reuse != null &&
                SyncMetaRemoteIdUniqueness.wouldCollapse(
                    store.getAll(mapping.id), mapping.id, path, reuse.id
                )
            var beforeCreate = SameNamedCloudSibling.decideMatchBeforeCreate(
                reuse, listingOk, collapseReuse
            )
            if (beforeCreate == SameNamedCloudSibling.MatchBeforeCreateDecision.Skip &&
                collapseReuse &&
                reuse != null &&
                tryReleaseGhostRemoteIdConflict(mapping, path, reuse.id)
            ) {
                beforeCreate = SameNamedCloudSibling.MatchBeforeCreateDecision.Adopt
            }
            if (beforeCreate == SameNamedCloudSibling.MatchBeforeCreateDecision.Skip) {
                android.util.Log.w(
                    "ProtoLinkSync",
                    if (collapseReuse) {
                        "skip create $path: PreferExisting RemoteId ${reuse!!.id} already backs another path"
                    } else {
                        "skip create $path: sibling listing failed under $parentId"
                    }
                )
                // Listing fail is retriable (SFC1 multi-pass). WouldCollapse without ghost = honest unfinished.
                if (!collapseReuse) retriableSkips++
                continue
            }
            try {
                if (beforeCreate == SameNamedCloudSibling.MatchBeforeCreateDecision.Adopt &&
                    reuse != null
                ) {
                    val id = reuse.id
                    if (!a.entry.isFolder) {
                        val bytes = fs.readFile(mapping.localRootPath, a.entry.relativePath)
                        // Empty local: still adopt meta; skip upload over possibly non-empty body.
                        if (bytes.isNotEmpty()) {
                            uploadFile(id, name, bytes, mimeOf(name), a.entry.relativePath)
                        }
                    }
                    val addHash = if (a.entry.isFolder) {
                        ""
                    } else {
                        a.entry.contentHash.ifEmpty {
                            ContentHashUtil.trySha256Hex {
                                fs.readFile(mapping.localRootPath, a.entry.relativePath)
                            } ?: run {
                                SyncMissingLocalPath.log("ApplyLocalPhase.Added", path, path)
                                ""
                            }
                        }
                    }
                    store.upsert(
                        SyncItemMeta(
                            mappingId = mapping.id,
                            remoteId = id,
                            parentRemoteId = parentId,
                            relativePath = PathUtil.normalize(a.entry.relativePath),
                            isFolder = a.entry.isFolder,
                            sizeBytes = a.entry.sizeBytes,
                            contentHash = addHash,
                            remoteUpdateTime = Instant.now()
                        )
                    )
                    dirty.add(PathUtil.normalize(a.entry.relativePath))
                    applied++
                    continue
                }

                if (!a.entry.isFolder) {
                    val bytes = try {
                        fs.readFile(mapping.localRootPath, a.entry.relativePath)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (trySoftFailMappedByteIo("ApplyLocalPhase.Added", path, e)) {
                            continue
                        }
                        throw e
                    }
                    // MSR1: empty local files still get cloud meta (recursive completeness).
                    val tempId = java.util.UUID.randomUUID().toString()
                    pendingCreates += PendingLocalCreate(
                        tempId = tempId,
                        parentId = parentId,
                        name = name,
                        relativePath = path,
                        isFolder = false,
                        sizeBytes = a.entry.sizeBytes,
                        contentHash = a.entry.contentHash,
                        fileBytes = bytes
                    )
                    pendingCreatesByPath[path] = tempId
                    pendingCreateIds += tempId
                    rememberSibling(siblingCache, parentId, tempId, name, isFolder = false)
                } else {
                    val tempId = java.util.UUID.randomUUID().toString()
                    pendingCreates += PendingLocalCreate(
                        tempId = tempId,
                        parentId = parentId,
                        name = name,
                        relativePath = path,
                        isFolder = true,
                        sizeBytes = a.entry.sizeBytes,
                        contentHash = "",
                        fileBytes = null
                    )
                    pendingCreatesByPath[path] = tempId
                    pendingCreateIds += tempId
                    rememberSibling(siblingCache, parentId, tempId, name, isFolder = true)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (trySoftFailMappedByteIo("ApplyLocalPhase.Added", path, e)) {
                    continue
                }
                throw e
            }
        }

        if (pendingCreates.isNotEmpty()) {
            applied += flushPendingLocalCreates(mapping, pendingCreates, dirty)
        }

        if (!skipSizeUpdates) {
            for (u in updates) {
                coroutineContext.ensureActive()
                val updatedPath = PathUtil.normalize(u.meta.relativePath)
                try {
                    if (u.meta.isFolder) {
                        store.upsert(u.meta.copy(sizeBytes = u.newSize))
                    } else {
                        val name = PathUtil.nameOf(u.meta.relativePath)
                        // Empty dest after a locked download must not upload 0 B over the cloud blob.
                        // Length 0 is enough — do not require a MediaProvider read that can stay EACCES after chmod lift.
                        val localLen = fs.fileLengthBytes(mapping.localRootPath, u.meta.relativePath)
                        if (localLen == 0L && u.meta.sizeBytes > 0L) {
                            if (restoreEmptyMappedDest(mapping, u.meta, updatedPath, dirty)) applied++
                            continue
                        }
                        val bytes = fs.readFile(mapping.localRootPath, u.meta.relativePath)
                        if (bytes.isEmpty() && u.meta.sizeBytes > 0L) {
                            if (restoreEmptyMappedDest(mapping, u.meta, updatedPath, dirty)) applied++
                            continue
                        }
                        uploadFile(u.meta.remoteId, name, bytes, mimeOf(name), u.meta.relativePath)
                        store.upsert(
                            u.meta.copy(
                                sizeBytes = u.newSize,
                                contentHash = ContentHashUtil.sha256Hex(bytes),
                                remoteUpdateTime = Instant.now()
                            )
                        )
                    }
                    dirty.add(updatedPath)
                    applied++
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (!trySoftFailMappedByteIo("ApplyLocalPhase.Updated", updatedPath, e)) {
                        throw e
                    }
                }
            }
        } else {
            // Folder size bookkeeping + same-size content uploads (hash-driven).
            for (u in updates.filter { it.meta.isFolder }) {
                coroutineContext.ensureActive()
                store.upsert(u.meta.copy(sizeBytes = u.newSize))
                applied++
            }
            for (u in updates.filter { !it.meta.isFolder }) {
                coroutineContext.ensureActive()
                // Content convergence is owned by applyComparePhase (always hash-verify).
                // Do not upload here — that overwrote unknown cloud content when download failed.
                // Empty dest with a non-empty baseline: restore cloud bytes; never stamp meta 0.
                if (u.newSize == 0L && u.meta.sizeBytes > 0L) {
                    val path = PathUtil.normalize(u.meta.relativePath)
                    try {
                        if (restoreEmptyMappedDest(mapping, u.meta, path, dirty)) applied++
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (!trySoftFailMappedByteIo("ApplyLocalPhase.Updated", path, e)) throw e
                    }
                    continue
                }
                store.upsert(u.meta.copy(sizeBytes = u.newSize))
            }
        }

        // Deepest-first so child meta usually goes first; folder Removed uses single-root
        // DeleteEntity (Api cascade) + local sync-meta ids for alreadyDeleted tracking.
        val alreadyDeleted = linkedSetOf<String>()
        for (rm in removes) {
            coroutineContext.ensureActive()
            val removedPath = PathUtil.normalize(rm.meta.relativePath)
            // CMS1: Transferring/Pending meta without local bytes must not DeleteEntity.
            if (CloudItemSyncStatus.isAwaitingLocalBytes(rm.meta.syncPhase)) continue
            if (!SyncMetaRemoteIdUniqueness.isBound(rm.meta.remoteId)) {
                store.delete(mapping.id, rm.meta.relativePath)
                dirty.add(removedPath)
                continue
            }
            // Queue-move already rebound this RemoteId onto the sibling leaf path.
            if (store.getAll(mapping.id).any { row ->
                    row.remoteId == rm.meta.remoteId &&
                        PathUtil.normalize(row.relativePath) != removedPath &&
                        fs.exists(mapping.localRootPath, row.relativePath)
                }
            ) {
                store.delete(mapping.id, rm.meta.relativePath)
                dirty.add(removedPath)
                continue
            }
            // AutoPush ApplyLocal has an empty walk. A queue-move must not DeleteEntity
            // nested evidence while the same leaf already lives under a sibling queue.
            if (AgentsRoleQueuePaths.localSiblingQueueLeafExists(rm.meta.relativePath) {
                    fs.exists(mapping.localRootPath, it)
                }
            ) {
                store.delete(mapping.id, rm.meta.relativePath)
                dirty.add(removedPath)
                continue
            }
            if (SyncEngineNdr1.hasSamePassRenameDest(changes, rm)) {
                // Pairing-failure same-pass dest is not NDR1 delete.
                continue
            }
            val cloudStillLists = remoteInMapping.any { it.entry.id == rm.meta.remoteId } ||
                cloudStillVisible(rm.meta.remoteId)
            if (SyncEngineNdr1.isLandedMissingLocal(fs, mapping, rm.meta) ||
                SyncEngineNdr1.isDurableTombstoned(store, mapping, rm.meta.relativePath, rm.meta.remoteId)
            ) {
                SyncEngineNdr1.persistDeleteThenDropBind(store, mapping, rm.meta, dropDescendants = rm.meta.isFolder)
            } else if (cloudStillLists) {
                rematerializeMappedLocal(mapping, rm.meta, dirty)
                continue
            }
            // SAF peculiarity: ApplyRemote may have just materialized this path while File
            // snapshot still lags — do not DeleteEntity the same-pass download (Win CreateDirectory
            // is immediately visible so this guard is a no-op there).
            if (dirty.contains(removedPath)) continue
            val remoteKey = rm.meta.remoteId.replace("-", "").lowercase()
            if (!alreadyDeleted.add(remoteKey)) {
                store.delete(mapping.id, rm.meta.relativePath)
                dirty.add(removedPath)
                continue
            }
            if (rm.meta.isFolder) {
                val cascade = linkedSetOf<String>()
                cascade.add(rm.meta.remoteId)
                val prefix = PathUtil.normalize(rm.meta.relativePath).trimEnd('/')
                if (prefix.isNotEmpty()) {
                    for (row in store.getAll(mapping.id)) {
                        if (row.remoteId.isBlank()) continue
                        val path = PathUtil.normalize(row.relativePath)
                        if (path == prefix || path.startsWith("$prefix/")) {
                            cascade.add(row.remoteId)
                        }
                    }
                }
                // One DeleteEntity — Api cascade soft-hides Cloud subtree (prod ≥1.0.92).
                remote.delete(rm.meta.remoteId)
                for (id in cascade) {
                    alreadyDeleted.add(id.replace("-", "").lowercase())
                }
            } else {
                remote.delete(rm.meta.remoteId)
            }
            store.delete(mapping.id, rm.meta.relativePath)
            dirty.add(removedPath)
            applied++
        }

        // SFC1: unset local paths after this pass (LocalOnly candidates for UAM1 honesty).
        val metaAfter = store.getAll(mapping.id)
        val remainingUnset = SyncFolderCompleteSettle.countUnsetLocalPaths(
            snap.map { it.relativePath },
            SyncFolderCompleteSettle.boundMetaRelativePaths(metaAfter)
        )
        return SyncFolderCompleteSettle.PassResult(applied, remainingUnset, retriableSkips)
    }

    private suspend fun applyRemotePhase(
        mapping: SyncMapping,
        mappingsById: Map<String, SyncMapping>,
        @Suppress("UNUSED_PARAMETER") remoteInMapping: List<RemoteChangeClassifier.RemoteLocated>,
        allRemote: List<RemoteChangeClassifier.RemoteLocated>,
        dirty: MutableSet<String>,
        autoPushMaterializeOnly: Boolean = false
    ): Int {
        val meta = store.getAll(mapping.id)
        val allIds = store.getAllRemoteIds()
            .filter { SyncMetaRemoteIdUniqueness.isBound(it) }
            .toSet()
        val cross = allRemote
        val changes = remoteClassifier.classify(meta, cross, allIds, dirty)
        val confirmIds = linkedSetOf<String>()
        for (c in changes) {
            when (c) {
                is RemoteChange.Removed -> if (c.meta.mappingId == mapping.id) confirmIds.add(c.meta.remoteId)
                is RemoteChange.Added -> if (MappedHideLocalTombstones.isTombstoned(mapping.id, c.relativePath) ||
                    store.tombstones.isUnderTombstone(mapping.id, c.relativePath)
                ) {
                    confirmIds.add(c.remote.id)
                }
                else -> {}
            }
        }
        for (row in meta) {
            if (SyncMetaRemoteIdUniqueness.isBound(row.remoteId) &&
                !fs.exists(mapping.localRootPath, row.relativePath)
            ) {
                confirmIds.add(row.remoteId)
            }
        }
        val stillVisible = try {
            SyncMappedVisibleConfirm.loadVisibleIds(remote, confirmIds)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            SyncRemoteDownload.logMaterializeFailed(
                "ApplyRemotePhase.VisibleConfirm",
                mapping.localRootPath,
                mapping.cloudFolderId,
                e.message ?: e.javaClass.simpleName
            )
            confirmIds
        }

        var applied = 0
        for (c in changes) {
            coroutineContext.ensureActive()
            if (autoPushMaterializeOnly && c !is RemoteChange.Added) continue
            try {
            when (c) {
                is RemoteChange.Renamed -> {
                    if (c.meta.mappingId != mapping.id) continue
                    val located = cross.find { it.entry.id == c.meta.remoteId }
                    val targetMappingId = located?.mappingId
                    if (targetMappingId != null && targetMappingId != mapping.id) {
                        val dest = mappingsById[targetMappingId] ?: continue
                        val bytes = when {
                            c.meta.isFolder -> null
                            fs.exists(mapping.localRootPath, c.meta.relativePath) ->
                                fs.readFile(mapping.localRootPath, c.meta.relativePath)
                            else -> downloadFile(c.meta.remoteId, c.meta.relativePath)
                        }
                        if (fs.exists(mapping.localRootPath, c.meta.relativePath)) {
                            fs.delete(mapping.localRootPath, c.meta.relativePath, c.meta.isFolder)
                        }
                        store.delete(mapping.id, c.meta.relativePath)
                        val destPath = PathUtil.normalize(located.relativePath)
                        if (c.meta.isFolder) {
                            fs.createDirectory(dest.localRootPath, destPath)
                        } else if (bytes != null && bytes.isNotEmpty()) {
                            fs.writeFile(dest.localRootPath, destPath, bytes)
                        }
                        store.upsert(
                            c.meta.copy(
                                mappingId = targetMappingId,
                                relativePath = destPath,
                                parentRemoteId = located.entry.parentId,
                                sizeBytes = located.entry.sizeBytes ?: bytes?.size?.toLong() ?: c.meta.sizeBytes,
                                remoteUpdateTime = located.entry.updateTime
                            )
                        )
                    } else {
                        fs.move(mapping.localRootPath, c.meta.relativePath, c.newRelativePath, c.meta.isFolder)
                        store.delete(mapping.id, c.meta.relativePath)
                        store.upsert(
                            c.meta.copy(
                                relativePath = c.newRelativePath,
                                parentRemoteId = c.remote.parentId,
                                sizeBytes = c.remote.sizeBytes ?: c.meta.sizeBytes,
                                remoteUpdateTime = c.remote.updateTime
                            )
                        )
                    }
                    applied++
                }
                is RemoteChange.Added -> {
                    val located = cross.find { it.entry.id == c.remote.id } ?: continue
                    if (located.mappingId != mapping.id) continue
                    if (MappedHideLocalTombstones.isTombstoned(mapping.id, c.relativePath) &&
                        c.remote.id !in stillVisible
                    ) continue
                    if (SyncEngineNdr1.isDurableTombstoned(store, mapping, c.relativePath, c.remote.id) &&
                        !SyncEngineNdr1.allowsStillVisibleRematerialize(
                            store, mapping, c.relativePath, c.remote.id
                        )
                    ) continue
                    if (SyncEngineNdr1.allowsStillVisibleRematerialize(
                            store, mapping, c.relativePath, c.remote.id
                        ) && c.remote.id in stillVisible
                    ) {
                        store.tombstones.liftRemoteId(c.remote.id)
                    }
                    try {
                        if (c.remote.isFolder) {
                            fs.createDirectory(mapping.localRootPath, c.relativePath)
                            // Win Directory.CreateDirectory + File.Exists: do not upsert meta on
                            // phantom SAF mkdir — next Sync retries Added (progressive parity;
                            // 1.0.120 DOWNLOAD lateSAF=NO when meta claimed without land).
                            if (!fs.exists(mapping.localRootPath, c.relativePath)) {
                                SyncRemoteDownload.logMaterializeFailed(
                                    "ApplyRemotePhase.Added",
                                    c.relativePath,
                                    c.remote.id,
                                    "createDirectory did not materialize path"
                                )
                                continue
                            }
                            store.upsert(
                                SyncItemMeta(
                                    mappingId = mapping.id,
                                    remoteId = c.remote.id,
                                    parentRemoteId = c.remote.parentId,
                                    relativePath = c.relativePath,
                                    isFolder = true,
                                    sizeBytes = 0,
                                    remoteUpdateTime = c.remote.updateTime
                                )
                            )
                        } else if (fs.exists(mapping.localRootPath, c.relativePath)) {
                            // MSC3 leftover: Cloud-listed local file binds without getFile.
                            val localBytes = fs.readFile(mapping.localRootPath, c.relativePath)
                            store.upsert(
                                SyncItemMeta(
                                    mappingId = mapping.id,
                                    remoteId = c.remote.id,
                                    parentRemoteId = c.remote.parentId,
                                    relativePath = c.relativePath,
                                    isFolder = false,
                                    sizeBytes = localBytes.size.toLong(),
                                    contentHash = ContentHashUtil.sha256Hex(localBytes),
                                    remoteUpdateTime = c.remote.updateTime,
                                    syncPhase = CloudItemSyncStatus.PhaseSynced
                                )
                            )
                        } else {
                            // CMS1 + SMP1 Phase 3: Transferring meta before getFile; bytes via
                            // materializeTransferringFiles (Win ApplyRemote Added parity).
                            store.upsert(
                                SyncItemMeta(
                                    mappingId = mapping.id,
                                    remoteId = c.remote.id,
                                    parentRemoteId = c.remote.parentId,
                                    relativePath = c.relativePath,
                                    isFolder = false,
                                    sizeBytes = c.remote.sizeBytes ?: 0L,
                                    contentHash = "",
                                    remoteUpdateTime = c.remote.updateTime,
                                    syncPhase = CloudItemSyncStatus.PhaseTransferring
                                )
                            )
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        SyncRemoteDownload.logMaterializeFailed(
                            "ApplyRemotePhase.Added",
                            c.relativePath,
                            c.remote.id,
                            e.message ?: e.javaClass.simpleName
                        )
                        continue
                    }
                    // Mark materialized so same-pass ApplyLocal snapshot lag cannot Removed→DeleteEntity.
                    dirty.add(PathUtil.normalize(c.relativePath))
                    applied++
                }
                is RemoteChange.Removed -> {
                    if (c.meta.mappingId != mapping.id) continue
                    if (cross.any { it.entry.id == c.meta.remoteId }) continue
                    if (c.meta.remoteId in stillVisible) {
                        rematerializeMappedLocal(mapping, c.meta, dirty)
                        continue
                    }
                    if (SyncMappedHidePrune.tryDeleteLocalAndDropMeta(store, fs, mapping, c.meta)) {
                        applied++
                    }
                }
                is RemoteChange.Updated -> {
                    // Size/time content sync already handled in applyComparePhase.
                    // Keep as safety net only when local still matches meta (unchanged locally).
                    if (c.meta.mappingId != mapping.id) continue
                    if (c.meta.isFolder) continue
                    if (dirty.contains(PathUtil.normalize(c.meta.relativePath))) continue
                    // Win: FileInfo.Length one path — not full-tree snapshot per Updated item.
                    val localLen = fs.fileLengthBytes(mapping.localRootPath, c.meta.relativePath)
                    if (localLen != null && localLen != c.meta.sizeBytes) continue
                    val bytes = downloadFile(c.remote.id, c.meta.relativePath) ?: continue
                    if (bytes.isEmpty()) continue
                    try {
                        fs.writeFile(mapping.localRootPath, c.meta.relativePath, bytes)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (trySoftFailMappedByteIo("ApplyRemotePhase.Updated", c.meta.relativePath, e)) continue
                        throw e
                    }
                    store.upsert(
                        c.meta.copy(
                            sizeBytes = bytes.size.toLong(),
                            contentHash = ContentHashUtil.sha256Hex(bytes),
                            remoteUpdateTime = c.remote.updateTime ?: Instant.now()
                        )
                    )
                    applied++
                }
            }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val path = when (c) {
                    is RemoteChange.Added -> c.relativePath
                    is RemoteChange.Updated -> c.meta.relativePath
                    is RemoteChange.Removed -> c.meta.relativePath
                    is RemoteChange.Renamed -> c.meta.relativePath
                }
                if (trySoftFailMappedByteIo("ApplyRemotePhase", path, e)) continue
                throw e
            }
        }
        rematerializeWalkListedMissingLocals(mapping, cross, stillVisible, dirty)
        return applied
    }

    private suspend fun rematerializeWalkListedMissingLocals(
        mapping: SyncMapping,
        cross: List<RemoteChangeClassifier.RemoteLocated>,
        stillVisible: Set<String>,
        dirty: MutableSet<String>
    ) {
        for (stored in store.getAll(mapping.id)) {
            val rebound = SyncMappedHiddenRemoteRebind.rebindIfHiddenLeftover(
                store, remote, mapping, stored
            )
            val row = SyncMappedHiddenRemoteRebind.stampMissingDestAsLiveKidFirstMaterialize(
                store, fs, mapping, stored, rebound
            )
            if (fs.exists(mapping.localRootPath, row.relativePath)) continue
            val listedByWalk = cross.any { it.mappingId == mapping.id && it.entry.id == row.remoteId }
            val listed = listedByWalk ||
                row.remoteId in stillVisible ||
                !row.remoteId.equals(stored.remoteId, ignoreCase = true)
            if (!listed) continue
            if (SyncEngineNdr1.isDurableTombstoned(store, mapping, row.relativePath, row.remoteId)) {
                if (!(SyncEngineNdr1.allowsStillVisibleRematerialize(
                        store, mapping, row.relativePath, row.remoteId
                    ) && row.remoteId in stillVisible && !listedByWalk)
                ) {
                    continue
                }
                store.tombstones.liftRemoteId(row.remoteId)
            } else if (SyncEngineNdr1.shouldSkipLandedMissingRematerialize(
                    fs, store, mapping, row, listingStillHasKid = listed
                )
            ) {
                continue
            }
            rematerializeMappedLocal(mapping, row, dirty)
        }
    }

    private suspend fun rematerializeMappedLocal(
        mapping: SyncMapping,
        meta: SyncItemMeta,
        dirty: MutableSet<String>
    ) {
        // MSC3: AgentTeam queue move already placed the leaf under a sibling queue.
        // Rematerializing the old Cloud path recreates a local ghost and leaves the
        // new queue path unset, so leftover Cloud folders never bind.
        if (AgentsRoleQueuePaths.localSiblingQueueLeafExists(meta.relativePath) {
                fs.exists(mapping.localRootPath, it)
            }
        ) return
        if (SyncEngineNdr1.isDurableTombstoned(store, mapping, meta.relativePath, meta.remoteId) &&
            !SyncEngineNdr1.allowsStillVisibleRematerialize(
                store, mapping, meta.relativePath, meta.remoteId
            )
        ) {
            return
        }
        // Previously landed missing local is NDR1 delete — leave it gone so ApplyLocal
        // can persist the tombstone. Never-landed / Transferring first-materialize stays.
        if (SyncEngineNdr1.isLandedMissingLocal(fs, mapping, meta) &&
            !SyncEngineNdr1.allowsStillVisibleRematerialize(
                store, mapping, meta.relativePath, meta.remoteId
            )
        ) {
            return
        }
        try {
            if (meta.isFolder) {
                if (!fs.exists(mapping.localRootPath, meta.relativePath)) {
                    fs.createDirectory(mapping.localRootPath, meta.relativePath)
                }
            } else if (!fs.canReadMappedFile(mapping.localRootPath, meta.relativePath)) {
                // chmod 000 dest still on media is lock even when File.exists is false.
                // Present 0 B leftover-owner dest restores; do not treat that as lock.
                val path = PathUtil.normalize(meta.relativePath)
                val emptyDest = try {
                    meta.sizeBytes > 0L &&
                        fs.exists(mapping.localRootPath, meta.relativePath) &&
                        fs.fileLengthBytes(mapping.localRootPath, meta.relativePath) == 0L
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    if (SyncLockedFile.isLocked(e)) {
                        deferLockedMappedFile("ApplyRemotePhase.Rematerialize", meta.relativePath, e)
                        return
                    }
                    throw e
                }
                if (emptyDest) {
                    restoreEmptyMappedDest(mapping, meta, path, dirty)
                } else {
                    resume.markItemEntered(mapping.id, path)
                    try {
                        fs.readFile(mapping.localRootPath, meta.relativePath)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        if (SyncLockedFile.isLocked(e) ||
                            !fs.canReadMappedFile(mapping.localRootPath, meta.relativePath)
                        ) {
                            deferLockedMappedFile("ApplyRemotePhase.Rematerialize", meta.relativePath, e)
                            return
                        }
                        throw e
                    }
                }
            } else if (!fs.exists(mapping.localRootPath, meta.relativePath)) {
                val path = PathUtil.normalize(meta.relativePath)
                resume.markItemEntered(mapping.id, path)
                val bytes = downloadFile(meta.remoteId, meta.relativePath)
                if (bytes == null) {
                    store.upsert(meta.copy(syncPhase = CloudItemSyncStatus.PhaseTransferring, contentHash = ""))
                } else {
                    try {
                        fs.writeFile(mapping.localRootPath, meta.relativePath, bytes)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        // Media-absent dest stays missing-path even when open reports EACCES
                        // or MediaProvider EEXIST after FUSE-first rm.
                        val destStillMissing =
                            fs.exists(mapping.localRootPath, meta.relativePath).not() &&
                                fs.canReadMappedFile(mapping.localRootPath, meta.relativePath)
                        if (destStillMissing &&
                            (SyncLockedFile.isLocked(e) ||
                                SyncMissingLocalPath.looksLikeAlreadyExists(e))
                        ) {
                            fs.writeFile(mapping.localRootPath, meta.relativePath, bytes)
                        } else {
                            throw e
                        }
                    }
                    store.upsert(
                        meta.copy(
                            sizeBytes = bytes.size.toLong(),
                            contentHash = ContentHashUtil.sha256Hex(bytes),
                            syncPhase = CloudItemSyncStatus.PhaseSynced
                        )
                    )
                    resume.markItemSettled(mapping.id, path)
                }
            } else if (meta.sizeBytes > 0L &&
                fs.fileLengthBytes(mapping.localRootPath, meta.relativePath) == 0L
            ) {
                restoreEmptyMappedDest(
                    mapping,
                    meta,
                    PathUtil.normalize(meta.relativePath),
                    dirty
                )
            }
            dirty.add(PathUtil.normalize(meta.relativePath))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val missingDest = !meta.isFolder &&
                !fs.exists(mapping.localRootPath, meta.relativePath) &&
                fs.canReadMappedFile(mapping.localRootPath, meta.relativePath)
            if (SyncLockedFile.isLocked(e) && !missingDest) {
                deferLockedMappedFile("ApplyRemotePhase.Rematerialize", meta.relativePath, e)
            }
            SyncRemoteDownload.logMaterializeFailed(
                "ApplyRemotePhase.Rematerialize",
                meta.relativePath,
                meta.remoteId,
                e.message ?: e.javaClass.simpleName
            )
            if (!meta.isFolder && !fs.exists(mapping.localRootPath, meta.relativePath)) {
                store.upsert(
                    meta.copy(
                        contentHash = "",
                        syncPhase = CloudItemSyncStatus.PhaseTransferring
                    )
                )
            }
        }
    }

    /**
     * Depth-first remote inventory with parallel sibling folder listings (Win WalkRemoteParallel parity).
     * When meta is non-empty: structure-only GetEntities when every child id is already known;
     * otherwise one IncludeValues re-list (Win values-light). Cold bootstrap (empty meta) still
     * IncludeValues-lists. Force uses structure-first + Ids name waves (progressive materialize).
     *
     * Warm Sync ([progressiveMaterialize]=true): materialize Api-only kids as soon as listed,
     * before sibling/deep BFS awaits — phone Walk latency otherwise leaves ApplyRemote after
     * the Sync chrome wait (1.0.118 DOWNLOAD late SAF / sticky Syncing).
     * [visitedIds]/[seenPaths] stop cycles.
     */
    private suspend fun walkRemote(
        mapping: SyncMapping,
        relativeParent: String,
        out: MutableList<RemoteChangeClassifier.RemoteLocated>,
        progressiveMaterialize: Boolean = true,
        progressiveDirty: MutableSet<String>? = null
    ) {
        bindActivity(mapping, MappedSyncPipelineStep.CloudMeta)
        val visitedIds = mutableSetOf<String>()
        val seenPaths = mutableSetOf<String>()
        val gate = Mutex()
        val throttle = Semaphore(WALK_REMOTE_CONCURRENCY)
        val metaByRemoteId = store.getAll(mapping.id)
            .filter { SyncMetaRemoteIdUniqueness.isBound(it.remoteId) }
            .groupBy { it.remoteId }
            .mapValues { (_, items) -> items.first() }
            .toMutableMap()
        walkRemoteParallel(
            mapping,
            mapping.cloudFolderId,
            relativeParent,
            out,
            visitedIds,
            seenPaths,
            gate,
            throttle,
            metaByRemoteId,
            progressiveMaterialize,
            progressiveDirty
        )
    }

    /**
     * ApplyRemote Added for one Walk discovery (folder mkdir or file getFile). Soft-fails per
     * item (NFR-SYNC-1). Updates [metaByRemoteId] so later Walk folders see the id as known.
     */
    private suspend fun materializeWalkDiscoveredAdded(
        mapping: SyncMapping,
        located: RemoteChangeClassifier.RemoteLocated,
        metaByRemoteId: MutableMap<String, SyncItemMeta>,
        gate: Mutex,
        progressiveDirty: MutableSet<String>?
    ) {
        val path = PathUtil.normalize(located.relativePath)
        if (metaByRemoteId.containsKey(located.entry.id)) return
        if (MappedHideLocalTombstones.isTombstoned(mapping.id, path) ||
            store.tombstones.isUnderTombstone(mapping.id, path)
        ) {
            val visible = try {
                SyncMappedVisibleConfirm.loadVisibleIds(remote, listOf(located.entry.id))
            } catch (_: Exception) {
                emptySet()
            }
            if (located.entry.id !in visible) return
            if (!store.tombstones.isHideTombstone(mapping.id, path, located.entry.id) &&
                store.tombstones.isUnderTombstone(mapping.id, path)
            ) {
                return
            }
            store.tombstones.liftRemoteId(located.entry.id)
        }
        try {
            val upserted = if (located.entry.isFolder) {
                fs.createDirectory(mapping.localRootPath, path)
                // Do not upsert meta on a phantom mkdir — ApplyRemote Added must retry
                // (1.0.119 DOWNLOAD lateSAF=NO when meta claimed land without SAF/File).
                if (!fs.exists(mapping.localRootPath, path)) {
                    SyncRemoteDownload.logMaterializeFailed(
                        "WalkRemote.ProgressiveAdded",
                        path,
                        located.entry.id,
                        "createDirectory did not materialize path"
                    )
                    return
                }
                SyncItemMeta(
                    mappingId = mapping.id,
                    remoteId = located.entry.id,
                    parentRemoteId = located.entry.parentId,
                    relativePath = path,
                    isFolder = true,
                    sizeBytes = 0,
                    remoteUpdateTime = located.entry.updateTime
                )
            } else {
                val bytes = downloadFile(located.entry.id, located.relativePath)
                if (bytes == null) {
                    SyncRemoteDownload.logFailed(
                        "WalkRemote.ProgressiveAdded", path, located.entry.id
                    )
                    return
                }
                fs.writeFile(mapping.localRootPath, path, bytes)
                if (!fs.exists(mapping.localRootPath, path)) {
                    SyncRemoteDownload.logMaterializeFailed(
                        "WalkRemote.ProgressiveAdded",
                        path,
                        located.entry.id,
                        "writeFile did not materialize path"
                    )
                    return
                }
                SyncItemMeta(
                    mappingId = mapping.id,
                    remoteId = located.entry.id,
                    parentRemoteId = located.entry.parentId,
                    relativePath = path,
                    isFolder = false,
                    sizeBytes = bytes.size.toLong(),
                    contentHash = if (bytes.isNotEmpty()) {
                        ContentHashUtil.sha256Hex(bytes)
                    } else {
                        ""
                    },
                    remoteUpdateTime = located.entry.updateTime
                )
            }
            store.upsert(upserted)
            gate.withLock {
                metaByRemoteId[located.entry.id] = upserted
                progressiveDirty?.add(path)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (SyncLockedFile.isLocked(e)) {
                deferLockedMappedFile("WalkRemote.ProgressiveAdded", path, e)
            }
            SyncRemoteDownload.logMaterializeFailed(
                "WalkRemote.ProgressiveAdded",
                path,
                located.entry.id,
                e.message ?: e.javaClass.simpleName
            )
        }
    }

    private suspend fun walkRemoteParallel(
        mapping: SyncMapping,
        folderId: String,
        relativeParent: String,
        out: MutableList<RemoteChangeClassifier.RemoteLocated>,
        visitedIds: MutableSet<String>,
        seenPaths: MutableSet<String>,
        gate: Mutex,
        throttle: Semaphore,
        metaByRemoteId: MutableMap<String, SyncItemMeta>,
        progressiveMaterialize: Boolean,
        progressiveDirty: MutableSet<String>?
    ) {
        coroutineContext.ensureActive()
        activityStep = MappedSyncPipelineStep.CloudMeta
        emitWalkFolder(mapping, relativeParent)
        if (resume.shouldSkipSettledWalkFolder(mapping.id, relativeParent)) {
            val settledKids = hydrateSettledWalkFolder(
                mapping, folderId, relativeParent, out, visitedIds, seenPaths
            )
            if (settledKids.isEmpty()) return
            coroutineScope {
                settledKids.map { (id, rel) ->
                    async {
                        walkRemoteParallel(
                            mapping,
                            id,
                            rel,
                            out,
                            visitedIds,
                            seenPaths,
                            gate,
                            throttle,
                            metaByRemoteId,
                            progressiveMaterialize,
                            progressiveDirty
                        )
                    }
                }.awaitAll()
            }
            return
        }
        resume.markWalkFolderEntered(mapping.id, relativeParent)
        // Cold (empty meta): IncludeValues listing per folder.
        // Warm reconcile: structure-only first; if every child is already in meta, reuse
        // RelativePath names. Any unknown child → one IncludeValues re-list for that folder.
        val warm = metaByRemoteId.isNotEmpty()
        var children = throttle.withPermit {
            remote.listChildrenPaged(folderId, includeValues = !warm)
        }
        var useMetaNames = false
        if (warm) {
            val listedIds = children.map { it.id }.toSet()
            val metaChildOmitted = metaByRemoteId.values.any { row ->
                row.parentRemoteId == folderId && row.remoteId !in listedIds
            }
            val allKnown = children.isNotEmpty() && children.all { metaByRemoteId.containsKey(it.id) }
            // Empty listing is trusted only when meta has no kids under this folder.
            // Omitted known kids (hide / listing miss) need IncludeValues before prune.
            if (!metaChildOmitted && (children.isEmpty() || allKnown)) {
                useMetaNames = true
            } else {
                children = throttle.withPermit {
                    remote.listChildrenPaged(folderId, includeValues = true)
                }
            }
        }
        val subfolders = mutableListOf<Pair<String, String>>()
        val progressive = mutableListOf<RemoteChangeClassifier.RemoteLocated>()
        absorbWalkChildren(
            children = children,
            useMetaNames = useMetaNames,
            folderId = folderId,
            mappingId = mapping.id,
            relativeParent = relativeParent,
            out = out,
            visitedIds = visitedIds,
            seenPaths = seenPaths,
            metaByRemoteId = metaByRemoteId,
            progressiveMaterialize = progressiveMaterialize,
            progressive = progressive,
            subfolders = subfolders,
            gate = gate
        )
        // Materialize unknowns before deep/sibling BFS so map-root Api plants land under SAF
        // while Walk continues (1.0.118 sticky Syncing / late SAF residual).
        for (loc in progressive) {
            coroutineContext.ensureActive()
            materializeWalkDiscoveredAdded(
                mapping, loc, metaByRemoteId, gate, progressiveDirty
            )
        }
        // Map-root only: Api AddEntity→GetEntities lag after coalesce-only Sync (1.0.124–
        // 1.0.125 DOWNLOAD_API_ONLY_NOT_ON_SAF). Re-list IncludeValues before deep BFS so
        // the plant lands early (Win RequestFullSync scheduling delay class — not a second
        // Sync path). Tip 1.0.125 single 750ms re-list still missed; retry once when the
        // first re-list adds no new root ids. Soft NFR sticky Syncing on ~1k folders OK.
        // Map-root re-list after AddEntity lag. Empty-meta bootstrap used to skip this
        // (progressiveMaterialize=false), so a Cloud-only kid planted just before AutoPush
        // never appeared and LastSync still stamped.
        if (relativeParent.isEmpty()) {
            var attempt = 0
            while (attempt < MAP_ROOT_RELIST_MAX_ATTEMPTS) {
                val lag = mapRootRelistLagMs
                if (lag > 0L) delay(lag)
                coroutineContext.ensureActive()
                val relist = throttle.withPermit {
                    remote.listChildrenPaged(folderId, includeValues = true)
                }
                val lateProgressive = mutableListOf<RemoteChangeClassifier.RemoteLocated>()
                val before = out.size
                absorbWalkChildren(
                    children = relist,
                    useMetaNames = false,
                    folderId = folderId,
                    mappingId = mapping.id,
                    relativeParent = relativeParent,
                    out = out,
                    visitedIds = visitedIds,
                    seenPaths = seenPaths,
                    metaByRemoteId = metaByRemoteId,
                    progressiveMaterialize = progressiveMaterialize,
                    progressive = lateProgressive,
                    subfolders = subfolders,
                    gate = gate
                )
                if (progressiveMaterialize) {
                    for (loc in lateProgressive) {
                        coroutineContext.ensureActive()
                        materializeWalkDiscoveredAdded(
                            mapping, loc, metaByRemoteId, gate, progressiveDirty
                        )
                    }
                }
                attempt++
                // Plant appeared → stop. Empty late list → one more lag+re-list for slower
                // AddEntity→GetEntities visibility (1.0.125 residual).
                if (out.size > before) break
            }
        }
        resume.markWalkFolderSettled(mapping.id, relativeParent)
        if (subfolders.isEmpty()) return
        coroutineScope {
            subfolders.map { (id, rel) ->
                async {
                    walkRemoteParallel(
                        mapping,
                        id,
                        rel,
                        out,
                        visitedIds,
                        seenPaths,
                        gate,
                        throttle,
                        metaByRemoteId,
                        progressiveMaterialize,
                        progressiveDirty
                    )
                }
            }.awaitAll()
        }
    }

    /**
     * Fold one GetEntities page into Walk [out] / progressive / BFS [subfolders].
     * Skips already-visited ids (map-root re-list safe).
     */
    private suspend fun absorbWalkChildren(
        children: List<RemoteEntry>,
        useMetaNames: Boolean,
        folderId: String,
        mappingId: String,
        relativeParent: String,
        out: MutableList<RemoteChangeClassifier.RemoteLocated>,
        visitedIds: MutableSet<String>,
        seenPaths: MutableSet<String>,
        metaByRemoteId: MutableMap<String, SyncItemMeta>,
        progressiveMaterialize: Boolean,
        progressive: MutableList<RemoteChangeClassifier.RemoteLocated>,
        subfolders: MutableList<Pair<String, String>>,
        gate: Mutex
    ) {
        gate.withLock {
            for (child in children) {
                if (!visitedIds.add(child.id)) continue
                val name = if (useMetaNames) {
                    val known = metaByRemoteId[child.id]
                    var resolved = if (known != null) PathUtil.nameOf(known.relativePath) else child.name
                    // AT-NDR1-10: values-light Code/Name can still show a Cloud-first rename.
                    val cloudName = child.name
                    if (known != null &&
                        cloudName.isNotEmpty() &&
                        !isSyntheticCloudDisplayName(child.id, child.isFolder, cloudName) &&
                        !cloudName.equals(resolved, ignoreCase = true)
                    ) {
                        resolved = cloudName
                    }
                    resolved
                } else {
                    // IncludeValues listing: skip synthetic file-{id} (Win IsSyntheticCloudFileDisplayName).
                    if (!child.isFolder && isSyntheticCloudFileDisplayName(child.id, child.name)) continue
                    child.name
                }
                if (name.isEmpty()) continue
                val rel = PathUtil.join(relativeParent, name)
                if (!seenPaths.add(PathUtil.normalize(rel))) continue
                // Warm values-light (useMetaNames): structure-only UpdateTime must not drive
                // ApplyCompare getFile. Trust meta baseline; IncludeValues re-list keeps time.
                val listingUpdate = if (useMetaNames) null else child.updateTime
                val located = RemoteChangeClassifier.RemoteLocated(
                    entry = child.copy(
                        parentId = folderId,
                        name = name,
                        updateTime = listingUpdate
                    ),
                    mappingId = mappingId,
                    relativePath = rel
                )
                out.add(located)
                if (progressiveMaterialize && !metaByRemoteId.containsKey(child.id)) {
                    progressive.add(located)
                }
                if (child.isFolder) {
                    // MSC3: ordinary Sync Walk lists Agents children so leftover can reach Both.
                    subfolders.add(child.id to rel)
                }
            }
        }
    }

    private data class StructureEdge(
        val id: String,
        val parentId: String,
        val isFolder: Boolean
    )

    /**
     * Force inventory: structure-only BFS with batched ParentIdsMatchAny listings (heal-safe),
     * then Ids IncludeValues name waves ([FORCE_NAME_BATCH] × [FORCE_NAME_CONCURRENCY]) with
     * meta name-cache. Prefer [forcePullMapping] progressive path (name wave → materialize)
     * so downloadFile starts before the full name pass finishes.
     */
    private suspend fun walkRemoteForceInventory(
        rootFolderId: String,
        mappingId: String,
        out: MutableList<RemoteChangeClassifier.RemoteLocated>
    ) {
        val edges = collectForceStructureEdges(rootFolderId)
        val metaNames = forceMetaNameSeed(mappingId)
        val byParent = edges.groupBy { it.parentId }
        val names = mutableMapOf<String, String>()
        names.putAll(metaNames)
        val seenPaths = mutableSetOf<String>()
        var frontier = listOf(rootFolderId to "")
        while (frontier.isNotEmpty()) {
            val waveKids = frontier.flatMap { (folderId, relativeParent) ->
                byParent[folderId].orEmpty().map { kid -> Triple(kid, folderId, relativeParent) }
            }
            val missing = waveKids.map { it.first.id }.filter { id ->
                names[id].isNullOrEmpty()
            }.distinct()
            if (missing.isNotEmpty()) {
                names.putAll(resolveDisplayNamesByIds(missing, seed = names))
            }
            val next = mutableListOf<Pair<String, String>>()
            for ((kid, folderId, relativeParent) in waveKids) {
                val name = forceResolveChildName(kid.id, kid.isFolder, names) ?: continue
                if (name.isEmpty()) continue
                val rel = PathUtil.join(relativeParent, name)
                if (!seenPaths.add(PathUtil.normalize(rel))) continue
                out.add(
                    RemoteChangeClassifier.RemoteLocated(
                        entry = ru.protolink.communicator.sync.model.RemoteEntry(
                            id = kid.id,
                            parentId = folderId,
                            name = name,
                            isFolder = kid.isFolder
                        ),
                        mappingId = mappingId,
                        relativePath = rel
                    )
                )
                if (kid.isFolder) next.add(kid.id to rel)
            }
            frontier = next
        }
    }

    private suspend fun collectForceStructureEdges(rootFolderId: String): List<StructureEdge> {
        val edges = mutableListOf<StructureEdge>()
        val visitedIds = mutableSetOf<String>()
        val throttle = Semaphore(WALK_REMOTE_CONCURRENCY)
        walkRemoteStructureBatched(
            rootFolderId = rootFolderId,
            out = edges,
            visitedIds = visitedIds,
            throttle = throttle
        )
        return edges
    }

    /** RelativePath leaf names keyed by remoteId — skip IncludeValues when meta already knows. */
    private fun forceMetaNameSeed(mappingId: String): Map<String, String> =
        store.getAll(mappingId).mapNotNull { meta ->
            val name = PathUtil.nameOf(meta.relativePath).trim()
            if (name.isEmpty()) null else meta.remoteId to name
        }.toMap()

    /** Win GetDisplayName / Id:N — GUID without dashes. */
    private fun cloudIdCompact(id: String): String = id.replace("-", "")

    /** Win IsSyntheticCloudFileDisplayName — file-{id:N} is not a real on-disk name. */
    private fun isSyntheticCloudFileDisplayName(id: String, displayName: String): Boolean =
        displayName.equals("file-${cloudIdCompact(id)}", ignoreCase = true)

    private fun isSyntheticCloudFolderDisplayName(id: String, displayName: String): Boolean =
        displayName.equals("folder-${cloudIdCompact(id)}", ignoreCase = true)

    /** Values-less file/folder fallback — not proven inventory for Force prune. */
    private fun isSyntheticCloudDisplayName(id: String, isFolder: Boolean, displayName: String): Boolean =
        if (isFolder) isSyntheticCloudFolderDisplayName(id, displayName)
        else isSyntheticCloudFileDisplayName(id, displayName)

    /**
     * Force inventory name after Ids IncludeValues (and soft-fail). Win IncludeValues policy:
     * folders keep [folder-{id}]; synthetic files only when IncludeValues returned a real Values
     * name — never invent file-{id} after Ids soft-fail (that silently dropped Force children).
     */
    private fun forceResolveChildName(
        id: String,
        isFolder: Boolean,
        names: Map<String, String>
    ): String? {
        val known = names[id]?.trim().orEmpty()
        if (known.isNotEmpty()) {
            if (!isFolder && isSyntheticCloudFileDisplayName(id, known)) {
                SyncInventoryFetch.logSoftFail(
                    "ForceIdsNames",
                    id,
                    "synthetic file name skipped"
                )
                return null
            }
            return known
        }
        if (isFolder) {
            SyncInventoryFetch.logSoftFail(
                "ForceIdsNames",
                id,
                "missing name — using folder-${cloudIdCompact(id)}"
            )
            return "folder-${cloudIdCompact(id)}"
        }
        SyncInventoryFetch.logSoftFail("ForceIdsNames", id, "missing name — skip file")
        return null
    }

    /**
     * Root listed alone (hard). Nested parents BFS-batched via [listChildrenOfParentsForceInventory]
     * with MatchAny probe — falls back to 1/parent if deployed Api lacks ParentIdsMatchAny.
     */
    private suspend fun walkRemoteStructureBatched(
        rootFolderId: String,
        out: MutableList<StructureEdge>,
        visitedIds: MutableSet<String>,
        throttle: Semaphore
    ) {
        val rootChildren = throttle.withPermit {
            listChildrenForceInventory(rootFolderId, softFailOnExhausted = false)
        }
        val pending = ArrayDeque<String>()
        for (child in rootChildren) {
            if (!visitedIds.add(child.id)) continue
            out.add(StructureEdge(child.id, rootFolderId, child.isFolder))
            if (child.isFolder) pending.add(child.id)
        }

        // null = not probed yet; false = old Api (AND) — stay 1/parent for this Force pass.
        var matchAnyEnabled: Boolean? = null
        while (pending.isNotEmpty()) {
            val batch = ArrayList<String>(FORCE_PARENT_BATCH)
            while (pending.isNotEmpty() && batch.size < FORCE_PARENT_BATCH) {
                batch.add(pending.removeFirst())
            }
            val children = when {
                matchAnyEnabled == false || batch.size == 1 ->
                    listChildrenForceInventoryParallel(batch, throttle)
                else -> {
                    var batched = try {
                        throttle.withPermit {
                            // One 5xx → throw → per-parent soft-fail (BATCH_MAX_ATTEMPTS).
                            // Do not burn 4×gateway timeouts on a fat MatchAny page.
                            listChildrenOfParentsForceInventory(
                                batch,
                                softFailOnExhausted = false,
                                maxAttempts = SyncInventoryFetch.BATCH_MAX_ATTEMPTS
                            )
                        }
                    } catch (t: Throwable) {
                        if (SyncInventoryFetch.isHardClientError(t)) throw t
                        if (!SyncInventoryFetch.isTransientServerError(t) &&
                            t !is SyncException
                        ) {
                            throw t
                        }
                        SyncInventoryFetch.logSoftFail(
                            "ForceStructureBatch",
                            batch.first() + "+${batch.size - 1}",
                            t.message ?: t.javaClass.simpleName
                        )
                        listChildrenForceInventoryParallel(batch, throttle)
                    }
                    if (matchAnyEnabled == null && batched.isEmpty() && batch.size > 1) {
                        val single = throttle.withPermit {
                            listChildrenForceInventory(batch[0], softFailOnExhausted = true)
                        }
                        if (single.isNotEmpty()) {
                            System.err.println(
                                "[SyncEngine] ParentIdsMatchAny unsupported (empty multi-parent " +
                                    "batch, non-empty single) — Force falls back to 1 GE/parent"
                            )
                            matchAnyEnabled = false
                            batched = listChildrenForceInventoryParallel(batch, throttle)
                        } else {
                            matchAnyEnabled = true
                        }
                    } else if (matchAnyEnabled == null) {
                        matchAnyEnabled = true
                    }
                    batched
                }
            }
            for (child in children) {
                if (!visitedIds.add(child.id)) continue
                out.add(StructureEdge(child.id, child.parentId, child.isFolder))
                if (child.isFolder) pending.add(child.id)
            }
        }
    }

    private suspend fun listChildrenForceInventoryParallel(
        folderIds: List<String>,
        throttle: Semaphore,
        softFailedOut: MutableSet<String>? = null
    ): List<RemoteEntry> = coroutineScope {
        folderIds.map { id ->
            async {
                throttle.withPermit {
                    listChildrenForceInventory(id, softFailOnExhausted = true, softFailedOut)
                }
            }
        }.awaitAll().flatten()
    }

    /**
     * Structure-only GetEntities with backoff/retry on transient HTTP 5xx.
     * Soft-fail returns empty children (skip subtree); hard client errors and non-5xx rethrow.
     * Soft-fail empty ≠ proven-empty — [softFailedOut] records unknown parents for Force prune skip.
     */
    private suspend fun listChildrenForceInventory(
        folderId: String,
        softFailOnExhausted: Boolean,
        softFailedOut: MutableSet<String>? = null
    ): List<RemoteEntry> {
        var last: Throwable? = null
        for (attempt in 0 until SyncInventoryFetch.MAX_ATTEMPTS) {
            val wait = SyncInventoryFetch.backoffMs(attempt)
            if (wait > 0L) delay(wait)
            try {
                return remote.listChildrenPaged(folderId, includeValues = false)
            } catch (t: Throwable) {
                if (SyncInventoryFetch.isHardClientError(t)) throw t
                if (!SyncInventoryFetch.isTransientServerError(t)) throw t
                last = t
                SyncInventoryFetch.logRetry(
                    "ForceStructure",
                    folderId,
                    attempt + 1,
                    t.message ?: t.javaClass.simpleName
                )
            }
        }
        val detail = last?.message ?: last?.javaClass?.simpleName ?: "exhausted"
        if (softFailOnExhausted) {
            SyncInventoryFetch.logSoftFail("ForceStructure", folderId, detail)
            softFailedOut?.add(folderId)
            return emptyList()
        }
        throw last ?: SyncException("Force inventory GetEntities failed for root folder.")
    }

    /** Batched ParentIdsMatchAny structure list with same 5xx retry / soft-fail. */
    private suspend fun listChildrenOfParentsForceInventory(
        folderIds: List<String>,
        softFailOnExhausted: Boolean,
        maxAttempts: Int = SyncInventoryFetch.MAX_ATTEMPTS
    ): List<RemoteEntry> {
        if (folderIds.isEmpty()) return emptyList()
        if (folderIds.size == 1) {
            return listChildrenForceInventory(folderIds[0], softFailOnExhausted)
        }
        val attempts = maxAttempts.coerceAtLeast(1)
        val key = folderIds.first() + "+${folderIds.size - 1}"
        var last: Throwable? = null
        for (attempt in 0 until attempts) {
            val wait = SyncInventoryFetch.backoffMs(attempt)
            if (wait > 0L) delay(wait)
            try {
                return remote.listChildrenOfParents(folderIds, includeValues = false)
            } catch (t: Throwable) {
                if (SyncInventoryFetch.isHardClientError(t)) throw t
                if (!SyncInventoryFetch.isTransientServerError(t)) throw t
                last = t
                SyncInventoryFetch.logRetry(
                    "ForceStructureBatch",
                    key,
                    attempt + 1,
                    t.message ?: t.javaClass.simpleName
                )
            }
        }
        val detail = last?.message ?: last?.javaClass?.simpleName ?: "exhausted"
        if (softFailOnExhausted) {
            SyncInventoryFetch.logSoftFail("ForceStructureBatch", key, detail)
            return emptyList()
        }
        throw last ?: SyncException("Force inventory batched GetEntities failed.")
    }

    /**
     * Structure-list one Force BFS wave of parents (MatchAny batches + 5xx → per-parent soft-fail).
     * Returns children keyed by parent id. [matchAnyEnabled] null = probe, false = 1 GE/parent.
     * [softFailedOut] receives parent ids whose inventory soft-failed to empty (unknown, not proven empty).
     */
    private suspend fun listChildrenForceWaveByParent(
        parentIds: List<String>,
        throttle: Semaphore,
        matchAnyEnabled: Boolean?,
        softFailedOut: MutableSet<String>
    ): Pair<Map<String, List<RemoteEntry>>, Boolean?> {
        if (parentIds.isEmpty()) return emptyMap<String, List<RemoteEntry>>() to matchAnyEnabled
        val distinct = parentIds.distinct()
        val byParent = linkedMapOf<String, MutableList<RemoteEntry>>()
        fun remember(entries: List<RemoteEntry>, fallbackParent: String?) {
            for (e in entries) {
                val pid = e.parentId.takeIf { it.isNotBlank() }
                    ?: fallbackParent
                    ?: continue
                byParent.getOrPut(pid) { mutableListOf() }.add(e)
            }
        }
        var matchAny = matchAnyEnabled
        for (batch in distinct.chunked(FORCE_PARENT_BATCH)) {
            val children = when {
                matchAny == false || batch.size == 1 ->
                    listChildrenForceInventoryParallel(batch, throttle, softFailedOut)
                else -> {
                    var batched = try {
                        throttle.withPermit {
                            listChildrenOfParentsForceInventory(
                                batch,
                                softFailOnExhausted = false,
                                maxAttempts = SyncInventoryFetch.BATCH_MAX_ATTEMPTS
                            )
                        }
                    } catch (t: Throwable) {
                        if (SyncInventoryFetch.isHardClientError(t)) throw t
                        if (!SyncInventoryFetch.isTransientServerError(t) &&
                            t !is SyncException
                        ) {
                            throw t
                        }
                        SyncInventoryFetch.logSoftFail(
                            "ForceStructureWave",
                            batch.first() + "+${batch.size - 1}",
                            t.message ?: t.javaClass.simpleName
                        )
                        listChildrenForceInventoryParallel(batch, throttle, softFailedOut)
                    }
                    if (matchAny == null && batched.isEmpty() && batch.size > 1) {
                        val single = throttle.withPermit {
                            listChildrenForceInventory(
                                batch[0],
                                softFailOnExhausted = true,
                                softFailedOut
                            )
                        }
                        if (single.isNotEmpty()) {
                            System.err.println(
                                "[SyncEngine] ParentIdsMatchAny unsupported (empty multi-parent " +
                                    "batch, non-empty single) — Force wave falls back to 1 GE/parent"
                            )
                            matchAny = false
                            batched = listChildrenForceInventoryParallel(batch, throttle, softFailedOut)
                        } else {
                            matchAny = true
                        }
                    } else if (matchAny == null) {
                        matchAny = true
                    }
                    batched
                }
            }
            // Parallel path returns entries with correct parentId; MatchAny too.
            // If parentId blank (Ids-only), attribute to sole batch parent.
            val sole = batch.singleOrNull()
            remember(children, sole)
        }
        return byParent.mapValues { it.value.toList() } to matchAny
    }

    private suspend fun resolveDisplayNamesByIds(
        ids: List<String>,
        seed: Map<String, String> = emptyMap()
    ): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        val names = mutableMapOf<String, String>()
        for (id in ids) {
            val seeded = seed[id]?.trim().orEmpty()
            if (seeded.isNotEmpty()) names[id] = seeded
        }
        val missing = ids.filter { names[it].isNullOrEmpty() }.distinct()
        if (missing.isEmpty()) return names
        val gate = Mutex()
        val throttle = Semaphore(FORCE_NAME_CONCURRENCY)
        coroutineScope {
            missing.chunked(FORCE_NAME_BATCH).map { chunk ->
                async {
                    val rows = throttle.withPermit {
                        getEntitiesByIdsForceInventory(chunk)
                    }
                    gate.withLock {
                        for (row in rows) {
                            if (row.name.isNotEmpty()) names[row.id] = row.name
                        }
                    }
                }
            }.awaitAll()
        }
        return names
    }

    /**
     * Ids IncludeValues with 5xx retry; on exhaust, half-split once the chunk is >1 so a
     * gateway 504 on a fat page does not soft-lose the whole name set (NFR-SYNC-1).
     * Single-id exhaust → soft-fail empty (edge skipped).
     */
    private suspend fun getEntitiesByIdsForceInventory(ids: List<String>): List<RemoteEntry> {
        if (ids.isEmpty()) return emptyList()
        val key = ids.firstOrNull().orEmpty() + if (ids.size > 1) "+${ids.size - 1}" else ""
        var last: Throwable? = null
        for (attempt in 0 until SyncInventoryFetch.MAX_ATTEMPTS) {
            val wait = SyncInventoryFetch.backoffMs(attempt)
            if (wait > 0L) delay(wait)
            try {
                return remote.getEntitiesByIds(ids, includeValues = true)
            } catch (t: Throwable) {
                if (SyncInventoryFetch.isHardClientError(t)) throw t
                if (!SyncInventoryFetch.isTransientServerError(t)) throw t
                last = t
                SyncInventoryFetch.logRetry(
                    "ForceIdsNames",
                    key,
                    attempt + 1,
                    t.message ?: t.javaClass.simpleName
                )
            }
        }
        val detail = last?.message ?: last?.javaClass?.simpleName ?: "exhausted"
        if (ids.size > 1) {
            val mid = ids.size / 2
            SyncInventoryFetch.logRetry(
                "ForceIdsNamesSplit",
                key,
                1,
                "half-split after $detail"
            )
            return getEntitiesByIdsForceInventory(ids.subList(0, mid)) +
                getEntitiesByIdsForceInventory(ids.subList(mid, ids.size))
        }
        SyncInventoryFetch.logSoftFail("ForceIdsNames", key, detail)
        return emptyList()
    }

    private fun resolveParentId(mapping: SyncMapping, parentPath: String): String? {
        if (parentPath.isEmpty()) return mapping.cloudFolderId
        val existing = store.getAll(mapping.id)
            .firstOrNull {
                PathUtil.normalize(it.relativePath) == PathUtil.normalize(parentPath) &&
                    SyncMetaRemoteIdUniqueness.isBound(it.remoteId)
            }
        return existing?.remoteId
    }

    /**
     * MSR1: PreferExisting WouldCollapse when another meta path claims the RemoteId but that
     * local path is gone (ghost) — drop ghost rows so Adopt can proceed.
     */
    private fun tryReleaseGhostRemoteIdConflict(
        mapping: SyncMapping,
        relativePath: String,
        remoteId: String
    ): Boolean {
        val conflicts = SyncMetaRemoteIdUniqueness.conflictingRows(
            store.getAll(mapping.id), mapping.id, relativePath, remoteId
        )
        if (conflicts.isEmpty()) return false
        var released = 0
        for (ghost in conflicts) {
            if (fs.exists(mapping.localRootPath, ghost.relativePath)) continue
            store.delete(mapping.id, ghost.relativePath)
            released++
            android.util.Log.i(
                "ProtoLinkSync",
                "MSR1 release ghost meta '${ghost.relativePath}' for RemoteId $remoteId → adopt '$relativePath'"
            )
        }
        return released > 0 &&
            !SyncMetaRemoteIdUniqueness.wouldCollapse(
                store.getAll(mapping.id), mapping.id, relativePath, remoteId
            )
    }

    /**
     * CMS1 + MSR1: download bytes for Transferring / Pending meta / sticky Failed file rows.
     * Soft-fails per item (NFR-SYNC-1); re-awaits Failed so corrupt/incomplete does not stick.
     * Win MaterializeTransferringFilesAsync parity.
     */
    private suspend fun materializeTransferringFiles(mapping: SyncMapping) {
        bindActivity(mapping, resume.active?.step ?: MappedSyncPipelineStep.FileBytes)
        for (meta in store.getAll(mapping.id)) {
            coroutineContext.ensureActive()
            if (meta.isFolder) continue
            if (!CloudItemSyncStatus.isAwaitingLocalBytes(meta.syncPhase)) continue
            if (store.tombstones.isUnderTombstone(mapping.id, meta.relativePath) ||
                store.tombstones.contains(mapping.id, meta.relativePath, meta.remoteId)
            ) {
                continue
            }
            val path = PathUtil.normalize(meta.relativePath)
            if (resume.shouldSkipSettledItem(mapping.id, path)) continue
            resume.markItemEntered(mapping.id, path)
            // Queue-move already placed the leaf under a sibling queue. Writing bytes
            // back to the old Cloud path rematerializes a local ghost and blocks bind.
            if (AgentsRoleQueuePaths.localSiblingQueueLeafExists(meta.relativePath) {
                    fs.exists(mapping.localRootPath, it)
                }
            ) continue
            if (CloudTransferAbortGate.isAborted(meta.remoteId)) {
                if (CloudDeleteCancelTransfers.shouldDiscardIncompletePartial(
                        isFolder = false,
                        syncPhase = meta.syncPhase,
                        localFileExists = fs.exists(mapping.localRootPath, meta.relativePath)
                    )
                ) {
                    runCatching {
                        fs.delete(mapping.localRootPath, meta.relativePath, isFolder = false)
                    }
                }
                continue
            }
            if (fs.exists(mapping.localRootPath, meta.relativePath)) {
                val hashed = try {
                    ContentHashUtil.trySha256Hex {
                        fs.readFile(mapping.localRootPath, meta.relativePath)
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (SyncLockedFile.isLocked(e)) {
                        deferLockedMappedFile("MaterializeTransferring", meta.relativePath, e)
                        continue
                    }
                    throw e
                }
                if (hashed != null) {
                    val len = fs.fileLengthBytes(mapping.localRootPath, meta.relativePath) ?: 0L
                    store.upsert(
                        meta.copy(
                            sizeBytes = len,
                            contentHash = hashed,
                            syncPhase = CloudItemSyncStatus.PhaseSynced
                        )
                    )
                    resume.markItemSettled(mapping.id, path)
                }
                continue
            }
            try {
                val bytes = downloadFile(meta.remoteId, meta.relativePath)
                if (CloudTransferAbortGate.isAborted(meta.remoteId)) continue
                if (bytes == null) {
                    SyncRemoteDownload.logFailed(
                        "MaterializeTransferring",
                        PathUtil.normalize(meta.relativePath),
                        meta.remoteId
                    )
                    store.upsert(meta.copy(syncPhase = CloudItemSyncStatus.PhaseFailed))
                    continue
                }
                fs.writeFile(mapping.localRootPath, meta.relativePath, bytes)
                store.upsert(
                    meta.copy(
                        sizeBytes = bytes.size.toLong(),
                        contentHash = if (bytes.isNotEmpty()) {
                            ContentHashUtil.sha256Hex(bytes)
                        } else {
                            ""
                        },
                        syncPhase = CloudItemSyncStatus.PhaseSynced
                    )
                )
                resume.markItemSettled(mapping.id, path)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (SyncLockedFile.isLocked(e)) {
                    deferLockedMappedFile("MaterializeTransferring", meta.relativePath, e)
                    continue
                }
                SyncRemoteDownload.logMaterializeFailed(
                    "MaterializeTransferring",
                    meta.relativePath,
                    meta.remoteId,
                    e.message ?: e.javaClass.simpleName
                )
                store.upsert(meta.copy(syncPhase = CloudItemSyncStatus.PhaseFailed))
            }
        }
    }

    /**
     * Match-before-create: walk list first, then live parent listChildren (cached).
     * Match null + listingOk false → soft-fail (do not create a possible duplicate).
     */
    private suspend fun resolveExistingSibling(
        parentId: String,
        displayName: String,
        isFolder: Boolean,
        remoteInMapping: List<RemoteChangeClassifier.RemoteLocated>,
        siblingCache: MutableMap<String, List<RemoteEntry>>
    ): Pair<RemoteEntry?, Boolean> {
        val fromWalk = SameNamedCloudSibling.preferExisting(
            parentId,
            displayName,
            isFolder,
            remoteInMapping.map { it.entry }
        )
        if (fromWalk != null) return fromWalk to true

        val cachedKey = siblingCache.keys.firstOrNull { it.equals(parentId, ignoreCase = true) }
        if (cachedKey != null) {
            val kids = siblingCache.getValue(cachedKey)
            return SameNamedCloudSibling.preferExisting(parentId, displayName, isFolder, kids) to true
        }

        return try {
            val kids = remote.listChildrenPaged(parentId, includeValues = true)
                .filter { it.name.isNotBlank() }
            siblingCache[parentId] = kids
            SameNamedCloudSibling.preferExisting(parentId, displayName, isFolder, kids) to true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            android.util.Log.w(
                "ProtoLinkSync",
                "sibling list failed parent=$parentId: ${e.message ?: e.javaClass.simpleName}"
            )
            null to false
        }
    }

    private fun rememberSibling(
        siblingCache: MutableMap<String, List<RemoteEntry>>,
        parentId: String,
        id: String,
        name: String,
        isFolder: Boolean
    ) {
        val key = siblingCache.keys.firstOrNull { it.equals(parentId, ignoreCase = true) } ?: parentId
        val prev = siblingCache[key].orEmpty()
        siblingCache[key] = prev + RemoteEntry(
            id = id,
            parentId = parentId,
            name = name,
            isFolder = isFolder,
            updateTime = Instant.now()
        )
    }

    private data class PendingLocalCreate(
        val tempId: String,
        val parentId: String,
        val name: String,
        val relativePath: String,
        val isFolder: Boolean,
        val sizeBytes: Long,
        val contentHash: String,
        val fileBytes: ByteArray?
    )

    /**
     * Plant buffered Creates: AddEntities (≥2 parent+children) or addFolder/addFile (single),
     * then file blobs for batch shells.
     */
    private suspend fun flushPendingLocalCreates(
        mapping: SyncMapping,
        pending: List<PendingLocalCreate>,
        dirty: MutableSet<String>
    ): Int {
        if (pending.isEmpty()) return 0
        val remoteItems = pending.map {
            RemoteCreateItem(
                tempId = it.tempId,
                parentId = it.parentId,
                name = it.name,
                isFolder = it.isFolder
            )
        }
        val ids: List<String> = if (CloudBatchCreate.shouldUseBatch(pending.size)) {
            if (!CloudBatchCreate.parentsBeforeChildren(remoteItems)) {
                error("AddEntities batch requires parents-before-children TempId order.")
            }
            remote.addEntities(remoteItems)
        } else {
            val only = pending[0]
            listOf(
                if (only.isFolder) {
                    remote.addFolder(only.parentId, only.name)
                } else {
                    remote.addFile(
                        only.parentId,
                        only.name,
                        only.fileBytes ?: ByteArray(0),
                        mimeOf(only.name)
                    )
                }
            )
        }

        var applied = 0
        for (i in pending.indices) {
            coroutineContext.ensureActive()
            val p = pending[i]
            val id = ids[i]
            try {
                if (!p.isFolder && CloudBatchCreate.shouldUseBatch(pending.size)) {
                    val bytes = p.fileBytes ?: continue
                    // Empty body still uploads (honest cloud meta for nested local-only).
                    uploadFile(id, p.name, bytes, mimeOf(p.name), p.relativePath)
                }
                val addHash = if (p.isFolder) {
                    ""
                } else {
                    p.contentHash.ifEmpty {
                        p.fileBytes?.let { ContentHashUtil.sha256Hex(it) } ?: ""
                    }
                }
                val resolvedParent = pending.firstOrNull { it.tempId == p.parentId }?.let { parent ->
                    ids[pending.indexOf(parent)]
                } ?: p.parentId
                store.upsert(
                    SyncItemMeta(
                        mappingId = mapping.id,
                        remoteId = id,
                        parentRemoteId = resolvedParent,
                        relativePath = p.relativePath,
                        isFolder = p.isFolder,
                        sizeBytes = p.sizeBytes,
                        contentHash = addHash,
                        remoteUpdateTime = Instant.now()
                    )
                )
                dirty.add(p.relativePath)
                applied++
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (trySoftFailMappedByteIo("ApplyLocalPhase.Added", p.relativePath, e)) {
                    continue
                }
                throw e
            }
        }
        return applied
    }

    /**
     * Folder queue-move keeps child RemoteIds; rewrite descendant meta paths so leftover
     * files are not treated as Added under the new queue and Removed under the old one.
     */
    private fun rewriteDescendantMetaPaths(
        mapping: SyncMapping,
        oldRelativePath: String,
        newRelativePath: String,
        dirty: MutableSet<String>
    ) {
        val oldPrefix = PathUtil.normalize(oldRelativePath)
        val newPrefix = PathUtil.normalize(newRelativePath)
        if (oldPrefix.isEmpty() || newPrefix.isEmpty() || oldPrefix == newPrefix) return
        for (row in store.getAll(mapping.id)) {
            val path = PathUtil.normalize(row.relativePath)
            if (!path.startsWith("$oldPrefix/")) continue
            val rewritten = newPrefix + path.substring(oldPrefix.length)
            store.delete(mapping.id, path)
            store.upsert(row.copy(relativePath = rewritten))
            dirty.add(path)
            dirty.add(rewritten)
        }
    }

    private fun mimeOf(name: String): String = when {
        name.endsWith(".html", true) -> "text/html"
        name.endsWith(".txt", true) -> "text/plain"
        name.endsWith(".png", true) -> "image/png"
        name.endsWith(".jpg", true) || name.endsWith(".jpeg", true) -> "image/jpeg"
        name.endsWith(".json", true) -> "application/json"
        else -> "application/octet-stream"
    }

    /**
     * AT-SLK1-2: Force of a present 0 B dest with non-empty meta/cloud restores dest
     * and must not stamp sqlite sizeBytes 0 or upload 0 B over the cloud blob.
     */
    private suspend fun restoreEmptyDestInsteadOfForceZero(
        mapping: SyncMapping,
        path: String,
        existing: SyncItemMeta?,
        bytes: ByteArray
    ): Boolean {
        if (bytes.isNotEmpty()) return false
        if (existing == null || existing.isFolder || existing.sizeBytes <= 0L) return false
        if (!SyncMetaRemoteIdUniqueness.isBound(existing.remoteId)) return false
        restoreEmptyMappedDest(mapping, existing, path, mutableSetOf())
        return true
    }

    /** Overwrite server with one local file; meta follows local. */
    suspend fun forcePushPath(mapping: SyncMapping, relativePath: String) {
        val path = PathUtil.normalize(relativePath)
        if (!fs.exists(mapping.localRootPath, path)) {
            throw SyncException("Local file missing for conflict resolve.", relativePath = path)
        }
        val bytes = fs.readFile(mapping.localRootPath, path)
        val existingRaw = store.getAll(mapping.id)
            .firstOrNull { PathUtil.normalize(it.relativePath) == path && !it.isFolder }
        val existing = existingRaw?.let {
            SyncMappedHiddenRemoteRebind.rebindIfHiddenLeftover(store, remote, mapping, it)
        }
        if (restoreEmptyDestInsteadOfForceZero(mapping, path, existing, bytes)) return
        val hash = ContentHashUtil.sha256Hex(bytes)
        val parentPath = PathUtil.parentOf(path)
        val parentId = SyncMetaRemoteIdUniqueness.resolveCreateParentId(
            mapping.cloudFolderId, parentPath, resolveParentId(mapping, parentPath)
        ) ?: throw SyncException(
            "Force upload skipped: missing parent meta for '$parentPath' (refused map-root hoist).",
            relativePath = path
        )
        val name = PathUtil.nameOf(path)
        val siblingCache = mutableMapOf<String, List<RemoteEntry>>()
        val boundVisible = existing != null &&
            SyncMetaRemoteIdUniqueness.isBound(existing.remoteId) &&
            cloudStillVisible(existing.remoteId)
        val remoteId = if (boundVisible) {
            uploadFile(existing!!.remoteId, name, bytes, mimeOf(name), path)
            existing.remoteId
        } else {
            val (reuse, listingOk) = resolveExistingSibling(
                parentId, name, isFolder = false, emptyList(), siblingCache
            )
            val collapse = reuse != null &&
                SyncMetaRemoteIdUniqueness.wouldCollapse(
                    store.getAll(mapping.id), mapping.id, path, reuse.id
                )
            when (
                SameNamedCloudSibling.decideMatchBeforeCreate(reuse, listingOk, collapse)
            ) {
                SameNamedCloudSibling.MatchBeforeCreateDecision.Skip ->
                    throw SyncException(
                        "Sibling listing failed or unsafe adopt; refused duplicate create.",
                        relativePath = path
                    )
                SameNamedCloudSibling.MatchBeforeCreateDecision.Adopt -> {
                    uploadFile(reuse!!.id, name, bytes, mimeOf(name), path)
                    reuse.id
                }
                SameNamedCloudSibling.MatchBeforeCreateDecision.Create ->
                    remote.addFile(parentId, name, bytes, mimeOf(name))
            }
        }
        store.upsert(
            SyncItemMeta(
                mappingId = mapping.id,
                remoteId = remoteId,
                parentRemoteId = existing?.parentRemoteId ?: parentId,
                relativePath = path,
                isFolder = false,
                sizeBytes = bytes.size.toLong(),
                contentHash = hash,
                remoteUpdateTime = Instant.now()
            )
        )
    }

    /** Overwrite local file from server; meta follows remote. */
    suspend fun forcePullPath(mapping: SyncMapping, relativePath: String) {
        val path = PathUtil.normalize(relativePath)
        val located = mutableListOf<RemoteChangeClassifier.RemoteLocated>()
        // Structure-first + Ids names — heal-safe (no stale-meta warm trust).
        walkRemoteForceInventory(mapping.cloudFolderId, mapping.id, located)
        val loc = located.firstOrNull {
            PathUtil.normalize(it.relativePath) == path && !it.entry.isFolder
        } ?: throw SyncException("Remote file missing for conflict resolve.", relativePath = path)
        val bytes = downloadFile(loc.entry.id, loc.relativePath)
            ?: throw SyncException("Force download failed: remote file missing.", relativePath = path)
        if (bytes.isEmpty()) {
            throw SyncException("Force download returned empty file.", relativePath = path)
        }
        val parent = PathUtil.parentOf(path)
        if (parent.isNotEmpty() && !fs.exists(mapping.localRootPath, parent)) {
            fs.createDirectory(mapping.localRootPath, parent)
        }
        fs.writeFile(mapping.localRootPath, path, bytes)
        store.upsert(
            SyncItemMeta(
                mappingId = mapping.id,
                remoteId = loc.entry.id,
                parentRemoteId = loc.entry.parentId,
                relativePath = path,
                isFolder = false,
                sizeBytes = bytes.size.toLong(),
                contentHash = ContentHashUtil.sha256Hex(bytes),
                remoteUpdateTime = loc.entry.updateTime ?: Instant.now()
            )
        )
    }

    /** Overwrite server with all local files; meta follows local. Returns files uploaded. */
    suspend fun forcePushMapping(mapping: SyncMapping): Int {
        beginLockedIoPass()
        // Size/structure first; hash each file at upload (readFile). Win SnapshotFs hashes via
        // fast File IO — SAF openInputStream×whole MyNotesFolder before first Api was the
        // FORCE_UPLOAD_STUCK_NO_PROGRESS residual (same decision table, SAF cost model only).
        // MSC3: Force Upload covers every mapped path including Agents.
        val snap = fs.snapshot(mapping.localRootPath, computeContentHashes = false)
            .sortedWith(compareBy({ it.relativePath.count { c -> c == '/' } }, { if (it.isFolder) 0 else 1 }))
        if (snap.isEmpty()) {
            throw SyncException(
                "Force upload found no local files. Check the mapped folder SAF permission."
            )
        }
        var files = 0
        val siblingCache = mutableMapOf<String, List<RemoteEntry>>()
        // SFC1: pass 0 always Force-overwrites; later passes only unlock missing-parent residue.
        for (pass in 0 until SyncFolderCompleteSettle.MaxLocalSettlePasses) {
            coroutineContext.ensureActive()
            if (pass > 0) {
                val remainingBefore = SyncFolderCompleteSettle.countUnsetLocalPaths(
                    snap.map { it.relativePath },
                    SyncFolderCompleteSettle.boundMetaRelativePaths(store.getAll(mapping.id))
                )
                if (remainingBefore == 0) break
            }

            var appliedThisPass = 0
            var retriableSkips = 0
            val unsetOnly = pass > 0

            for (entry in snap) {
                coroutineContext.ensureActive()
                val path = PathUtil.normalize(entry.relativePath)
                val name = PathUtil.nameOf(path)
                val existingRaw = store.getAll(mapping.id)
                    .firstOrNull { PathUtil.normalize(it.relativePath) == path }
                val existing = existingRaw?.let {
                    SyncMappedHiddenRemoteRebind.rebindIfHiddenLeftover(store, remote, mapping, it)
                }
                if (unsetOnly && existing != null && SyncMetaRemoteIdUniqueness.isBound(existing.remoteId)) continue

                val parentPath = PathUtil.parentOf(path)
                val parentId = SyncMetaRemoteIdUniqueness.resolveCreateParentId(
                    mapping.cloudFolderId, parentPath, resolveParentId(mapping, parentPath)
                )
                if (parentId == null) {
                    android.util.Log.w(
                        "ProtoLinkSync",
                        "ForcePush skip $path: missing parent '$parentPath'"
                    )
                    retriableSkips++
                    continue
                }
                if (entry.isFolder) {
                    if (existing != null && SyncMetaRemoteIdUniqueness.isBound(existing.remoteId)) continue
                    val (reuseFolder, folderListingOk) = resolveExistingSibling(
                        parentId, name, isFolder = true, emptyList(), siblingCache
                    )
                    val collapseFolder = reuseFolder != null &&
                        SyncMetaRemoteIdUniqueness.wouldCollapse(
                            store.getAll(mapping.id), mapping.id, path, reuseFolder.id
                        )
                    var folderDecision = SameNamedCloudSibling.decideMatchBeforeCreate(
                        reuseFolder, folderListingOk, collapseFolder
                    )
                    if (folderDecision == SameNamedCloudSibling.MatchBeforeCreateDecision.Skip &&
                        collapseFolder &&
                        reuseFolder != null &&
                        tryReleaseGhostRemoteIdConflict(mapping, path, reuseFolder.id)
                    ) {
                        folderDecision = SameNamedCloudSibling.MatchBeforeCreateDecision.Adopt
                    }
                    if (folderDecision == SameNamedCloudSibling.MatchBeforeCreateDecision.Skip) {
                        if (!collapseFolder) retriableSkips++
                        continue
                    }
                    val id = if (
                        folderDecision == SameNamedCloudSibling.MatchBeforeCreateDecision.Adopt &&
                        reuseFolder != null
                    ) {
                        reuseFolder.id
                    } else {
                        remote.addFolder(parentId, name).also {
                            rememberSibling(siblingCache, parentId, it, name, isFolder = true)
                        }
                    }
                    store.upsert(
                        SyncItemMeta(
                            mappingId = mapping.id,
                            remoteId = id,
                            parentRemoteId = parentId,
                            relativePath = path,
                            isFolder = true,
                            sizeBytes = 0,
                            contentHash = "",
                            remoteUpdateTime = Instant.now()
                        )
                    )
                    appliedThisPass++
                    continue
                }
                val bytes = try {
                    fs.readFile(mapping.localRootPath, path)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (trySoftFailMappedByteIo("ForcePush", path, e)) {
                        continue
                    }
                    throw e
                }
                try {
                    if (restoreEmptyDestInsteadOfForceZero(mapping, path, existing, bytes)) continue
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (trySoftFailMappedByteIo("ForcePush", path, e)) continue
                    throw e
                }
                val hash = ContentHashUtil.sha256Hex(bytes)
                val wasUnset = existing == null || !SyncMetaRemoteIdUniqueness.isBound(existing.remoteId)
                val boundVisible = existing != null &&
                    SyncMetaRemoteIdUniqueness.isBound(existing.remoteId) &&
                    cloudStillVisible(existing.remoteId)
                val remoteId = try {
                    if (boundVisible) {
                        uploadFile(existing!!.remoteId, name, bytes, mimeOf(name), path)
                        existing.remoteId
                    } else {
                        val (reuseFile, fileListingOk) = resolveExistingSibling(
                            parentId, name, isFolder = false, emptyList(), siblingCache
                        )
                        val collapseFile = reuseFile != null &&
                            SyncMetaRemoteIdUniqueness.wouldCollapse(
                                store.getAll(mapping.id), mapping.id, path, reuseFile.id
                            )
                        var fileDecision = SameNamedCloudSibling.decideMatchBeforeCreate(
                            reuseFile, fileListingOk, collapseFile
                        )
                        if (fileDecision == SameNamedCloudSibling.MatchBeforeCreateDecision.Skip &&
                            collapseFile &&
                            reuseFile != null &&
                            tryReleaseGhostRemoteIdConflict(mapping, path, reuseFile.id)
                        ) {
                            fileDecision = SameNamedCloudSibling.MatchBeforeCreateDecision.Adopt
                        }
                        if (fileDecision == SameNamedCloudSibling.MatchBeforeCreateDecision.Skip) {
                            if (!collapseFile) retriableSkips++
                            continue
                        }
                        if (
                            fileDecision == SameNamedCloudSibling.MatchBeforeCreateDecision.Adopt &&
                            reuseFile != null
                        ) {
                            uploadFile(reuseFile.id, name, bytes, mimeOf(name), path)
                            reuseFile.id
                        } else {
                            remote.addFile(parentId, name, bytes, mimeOf(name)).also {
                                rememberSibling(siblingCache, parentId, it, name, isFolder = false)
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (trySoftFailMappedByteIo("ForcePush", path, e)) {
                        continue
                    }
                    throw e
                }
                store.upsert(
                    SyncItemMeta(
                        mappingId = mapping.id,
                        remoteId = remoteId,
                        parentRemoteId = parentId,
                        relativePath = path,
                        isFolder = false,
                        sizeBytes = bytes.size.toLong(),
                        contentHash = hash,
                        remoteUpdateTime = Instant.now()
                    )
                )
                files++
                if (wasUnset) appliedThisPass++
            }

            val remainingAfter = SyncFolderCompleteSettle.countUnsetLocalPaths(
                snap.map { it.relativePath },
                SyncFolderCompleteSettle.boundMetaRelativePaths(store.getAll(mapping.id))
            )
            val passResult = SyncFolderCompleteSettle.PassResult(
                appliedThisPass, remainingAfter, retriableSkips
            )
            if (!SyncFolderCompleteSettle.shouldRunAnotherPass(pass + 1, passResult)) break
        }
        // Win ForcePushMappingCoreAsync does not throw when the tree is folders-only — it just
        // finishes. Android-only "0 files" abort hid Sync delete residuals behind Force chrome
        // (tester 1.0.111: "Force upload processed 0 files (folders only or empty tree).").
        stampLastSyncIfSettled(mapping)
        return files
    }

    /**
     * Overwrite local FS with all remote files; meta follows remote. Returns files downloaded.
     * Null download soft-fails per item and continues (NFR-SYNC-1) — empty bytes are legitimate.
     * After pull, local paths absent from remote are pruned (Force download = mirror).
     */
    suspend fun forcePullMapping(mapping: SyncMapping): Int {
        beginLockedIoPass()
        // Progressive BFS: list → name → mkdir → early prune → deepen → selective getFile.
        // Live 1.0.62: full-tree getFile never Force-complete on 898c1453 (~24m, agents→741).
        // Download AC (prio 0) + Notes index.html elsewhere; register other remote files only.
        val names = forceMetaNameSeed(mapping.id).toMutableMap()
        val remotePaths = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val seenPaths = mutableSetOf<String>()
        var files = 0
        val filesGate = Mutex()
        var sawRemoteFile = false
        var frontier = listOf(mapping.cloudFolderId to "")
        val downloadThrottle = Semaphore(FORCE_DOWNLOAD_CONCURRENCY)
        val structureThrottle = Semaphore(WALK_REMOTE_CONCURRENCY)
        var matchAnyEnabled: Boolean? = null
        val structureCache = mutableMapOf<String, List<RemoteEntry>>()
        // Soft-fail empty inventory ≠ proven zero children — skip early/final ghost prune under these.
        val inventoryUnknownRels = mutableSetOf<String>()
        // Folder ids already materialized as a wave — breaks remote parent cycles.
        val visitedFolderIds = mutableSetOf<String>()
        // AC getFile deferred while other AC folders remain; non-downloadable files register only.
        val deferredAcRootFiles = mutableListOf<RemoteChangeClassifier.RemoteLocated>()

        // Root listing is hard (empty inventory would prune everything).
        android.util.Log.e(
            "ProtoLinkSync",
            "force pull root list cloudFolderId=${mapping.cloudFolderId.take(8)}…"
        )
        val rootKids = structureThrottle.withPermit {
            listChildrenForceInventory(mapping.cloudFolderId, softFailOnExhausted = false)
        }
        if (rootKids.isEmpty()) {
            throw SyncException("Force download found no remote files in this folder.")
        }
        android.util.Log.e("ProtoLinkSync", "force pull root kids=${rootKids.size}")
        structureCache[mapping.cloudFolderId] = rootKids

        var waveIndex = 0
        while (frontier.isNotEmpty()) {
            waveIndex++
            if (deferredAcRootFiles.isNotEmpty() &&
                frontier.none { forcePathPriority(it.second) == 0 }
            ) {
                val orderedDeferred = deferredAcRootFiles.toList().sortedWith(
                    compareBy<RemoteChangeClassifier.RemoteLocated> { forcePathPriority(it.relativePath) }
                        .thenBy { it.relativePath.lowercase() }
                )
                deferredAcRootFiles.clear()
                coroutineScope {
                    orderedDeferred.map { loc ->
                        async {
                            downloadThrottle.withPermit {
                                val n = materializeForceLocated(mapping, loc, remotePaths)
                                if (n != 0) filesGate.withLock { files += n }
                            }
                        }
                    }.awaitAll()
                }
            }
            // Root wave lists every immediate child (early prune all root ghosts). Deeper waves
            // take same-priority parents (AC-first) up to FORCE_PARENT_BATCH so Films getFile is
            // not blocked on lower-priority Deep GE, while MatchAny still batches peers.
            val pending = frontier.filter { it.first !in visitedFolderIds }
            if (pending.isEmpty()) break
            val waveParents = if (pending.any { it.first == mapping.cloudFolderId }) {
                pending.filter { it.first == mapping.cloudFolderId }
            } else {
                val topPrio = forcePathPriority(pending.first().second)
                pending
                    .filter { forcePathPriority(it.second) == topPrio }
                    .take(FORCE_PARENT_BATCH)
            }
            val waveIds = waveParents.map { it.first }.toSet()
            visitedFolderIds.addAll(waveIds)
            frontier = frontier.filter { it.first !in waveIds }

            val needList = waveParents.map { it.first }
                .filter { it !in structureCache }
                .distinct()
            if (needList.isNotEmpty()) {
                val softFailedIds = mutableSetOf<String>()
                val (listed, nextMatch) = listChildrenForceWaveByParent(
                    needList,
                    structureThrottle,
                    matchAnyEnabled,
                    softFailedIds
                )
                matchAnyEnabled = nextMatch
                for (id in needList) {
                    structureCache[id] = listed[id].orEmpty()
                    if (id in softFailedIds) {
                        val rel = waveParents.first { it.first == id }.second
                        inventoryUnknownRels.add(PathUtil.normalize(rel))
                    }
                }
            }

            val waveKids = waveParents.flatMap { (folderId, relativeParent) ->
                structureCache[folderId].orEmpty().map { kid -> Triple(kid, folderId, relativeParent) }
            }
            val missing = waveKids.map { it.first.id }.filter { id ->
                names[id].isNullOrEmpty()
            }.distinct()
            if (missing.isNotEmpty()) {
                names.putAll(resolveDisplayNamesByIds(missing, seed = names))
            }
            val next = mutableListOf<Pair<String, String>>()
            val waveLocated = mutableListOf<RemoteChangeClassifier.RemoteLocated>()
            for ((kid, folderId, relativeParent) in waveKids) {
                val name = forceResolveChildName(kid.id, kid.isFolder, names) ?: continue
                if (name.isEmpty()) continue
                val rel = PathUtil.join(relativeParent, name)
                val norm = PathUtil.normalize(rel)
                if (!seenPaths.add(norm)) continue
                if (!kid.isFolder) sawRemoteFile = true
                waveLocated.add(
                    RemoteChangeClassifier.RemoteLocated(
                        entry = RemoteEntry(
                            id = kid.id,
                            parentId = folderId,
                            name = name,
                            isFolder = kid.isFolder
                        ),
                        mappingId = mapping.id,
                        relativePath = rel
                    )
                )
                // Live 1.0.76/1.0.77 FORCE_MID_INVENTORY: do not BFS under Agents role-queue
                // task shells (todo|progress|hold|done) — open-queue stop cleared wave16 stall;
                // done shells + evidence still unbounded past 15m. Register shell via materialize.
                if (kid.isFolder &&
                    kid.id !in visitedFolderIds &&
                    !AgentsRoleQueuePaths.shouldSkipFolderMaterialize(rel)
                ) {
                    next.add(kid.id to rel)
                }
            }

            val folders = waveLocated
                .filter { it.entry.isFolder }
                .sortedWith(
                    compareBy<RemoteChangeClassifier.RemoteLocated> { forcePathPriority(it.relativePath) }
                        .thenBy { it.relativePath.count { c -> c == '/' } }
                        .thenBy { it.relativePath.lowercase() }
                )
            // Mkdir without download semaphore — SAF createDirectory must not hold getFile slots.
            coroutineScope {
                folders.map { loc ->
                    async {
                        structureThrottle.withPermit {
                            materializeForceLocated(mapping, loc, remotePaths)
                        }
                    }
                }.awaitAll()
            }
            // Successful [] / stub-only (no usable / synthetic-only names) ≠ proven-empty when
            // local is populated (2026-12-04 AgentsRoot Soft Ready empty-push wipe · Win parity).
            val provenNamedCountByParent = waveLocated
                .filter { loc ->
                    val name = PathUtil.nameOf(loc.relativePath)
                    !isSyntheticCloudDisplayName(loc.entry.id, loc.entry.isFolder, name)
                }
                .groupingBy { PathUtil.parentOf(PathUtil.normalize(it.relativePath)) }
                .eachCount()
            for ((folderId, relativeParent) in waveParents) {
                val parentNorm = PathUtil.normalize(relativeParent)
                if (parentNorm in inventoryUnknownRels) continue
                val named = provenNamedCountByParent[parentNorm] ?: 0
                if (!shouldTreatForceInventoryAsUnknown(named, relativeParent, mapping.localRootPath)) {
                    continue
                }
                inventoryUnknownRels.add(parentNorm)
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.InventoryEmptyLocalPopulated",
                    parentNorm.ifEmpty { "." },
                    folderId,
                    "empty/stub-only GetEntities with local children — skip prune"
                )
            }

            // Early ghost prune as soon as remote children are named (before file getFile).
            val kidsByParentRel = waveLocated.groupBy {
                PathUtil.parentOf(PathUtil.normalize(it.relativePath))
            }
            android.util.Log.e(
                "ProtoLinkSync",
                "force pull wave=$waveIndex named=${waveLocated.size} parents=${kidsByParentRel.size} " +
                    "beforeEarlyPrune frontier=${frontier.size + next.size}"
            )
            for ((parentRel, kids) in kidsByParentRel) {
                val parentNorm = PathUtil.normalize(parentRel)
                if (parentNorm in inventoryUnknownRels) continue
                pruneImmediateGhosts(
                    mapping,
                    parentRel,
                    kids.map { PathUtil.normalize(it.relativePath) }.toSet()
                )
            }
            // Deepen AC folders before downloading this wave's files (esp. huge root loose set).
            frontier = (frontier + next).sortedWith(
                compareBy<Pair<String, String>> { forcePathPriority(it.second) }
                    .thenBy { it.second.count { c -> c == '/' } }
                    .thenBy { it.second.lowercase() }
            )

            val waveFiles = waveLocated
                .filter { !it.entry.isFolder }
                .sortedWith(
                    compareBy<RemoteChangeClassifier.RemoteLocated> { forcePathPriority(it.relativePath) }
                        .thenBy { it.relativePath.count { c -> c == '/' } }
                        .thenBy { it.relativePath.lowercase() }
                )
            val acFrontierPending = frontier.any { forcePathPriority(it.second) == 0 }
            val downloadNow = mutableListOf<RemoteChangeClassifier.RemoteLocated>()
            for (loc in waveFiles) {
                if (!forceShouldDownloadFile(loc.relativePath)) {
                    // Keep path for end-prune mirror; no getFile (live unbounded blob stall).
                    remotePaths.add(PathUtil.normalize(loc.relativePath))
                    continue
                }
                val parentRel = PathUtil.parentOf(PathUtil.normalize(loc.relativePath))
                // Defer mapping-root AC-prio files only while nested AC folders remain.
                if (acFrontierPending && parentRel.isEmpty() && forcePathPriority(loc.relativePath) > 0) {
                    deferredAcRootFiles.add(loc)
                } else {
                    downloadNow.add(loc)
                }
            }
            coroutineScope {
                downloadNow.map { loc ->
                    async {
                        downloadThrottle.withPermit {
                            val n = materializeForceLocated(mapping, loc, remotePaths)
                            if (n != 0) filesGate.withLock { files += n }
                        }
                    }
                }.awaitAll()
            }
            if (waveIndex == 1 || waveIndex % 5 == 0) {
                android.util.Log.e(
                    "ProtoLinkSync",
                    "force pull wave=$waveIndex files=$files frontier=${frontier.size} remotePaths=${remotePaths.size}"
                )
            }
        }
        if (deferredAcRootFiles.isNotEmpty()) {
            val orderedDeferred = deferredAcRootFiles.sortedWith(
                compareBy<RemoteChangeClassifier.RemoteLocated> { forcePathPriority(it.relativePath) }
                    .thenBy { it.relativePath.lowercase() }
            )
            coroutineScope {
                orderedDeferred.map { loc ->
                    async {
                        downloadThrottle.withPermit {
                            val n = materializeForceLocated(mapping, loc, remotePaths)
                            if (n != 0) filesGate.withLock { files += n }
                        }
                    }
                }.awaitAll()
            }
        }
        if (remotePaths.isEmpty()) {
            throw SyncException("Force download found no remote files in this folder.")
        }
        pruneLocalAbsentFromRemote(mapping, remotePaths, inventoryUnknownRels)
        if (files == 0 && !sawRemoteFile) {
            throw SyncException("Force download processed 0 files (folders only).")
        }
        store.setLastSyncUtc(mapping.id, Instant.now())
        return files
    }

    /**
     * Soft-fail empty GetEntities must not count as proven-empty children for Force prune.
     */
    internal fun isUnderForceInventoryUnknown(
        relativePath: String,
        inventoryUnknownRels: Set<String>
    ): Boolean {
        if (inventoryUnknownRels.isEmpty()) return false
        val norm = PathUtil.normalize(relativePath)
        for (unknown in inventoryUnknownRels) {
            if (unknown.isEmpty()) return true
            if (norm.equals(unknown, ignoreCase = true)) return true
            if (norm.startsWith("$unknown/", ignoreCase = true)) return true
        }
        return false
    }

    /**
     * Nested Force inventory with no usable names while local parent already has children
     * is unknown — not a proven-empty prune warrant (Soft Ready / stub wipe class).
     */
    internal fun shouldTreatForceInventoryAsUnknown(
        namedChildCount: Int,
        relativeParent: String,
        localRootPath: String
    ): Boolean {
        if (namedChildCount > 0) return false
        return localParentHasImmediateChildren(localRootPath, relativeParent)
    }

    private fun localParentHasImmediateChildren(localRootPath: String, relativeParent: String): Boolean {
        val parentNorm = PathUtil.normalize(relativeParent)
        return try {
            fs.listImmediate(localRootPath, parentNorm).isNotEmpty()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // Soft-fail: prefer keep over wipe when we cannot inspect (NFR-SYNC-1).
            true
        }
    }

    /**
     * After a parent’s remote children are named, delete local immediate children absent from
     * that set (wrong-tree ghosts). Soft-fail per item (NFR-SYNC-1). Does not touch deeper
     * paths under still-valid remote folders.
     *
     * Live 1.0.75 FORCE_MID_INVENTORY: never call full-tree [LocalFileSystem.snapshot] here —
     * SAF snapshot hashes every file and stalled after root kids=380 with ghosts already absent.
     * Skip when there are no ghosts; Agents protect uses a scoped listImmediate walk under the
     * ghost folder only.
     */
    private fun pruneImmediateGhosts(
        mapping: SyncMapping,
        parentRelative: String,
        remoteChildPaths: Set<String>
    ) {
        val parentNorm = PathUtil.normalize(parentRelative)
        val remoteNames = remoteChildPaths.map { PathUtil.nameOf(it).lowercase() }.toSet()
        val locals = try {
            fs.listImmediate(mapping.localRootPath, parentNorm)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            SyncRemoteDownload.logMaterializeFailed(
                "ForcePullMapping.EarlyPruneList",
                parentNorm.ifEmpty { "." },
                "-",
                e.message ?: e.javaClass.simpleName
            )
            return
        }
        val ghosts = locals
            .filter { PathUtil.nameOf(it.relativePath).lowercase() !in remoteNames }
            .sortedByDescending { PathUtil.normalize(it.relativePath).count { c -> c == '/' } }
        if (ghosts.isEmpty()) return
        for (entry in ghosts) {
            val path = PathUtil.normalize(entry.relativePath)
            // Path shape alone can protect (Agents/roles/…/todo/…) — do not SAF-walk first.
            if (AgentsRoleQueuePaths.isForcePruneProtected(path, null)) {
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.EarlyPrune.AgentsQueueSkip",
                    path,
                    "-",
                    "skip prune of Agents role open queue path"
                )
                continue
            }
            val protectProbe = if (entry.isFolder) {
                listRelativePathsUnder(mapping, path)
            } else {
                null
            }
            if (AgentsRoleQueuePaths.isForcePruneProtected(path, protectProbe)) {
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.EarlyPrune.AgentsQueueSkip",
                    path,
                    "-",
                    "skip prune of Agents role open queue path"
                )
                continue
            }
            try {
                if (fs.exists(mapping.localRootPath, path)) {
                    fs.delete(mapping.localRootPath, path, entry.isFolder)
                }
                store.delete(mapping.id, path)
                // Drop nested meta under a pruned folder.
                if (entry.isFolder) {
                    val prefix = "$path/"
                    for (meta in store.getAll(mapping.id)) {
                        val m = PathUtil.normalize(meta.relativePath)
                        if (m == path || m.startsWith(prefix)) {
                            store.delete(mapping.id, m)
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.EarlyPrune",
                    path,
                    "-",
                    e.message ?: e.javaClass.simpleName
                )
            }
        }
    }

    /**
     * Names/isFolder only via [LocalFileSystem.listImmediate] — no content-hash snapshot.
     * Used for Agents open-queue protect and end-of-Force mirror prune.
     */
    private fun listRelativePathsUnder(mapping: SyncMapping, folderRelative: String): List<String> {
        val out = mutableListOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(PathUtil.normalize(folderRelative))
        while (queue.isNotEmpty()) {
            val rel = queue.removeFirst()
            val kids = try {
                fs.listImmediate(mapping.localRootPath, rel)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.ListUnder",
                    rel.ifEmpty { "." },
                    "-",
                    e.message ?: e.javaClass.simpleName
                )
                continue
            }
            for (kid in kids) {
                val path = PathUtil.normalize(kid.relativePath)
                out.add(path)
                if (kid.isFolder) queue.add(path)
            }
        }
        return out
    }

    /** Full mapping tree via listImmediate (no SAF content hash). */
    private fun listAllRelativeEntries(mapping: SyncMapping): List<FsEntry> {
        val out = mutableListOf<FsEntry>()
        val queue = ArrayDeque<String>()
        queue.add("")
        while (queue.isNotEmpty()) {
            val rel = queue.removeFirst()
            emitWalkFolder(rel)
            val kids = try {
                fs.listImmediate(mapping.localRootPath, rel)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.ListAll",
                    rel.ifEmpty { "." },
                    "-",
                    e.message ?: e.javaClass.simpleName
                )
                continue
            }
            for (kid in kids) {
                out.add(kid)
                if (kid.isFolder) queue.add(PathUtil.normalize(kid.relativePath))
            }
        }
        return out
    }

    /**
     * Create folder or download one Force entry. Soft-fail per item (NFR-SYNC-1).
     * @return 1 when a file was written, else 0
     */
    private suspend fun materializeForceLocated(
        mapping: SyncMapping,
        loc: RemoteChangeClassifier.RemoteLocated,
        remotePaths: MutableSet<String>
    ): Int {
        val path = PathUtil.normalize(loc.relativePath)
        remotePaths.add(path)
        if (loc.entry.isFolder) {
            if (AgentsRoleQueuePaths.shouldSkipFolderMaterialize(path)) {
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.AgentsQueueSkipMkdir",
                    path,
                    loc.entry.id,
                    "skip folder materialize under Agents role queue task shell"
                )
                return 0
            }
            try {
                if (!fs.exists(mapping.localRootPath, path)) {
                    fs.createDirectory(mapping.localRootPath, path)
                }
                store.upsert(
                    SyncItemMeta(
                        mappingId = mapping.id,
                        remoteId = loc.entry.id,
                        parentRemoteId = loc.entry.parentId,
                        relativePath = path,
                        isFolder = true,
                        sizeBytes = 0,
                        contentHash = "",
                        remoteUpdateTime = loc.entry.updateTime ?: Instant.now()
                    )
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping",
                    path,
                    loc.entry.id,
                    e.message ?: e.javaClass.simpleName
                )
            }
            return 0
        }
        val bytes = try {
            downloadFile(loc.entry.id, loc.relativePath)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // getFile is Response-based (null on 5xx) but keep soft-fail if a future path throws.
            SyncRemoteDownload.logMaterializeFailed(
                "ForcePullMapping",
                path,
                loc.entry.id,
                e.message ?: e.javaClass.simpleName
            )
            return 0
        }
        if (bytes == null) {
            SyncRemoteDownload.logFailed("ForcePullMapping", path, loc.entry.id)
            return 0
        }
        return try {
            fs.writeFile(mapping.localRootPath, path, bytes)
            store.upsert(
                SyncItemMeta(
                    mappingId = mapping.id,
                    remoteId = loc.entry.id,
                    parentRemoteId = loc.entry.parentId,
                    relativePath = path,
                    isFolder = false,
                    sizeBytes = bytes.size.toLong(),
                    contentHash = ContentHashUtil.sha256Hex(bytes),
                    remoteUpdateTime = loc.entry.updateTime ?: Instant.now()
                )
            )
            1
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (SyncLockedFile.isLocked(e)) {
                deferLockedMappedFile("ForcePullMapping", path, e)
            }
            SyncRemoteDownload.logMaterializeFailed(
                "ForcePullMapping",
                path,
                loc.entry.id,
                e.message ?: e.javaClass.simpleName
            )
            0
        }
    }

    /**
     * Force download mirror: remove local files/folders (and meta) whose path is not in the
     * remote walk — cloud-absent / Cloud-deleted ghosts leave the device.
     * Paths under soft-fail inventory parents are skipped (unknown ≠ empty).
     * Uses listImmediate walk (no content-hash snapshot) — same Agents protect, far cheaper on SAF.
     */
    private fun pruneLocalAbsentFromRemote(
        mapping: SyncMapping,
        remotePaths: Set<String>,
        inventoryUnknownRels: Set<String>
    ) {
        val snap = listAllRelativeEntries(mapping)
            .sortedByDescending { PathUtil.normalize(it.relativePath).count { c -> c == '/' } }
        val localPaths = snap.map { PathUtil.normalize(it.relativePath) }
        for (entry in snap) {
            val path = PathUtil.normalize(entry.relativePath)
            if (path in remotePaths) continue
            if (isUnderForceInventoryUnknown(path, inventoryUnknownRels)) {
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.Prune.InventoryUnknownSkip",
                    path,
                    "-",
                    "skip prune under soft-fail empty inventory parent"
                )
                continue
            }
            if (AgentsRoleQueuePaths.isForcePruneProtected(path, localPaths)) {
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.Prune.AgentsQueueSkip",
                    path,
                    "-",
                    "skip prune of Agents role open queue path"
                )
                continue
            }
            try {
                if (fs.exists(mapping.localRootPath, path)) {
                    fs.delete(mapping.localRootPath, path, entry.isFolder)
                }
                store.delete(mapping.id, path)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                SyncRemoteDownload.logMaterializeFailed(
                    "ForcePullMapping.Prune",
                    path,
                    "-",
                    e.message ?: e.javaClass.simpleName
                )
            }
        }
        for (meta in store.getAll(mapping.id)) {
            val path = PathUtil.normalize(meta.relativePath)
            if (path in remotePaths) continue
            if (isUnderForceInventoryUnknown(path, inventoryUnknownRels)) continue
            if (AgentsRoleQueuePaths.isForcePruneProtected(path, localPaths)) continue
            store.delete(mapping.id, path)
        }
    }

    /**
     * MSC3: LastSync means mapped local paths are in meta. Incomplete settle must not
     * stamp while fixture/roles files stay unset.
     * SRC1: refuse stamp while that mapping’s resume cursor stays unsettled.
     */
    private suspend fun stampLastSyncIfSettled(mapping: SyncMapping): Boolean {
        if (resume.isUnsettled(mapping.id)) return false
        val snap = snapshotMappedFs(mapping, computeContentHashes = false)
        val unset = SyncFolderCompleteSettle.countUnsetLocalPaths(
            snap.map { it.relativePath },
            SyncFolderCompleteSettle.boundMetaRelativePaths(store.getAll(mapping.id))
        )
        if (unset != 0) return false
        if (hasAwaitingMappedLocalBytes(mapping)) return false
        if (hasSyncedMissingMappedLocalBytes(mapping)) return false
        if (hasUnmaterializedMappedCloudRootKids(mapping)) return false
        if (deferredLocked.isNotEmpty()) return false
        store.setLastSyncUtc(mapping.id, Instant.now())
        return true
    }

    private fun hydrateSettledWalkFolder(
        mapping: SyncMapping,
        folderId: String,
        relativeParent: String,
        out: MutableList<RemoteChangeClassifier.RemoteLocated>,
        visitedIds: MutableSet<String>,
        seenPaths: MutableSet<String>
    ): List<Pair<String, String>> {
        val parent = PathUtil.normalize(relativeParent)
        val kids = mutableListOf<Pair<String, String>>()
        for (meta in store.getAll(mapping.id)) {
            if (meta.remoteId.isBlank()) continue
            val rel = PathUtil.normalize(meta.relativePath)
            val metaParent = PathUtil.parentOf(rel)
            if (metaParent != parent) continue
            if (!seenPaths.add(rel)) continue
            visitedIds.add(meta.remoteId)
            out.add(
                RemoteChangeClassifier.RemoteLocated(
                    entry = RemoteEntry(
                        id = meta.remoteId,
                        parentId = folderId,
                        name = PathUtil.nameOf(rel),
                        isFolder = meta.isFolder,
                        sizeBytes = meta.sizeBytes,
                        updateTime = meta.remoteUpdateTime
                    ),
                    mappingId = mapping.id,
                    relativePath = rel
                )
            )
            if (meta.isFolder) kids.add(meta.remoteId to rel)
        }
        return kids
    }

    private fun reconstructRemoteFromStore(
        mapping: SyncMapping,
        out: MutableList<RemoteChangeClassifier.RemoteLocated>
    ) {
        for (meta in store.getAll(mapping.id)) {
            if (meta.remoteId.isBlank()) continue
            val rel = PathUtil.normalize(meta.relativePath)
            out.add(
                RemoteChangeClassifier.RemoteLocated(
                    entry = RemoteEntry(
                        id = meta.remoteId,
                        parentId = meta.parentRemoteId,
                        name = PathUtil.nameOf(rel),
                        isFolder = meta.isFolder,
                        sizeBytes = meta.sizeBytes,
                        updateTime = meta.remoteUpdateTime
                    ),
                    mappingId = mapping.id,
                    relativePath = rel
                )
            )
        }
    }

    /**
     * LastSync on a small mapped root must not stamp while Cloud still lists a visible
     * child that never landed in meta. Live empty-Room AutoPush stamped while Cloud-only
     * kids stayed off disk.
     */
    private suspend fun hasUnmaterializedMappedCloudRootKids(mapping: SyncMapping): Boolean {
        val bound = store.getAll(mapping.id).filter { SyncMetaRemoteIdUniqueness.isBound(it.remoteId) }
        if (bound.size > AUTOPUSH_MATERIALIZE_MAX_BOUND_ITEMS) return false
        val children = try {
            remote.listChildrenPaged(mapping.cloudFolderId, includeValues = false)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            SyncRemoteDownload.logMaterializeFailed(
                "LastSync.RootListing",
                mapping.localRootPath,
                mapping.cloudFolderId,
                e.message ?: e.javaClass.simpleName
            )
            return true
        }
        val known = bound.map { cloudIdCompact(it.remoteId).lowercase() }.toSet()
        return children.any { cloudIdCompact(it.id).lowercase() !in known }
    }

    private fun hasSyncedMissingMappedLocalBytes(mapping: SyncMapping): Boolean {
        for (row in store.getAll(mapping.id)) {
            if (row.isFolder || !SyncMetaRemoteIdUniqueness.isBound(row.remoteId)) continue
            val phase = row.syncPhase
            if (phase.isNotBlank() &&
                !phase.equals(CloudItemSyncStatus.PhaseSynced, ignoreCase = true)
            ) continue
            if (!fs.exists(mapping.localRootPath, row.relativePath)) return true
        }
        return false
    }

    private fun hasAwaitingMappedLocalBytes(mapping: SyncMapping): Boolean {
        for (row in store.getAll(mapping.id)) {
            if (row.isFolder || !SyncMetaRemoteIdUniqueness.isBound(row.remoteId)) continue
            if (!CloudItemSyncStatus.isAwaitingLocalBytes(row.syncPhase)) continue
            if (!fs.exists(mapping.localRootPath, row.relativePath)) return true
        }
        return false
    }
}
