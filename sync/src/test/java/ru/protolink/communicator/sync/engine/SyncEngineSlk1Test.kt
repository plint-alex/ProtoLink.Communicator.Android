package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import ru.protolink.communicator.sync.fakes.InMemoryFileSystem
import ru.protolink.communicator.sync.fakes.InMemoryMetadataStore
import ru.protolink.communicator.sync.fakes.InMemoryRemoteCloud
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.model.SyncMapping
import ru.protolink.communicator.sync.ports.LocalFileSystem
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Instant

/** SLK1: still-locked mapped upload/download defers, siblings proceed, LastSync stays unset. */
class SyncEngineSlk1Test {
    private val root = "/local/root"
    private val mapping = SyncMapping("m1", "cloud-root", root, "User_Test_1")

    @After
    fun restoreSleeper() {
        MappedLockedFileRetry.sleepMs = { Thread.sleep(it) }
    }

    @Test
    fun pushLocal_stillLockedFile_defersAndUploadsSibling_lastSyncUnset() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("keep", "cloud-root", "keep.html", "keep-v1".toByteArray())
        remote.seedFile("locked", "cloud-root", "locked.html", "locked-v1".toByteArray())
        inner.writeFile(root, "keep.html", "keep-v2-longer".toByteArray())
        inner.writeFile(root, "locked.html", "locked-v2-longer".toByteArray())
        store.upsert(meta("keep", "keep.html", "aa"))
        store.upsert(meta("locked", "locked.html", "bb"))

        var lockedReads = 0
        val locking = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (relativePath == "locked.html") {
                    lockedReads++
                    throw IOException("file busy")
                }
                return inner.readFile(rootPath, relativePath)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        val notes = mutableListOf<String>()
        val live = mutableListOf<MappedSyncLiveStatus>()
        try {
            val applied = SyncEngine(
                store,
                locking,
                remote,
                onLiveStatus = { live.add(it) },
                onLockedDeferred = { notes.add(it) }
            ).pushLocalChanges(listOf(mapping))

            assertThat(applied).isAtLeast(1)
            assertThat(String(remote.get("keep")!!.bytes!!)).isEqualTo("keep-v2-longer")
            assertThat(String(remote.get("locked")!!.bytes!!)).isEqualTo("locked-v1")
            assertThat(lockedReads).isAtLeast(4)
            assertThat(store.getLastSyncUtc("m1")).isNull()
            assertThat(notes.any { it.contains("locked.html", ignoreCase = true) }).isTrue()
            assertThat(
                live.any {
                    !it.lockedFileName.isNullOrBlank() &&
                        it.lockedFileName!!.contains("locked.html", ignoreCase = true)
                }
            ).isTrue()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_lockedThenReleased_laterPassRetries() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("keep", "cloud-root", "keep.html", "keep-v1".toByteArray())
        remote.seedFile("locked", "cloud-root", "locked.html", "locked-v1".toByteArray())
        inner.writeFile(root, "keep.html", "keep-v2-longer".toByteArray())
        inner.writeFile(root, "locked.html", "locked-v2-longer".toByteArray())
        store.upsert(meta("keep", "keep.html", "aa"))
        store.upsert(meta("locked", "locked.html", "bb"))

        var locked = true
        val locking = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (locked && relativePath == "locked.html") throw IOException("file busy")
                return inner.readFile(rootPath, relativePath)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, locking, remote).pushLocalChanges(listOf(mapping))
            assertThat(store.getLastSyncUtc("m1")).isNull()
            locked = false
            val appliedLater = SyncEngine(store, locking, remote).pushLocalChanges(listOf(mapping))
            assertThat(appliedLater).isAtLeast(1)
            assertThat(String(remote.get("locked")!!.bytes!!)).isEqualTo("locked-v2-longer")
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun reconcile_stillLockedDownload_defersAndProceedsSibling() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("keep", "cloud-root", "keep.html", "keep-cloud".toByteArray())
        remote.seedFile("locked", "cloud-root", "locked.html", "locked-cloud".toByteArray())
        inner.writeFile(root, "keep.html", "keep-old".toByteArray())
        inner.writeFile(root, "locked.html", "locked-old".toByteArray())
        val stamped = Instant.parse("2026-12-31T05:00:00Z")
        store.upsert(meta("keep", "keep.html", ContentHashUtil.sha256Hex("keep-old".toByteArray()), 8, stamped))
        store.upsert(meta("locked", "locked.html", ContentHashUtil.sha256Hex("locked-old".toByteArray()), 10, stamped))

        var lockedWrites = 0
        val locking = object : LocalFileSystem by inner {
            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                if (relativePath == "locked.html") {
                    lockedWrites++
                    throw IOException("file busy")
                }
                inner.writeFile(rootPath, relativePath, bytes)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, locking, remote).reconcileAll(listOf(mapping))
            assertThat(String(inner.readFile(root, "keep.html"))).isEqualTo("keep-cloud")
            assertThat(String(inner.readFile(root, "locked.html"))).isEqualTo("locked-old")
            assertThat(lockedWrites).isAtLeast(4)
            assertThat(store.getLastSyncUtc("m1")).isNull()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_eaccesFileNotFound_sleepsRetriesThenUploads() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("keep", "cloud-root", "keep.html", "keep-v1".toByteArray())
        remote.seedFile("locked", "cloud-root", "locked.html", "locked-v1".toByteArray())
        inner.writeFile(root, "keep.html", "keep-v1".toByteArray())
        inner.writeFile(root, "locked.html", "locked-v2-longer".toByteArray())
        store.upsert(meta("keep", "keep.html", ContentHashUtil.sha256Hex("keep-v1".toByteArray()), 7))
        store.upsert(meta("locked", "locked.html", "bb"))

        var lockedReads = 0
        val locking = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (relativePath == "locked.html") {
                    lockedReads++
                    if (lockedReads < 2) {
                        throw FileNotFoundException("open failed: EACCES (Permission denied)")
                    }
                }
                return inner.readFile(rootPath, relativePath)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            val applied = SyncEngine(store, locking, remote).pushLocalChanges(listOf(mapping))
            assertThat(applied).isAtLeast(1)
            assertThat(String(remote.get("locked")!!.bytes!!)).isEqualTo("locked-v2-longer")
            assertThat(lockedReads).isAtLeast(2)
            assertThat(slept).contains(250L)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun reconcile_missingLocalDuringCompare_softFailsAndDoesNotSleepAsLock() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("keep", "cloud-root", "keep.txt", "keep-me".toByteArray())
        remote.seedFile("gone", "cloud-root", "gone.txt", "x".toByteArray())
        val stamped = Instant.parse("2026-11-16T12:00:00Z")
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "keep",
                parentRemoteId = "cloud-root",
                relativePath = "keep.txt",
                isFolder = false,
                sizeBytes = 7,
                remoteUpdateTime = stamped,
                contentHash = ""
            )
        )
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "gone",
                parentRemoteId = "cloud-root",
                relativePath = "gone.txt",
                isFolder = false,
                sizeBytes = 1,
                remoteUpdateTime = stamped,
                contentHash = ""
            )
        )
        inner.writeFile(root, "keep.txt", "keep-me".toByteArray())
        inner.writeFile(root, "gone.txt", "x".toByteArray())
        val vanishing = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (relativePath == "gone.txt") error("Missing gone.txt")
                return inner.readFile(rootPath, relativePath)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, vanishing, remote).reconcileAll(listOf(mapping))
            assertThat(String(inner.readFile(root, "keep.txt"))).isEqualTo("keep-me")
            assertThat(slept).isEmpty()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    private fun meta(
        remoteId: String,
        relative: String,
        hash: String,
        size: Long = 1,
        update: Instant? = null
    ) = SyncItemMeta(
        mappingId = "m1",
        remoteId = remoteId,
        parentRemoteId = "cloud-root",
        relativePath = relative,
        isFolder = false,
        sizeBytes = size,
        contentHash = hash,
        remoteUpdateTime = update
    )
}
