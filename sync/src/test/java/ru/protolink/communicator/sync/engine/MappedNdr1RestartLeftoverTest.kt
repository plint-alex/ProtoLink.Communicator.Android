package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import ru.protolink.communicator.sync.fakes.InMemoryFileSystem
import ru.protolink.communicator.sync.fakes.InMemoryMetadataStore
import ru.protolink.communicator.sync.fakes.InMemoryRemoteCloud
import ru.protolink.communicator.sync.model.CloudItemSyncStatus
import ru.protolink.communicator.sync.model.RemoteEntry
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.RemoteCloud
import ru.protolink.communicator.sync.ports.SyncTombstone

/** AT-NDR1-10…15 / 20…25: Cloud-first rename, CFD/MHC restart, remote Agents leftover. */
class MappedNdr1RestartLeftoverTest {
    private val root = "/local/ut1"
    private val mapping = SyncMapping("m1", "cloud-root", root, "User_Test_1")
    private val kidBody = "ndr1-kid-body".toByteArray()
    private val fileBody = "ndr1-agents-file".toByteArray()

    @Test
    fun reconcile_cloudFirstRename_followsLocally_doesNotTombstone() = runTest {
        val (store, fs, remote) = seedLandedKid()
        remote.rename("kid-file", "renamed.html")

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_note_test/renamed.html")).isTrue()
        assertThat(fs.exists(root, "at_ndr1_note_test/index.html")).isFalse()
        assertThat(store.tombstones.contains("m1", "at_ndr1_note_test/index.html", "kid-file")).isFalse()
        assertThat(
            store.getAll("m1").any {
                it.remoteId == "kid-file" && it.relativePath == "at_ndr1_note_test/renamed.html"
            }
        ).isTrue()
        assertThat(remote.get("kid-file")).isNotNull()
    }

    @Test
    fun reconcile_cloudFirstFolderRename_followsLocally_doesNotTombstone() = runTest {
        val (store, fs, remote) = seedLandedFolder()
        remote.rename("folder-ndr1", "at_ndr1_folder_renamed_test")

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_folder_renamed_test")).isTrue()
        assertThat(fs.exists(root, "at_ndr1_folder_test")).isFalse()
        assertThat(store.tombstones.contains("m1", "at_ndr1_folder_test", "folder-ndr1")).isFalse()
        assertThat(
            store.getAll("m1").any {
                it.remoteId == "folder-ndr1" && it.relativePath == "at_ndr1_folder_renamed_test"
            }
        ).isTrue()
    }

    @Test
    fun restart_afterCfdPersist_doesNotRematerialize() = runTest {
        val (store, fs, inner) = seedLandedFolder()
        store.tombstones.persistDelete("m1", "at_ndr1_folder_test", "folder-ndr1", isFolder = true)
        store.removeByRemoteIds(listOf("folder-ndr1"))
        fs.delete(root, "at_ndr1_folder_test", true)
        val remote = refuseDelete(inner)

        MappedHideLocalTombstones.clearForTests()
        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_ndr1_folder_test")).isFalse()
        assertThat(store.tombstones.contains("m1", "at_ndr1_folder_test", "folder-ndr1")).isTrue()
        assertThat(store.getAll("m1").none { it.remoteId == "folder-ndr1" }).isTrue()
    }

    @Test
    fun restart_afterMhcHide_doesNotAddEntityLeftoverDisk() = runTest {
        val (store, fs, remote) = seedLandedKid()
        remote.hide("kid-file")
        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(store.tombstones.contains("m1", "at_ndr1_note_test/index.html", "kid-file")).isTrue()
        assertThat(store.tombstones.kindOf("m1", "at_ndr1_note_test/index.html", "kid-file"))
            .isEqualTo(SyncTombstone.KIND_HIDE)

        fs.writeFile(root, "at_ndr1_note_test/index.html", kidBody)
        MappedHideLocalTombstones.clearForTests()
        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(remote.childrenOf("keeper-folder").none { it.id != "kid-file" && it.name == "index.html" })
            .isTrue()
        assertThat(remote.get("kid-file")).isNotNull()
        assertThat(store.tombstones.contains("m1", "at_ndr1_note_test/index.html", "kid-file")).isTrue()
        val added = remote.childrenOf("keeper-folder").filter { it.name == "index.html" && it.id != "kid-file" }
        assertThat(added).isEmpty()
    }

    @Test
    fun reconcile_remoteAgentsCloudDelete_keepsLeftover_persistsNoResurrect() = runTest {
        val (store, fs, remote) = seedAgentsFolder()
        store.dropListingCacheRemoteIds(emptyList())
        remote.delete("leaf")

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, AGENTS_FOLDER)).isTrue()
        assertThat(store.getAll("m1").none { it.remoteId == "leaf" }).isTrue()
        assertThat(store.tombstones.kindOf("m1", AGENTS_FOLDER, "leaf"))
            .isEqualTo(SyncTombstone.KIND_NO_RESURRECT)
        assertThat(
            store.getAll("m1").any {
                it.remoteId.isBlank() &&
                    PathUtil.normalize(it.relativePath) == PathUtil.normalize(AGENTS_FOLDER) &&
                    it.isFolder
            }
        ).isTrue()
        assertThat(store.droppedListingCacheIds.map { it.replace("-", "").lowercase() })
            .contains("leaf")

        MappedHideLocalTombstones.clearForTests()
        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))
        assertThat(fs.exists(root, AGENTS_FOLDER)).isTrue()
        assertThat(remote.childrenOf("done").none { it.name == "P1-ndr1-agents-folder-test" }).isTrue()
    }

    @Test
    fun reconcile_remoteAgentsCloudDelete_fileLeftover_doesNotAddEntity() = runTest {
        val (store, fs, remote) = seedAgentsFile()
        remote.delete("agents-file")

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, AGENTS_FILE)).isTrue()
        assertThat(store.getAll("m1").none { it.remoteId == "agents-file" }).isTrue()
        assertThat(store.tombstones.kindOf("m1", AGENTS_FILE, "agents-file"))
            .isEqualTo(SyncTombstone.KIND_NO_RESURRECT)
        assertThat(
            store.getAll("m1").any {
                it.remoteId.isBlank() &&
                    PathUtil.normalize(it.relativePath) == PathUtil.normalize(AGENTS_FILE) &&
                    !it.isFolder
            }
        ).isTrue()

        MappedHideLocalTombstones.clearForTests()
        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))
        assertThat(fs.exists(root, AGENTS_FILE)).isTrue()
        assertThat(remote.childrenOf("leaf").none { it.name == "ndr1_file_test.txt" }).isTrue()
    }

    @Test
    fun reconcile_emptyRootListing_doesNotMassMarkAgentsNoResurrect() = runTest {
        val (store, fs, inner) = seedAgentsFolder()
        val remote = object : RemoteCloud by inner {
            override suspend fun listChildrenPaged(parentId: String, includeValues: Boolean): List<RemoteEntry> {
                if (parentId == "cloud-root") return emptyList()
                return inner.listChildrenPaged(parentId, includeValues)
            }
        }

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, AGENTS_FOLDER)).isTrue()
        assertThat(store.getAll("m1").any { it.remoteId == "leaf" }).isTrue()
        assertThat(store.tombstones.contains("m1", AGENTS_FOLDER, "leaf")).isFalse()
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

    private fun seedAgentsFolder(): Triple<InMemoryMetadataStore, InMemoryFileSystem, InMemoryRemoteCloud> {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        seedAgentsTree(store, fs, remote)
        fs.createDirectory(root, AGENTS_FOLDER)
        store.upsert(SyncItemMeta("m1", "leaf", "done", AGENTS_FOLDER, true, 0))
        return Triple(store, fs, remote)
    }

    private fun seedAgentsFile(): Triple<InMemoryMetadataStore, InMemoryFileSystem, InMemoryRemoteCloud> {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        seedAgentsTree(store, fs, remote)
        remote.seedFile("agents-file", "leaf", "ndr1_file_test.txt", fileBody)
        fs.createDirectory(root, AGENTS_FOLDER)
        fs.writeFile(root, AGENTS_FILE, fileBody)
        store.upsert(SyncItemMeta("m1", "leaf", "done", AGENTS_FOLDER, true, 0))
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "agents-file",
                parentRemoteId = "leaf",
                relativePath = AGENTS_FILE,
                isFolder = false,
                sizeBytes = fileBody.size.toLong(),
                contentHash = ContentHashUtil.sha256Hex(fileBody),
                syncPhase = CloudItemSyncStatus.PhaseSynced
            )
        )
        return Triple(store, fs, remote)
    }

    private fun seedAgentsTree(
        store: InMemoryMetadataStore,
        fs: InMemoryFileSystem,
        remote: InMemoryRemoteCloud
    ) {
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFolder("agents", "cloud-root", "Agents")
        remote.seedFolder("roles", "agents", "roles")
        remote.seedFolder("tester", "roles", "tester")
        remote.seedFolder("done", "tester", "done")
        remote.seedFolder("leaf", "done", "P1-ndr1-agents-folder-test")
        fs.createDirectory(root, "Agents/roles/tester/done")
        store.upsert(SyncItemMeta("m1", "agents", "cloud-root", "Agents", true, 0))
        store.upsert(SyncItemMeta("m1", "roles", "agents", "Agents/roles", true, 0))
        store.upsert(SyncItemMeta("m1", "tester", "roles", "Agents/roles/tester", true, 0))
        store.upsert(SyncItemMeta("m1", "done", "tester", "Agents/roles/tester/done", true, 0))
    }

    private fun refuseDelete(inner: InMemoryRemoteCloud): RemoteCloud =
        object : RemoteCloud by inner {
            override suspend fun delete(entityId: String) {
                // Cloud still lists — tombstone must block rematerialize without Cloud follow.
            }
        }

    companion object {
        private const val AGENTS_FOLDER = "Agents/roles/tester/done/P1-ndr1-agents-folder-test"
        private const val AGENTS_FILE = "$AGENTS_FOLDER/ndr1_file_test.txt"
    }
}
