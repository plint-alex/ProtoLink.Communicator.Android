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

class MappedCloudKidMaterializeTest {
    private val root = "/local/ut1"
    private val mapping = SyncMapping("m1", "cloud-root", root, "User_Test_1")
    private val kidBody = "cloud-only-kid-body".toByteArray()

    @Test
    fun reconcile_mappedEmptyFolder_cloudOnlyKid_materializesBoth() = runTest {
        val (store, fs, remote) = seedWarmMappedKeeper(kidOnDisk = false, kidInMeta = false)
        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_nbp1_note_test/index.html")).isTrue()
        assertThat(String(fs.readFile(root, "at_nbp1_note_test/index.html"))).isEqualTo("cloud-only-kid-body")
        assertThat(store.getAll("m1").any { it.remoteId == "kid-file" && !it.isFolder }).isTrue()
        assertThat(remote.get("kid-file")).isNotNull()
    }

    @Test
    fun reconcile_localGone_cloudStillListsKid_ndr1StaysDeleted() = runTest {
        val (store, fs, inner) = seedWarmMappedKeeper(kidOnDisk = true, kidInMeta = true)
        fs.delete(root, "at_nbp1_note_test/index.html", false)
        val remote = object : RemoteCloud by inner {
            override suspend fun delete(entityId: String) {
                // Cloud still lists — NDR1 tombstone must block rematerialize.
            }
        }

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_nbp1_note_test/index.html")).isFalse()
        assertThat(store.getAll("m1").none { it.remoteId == "kid-file" }).isTrue()
        assertThat(store.tombstones.contains("m1", "at_nbp1_note_test/index.html", "kid-file")).isTrue()
    }

    @Test
    fun autoPush_mappedEmptyFolder_cloudOnlyKid_materializesBoth() = runTest {
        val (store, fs, remote) = seedWarmMappedKeeper(kidOnDisk = false, kidInMeta = false)
        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(fs.exists(root, "at_nbp1_note_test/index.html")).isTrue()
        assertThat(String(fs.readFile(root, "at_nbp1_note_test/index.html"))).isEqualTo("cloud-only-kid-body")
        assertThat(store.getAll("m1").any { it.remoteId == "kid-file" && !it.isFolder }).isTrue()
        assertThat(remote.get("kid-file")).isNotNull()
        assertThat(store.getLastSyncUtc("m1")).isNotNull()
    }

    @Test
    fun autoPush_emptyMeta_cloudOnlyKid_materializesBoth() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFolder("keeper-folder", "cloud-root", "at_nbp1_note_test")
        remote.seedFile("kid-file", "keeper-folder", "index.html", kidBody)

        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(fs.exists(root, "at_nbp1_note_test/index.html")).isTrue()
        assertThat(String(fs.readFile(root, "at_nbp1_note_test/index.html"))).isEqualTo("cloud-only-kid-body")
        assertThat(store.getAll("m1").any { it.remoteId == "kid-file" && !it.isFolder }).isTrue()
        assertThat(store.getLastSyncUtc("m1")).isNotNull()
    }

    @Test
    fun autoPush_awaitingLocalBytes_doesNotDeleteAndRematerializes() = runTest {
        val (store, fs, inner) = seedWarmMappedKeeper(
            kidOnDisk = false,
            kidInMeta = true,
            kidPhase = CloudItemSyncStatus.PhaseTransferring
        )
        var deletes = 0
        val remote = object : RemoteCloud by inner {
            override suspend fun delete(entityId: String) {
                deletes++
                inner.delete(entityId)
            }
        }

        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(deletes).isEqualTo(0)
        assertThat(inner.get("kid-file")).isNotNull()
        assertThat(fs.exists(root, "at_nbp1_note_test/index.html")).isTrue()
        assertThat(store.getAll("m1").any { it.remoteId == "kid-file" }).isTrue()
    }

    @Test
    fun autoPush_localGone_cloudStillListsKid_ndr1StaysDeleted() = runTest {
        val (store, fs, inner) = seedWarmMappedKeeper(kidOnDisk = true, kidInMeta = true)
        fs.delete(root, "at_nbp1_note_test/index.html", false)
        val remote = object : RemoteCloud by inner {
            override suspend fun delete(entityId: String) {
                // Cloud still lists — NDR1 tombstone must block rematerialize.
            }
        }

        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(fs.exists(root, "at_nbp1_note_test/index.html")).isFalse()
        assertThat(store.tombstones.contains("m1", "at_nbp1_note_test/index.html", "kid-file")).isTrue()
        assertThat(store.getAll("m1").none { it.remoteId == "kid-file" }).isTrue()
    }

    @Test
    fun autoPush_neverLanded_eexistWrite_rematerializes_notDelete() = runTest {
        val (store, innerFs, inner) = seedWarmMappedKeeper(
            kidOnDisk = false,
            kidInMeta = true,
            kidPhase = CloudItemSyncStatus.PhaseTransferring
        )
        var writes = 0
        val fs = object : ru.protolink.communicator.sync.ports.LocalFileSystem by innerFs {
            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                if (relativePath.endsWith("index.html")) {
                    writes++
                    if (writes == 1) throw java.io.IOException("open failed: EEXIST (File exists)")
                }
                innerFs.writeFile(rootPath, relativePath, bytes)
            }
        }
        var deletes = 0
        val remote = object : RemoteCloud by inner {
            override suspend fun delete(entityId: String) {
                deletes++
                inner.delete(entityId)
            }
        }

        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(innerFs.exists(root, "at_nbp1_note_test/index.html")).isTrue()
        assertThat(String(innerFs.readFile(root, "at_nbp1_note_test/index.html"))).isEqualTo("cloud-only-kid-body")
        assertThat(deletes).isEqualTo(0)
        assertThat(inner.get("kid-file")).isNotNull()
    }

    @Test
    fun autoPush_neverLanded_eexistStuck_doesNotDeleteEntity() = runTest {
        val (store, innerFs, inner) = seedWarmMappedKeeper(
            kidOnDisk = false,
            kidInMeta = true,
            kidPhase = CloudItemSyncStatus.PhaseTransferring
        )
        val fs = object : ru.protolink.communicator.sync.ports.LocalFileSystem by innerFs {
            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                if (relativePath.endsWith("index.html")) {
                    throw java.io.IOException("open failed: EEXIST (File exists)")
                }
                innerFs.writeFile(rootPath, relativePath, bytes)
            }
        }
        var deletes = 0
        val remote = object : RemoteCloud by inner {
            override suspend fun delete(entityId: String) {
                deletes++
                inner.delete(entityId)
            }
        }

        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(deletes).isEqualTo(0)
        assertThat(inner.get("kid-file")).isNotNull()
        assertThat(store.getAll("m1").any { it.remoteId == "kid-file" }).isTrue()
    }

    private fun seedWarmMappedKeeper(
        kidOnDisk: Boolean,
        kidInMeta: Boolean,
        kidPhase: String = CloudItemSyncStatus.PhaseSynced
    ): Triple<InMemoryMetadataStore, InMemoryFileSystem, InMemoryRemoteCloud> {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFolder("keeper-folder", "cloud-root", "at_nbp1_note_test")
        remote.seedFile("kid-file", "keeper-folder", "index.html", kidBody)
        remote.seedFile("keep-file", "cloud-root", "keep.txt", "keep".toByteArray())
        fs.createDirectory(root, "at_nbp1_note_test")
        fs.writeFile(root, "keep.txt", "keep".toByteArray())
        if (kidOnDisk) {
            fs.writeFile(root, "at_nbp1_note_test/index.html", kidBody)
        }
        store.upsert(
            SyncItemMeta("m1", "keeper-folder", "cloud-root", "at_nbp1_note_test", true, 0)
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
        if (kidInMeta) {
            store.upsert(
                SyncItemMeta(
                    mappingId = "m1",
                    remoteId = "kid-file",
                    parentRemoteId = "keeper-folder",
                    relativePath = "at_nbp1_note_test/index.html",
                    isFolder = false,
                    sizeBytes = kidBody.size.toLong(),
                    contentHash = if (kidOnDisk) ContentHashUtil.sha256Hex(kidBody) else "",
                    syncPhase = kidPhase
                )
            )
        }
        return Triple(store, fs, remote)
    }
}
