package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import ru.protolink.communicator.sync.fakes.InMemoryFileSystem
import ru.protolink.communicator.sync.fakes.InMemoryMetadataStore
import ru.protolink.communicator.sync.fakes.InMemoryRemoteCloud
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import java.io.File
import java.time.Instant

/** SPS1 AT-SPS1-1…5 Android: nested mapped Sync status names the current relative subfolder. */
class MappedSyncStatusSps1Test {
    @Test
    fun formatStatus_nestedLocal_namesRelativePath() {
        val live = MappedSyncLiveStatus(
            "Protolink.ru",
            MappedSyncPipelineStep.LocalStore,
            null,
            MappedSyncByteDirection.None,
            "Agents/roles"
        )
        val text = MappedSyncStatusFormat.formatStatus(live)
        assertThat(text).isEqualTo("Syncing Protolink.ru · Agents/roles · local")
        assertThat(text.startsWith("Syncing")).isTrue()
    }

    @Test
    fun formatStatus_nestedFileBytes_namesParentAndFile() {
        val live = MappedSyncLiveStatus(
            "User_Test_1",
            MappedSyncPipelineStep.FileBytes,
            "index.html",
            MappedSyncByteDirection.Download,
            "films"
        )
        assertThat(MappedSyncStatusFormat.formatStatus(live))
            .isEqualTo("Syncing User_Test_1 · films · file bytes · download · index.html")
    }

    @Test
    fun formatStatus_rootLevel_keepsStepAndFileChrome() {
        val rootStep = MappedSyncLiveStatus(
            "User_Test_1",
            MappedSyncPipelineStep.CloudMeta,
            null,
            MappedSyncByteDirection.None
        )
        assertThat(MappedSyncStatusFormat.formatStatus(rootStep))
            .isEqualTo("Syncing User_Test_1 · cloud meta")

        val rootFile = MappedSyncLiveStatus(
            "Notes",
            MappedSyncPipelineStep.FileBytes,
            "photo.jpg",
            MappedSyncByteDirection.Download
        )
        assertThat(MappedSyncStatusFormat.formatStatus(rootFile))
            .isEqualTo("Syncing Notes · file bytes · download · photo.jpg")
    }

    @Test
    fun liveStatusStore_writesSidecar_doesNotTouchMetaJson() {
        val dir = File(System.getProperty("java.io.tmpdir"), "pl-sps1-store-" + System.nanoTime())
        dir.mkdirs()
        val meta = File(dir, "cloud-sync-metadata.json")
        meta.writeText("{\"keep\":true}")
        val metaWrite = meta.lastModified()
        try {
            val store = MappedSyncLiveStatusStore(dir)
            store.write(
                MappedSyncLiveStatus(
                    "User_Test_1",
                    MappedSyncPipelineStep.LocalStore,
                    null,
                    MappedSyncByteDirection.None,
                    "films"
                )
            )
            assertThat(File(dir, MappedSyncLiveStatusStore.FILE_NAME).isFile).isTrue()
            assertThat(store.readStatusText()).isEqualTo("Syncing User_Test_1 · films · local")
            assertThat(meta.readText()).isEqualTo("{\"keep\":true}")
            assertThat(meta.lastModified()).isEqualTo(metaWrite)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun reconcile_nestedWalk_emitsRelativeFolderAndMoves() = runTest {
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val root = "/local/ut1"
        val mapping = SyncMapping("m1", "cloud-root", root, "User_Test_1")
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("keep", "cloud-root", "local.txt", "local".toByteArray())
        remote.seedFolder("films", "cloud-root", "films")
        remote.seedFile("idx", "films", "index.html", "movie".toByteArray())
        fs.writeFile(root, "local.txt", "local".toByteArray())
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "keep",
                parentRemoteId = "cloud-root",
                relativePath = "local.txt",
                isFolder = false,
                sizeBytes = 5,
                contentHash = ContentHashUtil.sha256Hex("local".toByteArray()),
                remoteUpdateTime = Instant.parse("2026-12-31T05:00:00Z")
            )
        )
        val live = mutableListOf<MappedSyncLiveStatus>()
        try {
            SyncEngine(store, fs, remote, onLiveStatus = { live.add(it) })
                .reconcileAll(listOf(mapping))
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }

        assertThat(
            live.any {
                it.folderName == "User_Test_1" &&
                    it.step == MappedSyncPipelineStep.CloudMeta &&
                    it.relativePath.equals("films", ignoreCase = true)
            }
        ).isTrue()
        val nestedLines = live
            .map { MappedSyncStatusFormat.formatStatus(it) }
            .filter { it.contains(" · films · ") }
            .distinct()
        assertThat(nestedLines).isNotEmpty()
        assertThat(nestedLines.any { it.startsWith("Syncing User_Test_1 · films ·") }).isTrue()
        val download = live.lastOrNull {
            it.direction == MappedSyncByteDirection.Download &&
                it.fileName.equals("index.html", ignoreCase = true)
        }
        assertThat(download).isNotNull()
        assertThat(download!!.relativePath).isEqualTo("films")
        assertThat(MappedSyncStatusFormat.formatStatus(download))
            .isEqualTo("Syncing User_Test_1 · films · file bytes · download · index.html")
        val distinctNested = live.map { it.relativePath.lowercase() }.filter { it.isNotEmpty() }.distinct()
        assertThat(distinctNested.size).isAtLeast(1)
    }

    @Test
    fun reconcile_missingLocalPath_softFailsAndContinues() = runTest {
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val keepRoot = "/local/keep"
        val keep = SyncMapping("keep", "cloud-keep", keepRoot, "User_Test_1")
        val gone = SyncMapping("gone", "cloud-gone", "/local/gone-missing", "GoneMap")
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-keep", "user", "User_Test_1")
        remote.seedFile("keepf", "cloud-keep", "keep.txt", "ok".toByteArray())
        remote.seedFolder("cloud-gone", "user", "GoneMap")
        inner.writeFile(keepRoot, "keep.txt", "ok".toByteArray())
        val fs = object : ru.protolink.communicator.sync.ports.LocalFileSystem by inner {
            override fun snapshot(
                rootPath: String,
                computeContentHashes: Boolean,
                skipRelativePath: ((String) -> Boolean)?
            ) = if (rootPath.contains("gone-missing")) {
                throw java.io.FileNotFoundException(rootPath)
            } else {
                inner.snapshot(rootPath, computeContentHashes, skipRelativePath)
            }
        }
        try {
            SyncEngine(store, fs, remote).reconcileAll(listOf(gone, keep))
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
        assertThat(inner.exists(keepRoot, "keep.txt")).isTrue()
    }
}
