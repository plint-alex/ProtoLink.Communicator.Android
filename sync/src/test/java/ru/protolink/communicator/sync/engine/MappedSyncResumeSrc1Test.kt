package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Test
import ru.protolink.communicator.sync.fakes.InMemoryFileSystem
import ru.protolink.communicator.sync.fakes.InMemoryMetadataStore
import ru.protolink.communicator.sync.fakes.InMemoryRemoteCloud
import ru.protolink.communicator.sync.model.RemoteEntry
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.RemoteCloud
import java.io.File
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** SRC1 AT-SRC1-1…5 Android: mapped folder Sync resumes from stop; from-start only after complete. */
class MappedSyncResumeSrc1Test {
    @Test
    fun cursorStore_roundtrip_keepsStepPathItemSettled() {
        val dir = File(System.getProperty("java.io.tmpdir"), "pl-src1-store-" + System.nanoTime())
        dir.mkdirs()
        try {
            val store = MappedSyncResumeCursorStore.forDir(dir)
            store.save(
                MappedSyncResumeCursor(
                    mappingId = "map-a",
                    step = MappedSyncPipelineStep.CloudMeta,
                    relativePath = "films",
                    item = "films/index.html",
                    settledFolders = mutableListOf(""),
                    complete = false
                )
            )
            val loaded = MappedSyncResumeCursorStore.forDir(dir).tryGetUnsettled("map-a")
            assertThat(loaded).isNotNull()
            assertThat(loaded!!.step).isEqualTo(MappedSyncPipelineStep.CloudMeta)
            assertThat(loaded.relativePath).isEqualTo("films")
            assertThat(loaded.item).isEqualTo("films/index.html")
            assertThat(loaded.settledFolders).contains("")
            assertThat(loaded.complete).isFalse()
            assertThat(File(dir, MappedSyncResumeCursorStore.FILE_NAME).isFile).isTrue()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun reconcile_cancelDuringWalk_nextPassSkipsSettledRootListing() = runTest {
        val fx = Fixture("resume-walk")
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            fx.remote.cancelWhenListingFolderId = fx.filmsId
            val thrown = runCatching {
                fx.engine().reconcileAll(listOf(fx.mapping))
            }.exceptionOrNull()
            assertThat(thrown).isInstanceOf(CancellationException::class.java)

            val cursor = MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)
            assertThat(cursor).isNotNull()
            assertThat(cursor!!.complete).isFalse()
            assertThat(cursor.settledFolders).contains("")
            assertThat(fx.meta.getLastSyncUtc(fx.mapping.id)).isNull()

            val rootListsAfterCancel = fx.remote.countParent(fx.mapping.cloudFolderId)
            assertThat(rootListsAfterCancel).isAtLeast(1)

            fx.remote.cancelWhenListingFolderId = null
            fx.engine().reconcileAll(listOf(fx.mapping))

            val rootAfterResume = fx.remote.countParent(fx.mapping.cloudFolderId)
            assertThat(rootAfterResume - rootListsAfterCancel).isAtMost(2)
            assertThat(fx.remote.countParent(fx.filmsId)).isAtLeast(2)
            assertThat(MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)).isNull()
            assertThat(fx.meta.getLastSyncUtc(fx.mapping.id)).isNotNull()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            fx.cleanup()
        }
    }

    @Test
    fun reconcile_completedPass_laterSyncWalksFromMapRoot() = runTest {
        val fx = Fixture("from-start")
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            fx.engine().reconcileAll(listOf(fx.mapping))
            val firstRoot = fx.remote.countParent(fx.mapping.cloudFolderId)
            assertThat(firstRoot).isAtLeast(1)
            assertThat(MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)).isNull()

            fx.engine().reconcileAll(listOf(fx.mapping))
            assertThat(fx.remote.countParent(fx.mapping.cloudFolderId)).isGreaterThan(firstRoot)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            fx.cleanup()
        }
    }

    @Test
    fun reconcile_twoRoots_unfinishedSiblingDoesNotFromStartWhenOtherCompletes() = runTest {
        val a = Fixture("root-a", mappingId = "ma", cloudRoot = "cloud-a")
        val b = Fixture(
            "root-b",
            mappingId = "mb",
            cloudRoot = "cloud-b",
            sharedRemote = a.remote,
            sharedMeta = a.meta,
            sharedFs = a.fs,
            sharedCursorDir = a.cursorDir
        )
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            a.remote.cancelWhenListingFolderId = b.filmsId
            val thrown = runCatching {
                a.engine().reconcileAll(listOf(a.mapping, b.mapping))
            }.exceptionOrNull()
            assertThat(thrown).isInstanceOf(CancellationException::class.java)

            assertThat(a.meta.getLastSyncUtc(b.mapping.id)).isNull()
            val bRootAfterCancel = a.remote.countParent(b.mapping.cloudFolderId)
            val aCursor = MappedSyncResumeCursorStore.forDir(a.cursorDir).tryGetUnsettled(a.mapping.id)
            val bCursor = MappedSyncResumeCursorStore.forDir(a.cursorDir).tryGetUnsettled(b.mapping.id)
            assertThat(bCursor).isNotNull()
            assertThat(aCursor == null || aCursor.complete.not()).isTrue()

            a.remote.cancelWhenListingFolderId = null
            a.engine().reconcileAll(listOf(a.mapping, b.mapping))

            assertThat(a.remote.countParent(b.mapping.cloudFolderId) - bRootAfterCancel).isAtMost(2)
            assertThat(MappedSyncResumeCursorStore.forDir(a.cursorDir).tryGetUnsettled(b.mapping.id)).isNull()
            assertThat(a.meta.getLastSyncUtc(a.mapping.id)).isNotNull()
            assertThat(a.meta.getLastSyncUtc(b.mapping.id)).isNotNull()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            a.cleanup()
        }
    }

    @Test
    fun reconcile_missingLocalPath_softFailsAndContinues() = runTest {
        val fx = Fixture("missing")
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            val vanishing = object : ru.protolink.communicator.sync.ports.LocalFileSystem by fx.fs {
                override fun snapshot(
                    rootPath: String,
                    computeContentHashes: Boolean,
                    skipRelativePath: ((String) -> Boolean)?
                ) = throw java.io.FileNotFoundException(rootPath)
            }
            SyncEngine(
                fx.meta,
                vanishing,
                fx.remote,
                resumeStore = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
            ).reconcileAll(listOf(fx.mapping))
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            fx.cleanup()
        }
    }

    @Test
    fun reconcile_resume_liveStatusNamesStoredSubfolder() = runTest {
        val fx = Fixture("sps1-resume")
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            fx.remote.cancelWhenListingFolderId = fx.filmsId
            runCatching { fx.engine().reconcileAll(listOf(fx.mapping)) }

            fx.remote.cancelWhenListingFolderId = null
            val live = mutableListOf<MappedSyncLiveStatus>()
            SyncEngine(
                fx.meta,
                fx.fs,
                fx.remote,
                onLiveStatus = { live.add(it) },
                resumeStore = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
            ).reconcileAll(listOf(fx.mapping))
            assertThat(live.any { it.relativePath.contains("films", ignoreCase = true) }).isTrue()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            fx.cleanup()
        }
    }

    @Test
    fun source_reconcileResumesCursor_andKeepsDeferredFullCoalesce() {
        val engine = File(
            "src/main/java/ru/protolink/communicator/sync/engine/SyncEngine.kt"
        ).takeIf { it.isFile }
            ?: File(
                "sync/src/main/java/ru/protolink/communicator/sync/engine/SyncEngine.kt"
            )
        val text = engine.readText()
        assertThat(text).contains("beginRootCursor")
        assertThat(text).contains("resumeSkipsCloudWalk")
        assertThat(text).contains("walkRemote(mapping, \"\"")
        assertThat(text).contains("flushResumeCursor")

        val vm = File(
            "../app/src/main/java/ru/protolink/communicator/ui/MainViewModel.kt"
        ).takeIf { it.isFile }
            ?: File("app/src/main/java/ru/protolink/communicator/ui/MainViewModel.kt")
        val vmText = vm.readText()
        assertThat(vmText).contains("deferredFull")
        assertThat(vmText).contains("mapped-sync-resume-cursor.json")
        assertThat(vmText).contains("requestFullSync")
    }

    private class Fixture(
        tag: String,
        mappingId: String = "m1",
        cloudRoot: String = "cloud-root",
        sharedRemote: CountingRemote? = null,
        sharedMeta: InMemoryMetadataStore? = null,
        sharedFs: InMemoryFileSystem? = null,
        sharedCursorDir: File? = null
    ) {
        val localRoot = "/local/$tag"
        val cursorDir = sharedCursorDir
            ?: File(System.getProperty("java.io.tmpdir"), "pl-src1-cur-$tag-" + System.nanoTime()).also { it.mkdirs() }
        val mapping = SyncMapping(mappingId, cloudRoot, localRoot, tag)
        val filmsId = "films-$tag"
        val remoteFileId = "idx-$tag"
        val localFileId = "keep-$tag"
        val meta = sharedMeta ?: InMemoryMetadataStore()
        val fs = sharedFs ?: InMemoryFileSystem()
        val inner = InMemoryRemoteCloud()
        val remote = sharedRemote ?: CountingRemote(inner)

        init {
            val cloud = remote.innerCloud
            cloud.seedFolder(cloudRoot, "user", tag)
            cloud.seedFile(localFileId, cloudRoot, "local.txt", "local-$tag".toByteArray())
            cloud.seedFolder(filmsId, cloudRoot, "films")
            cloud.seedFile(remoteFileId, filmsId, "index.html", "cloud-$tag".toByteArray())
            fs.writeFile(localRoot, "local.txt", "local-$tag".toByteArray())
            meta.upsert(
                SyncItemMeta(
                    mappingId = mapping.id,
                    remoteId = localFileId,
                    parentRemoteId = cloudRoot,
                    relativePath = "local.txt",
                    isFolder = false,
                    sizeBytes = ("local-$tag").length.toLong(),
                    contentHash = ContentHashUtil.sha256Hex("local-$tag".toByteArray()),
                    remoteUpdateTime = Instant.parse("2026-12-31T05:00:00Z")
                )
            )
        }

        fun engine(): SyncEngine = SyncEngine(
            meta,
            fs,
            remote,
            resumeStore = MappedSyncResumeCursorStore.forDir(cursorDir)
        )

        fun cleanup() {
            cursorDir.deleteRecursively()
        }
    }

    private class CountingRemote(
        val innerCloud: InMemoryRemoteCloud
    ) : RemoteCloud by innerCloud {
        private val counts = ConcurrentHashMap<String, AtomicInteger>()
        var cancelWhenListingFolderId: String? = null

        fun countParent(parentId: String): Int = counts[parentId]?.get() ?: 0

        override suspend fun listChildrenPaged(parentId: String, includeValues: Boolean): List<RemoteEntry> {
            counts.computeIfAbsent(parentId) { AtomicInteger(0) }.incrementAndGet()
            if (cancelWhenListingFolderId == parentId) {
                throw CancellationException("SRC1 cancel listing $parentId")
            }
            return innerCloud.listChildrenPaged(parentId, includeValues)
        }
    }
}
