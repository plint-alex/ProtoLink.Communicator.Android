package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import ru.protolink.communicator.sync.fakes.InMemoryFileSystem
import ru.protolink.communicator.sync.fakes.InMemoryMetadataStore
import ru.protolink.communicator.sync.fakes.InMemoryRemoteCloud
import ru.protolink.communicator.sync.model.CloudItemSyncStatus
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.RemoteCloud
import java.io.File

class SyncPipelineLocalDbPhasesSyn1Test {
    private val root = "/local/ut1"
    private val mapping = SyncMapping("m1", "cloud-root", root, "User_Test_1")
    private val kidBody = "syn1-kid-body".toByteArray()

    @Test
    fun snapshot_writesLastWrite() {
        val fs = InMemoryFileSystem()
        fs.writeFile(root, "note.txt", "syn1".toByteArray())
        val row = fs.snapshot(root, computeContentHashes = false).single { it.relativePath == "note.txt" }
        assertThat(row.lastWrite).isNotNull()
    }

    @Test
    fun reconcile_inventory_persistsLocalUpdateTime() = runTest {
        val (store, fs, remote) = seedLandedKid()
        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))
        val row = store.getAll("m1").first { it.relativePath == "keep.txt" }
        assertThat(row.localUpdateTime).isNotNull()
        assertThat(row.sizeBytes).isEqualTo(4)
        assertThat(row.contentHash).isEqualTo(ContentHashUtil.sha256Hex("keep".toByteArray()))
    }

    @Test
    fun reconcile_localFileDelete_cloudFollowsBeforeMetadata_doesNotRematerialize() = runTest {
        val (store, fs, inner) = seedLandedKid()
        fs.delete(root, "at_ndr1_note_test/index.html", false)
        val order = RecordingRemote(inner)
        SyncEngine(store, fs, order).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_note_test/index.html")).isFalse()
        assertThat(store.tombstones.contains("m1", "at_ndr1_note_test/index.html", "kid-file")).isTrue()
        assertThat(order.deleteCalls).isAtLeast(1)
        assertThat(order.firstDeleteBeforeFirstList).isTrue()
    }

    @Test
    fun missingMappedPath_softFails_continues() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        val missing = SyncMapping("m1", "cloud-root", "/local/missing-syn1-root", "User_Test_1")
        SyncEngine(store, fs, remote).reconcileAll(listOf(missing))
        assertThat(store.getAll("m1")).isEmpty()
    }

    @Test
    fun pipeline_localScanThenFollowThenWalkRemote() {
        val engine = readRepoFile("engine", "SyncEngine.kt")
        val reconcile = extractFun(engine, "reconcileAll")
        val inventoryAt = reconcile.indexOf("inventoryLocalIntoStore(mapping)")
        val followAt = reconcile.indexOf("followLocalDeletesToRemote(mapping)")
        val bootstrapAt = reconcile.indexOf("bootstrapFromRemote(mapping)")
        val walkAt = reconcile.indexOf("walkMappedRootForReconcile(mapping")
        val applyAt = reconcile.indexOf("applyMappedRootForReconcile(mapping")
        assertThat(inventoryAt).isAtLeast(0)
        assertThat(followAt).isGreaterThan(inventoryAt)
        assertThat(bootstrapAt).isGreaterThan(followAt)
        assertThat(walkAt).isGreaterThan(followAt)
        assertThat(applyAt).isGreaterThan(walkAt)

        val models = readRepoFile("model", "Models.kt")
        assertThat(models).contains("localUpdateTime")
        assertThat(models).contains("lastWrite")

        val walk = extractFun(engine, "walkMappedRootForReconcile")
        val applyLocal = extractFun(engine, "applyLocalPhase")
        assertThat(walk).contains("walkRemote")
        assertThat(applyLocal).contains("snapshotMappedFs")
    }

    private fun seedLandedKid(): Triple<InMemoryMetadataStore, InMemoryFileSystem, InMemoryRemoteCloud> {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFolder("keeper-folder", "cloud-root", "at_ndr1_note_test")
        remote.seedFile("kid-file", "keeper-folder", "index.html", kidBody)
        remote.seedFile("keep-file", "cloud-root", "keep.txt", "keep".toByteArray())
        fs.createDirectory(root, "at_ndr1_note_test")
        fs.writeFile(root, "at_ndr1_note_test/index.html", kidBody)
        fs.writeFile(root, "keep.txt", "keep".toByteArray())
        store.upsert(SyncItemMeta("m1", "keeper-folder", "cloud-root", "at_ndr1_note_test", true, 0))
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "kid-file",
                parentRemoteId = "keeper-folder",
                relativePath = "at_ndr1_note_test/index.html",
                isFolder = false,
                sizeBytes = kidBody.size.toLong(),
                contentHash = ContentHashUtil.sha256Hex(kidBody),
                syncPhase = CloudItemSyncStatus.PhaseSynced
            )
        )
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "keep-file",
                parentRemoteId = "cloud-root",
                relativePath = "keep.txt",
                isFolder = false,
                sizeBytes = 4,
                contentHash = ContentHashUtil.sha256Hex("keep".toByteArray()),
                syncPhase = CloudItemSyncStatus.PhaseSynced
            )
        )
        store.setLastSyncUtc("m1", java.time.Instant.now())
        return Triple(store, fs, remote)
    }

    private class RecordingRemote(private val inner: InMemoryRemoteCloud) : RemoteCloud by inner {
        var deleteCalls = 0
        var firstDeleteAt = -1
        var firstListAt = -1
        private var seq = 0
        val firstDeleteBeforeFirstList: Boolean
            get() = firstDeleteAt >= 0 && (firstListAt < 0 || firstDeleteAt < firstListAt)

        override suspend fun delete(entityId: String) {
            deleteCalls++
            if (firstDeleteAt < 0) firstDeleteAt = seq++
            inner.delete(entityId)
        }

        override suspend fun listChildrenPaged(parentId: String, includeValues: Boolean) =
            inner.listChildrenPaged(parentId, includeValues).also {
                if (firstListAt < 0) firstListAt = seq++
            }
    }

    private fun readRepoFile(folder: String, name: String): String {
        val rel = listOf(
            File("src/main/java/ru/protolink/communicator/sync/$folder/$name"),
            File("sync/src/main/java/ru/protolink/communicator/sync/$folder/$name"),
            File("../sync/src/main/java/ru/protolink/communicator/sync/$folder/$name")
        )
        val hit = rel.firstOrNull { it.isFile }
            ?: error("Could not locate $folder/$name from ${File(".").absolutePath}")
        return hit.readText()
    }

    private fun extractFun(src: String, name: String): String {
        val markers = listOf("fun $name(", "private fun $name(", "private suspend fun $name(", "suspend fun $name(")
        val start = markers.map { src.indexOf(it) }.firstOrNull { it >= 0 } ?: -1
        check(start >= 0) { "missing $name" }
        val brace = src.indexOf('{', start)
        check(brace > start)
        var depth = 0
        for (i in brace until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return src.substring(start, i + 1)
                }
            }
        }
        error("unclosed $name")
    }
}
