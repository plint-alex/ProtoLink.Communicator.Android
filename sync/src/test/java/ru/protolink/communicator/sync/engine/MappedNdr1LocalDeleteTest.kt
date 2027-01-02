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
import ru.protolink.communicator.sync.ports.SyncTombstone

class MappedNdr1LocalDeleteTest {
    private val root = "/local/ut1"
    private val mapping = SyncMapping("m1", "cloud-root", root, "User_Test_1")
    private val kidBody = "ndr1-kid-body".toByteArray()

    @Test
    fun reconcile_landedFileDelete_persistsTombstone_doesNotRecreate() = runTest {
        val (store, fs, inner) = seedLandedKid()
        fs.delete(root, "at_ndr1_note_test/index.html", false)
        val remote = refuseDelete(inner)

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_note_test/index.html")).isFalse()
        assertThat(store.getAll("m1").none { it.relativePath == "at_ndr1_note_test/index.html" }).isTrue()
        assertThat(store.tombstones.contains("m1", "at_ndr1_note_test/index.html", "kid-file")).isTrue()
        assertThat(store.tombstones.kindOf("m1", "at_ndr1_note_test/index.html", "kid-file"))
            .isEqualTo(SyncTombstone.KIND_DELETE)
        assertThat(store.getAll("m1").any { it.tombstoneWouldBePresentBind() }).isFalse()
    }

    @Test
    fun reconcile_landedFolderDelete_persistsTombstone_doesNotRecreate() = runTest {
        val (store, fs, inner) = seedLandedFolder()
        fs.delete(root, "at_ndr1_folder_test", true)
        val remote = refuseDelete(inner)

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_folder_test")).isFalse()
        assertThat(store.getAll("m1").none { it.relativePath == "at_ndr1_folder_test" }).isTrue()
        assertThat(store.tombstones.contains("m1", "at_ndr1_folder_test", "folder-ndr1")).isTrue()
    }

    @Test
    fun autoPush_landedFileDelete_doesNotRematerialize() = runTest {
        val (store, fs, inner) = seedLandedKid()
        fs.delete(root, "at_ndr1_note_test/index.html", false)
        val remote = refuseDelete(inner)

        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_note_test/index.html")).isFalse()
        assertThat(store.tombstones.contains("m1", "at_ndr1_note_test/index.html", "kid-file")).isTrue()
    }

    @Test
    fun restart_keepsTombstone_bootstrapDoesNotRematerialize() = runTest {
        val (store, fs, inner) = seedLandedKid()
        fs.delete(root, "at_ndr1_note_test/index.html", false)
        val remote = refuseDelete(inner)
        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        MappedHideLocalTombstones.clearForTests()
        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_note_test/index.html")).isFalse()
        assertThat(store.tombstones.contains("m1", "at_ndr1_note_test/index.html", "kid-file")).isTrue()
        assertThat(store.getAll("m1").none { it.relativePath == "at_ndr1_note_test/index.html" }).isTrue()
    }

    @Test
    fun neverLandedCloudOnlyKid_stillFirstMaterializes() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFolder("keeper-folder", "cloud-root", "at_ndr1_note_test")
        remote.seedFile("kid-file", "keeper-folder", "index.html", kidBody)
        fs.createDirectory(root, "at_ndr1_note_test")

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_note_test/index.html")).isTrue()
        assertThat(store.tombstones.snapshot()).isEmpty()
    }

    @Test
    fun awaitingLocalBytesMissing_stillRematerializes_notNdr1() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFolder("keeper-folder", "cloud-root", "at_ndr1_note_test")
        remote.seedFile("kid-file", "keeper-folder", "index.html", kidBody)
        fs.createDirectory(root, "at_ndr1_note_test")
        store.upsert(SyncItemMeta("m1", "keeper-folder", "cloud-root", "at_ndr1_note_test", true, 0))
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "kid-file",
                parentRemoteId = "keeper-folder",
                relativePath = "at_ndr1_note_test/index.html",
                isFolder = false,
                sizeBytes = kidBody.size.toLong(),
                contentHash = "",
                syncPhase = CloudItemSyncStatus.PhaseTransferring
            )
        )

        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_note_test/index.html")).isTrue()
        assertThat(store.tombstones.snapshot()).isEmpty()
    }

    @Test
    fun mappedRename_rewritesBind_doesNotTombstone() = runTest {
        val (store, fs, remote) = seedLandedKid()
        val id = store.getAll("m1").first { it.relativePath == "at_ndr1_note_test/index.html" }.remoteId
        fs.writeFile(root, "at_ndr1_note_test/renamed.html", kidBody)
        fs.delete(root, "at_ndr1_note_test/index.html", false)

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_note_test/renamed.html")).isTrue()
        assertThat(fs.exists(root, "at_ndr1_note_test/index.html")).isFalse()
        assertThat(store.getAll("m1").any { it.relativePath == "at_ndr1_note_test/renamed.html" && it.remoteId == id }).isTrue()
        assertThat(store.tombstones.contains("m1", "at_ndr1_note_test/index.html", id)).isFalse()
        assertThat(remote.get(id)).isNotNull()
    }

    @Test
    fun agentsShapedLandedFolderDelete_persistsAndDoesNotRecreate() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val inner = InMemoryRemoteCloud()
        inner.seedFolder("cloud-root", "user", "User_Test_1")
        inner.seedFolder("agents", "cloud-root", "Agents")
        inner.seedFolder("roles", "agents", "roles")
        inner.seedFolder("tester", "roles", "tester")
        inner.seedFolder("done", "tester", "done")
        inner.seedFolder("leaf", "done", "P1-ndr1-agents-folder-test")
        fs.createDirectory(root, "Agents/roles/tester/done/P1-ndr1-agents-folder-test")
        store.upsert(SyncItemMeta("m1", "agents", "cloud-root", "Agents", true, 0))
        store.upsert(SyncItemMeta("m1", "roles", "agents", "Agents/roles", true, 0))
        store.upsert(SyncItemMeta("m1", "tester", "roles", "Agents/roles/tester", true, 0))
        store.upsert(SyncItemMeta("m1", "done", "tester", "Agents/roles/tester/done", true, 0))
        store.upsert(
            SyncItemMeta("m1", "leaf", "done", "Agents/roles/tester/done/P1-ndr1-agents-folder-test", true, 0)
        )
        fs.delete(root, "Agents/roles/tester/done/P1-ndr1-agents-folder-test", true)
        val remote = refuseDelete(inner)

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "Agents/roles/tester/done/P1-ndr1-agents-folder-test")).isFalse()
        assertThat(
            store.tombstones.contains("m1", "Agents/roles/tester/done/P1-ndr1-agents-folder-test", "leaf")
        ).isTrue()
        assertThat(AgentsRoleQueuePaths.isUnderAgentsTree("Agents/roles/tester/done/P1-ndr1-agents-folder-test")).isTrue()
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
        return Triple(store, fs, remote)
    }

    private fun seedLandedFolder(): Triple<InMemoryMetadataStore, InMemoryFileSystem, InMemoryRemoteCloud> {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFolder("folder-ndr1", "cloud-root", "at_ndr1_folder_test")
        remote.seedFile("keep-file", "cloud-root", "keep.txt", "keep".toByteArray())
        fs.createDirectory(root, "at_ndr1_folder_test")
        fs.writeFile(root, "keep.txt", "keep".toByteArray())
        store.upsert(SyncItemMeta("m1", "folder-ndr1", "cloud-root", "at_ndr1_folder_test", true, 0))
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
        return Triple(store, fs, remote)
    }

    private fun refuseDelete(inner: InMemoryRemoteCloud): RemoteCloud =
        object : RemoteCloud by inner {
            override suspend fun delete(entityId: String) {
                // Cloud still lists — tombstone must block rematerialize without Cloud follow.
            }
        }

    private fun SyncItemMeta.tombstoneWouldBePresentBind(): Boolean =
        relativePath == "at_ndr1_note_test/index.html"
}
