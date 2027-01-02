package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import ru.protolink.communicator.sync.fakes.InMemoryFileSystem
import ru.protolink.communicator.sync.fakes.InMemoryMetadataStore
import ru.protolink.communicator.sync.fakes.InMemoryRemoteCloud
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.RemoteCloud

class MappedHideLocalConvergeTest {
    private val root = "/local/ut1"
    private val mapping = SyncMapping("m1", "cloud-root", root, "User_Test_1")

    @org.junit.Before
    fun clearTombstones() {
        MappedHideLocalTombstones.clearForTests()
    }

    @Test
    fun remoteRemoved_whenMetaRemoteIdAbsentFromParentWalkAfterHide() {
        val meta = SyncItemMeta(
            mappingId = "m1",
            remoteId = "hidden-file",
            parentRemoteId = "parent-folder",
            relativePath = "at_fic1_leaf_files_only_test/readme_test.txt",
            isFolder = false,
            sizeBytes = 17
        )
        val changes = RemoteChangeClassifier().classify(
            store = listOf(meta),
            remoteLocated = emptyList(),
            allStoreRemoteIds = setOf("hidden-file"),
            dirtyLocalPaths = emptySet()
        )
        assertThat(changes.filterIsInstance<ru.protolink.communicator.sync.model.RemoteChange.Removed>()).hasSize(1)
    }

    @Test
    fun reconcile_hiddenCloudFileOmittedFromParentWalk_prunesLocalAndMeta() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        seedMappedHideFixture(store, fs, remote, writeHiddenLocal = true)

        remote.delete("hidden-file")
        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_fic1_leaf_files_only_test/readme_test.txt")).isFalse()
        assertThat(store.getAll("m1").none { it.remoteId == "hidden-file" }).isTrue()
        assertThat(store.tombstones.kindOf("m1", "at_fic1_leaf_files_only_test/readme_test.txt", "hidden-file"))
            .isEqualTo(ru.protolink.communicator.sync.ports.SyncTombstone.KIND_HIDE)
        assertThat(fs.exists(root, "at_fic1_leaf_files_only_test")).isTrue()
        assertThat(store.getAll("m1").any { it.remoteId == "parent-folder" && it.isFolder }).isTrue()
        assertThat(fs.exists(root, "keep.txt")).isTrue()
        assertThat(remote.childrenOf("parent-folder")).isEmpty()
    }

    @Test
    fun reconcile_missingLocalPathDuringHidePrune_softFailsAndContinues() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        seedMappedHideFixture(store, fs, remote, writeHiddenLocal = false)
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "gone-sibling",
                parentRemoteId = "parent-folder",
                relativePath = "at_fic1_leaf_files_only_test/gone_sibling.txt",
                isFolder = false,
                sizeBytes = 4
            )
        )
        remote.seedFile("gone-sibling", "parent-folder", "gone_sibling.txt", "gone".toByteArray())
        remote.delete("hidden-file")
        remote.delete("gone-sibling")

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(store.getAll("m1").none { it.remoteId == "hidden-file" }).isTrue()
        assertThat(store.getAll("m1").none { it.remoteId == "gone-sibling" }).isTrue()
        assertThat(fs.exists(root, "keep.txt")).isTrue()
        assertThat(store.getLastSyncUtc("m1")).isNotNull()
    }

    @Test
    fun autoPush_afterHide_doesNotResurrectFromLeftoverDisk() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val inner = InMemoryRemoteCloud()
        seedMappedHideFixture(store, fs, inner, writeHiddenLocal = true)
        inner.delete("hidden-file")
        var creates = 0
        val remote = object : RemoteCloud by inner {
            override suspend fun addFile(
                parentId: String,
                name: String,
                bytes: ByteArray,
                mimeType: String
            ): String {
                creates++
                return inner.addFile(parentId, name, bytes, mimeType)
            }

            override suspend fun addFolder(parentId: String, name: String): String {
                creates++
                return inner.addFolder(parentId, name)
            }
        }

        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(creates).isEqualTo(0)
        assertThat(inner.get("hidden-file")).isNull()
        assertThat(fs.exists(root, "at_fic1_leaf_files_only_test/readme_test.txt")).isTrue()
        assertThat(store.getAll("m1").any { it.remoteId == "hidden-file" }).isTrue()
    }

    @Test
    fun autoPush_afterPruneDroppedMeta_doesNotRecreateHiddenCloudFile() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val inner = InMemoryRemoteCloud()
        seedMappedHideFixture(store, fs, inner, writeHiddenLocal = true)
        inner.delete("hidden-file")
        SyncEngine(store, fs, inner).reconcileAll(listOf(mapping))
        fs.writeFile(root, "at_fic1_leaf_files_only_test/readme_test.txt", "fic1-hidden-body".toByteArray())
        var creates = 0
        val remote = object : RemoteCloud by inner {
            override suspend fun addFile(
                parentId: String,
                name: String,
                bytes: ByteArray,
                mimeType: String
            ): String {
                creates++
                return inner.addFile(parentId, name, bytes, mimeType)
            }
        }

        SyncEngine(store, fs, remote).pushLocalChanges(listOf(mapping))

        assertThat(creates).isEqualTo(0)
        assertThat(inner.childrenOf("parent-folder")).isEmpty()
        assertThat(
            store.getAll("m1").none {
                PathUtil.normalize(it.relativePath) == "at_fic1_leaf_files_only_test/readme_test.txt"
            }
        ).isTrue()
    }

    @Test
    fun reconcile_emptyRootListing_doesNotPruneCloudVisibleSiblings() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val inner = InMemoryRemoteCloud()
        seedMappedHideFixture(store, fs, inner, writeHiddenLocal = true)
        val remote = object : RemoteCloud by inner {
            override suspend fun listChildrenPaged(parentId: String, includeValues: Boolean) =
                if (parentId == "cloud-root") emptyList()
                else inner.listChildrenPaged(parentId, includeValues)
        }

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_fic1_leaf_files_only_test")).isTrue()
        assertThat(fs.exists(root, "keep.txt")).isTrue()
        assertThat(store.getAll("m1").any { it.remoteId == "parent-folder" && it.isFolder }).isTrue()
        assertThat(fs.exists(root, "at_fic1_leaf_files_only_test/readme_test.txt")).isTrue()
    }

    @Test
    fun reconcile_missingLocalCloudVisibleFolder_ndr1StaysDeleted() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        seedMappedHideFixture(store, fs, remote, writeHiddenLocal = false)
        fs.delete(root, "at_fic1_leaf_files_only_test", true)
        fs.delete(root, "keep.txt", false)
        val wrapped = object : RemoteCloud by remote {
            override suspend fun delete(entityId: String) {
                // Cloud still lists — NDR1 tombstone must block rematerialize.
            }
        }

        SyncEngine(store, fs, wrapped).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at_fic1_leaf_files_only_test")).isFalse()
        assertThat(fs.exists(root, "keep.txt")).isFalse()
        assertThat(store.tombstones.contains("m1", "at_fic1_leaf_files_only_test", "parent-folder")).isTrue()
    }

    @Test
    fun reconcile_hidePrune_doesNotWaitForSiblingMappingWalk() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val inner = InMemoryRemoteCloud()
        seedMappedHideFixture(store, fs, inner, writeHiddenLocal = true)
        inner.delete("hidden-file")
        inner.seedFolder("plru-root", "user", "Protolink.ru")
        inner.seedFile("sib-file", "plru-root", "keep-sib.txt", "sib".toByteArray())
        val siblingRoot = "/local/plru"
        fs.writeFile(siblingRoot, "keep-sib.txt", "sib".toByteArray())
        store.upsert(
            SyncItemMeta(
                mappingId = "m2",
                remoteId = "sib-file",
                parentRemoteId = "plru-root",
                relativePath = "keep-sib.txt",
                isFolder = false,
                sizeBytes = 3,
                contentHash = ContentHashUtil.sha256Hex("sib".toByteArray())
            )
        )
        val sibling = SyncMapping("m2", "plru-root", siblingRoot, "Protolink.ru")
        val remote = object : RemoteCloud by inner {
            override suspend fun listChildrenPaged(parentId: String, includeValues: Boolean) =
                if (parentId == "plru-root") {
                    assertThat(fs.exists(root, "at_fic1_leaf_files_only_test/readme_test.txt")).isFalse()
                    assertThat(store.getAll("m1").none { it.remoteId == "hidden-file" }).isTrue()
                    inner.listChildrenPaged(parentId, includeValues)
                } else {
                    inner.listChildrenPaged(parentId, includeValues)
                }
        }

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping, sibling))

        assertThat(fs.exists(root, "keep.txt")).isTrue()
        assertThat(fs.exists(root, "at_fic1_leaf_files_only_test")).isTrue()
    }

    @Test
    fun pruneHiddenById_doesNotWaitForWalkOrSiblingPush() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        seedMappedHideFixture(store, fs, remote, writeHiddenLocal = true)

        remote.delete("hidden-file")
        SyncEngine(store, fs, remote).pruneHiddenMappedCloudFiles(listOf(mapping))

        assertThat(fs.exists(root, "at_fic1_leaf_files_only_test/readme_test.txt")).isFalse()
        assertThat(store.getAll("m1").none { it.remoteId == "hidden-file" }).isTrue()
        assertThat(fs.exists(root, "keep.txt")).isTrue()
        assertThat(fs.exists(root, "at_fic1_leaf_files_only_test")).isTrue()
    }

    @Test
    fun reconcile_bindsMatchingLocalFilesThenPrunesAfterHide() = runTest {
        val store = InMemoryMetadataStore()
        val fs = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFolder("nest", "cloud-root", "at-mhc-hide-test")
        remote.seedFile("prune-file", "nest", "mhc_prune_test.txt", "prune".toByteArray())
        remote.seedFile("keep-file", "cloud-root", "keep.txt", "keep".toByteArray())
        fs.createDirectory(root, "at-mhc-hide-test")
        fs.writeFile(root, "at-mhc-hide-test/mhc_prune_test.txt", "prune".toByteArray())
        fs.writeFile(root, "keep.txt", "keep".toByteArray())
        store.upsert(SyncItemMeta("m1", "nest", "cloud-root", "at-mhc-hide-test", true, 0))
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "keep-file",
                parentRemoteId = "cloud-root",
                relativePath = "keep.txt",
                isFolder = false,
                sizeBytes = 4,
                contentHash = ContentHashUtil.sha256Hex("keep".toByteArray())
            )
        )

        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))
        assertThat(store.getAll("m1").any { it.remoteId == "prune-file" }).isTrue()

        remote.delete("prune-file")
        SyncEngine(store, fs, remote).reconcileAll(listOf(mapping))

        assertThat(fs.exists(root, "at-mhc-hide-test/mhc_prune_test.txt")).isFalse()
        assertThat(store.getAll("m1").none { it.remoteId == "prune-file" }).isTrue()
        assertThat(store.tombstones.kindOf("m1", "at-mhc-hide-test/mhc_prune_test.txt", "prune-file"))
            .isEqualTo(ru.protolink.communicator.sync.ports.SyncTombstone.KIND_HIDE)
        assertThat(fs.exists(root, "keep.txt")).isTrue()
        assertThat(fs.exists(root, "at-mhc-hide-test")).isTrue()
    }

    private fun seedMappedHideFixture(
        store: InMemoryMetadataStore,
        fs: InMemoryFileSystem,
        remote: InMemoryRemoteCloud,
        writeHiddenLocal: Boolean
    ) {
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFolder("parent-folder", "cloud-root", "at_fic1_leaf_files_only_test")
        remote.seedFile("hidden-file", "parent-folder", "readme_test.txt", "fic1-hidden-body".toByteArray())
        remote.seedFile("keep-file", "cloud-root", "keep.txt", "keep".toByteArray())
        fs.createDirectory(root, "at_fic1_leaf_files_only_test")
        fs.writeFile(root, "keep.txt", "keep".toByteArray())
        if (writeHiddenLocal) {
            fs.writeFile(root, "at_fic1_leaf_files_only_test/readme_test.txt", "fic1-hidden-body".toByteArray())
        }
        store.upsert(
            SyncItemMeta("m1", "parent-folder", "cloud-root", "at_fic1_leaf_files_only_test", true, 0)
        )
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "hidden-file",
                parentRemoteId = "parent-folder",
                relativePath = "at_fic1_leaf_files_only_test/readme_test.txt",
                isFolder = false,
                sizeBytes = "fic1-hidden-body".length.toLong(),
                contentHash = ContentHashUtil.sha256Hex("fic1-hidden-body".toByteArray())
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
                contentHash = ContentHashUtil.sha256Hex("keep".toByteArray())
            )
        )
    }
}
