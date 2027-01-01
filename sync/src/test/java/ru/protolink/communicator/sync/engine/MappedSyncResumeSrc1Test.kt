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
    fun pushLocalChanges_twoRoots_liveStatusFolderMatchesOwningMapping() = runTest {
        val a = Fixture("atmap-a", mappingId = "ma", cloudRoot = "cloud-a")
        val b = Fixture(
            "notes-b",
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
            a.remote.innerCloud.seedFolder("nesta", a.mapping.cloudFolderId, "atmap-only")
            a.remote.innerCloud.seedFile("fa", "nesta", "a-leaf.txt", "aaa".toByteArray())
            b.remote.innerCloud.seedFolder("nestb", b.mapping.cloudFolderId, "notes-only")
            b.remote.innerCloud.seedFile("fb", "nestb", "b-leaf.txt", "bbb".toByteArray())
            a.engine().reconcileAll(listOf(a.mapping, b.mapping))

            val live = mutableListOf<MappedSyncLiveStatus>()
            SyncEngine(
                a.meta,
                a.fs,
                a.remote,
                onLiveStatus = { live.add(it) },
                resumeStore = MappedSyncResumeCursorStore.forDir(a.cursorDir)
            ).pushLocalChanges(listOf(a.mapping, b.mapping))

            val notesWalk = live.filter { it.relativePath.contains("notes-only") }
            assertThat(notesWalk).isNotEmpty()
            assertThat(notesWalk.all { it.folderName == "notes-b" }).isTrue()
            val atmapWalk = live.filter { it.relativePath.contains("atmap-only") }
            assertThat(atmapWalk.all { it.folderName == "atmap-a" }).isTrue()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            a.cleanup()
        }
    }

    @Test
    fun reconcile_fileBytesResume_advancesCursorAndDoesNotRebindLocal() = runTest {
        val fx = Fixture("filebytes-resume")
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            fx.remote.innerCloud.seedFolder("nest", fx.mapping.cloudFolderId, "notes-only")
            fx.remote.innerCloud.seedFile("n1", "nest", "first.txt", "one".toByteArray())
            fx.remote.innerCloud.seedFile("n2", "nest", "second.txt", "two".toByteArray())
            fx.engine().reconcileAll(listOf(fx.mapping))
            assertThat(MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)).isNull()

            MappedSyncResumeCursorStore.forDir(fx.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = fx.mapping.id,
                    step = MappedSyncPipelineStep.FileBytes,
                    relativePath = "",
                    item = "notes-only/first.txt",
                    settledFolders = mutableListOf(""),
                    settledItems = mutableListOf("notes-only/first.txt"),
                    complete = false
                )
            )
            fx.meta.setLastSyncUtc(fx.mapping.id, Instant.parse("2026-12-31T15:49:14Z"))

            val live = mutableListOf<MappedSyncLiveStatus>()
            SyncEngine(
                fx.meta,
                fx.fs,
                fx.remote,
                onLiveStatus = { live.add(it) },
                resumeStore = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
            ).reconcileAll(listOf(fx.mapping))

            assertThat(live.none { it.step == MappedSyncPipelineStep.LocalStore }).isTrue()
            val notesLive = live.filter { it.relativePath.contains("notes-only") || it.fileName == "second.txt" }
            assertThat(notesLive.all { it.folderName == fx.mapping.cloudFolderName }).isTrue()

            val after = MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)
            if (after != null) {
                val advanced = after.item != "notes-only/first.txt" ||
                    after.settledItems.any { it != "notes-only/first.txt" } ||
                    after.step != MappedSyncPipelineStep.FileBytes
                assertThat(advanced).isTrue()
                assertThat(fx.meta.getLastSyncUtc(fx.mapping.id)).isEqualTo(Instant.parse("2026-12-31T15:49:14Z"))
            }
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            fx.cleanup()
        }
    }

    @Test
    fun reconcile_fileBytesUpload_advancesCursorWhileLiveUploadMoves() = runTest {
        val fx = Fixture("filebytes-upload")
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            fx.remote.innerCloud.seedFolder("nest", fx.mapping.cloudFolderId, "notes-only")
            fx.remote.innerCloud.seedFile("n1", "nest", "first.txt", "one".toByteArray())
            fx.engine().reconcileAll(listOf(fx.mapping))
            assertThat(MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)).isNull()

            val leftover = "notes-only/first.txt"
            MappedSyncResumeCursorStore.forDir(fx.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = fx.mapping.id,
                    step = MappedSyncPipelineStep.FileBytes,
                    relativePath = "",
                    item = leftover,
                    settledFolders = mutableListOf(""),
                    settledItems = mutableListOf(leftover),
                    complete = false
                )
            )
            fx.fs.createDirectory(fx.localRoot, "at_src1_parent_test")
            fx.fs.writeFile(fx.localRoot, "at_src1_parent_test/src1-a-test.txt", "aaa".toByteArray())
            fx.fs.writeFile(fx.localRoot, "at_src1_parent_test/src1-b-test.txt", "bbb".toByteArray())
            fx.meta.setLastSyncUtc(fx.mapping.id, Instant.parse("2026-12-31T15:49:14Z"))

            val itemsDuringUpload = mutableListOf<String>()
            val relsDuringUpload = mutableListOf<String>()
            SyncEngine(
                fx.meta,
                fx.fs,
                fx.remote,
                onLiveStatus = { live ->
                    if (live.fileName?.contains("src1") == true) {
                        val cursor = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
                            .tryGetUnsettled(fx.mapping.id)
                        if (cursor != null) {
                            itemsDuringUpload.add(cursor.item)
                            relsDuringUpload.add(cursor.relativePath)
                        }
                    }
                },
                resumeStore = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
            ).reconcileAll(listOf(fx.mapping))

            assertThat(itemsDuringUpload).isNotEmpty()
            assertThat(itemsDuringUpload.any { it.contains("at_src1_parent_test") }).isTrue()
            assertThat(relsDuringUpload.any { it.contains("at_src1_parent_test") }).isTrue()
            assertThat(itemsDuringUpload.none { it == leftover }).isTrue()
            assertThat(fx.meta.getLastSyncUtc(fx.mapping.id)).isNotNull()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            fx.cleanup()
        }
    }

    @Test
    fun reconcile_fileBytesLiveStatus_persistsRelativePathAndDropsGoneLeftover() = runTest {
        val fx = Fixture("filebytes-relpath")
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            fx.engine().reconcileAll(listOf(fx.mapping))
            assertThat(MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)).isNull()

            val leftoverGone = "at_src1_parent_test/at_src1_child_a_test/at_src1_grand_test"
            val leftoverItem = "films/index.html"
            MappedSyncResumeCursorStore.forDir(fx.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = fx.mapping.id,
                    step = MappedSyncPipelineStep.FileBytes,
                    relativePath = leftoverGone,
                    item = leftoverItem,
                    settledFolders = mutableListOf(""),
                    settledItems = mutableListOf(leftoverItem),
                    complete = false
                )
            )
            fx.fs.createDirectory(fx.localRoot, "at_src1_1283_parent_test")
            fx.fs.createDirectory(fx.localRoot, "at_src1_1283_parent_test/at_src1_child_c_test")
            fx.fs.writeFile(
                fx.localRoot,
                "at_src1_1283_parent_test/at_src1_child_c_test/src1-c-01-test.txt",
                "ccc".toByteArray()
            )
            fx.meta.setLastSyncUtc(fx.mapping.id, Instant.parse("2026-12-31T15:49:14Z"))

            val liveRels = mutableListOf<String>()
            val cursorRelsDuringLive = mutableListOf<String>()
            val cursorItemsDuringFile = mutableListOf<String>()
            var sawGoneOnCursor = false

            SyncEngine(
                fx.meta,
                fx.fs,
                fx.remote,
                onLiveStatus = { live ->
                    if (live.folderName == fx.mapping.cloudFolderName &&
                        live.step == MappedSyncPipelineStep.FileBytes &&
                        live.relativePath.contains("at_src1_1283")
                    ) {
                        liveRels.add(live.relativePath)
                        val cursor = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
                            .tryGetUnsettled(fx.mapping.id)
                        if (cursor != null) {
                            cursorRelsDuringLive.add(cursor.relativePath)
                            if (live.fileName?.contains("src1") == true) {
                                cursorItemsDuringFile.add(cursor.item)
                            }
                            if (cursor.relativePath.contains("at_src1_parent_test")) {
                                sawGoneOnCursor = true
                            }
                        }
                    }
                },
                resumeStore = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
            ).reconcileAll(listOf(fx.mapping))

            assertThat(liveRels).isNotEmpty()
            assertThat(sawGoneOnCursor).isFalse()
            assertThat(cursorRelsDuringLive).isNotEmpty()
            assertThat(cursorRelsDuringLive.any { it.contains("at_src1_1283") }).isTrue()
            assertThat(cursorRelsDuringLive.none { it.contains("at_src1_parent_test") }).isTrue()
            assertThat(cursorItemsDuringFile).isNotEmpty()
            assertThat(cursorItemsDuringFile.any { it.contains("at_src1_1283") }).isTrue()
            assertThat(cursorItemsDuringFile.none { it == leftoverItem }).isTrue()
            val after = MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)
            if (after != null) {
                assertThat(after.relativePath.contains("at_src1_parent_test")).isFalse()
                assertThat(fx.meta.getLastSyncUtc(fx.mapping.id)).isEqualTo(Instant.parse("2026-12-31T15:49:14Z"))
            }
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            fx.cleanup()
        }
    }

    @Test
    fun reconcile_fileBytesLiveStatus_persistsItemUnderLiveRelativePathAndDropsOffNestLeftover() = runTest {
        val fx = Fixture("filebytes-item")
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            fx.engine().reconcileAll(listOf(fx.mapping))
            assertThat(MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)).isNull()

            val leftoverItem = "at-msc3-agents-test-leftover/agents/docs/msc3-docs-test.txt"
            fx.fs.createDirectory(fx.localRoot, "at-msc3-agents-test-leftover")
            fx.fs.createDirectory(fx.localRoot, "at-msc3-agents-test-leftover/agents")
            fx.fs.createDirectory(fx.localRoot, "at-msc3-agents-test-leftover/agents/docs")
            fx.fs.writeFile(fx.localRoot, leftoverItem, "msc3".toByteArray())
            MappedSyncResumeCursorStore.forDir(fx.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = fx.mapping.id,
                    step = MappedSyncPipelineStep.FileBytes,
                    relativePath = "at-msc3-agents-test-leftover/agents/docs",
                    item = leftoverItem,
                    settledFolders = mutableListOf(""),
                    settledItems = mutableListOf(leftoverItem),
                    complete = false
                )
            )
            fx.fs.createDirectory(fx.localRoot, "at_src1_1286_parent_test")
            fx.fs.createDirectory(fx.localRoot, "at_src1_1286_parent_test/at_src1_child_c_test")
            fx.fs.writeFile(
                fx.localRoot,
                "at_src1_1286_parent_test/at_src1_child_c_test/src1-c-01-test.txt",
                "ccc".toByteArray()
            )
            fx.meta.setLastSyncUtc(fx.mapping.id, Instant.parse("2026-12-31T15:49:14Z"))

            val cursorFile = File(fx.cursorDir, MappedSyncResumeCursorStore.FILE_NAME)
            val lastWriteBefore = cursorFile.lastModified()
            val liveRels = mutableListOf<String>()
            val cursorItemsDuringLive = mutableListOf<String>()
            val cursorRelsDuringLive = mutableListOf<String>()
            var sawOffNestItem = false
            var sawLastWriteAdvance = false

            SyncEngine(
                fx.meta,
                fx.fs,
                fx.remote,
                onLiveStatus = { live ->
                    if (live.folderName == fx.mapping.cloudFolderName &&
                        live.step == MappedSyncPipelineStep.FileBytes &&
                        live.relativePath.contains("at_src1_1286")
                    ) {
                        liveRels.add(live.relativePath)
                        val cursor = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
                            .tryGetUnsettled(fx.mapping.id)
                        if (cursor != null) {
                            cursorItemsDuringLive.add(cursor.item)
                            cursorRelsDuringLive.add(cursor.relativePath)
                            val itemUnderLive = cursor.item.isEmpty() ||
                                cursor.relativePath.isEmpty() ||
                                cursor.item == cursor.relativePath ||
                                cursor.item.startsWith(cursor.relativePath + "/")
                            if (!itemUnderLive || cursor.item == leftoverItem) {
                                sawOffNestItem = true
                            }
                            if (cursorFile.lastModified() > lastWriteBefore) {
                                sawLastWriteAdvance = true
                            }
                        }
                    }
                },
                resumeStore = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
            ).reconcileAll(listOf(fx.mapping))

            assertThat(liveRels).isNotEmpty()
            assertThat(sawOffNestItem).isFalse()
            assertThat(cursorRelsDuringLive.any { it.contains("at_src1_1286") }).isTrue()
            assertThat(cursorItemsDuringLive.none { it == leftoverItem }).isTrue()
            assertThat(sawLastWriteAdvance).isTrue()
            val after = MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)
            if (after != null) {
                assertThat(after.item == leftoverItem).isFalse()
                assertThat(fx.meta.getLastSyncUtc(fx.mapping.id)).isEqualTo(Instant.parse("2026-12-31T15:49:14Z"))
            }
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            fx.cleanup()
        }
    }

    @Test
    fun reconcile_resume_unfinishedRootFinishesBeforeSiblingLocal() = runTest {
        val sibling = Fixture("atmap-first", mappingId = "ma", cloudRoot = "cloud-a")
        val notes = Fixture(
            "notes-second",
            mappingId = "mb",
            cloudRoot = "cloud-b",
            sharedRemote = sibling.remote,
            sharedMeta = sibling.meta,
            sharedFs = sibling.fs,
            sharedCursorDir = sibling.cursorDir
        )
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            sibling.engine().reconcileAll(listOf(sibling.mapping, notes.mapping))
            assertThat(sibling.meta.getLastSyncUtc(notes.mapping.id)).isNotNull()

            MappedSyncResumeCursorStore.forDir(sibling.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = notes.mapping.id,
                    step = MappedSyncPipelineStep.FileBytes,
                    relativePath = "",
                    item = "films/index.html",
                    settledFolders = mutableListOf(""),
                    settledItems = mutableListOf("films/index.html"),
                    complete = false
                )
            )
            notes.fs.writeFile(notes.localRoot, "resume-notes-test.txt", "notes".toByteArray())
            sibling.meta.setLastSyncUtc(notes.mapping.id, Instant.parse("2026-12-31T15:49:14Z"))

            var siblingLocalWhileNotesUnsettled = false
            SyncEngine(
                sibling.meta,
                sibling.fs,
                sibling.remote,
                onLiveStatus = { live ->
                    val notesUnsettled = MappedSyncResumeCursorStore.forDir(sibling.cursorDir)
                        .tryGetUnsettled(notes.mapping.id) != null
                    if (notesUnsettled &&
                        live.folderName == sibling.mapping.cloudFolderName &&
                        live.step == MappedSyncPipelineStep.LocalStore
                    ) {
                        siblingLocalWhileNotesUnsettled = true
                    }
                },
                resumeStore = MappedSyncResumeCursorStore.forDir(sibling.cursorDir)
            ).reconcileAll(listOf(sibling.mapping, notes.mapping))

            assertThat(siblingLocalWhileNotesUnsettled).isFalse()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            sibling.cleanup()
        }
    }

    @Test
    fun reconcile_resume_unfinishedNotesFinishesBeforeSiblingCloudMetaOrLocal() = runTest {
        val sibling = Fixture("atmap-live", mappingId = "ma", cloudRoot = "cloud-a")
        val notes = Fixture(
            "notes-live",
            mappingId = "mb",
            cloudRoot = "cloud-b",
            sharedRemote = sibling.remote,
            sharedMeta = sibling.meta,
            sharedFs = sibling.fs,
            sharedCursorDir = sibling.cursorDir
        )
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            sibling.engine().reconcileAll(listOf(sibling.mapping, notes.mapping))
            assertThat(sibling.meta.getLastSyncUtc(notes.mapping.id)).isNotNull()

            MappedSyncResumeCursorStore.forDir(sibling.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = notes.mapping.id,
                    step = MappedSyncPipelineStep.FileBytes,
                    relativePath = "",
                    item = "films/index.html",
                    settledFolders = mutableListOf(""),
                    settledItems = mutableListOf("films/index.html"),
                    complete = false
                )
            )
            MappedSyncResumeCursorStore.forDir(sibling.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = sibling.mapping.id,
                    step = MappedSyncPipelineStep.CloudMeta,
                    relativePath = "",
                    item = "",
                    complete = false
                )
            )
            notes.fs.writeFile(notes.localRoot, "resume-notes-live-test.txt", "notes".toByteArray())
            sibling.meta.setLastSyncUtc(notes.mapping.id, Instant.parse("2026-12-31T15:49:14Z"))

            var notesFileBytesResumeFinished = false
            var siblingBeforeNotesFileBytesFinished = false
            val liveEngine = SyncEngine(
                sibling.meta,
                sibling.fs,
                sibling.remote,
                onLiveStatus = { live ->
                    val notesCursor = MappedSyncResumeCursorStore.forDir(sibling.cursorDir)
                        .tryGetUnsettled(notes.mapping.id)
                    if (notesCursor == null) {
                        notesFileBytesResumeFinished = true
                    }
                    if (!notesFileBytesResumeFinished &&
                        live.folderName == sibling.mapping.cloudFolderName &&
                        (live.step == MappedSyncPipelineStep.LocalStore ||
                            live.step == MappedSyncPipelineStep.CloudMeta)
                    ) {
                        siblingBeforeNotesFileBytesFinished = true
                    }
                },
                resumeStore = MappedSyncResumeCursorStore.forDir(sibling.cursorDir)
            )
            liveEngine.pushLocalChanges(listOf(sibling.mapping, notes.mapping))
            liveEngine.reconcileAll(listOf(sibling.mapping, notes.mapping))

            assertThat(siblingBeforeNotesFileBytesFinished).isFalse()
            val notesAfter = MappedSyncResumeCursorStore.forDir(sibling.cursorDir)
                .tryGetUnsettled(notes.mapping.id)
            if (notesAfter != null) {
                assertThat(notesAfter.step).isEqualTo(MappedSyncPipelineStep.FileBytes)
                assertThat(sibling.meta.getLastSyncUtc(notes.mapping.id))
                    .isEqualTo(Instant.parse("2026-12-31T15:49:14Z"))
            }
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            sibling.cleanup()
        }
    }

    @Test
    fun autopush_needFullSibling_doesNotWalkBeforeUnfinishedNotesFileBytes() = runTest {
        val sibling = Fixture("atmap-needfull", mappingId = "ma", cloudRoot = "cloud-a")
        val notes = Fixture(
            "notes-needfull",
            mappingId = "mb",
            cloudRoot = "cloud-b",
            sharedRemote = sibling.remote,
            sharedMeta = sibling.meta,
            sharedFs = sibling.fs,
            sharedCursorDir = sibling.cursorDir
        )
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            sibling.engine().reconcileAll(listOf(sibling.mapping, notes.mapping))
            assertThat(sibling.meta.getLastSyncUtc(notes.mapping.id)).isNotNull()

            MappedSyncResumeCursorStore.forDir(sibling.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = notes.mapping.id,
                    step = MappedSyncPipelineStep.FileBytes,
                    relativePath = "films",
                    item = "films/index.html",
                    settledFolders = mutableListOf(""),
                    settledItems = mutableListOf("films/index.html"),
                    complete = false
                )
            )
            MappedSyncResumeCursorStore.forDir(sibling.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = sibling.mapping.id,
                    step = MappedSyncPipelineStep.FileBytes,
                    relativePath = "films",
                    item = "films/index.html",
                    complete = true
                )
            )
            sibling.meta.getAll(sibling.mapping.id)
                .filter { !it.isFolder }
                .forEach { sibling.meta.delete(sibling.mapping.id, it.relativePath) }
            sibling.meta.upsert(
                SyncItemMeta(
                    mappingId = sibling.mapping.id,
                    remoteId = sibling.filmsId,
                    parentRemoteId = sibling.mapping.cloudFolderId,
                    relativePath = "films",
                    isFolder = true,
                    sizeBytes = 0,
                    remoteUpdateTime = Instant.parse("2026-12-31T05:00:00Z")
                )
            )
            notes.fs.writeFile(notes.localRoot, "resume-notes-needfull-test.txt", "notes".toByteArray())
            sibling.meta.setLastSyncUtc(notes.mapping.id, Instant.parse("2026-12-31T15:49:14Z"))

            var notesFileBytesResumeFinished = false
            var siblingBeforeNotesFileBytesFinished = false
            val liveEngine = SyncEngine(
                sibling.meta,
                sibling.fs,
                sibling.remote,
                onLiveStatus = { live ->
                    val notesCursor = MappedSyncResumeCursorStore.forDir(sibling.cursorDir)
                        .tryGetUnsettled(notes.mapping.id)
                    if (notesCursor == null) {
                        notesFileBytesResumeFinished = true
                    }
                    if (!notesFileBytesResumeFinished &&
                        live.folderName == sibling.mapping.cloudFolderName &&
                        (live.step == MappedSyncPipelineStep.LocalStore ||
                            live.step == MappedSyncPipelineStep.CloudMeta)
                    ) {
                        siblingBeforeNotesFileBytesFinished = true
                    }
                },
                resumeStore = MappedSyncResumeCursorStore.forDir(sibling.cursorDir)
            )
            liveEngine.pushLocalChanges(listOf(sibling.mapping, notes.mapping))
            liveEngine.reconcileAll(listOf(sibling.mapping, notes.mapping))

            assertThat(siblingBeforeNotesFileBytesFinished).isFalse()
            val notesAfter = MappedSyncResumeCursorStore.forDir(sibling.cursorDir)
                .tryGetUnsettled(notes.mapping.id)
            if (notesAfter != null) {
                assertThat(notesAfter.step).isEqualTo(MappedSyncPipelineStep.FileBytes)
                assertThat(sibling.meta.getLastSyncUtc(notes.mapping.id))
                    .isEqualTo(Instant.parse("2026-12-31T15:49:14Z"))
            }
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
            sibling.cleanup()
        }
    }

    @Test
    fun reconcile_fileBytesResume_keepsNestedRelativePathAndCursorFollows() = runTest {
        val fx = Fixture("filebytes-nested-follow")
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        try {
            fx.remote.innerCloud.seedFolder("nest", fx.mapping.cloudFolderId, "notes-only")
            fx.remote.innerCloud.seedFile("n1", "nest", "first.txt", "one".toByteArray())
            fx.engine().reconcileAll(listOf(fx.mapping))
            assertThat(MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)).isNull()

            val storedRel = "notes-only"
            val storedItem = "notes-only/first.txt"
            MappedSyncResumeCursorStore.forDir(fx.cursorDir).save(
                MappedSyncResumeCursor(
                    mappingId = fx.mapping.id,
                    step = MappedSyncPipelineStep.FileBytes,
                    relativePath = storedRel,
                    item = storedItem,
                    settledFolders = mutableListOf(""),
                    settledItems = mutableListOf(storedItem),
                    complete = false
                )
            )
            fx.fs.createDirectory(fx.localRoot, "at_src1_1290_parent_test")
            fx.fs.writeFile(
                fx.localRoot,
                "at_src1_1290_parent_test/src1-nested-follow-test.txt",
                "nnn".toByteArray()
            )
            fx.meta.setLastSyncUtc(fx.mapping.id, Instant.parse("2026-12-31T15:49:14Z"))

            val cursorFile = File(fx.cursorDir, MappedSyncResumeCursorStore.FILE_NAME)
            val lastWriteBefore = cursorFile.lastModified()
            val live = mutableListOf<MappedSyncLiveStatus>()
            var sawNestedFileBytes = false
            var sawEmptyFileBytesAfterNested = false
            var cursorFollowedNested = false

            SyncEngine(
                fx.meta,
                fx.fs,
                fx.remote,
                onLiveStatus = { status ->
                    live.add(status)
                    if (status.folderName != fx.mapping.cloudFolderName) return@SyncEngine
                    if (status.step != MappedSyncPipelineStep.FileBytes) return@SyncEngine
                    val rel = status.relativePath
                    if (rel.contains(storedRel) || rel.contains("at_src1_1290")) {
                        sawNestedFileBytes = true
                        val cursor = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
                            .tryGetUnsettled(fx.mapping.id)
                        val itemUnderLive = cursor != null &&
                            (cursor.item.isEmpty() ||
                                cursor.relativePath.isEmpty() ||
                                cursor.item == cursor.relativePath ||
                                cursor.item.startsWith(cursor.relativePath + "/"))
                        if (cursor != null &&
                            cursorFile.lastModified() >= lastWriteBefore &&
                            cursor.relativePath.isNotEmpty() &&
                            itemUnderLive
                        ) {
                            cursorFollowedNested = true
                        }
                    } else if (sawNestedFileBytes &&
                        rel.isEmpty() &&
                        status.fileName.isNullOrBlank()
                    ) {
                        val cursor = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
                            .tryGetUnsettled(fx.mapping.id)
                        if (cursor != null && cursor.relativePath.isNotEmpty()) {
                            sawEmptyFileBytesAfterNested = true
                        }
                    }
                },
                resumeStore = MappedSyncResumeCursorStore.forDir(fx.cursorDir)
            ).reconcileAll(listOf(fx.mapping))

            assertThat(live.any { it.step == MappedSyncPipelineStep.LocalStore }).isFalse()
            assertThat(sawNestedFileBytes).isTrue()
            assertThat(sawEmptyFileBytesAfterNested).isFalse()
            assertThat(cursorFollowedNested).isTrue()
            val after = MappedSyncResumeCursorStore.forDir(fx.cursorDir).tryGetUnsettled(fx.mapping.id)
            if (after != null) {
                assertThat(after.relativePath).isNotEmpty()
                assertThat(fx.meta.getLastSyncUtc(fx.mapping.id)).isEqualTo(Instant.parse("2026-12-31T15:49:14Z"))
            }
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
        assertThat(text).contains("shouldDeferSiblingWhileFileBytesUnfinished")
        assertThat(text).contains("isFileBytesUnsettled")
        assertThat(text).contains("fileBytesResumeRelativePath")
        assertThat(text).contains("syncPassMappings")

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
