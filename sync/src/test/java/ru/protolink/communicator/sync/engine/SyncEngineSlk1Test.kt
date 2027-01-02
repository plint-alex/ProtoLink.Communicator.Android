package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import ru.protolink.communicator.sync.fakes.InMemoryFileSystem
import ru.protolink.communicator.sync.fakes.InMemoryMetadataStore
import ru.protolink.communicator.sync.fakes.InMemoryRemoteCloud
import ru.protolink.communicator.sync.model.CloudItemSyncStatus
import ru.protolink.communicator.sync.model.FsEntry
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
    fun reconcile_compareLengthNullEacces_sleepsRetriesThenUploads() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("keep", "cloud-root", "keep.bin", "keep-v1".toByteArray())
        remote.seedFile("locked", "cloud-root", "slk1-upload-retry-test.bin", "locked-v1".toByteArray())
        inner.writeFile(root, "keep.bin", "keep-v1".toByteArray())
        inner.writeFile(root, "slk1-upload-retry-test.bin", "locked-v2-longer".toByteArray())
        store.upsert(meta("keep", "keep.bin", ContentHashUtil.sha256Hex("keep-v1".toByteArray()), 7))
        store.upsert(
            meta(
                "locked",
                "slk1-upload-retry-test.bin",
                ContentHashUtil.sha256Hex("locked-v1".toByteArray()),
                9
            )
        )

        var lockedReads = 0
        val locking = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (relativePath == "slk1-upload-retry-test.bin") {
                    lockedReads++
                    if (lockedReads < 2) {
                        throw FileNotFoundException("open failed: EACCES (Permission denied)")
                    }
                }
                return inner.readFile(rootPath, relativePath)
            }

            override fun exists(rootPath: String, relativePath: String): Boolean =
                inner.exists(rootPath, relativePath)

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? {
                if (relativePath == "slk1-upload-retry-test.bin" && lockedReads < 2) return null
                return inner.fileLengthBytes(rootPath, relativePath)
            }

            override fun canReadMappedFile(rootPath: String, relativePath: String): Boolean {
                if (relativePath == "slk1-upload-retry-test.bin" && lockedReads < 2) return false
                return inner.canReadMappedFile(rootPath, relativePath)
            }
        }
        try {
            SyncEngine(store, locking, remote).reconcileAll(listOf(mapping))
            assertThat(String(remote.get("locked")!!.bytes!!)).isEqualTo("locked-v2-longer")
            assertThat(lockedReads).isAtLeast(2)
            assertThat(slept).contains(250L)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun reconcile_compareSameSizeUnreadable_doesNotSkipHashWithoutWait() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        val baseline = "same-size-v1!!!!"
        val dirty = "same-size-v2!!!!"
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-upload-retry-test.bin", baseline.toByteArray())
        inner.writeFile(root, "slk1-upload-retry-test.bin", dirty.toByteArray())
        store.upsert(
            meta(
                "locked",
                "slk1-upload-retry-test.bin",
                ContentHashUtil.sha256Hex(baseline.toByteArray()),
                baseline.length.toLong()
            )
        )

        var lockedReads = 0
        val locking = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (relativePath == "slk1-upload-retry-test.bin") {
                    lockedReads++
                    if (lockedReads < 2) {
                        throw FileNotFoundException("open failed: EACCES (Permission denied)")
                    }
                }
                return inner.readFile(rootPath, relativePath)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)

            override fun canReadMappedFile(rootPath: String, relativePath: String): Boolean {
                if (relativePath == "slk1-upload-retry-test.bin" && lockedReads < 2) return false
                return inner.canReadMappedFile(rootPath, relativePath)
            }
        }
        try {
            SyncEngine(store, locking, remote).reconcileAll(listOf(mapping))
            assertThat(lockedReads).isAtLeast(2)
            assertThat(slept).contains(250L)
            assertThat(String(remote.get("locked")!!.bytes!!)).isEqualTo(dirty)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun reconcile_lockedDownload_afterLift_laterPassRestoresDest() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        val stamped = Instant.parse("2026-12-31T05:00:00Z")
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17,
                stamped
            )
        )

        var locked = true
        val locking = object : LocalFileSystem by inner {
            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                // MediaProvider deny is on the existing dest document. Create after delete still lands.
                if (locked &&
                    relativePath == "slk1-download-retry-test.bin" &&
                    inner.exists(rootPath, relativePath)
                ) {
                    throw FileNotFoundException("open failed: EACCES (Permission denied)")
                }
                inner.writeFile(rootPath, relativePath, bytes)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, locking, remote).reconcileAll(listOf(mapping))
            locked = false
            SyncEngine(store, locking, remote).reconcileAll(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-download-retry-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_emptyDest_unreadableRead_restoresCloudBytes() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17
            )
        )
        val denyingRead = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (relativePath == "slk1-download-retry-test.bin" &&
                    inner.fileLengthBytes(rootPath, relativePath) == 0L
                ) {
                    throw FileNotFoundException("open failed: EACCES (Permission denied)")
                }
                return inner.readFile(rootPath, relativePath)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)

            override fun canReadMappedFile(rootPath: String, relativePath: String): Boolean {
                if (relativePath == "slk1-download-retry-test.bin" &&
                    inner.fileLengthBytes(rootPath, relativePath) == 0L
                ) {
                    return false
                }
                return inner.canReadMappedFile(rootPath, relativePath)
            }
        }
        try {
            SyncEngine(store, denyingRead, remote).pushLocalChanges(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-download-retry-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun reconcile_emptyDest_unreadable_restoresCloudBytes() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        val stamped = Instant.parse("2026-12-31T05:00:00Z")
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17,
                stamped
            )
        )
        val denyingRead = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (relativePath == "slk1-download-retry-test.bin" &&
                    inner.fileLengthBytes(rootPath, relativePath) == 0L
                ) {
                    throw FileNotFoundException("open failed: EACCES (Permission denied)")
                }
                return inner.readFile(rootPath, relativePath)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)

            override fun canReadMappedFile(rootPath: String, relativePath: String): Boolean {
                if (relativePath == "slk1-download-retry-test.bin" &&
                    inner.fileLengthBytes(rootPath, relativePath) == 0L
                ) {
                    return false
                }
                return inner.canReadMappedFile(rootPath, relativePath)
            }
        }
        try {
            SyncEngine(store, denyingRead, remote).reconcileAll(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-download-retry-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_emptyDest_staleSnapshotSize_restoresCloudBytes() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17
            )
        )
        val staleSnap = object : LocalFileSystem by inner {
            private fun stale(entries: List<FsEntry>) =
                entries.map { entry ->
                    if (!entry.isFolder && entry.relativePath == "slk1-download-retry-test.bin") {
                        entry.copy(sizeBytes = 17)
                    } else {
                        entry
                    }
                }

            override fun snapshot(
                rootPath: String,
                computeContentHashes: Boolean,
                skipRelativePath: ((String) -> Boolean)?
            ) = stale(inner.snapshot(rootPath, computeContentHashes, skipRelativePath))

            override fun snapshot(
                rootPath: String,
                computeContentHashes: Boolean,
                skipRelativePath: ((String) -> Boolean)?,
                onVisitFolder: ((String) -> Unit)?
            ) = stale(inner.snapshot(rootPath, computeContentHashes, skipRelativePath, onVisitFolder))

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, staleSnap, remote).pushLocalChanges(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-download-retry-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
            assertThat(store.getAll("m1").first { it.relativePath == "slk1-download-retry-test.bin" }.sizeBytes)
                .isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_emptyDest_writeEaccesOnExisting_restoresCloudBytes() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17
            )
        )
        val denyingExistingWrite = object : LocalFileSystem by inner {
            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                if (relativePath == "slk1-download-retry-test.bin" &&
                    inner.exists(rootPath, relativePath)
                ) {
                    throw FileNotFoundException("open failed: EACCES (Permission denied)")
                }
                inner.writeFile(rootPath, relativePath, bytes)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, denyingExistingWrite, remote).pushLocalChanges(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-download-retry-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_emptyDest_leftoverOwnerUnreadableEacces_restoresCloudBytes() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17
            )
        )
        val leftoverOwner = object : LocalFileSystem by inner {
            private fun destStillEmpty(rootPath: String, relativePath: String): Boolean =
                relativePath == "slk1-download-retry-test.bin" &&
                    inner.exists(rootPath, relativePath) &&
                    inner.fileLengthBytes(rootPath, relativePath) == 0L

            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                if (destStillEmpty(rootPath, relativePath)) {
                    throw FileNotFoundException("open failed: EACCES (Permission denied)")
                }
                inner.writeFile(rootPath, relativePath, bytes)
            }

            override fun delete(rootPath: String, relativePath: String, isFolder: Boolean) {
                inner.delete(rootPath, relativePath, isFolder)
            }

            override fun exists(rootPath: String, relativePath: String): Boolean =
                inner.exists(rootPath, relativePath)

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)

            override fun canReadMappedFile(rootPath: String, relativePath: String): Boolean {
                if (destStillEmpty(rootPath, relativePath)) return false
                return inner.canReadMappedFile(rootPath, relativePath)
            }
        }
        try {
            SyncEngine(store, leftoverOwner, remote).pushLocalChanges(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-download-retry-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(store.getAll("m1").first { it.relativePath == "slk1-download-retry-test.bin" }.sizeBytes)
                .isEqualTo(17)
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun forcePush_emptyDest_doesNotStampMetaZero() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17
            )
        )
        try {
            SyncEngine(store, inner, remote).forcePushMapping(mapping)
            val row = store.getAll("m1").first { it.relativePath == "slk1-download-retry-test.bin" }
            assertThat(row.sizeBytes).isEqualTo(17)
            assertThat(inner.fileLengthBytes(root, "slk1-download-retry-test.bin")).isEqualTo(17)
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
            assertThat(String(remote.get("locked")!!.bytes!!)).isEqualTo("cloud-180-bytes!!")
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_emptyDest_doesNotUploadZeroOverNonEmptyRemote() = runTest {
        MappedLockedFileRetry.sleepMs = { }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17
            )
        )
        try {
            SyncEngine(store, inner, remote).pushLocalChanges(listOf(mapping))
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
            assertThat(String(remote.get("locked")!!.bytes!!)).isEqualTo("cloud-180-bytes!!")
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_chmod000PresentDest_doesNotRematerializeWhileLocked() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17
            )
        )
        var destDeletes = 0
        val lockedPresent = object : LocalFileSystem by inner {
            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                if (relativePath == "slk1-download-retry-test.bin" &&
                    inner.exists(rootPath, relativePath)
                ) {
                    throw FileNotFoundException("open failed: EACCES (Permission denied)")
                }
                inner.writeFile(rootPath, relativePath, bytes)
            }

            override fun delete(rootPath: String, relativePath: String, isFolder: Boolean) {
                if (relativePath == "slk1-download-retry-test.bin") destDeletes++
                inner.delete(rootPath, relativePath, isFolder)
            }

            override fun exists(rootPath: String, relativePath: String): Boolean =
                inner.exists(rootPath, relativePath)

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? {
                if (relativePath == "slk1-download-retry-test.bin") {
                    throw FileNotFoundException("open failed: EACCES (Permission denied)")
                }
                return inner.fileLengthBytes(rootPath, relativePath)
            }

            override fun canReadMappedFile(rootPath: String, relativePath: String): Boolean {
                if (relativePath == "slk1-download-retry-test.bin") return false
                return inner.canReadMappedFile(rootPath, relativePath)
            }
        }
        try {
            SyncEngine(store, lockedPresent, remote).pushLocalChanges(listOf(mapping))
            assertThat(inner.fileLengthBytes(root, "slk1-download-retry-test.bin")).isEqualTo(0L)
            assertThat(destDeletes).isEqualTo(0)
            assertThat(slept).contains(250L)
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_chmod000ExistsFalseUnreadable_doesNotRematerializeWhileLocked() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("locked", "cloud-root", "slk1-download-retry-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-download-retry-test.bin", ByteArray(0))
        store.upsert(
            meta(
                "locked",
                "slk1-download-retry-test.bin",
                ContentHashUtil.sha256Hex("cloud-180-bytes!!".toByteArray()),
                17
            )
        )
        val hiddenLock = object : LocalFileSystem by inner {
            override fun exists(rootPath: String, relativePath: String): Boolean {
                if (relativePath == "slk1-download-retry-test.bin") return false
                return inner.exists(rootPath, relativePath)
            }

            override fun canReadMappedFile(rootPath: String, relativePath: String): Boolean {
                if (relativePath == "slk1-download-retry-test.bin") return false
                return inner.canReadMappedFile(rootPath, relativePath)
            }

            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (relativePath == "slk1-download-retry-test.bin") {
                    throw FileNotFoundException("open failed: EACCES (Permission denied)")
                }
                return inner.readFile(rootPath, relativePath)
            }

            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                if (relativePath == "slk1-download-retry-test.bin") {
                    throw FileNotFoundException("open failed: EACCES (Permission denied)")
                }
                inner.writeFile(rootPath, relativePath, bytes)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? {
                if (relativePath == "slk1-download-retry-test.bin") return 0L
                return inner.fileLengthBytes(rootPath, relativePath)
            }
        }
        try {
            SyncEngine(store, hiddenLock, remote).pushLocalChanges(listOf(mapping))
            assertThat(inner.fileLengthBytes(root, "slk1-download-retry-test.bin")).isEqualTo(0L)
            assertThat(slept).contains(250L)
            assertThat(remote.get("locked")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_missingDest_writeEacces_rematerializesWithoutLockSleep() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("gone", "cloud-root", "slk1-miss-path-test.bin", "cloud-180-bytes!!".toByteArray())
        store.upsert(
            meta(
                "gone",
                "slk1-miss-path-test.bin",
                "",
                17
            ).copy(syncPhase = ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhaseTransferring)
        )
        var missWrites = 0
        val missingThenEacces = object : LocalFileSystem by inner {
            override fun exists(rootPath: String, relativePath: String): Boolean =
                inner.exists(rootPath, relativePath)

            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                if (relativePath == "slk1-miss-path-test.bin" &&
                    !inner.exists(rootPath, relativePath)
                ) {
                    missWrites++
                    if (missWrites == 1) {
                        throw FileNotFoundException(
                            "/map/slk1-miss-path-test.bin: open failed: EACCES (Permission denied)"
                        )
                    }
                }
                inner.writeFile(rootPath, relativePath, bytes)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, missingThenEacces, remote).pushLocalChanges(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-miss-path-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(slept).isEmpty()
            assertThat(remote.get("gone")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_missingDest_writeEexist_rematerializesWithoutLockSleep() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("gone", "cloud-root", "slk1-miss-path-test.bin", "cloud-180-bytes!!".toByteArray())
        store.upsert(
            meta(
                "gone",
                "slk1-miss-path-test.bin",
                "",
                17
            ).copy(syncPhase = ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhaseTransferring)
        )
        var missWrites = 0
        val missingThenEexist = object : LocalFileSystem by inner {
            override fun exists(rootPath: String, relativePath: String): Boolean =
                inner.exists(rootPath, relativePath)

            override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
                if (relativePath == "slk1-miss-path-test.bin" &&
                    !inner.exists(rootPath, relativePath)
                ) {
                    missWrites++
                    if (missWrites == 1) {
                        throw FileNotFoundException(
                            "/map/slk1-miss-path-test.bin: open failed: EEXIST (File exists)"
                        )
                    }
                }
                inner.writeFile(rootPath, relativePath, bytes)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, missingThenEexist, remote).pushLocalChanges(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-miss-path-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(slept).isEmpty()
            assertThat(remote.get("gone")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_missingDest_hiddenLeftoverRemote_rematerializesLiveKidWithoutLockSleep() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("leftover-hid", "cloud-root", "slk1-miss-path-test.bin", "old-hidden-bytes!".toByteArray())
        remote.hide("leftover-hid")
        remote.seedFile("live-kid", "cloud-root", "slk1-miss-path-test.bin", "cloud-180-bytes!!".toByteArray())
        store.upsert(
            meta(
                "leftover-hid",
                "slk1-miss-path-test.bin",
                "",
                17
            ).copy(syncPhase = ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhaseTransferring)
        )
        // FileBytes resume reconstructs Cloud from sqlite leftover id, so AutoPush walk
        // cannot heal via live-kid Added. rematerializeSmallMaps is the healer.
        val resumeStore = MappedSyncResumeCursorStore.memory()
        resumeStore.save(
            MappedSyncResumeCursor(
                mappingId = "m1",
                step = MappedSyncPipelineStep.FileBytes,
                complete = false
            )
        )
        try {
            SyncEngine(store, inner, remote, resumeStore = resumeStore)
                .pushLocalChanges(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-miss-path-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(slept).isEmpty()
            assertThat(store.getAll("m1").first { it.relativePath == "slk1-miss-path-test.bin" }.remoteId)
                .isEqualTo("live-kid")
            assertThat(remote.get("live-kid")!!.bytes!!.size).isEqualTo(17)
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_missingDest_hiddenLeftover_siblingFileBytesUnfinished_rematerializesLiveKidWithoutLockSleep() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val notesRoot = "/local/notes"
        val notes = SyncMapping("m-notes", "cloud-notes", notesRoot, "ProtoLinkNotes")
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-notes", "user", "ProtoLinkNotes")
        remote.seedFile("notes-lock", "cloud-notes", "notes-lock.html", "notes-v1".toByteArray())
        inner.writeFile(notesRoot, "notes-lock.html", "notes-v2-longer".toByteArray())
        store.upsert(
            SyncItemMeta(
                mappingId = notes.id,
                remoteId = "notes-lock",
                parentRemoteId = "cloud-notes",
                relativePath = "notes-lock.html",
                isFolder = false,
                sizeBytes = 16,
                contentHash = ContentHashUtil.sha256Hex("notes-v2-longer".toByteArray()),
                remoteUpdateTime = Instant.parse("2026-12-31T15:49:14Z")
            )
        )
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("leftover-hid", "cloud-root", "slk1-miss-path-test.bin", "old-hidden-bytes!".toByteArray())
        remote.hide("leftover-hid")
        remote.seedFile("live-kid", "cloud-root", "slk1-miss-path-test.bin", "cloud-180-bytes!!".toByteArray())
        store.upsert(
            meta(
                "leftover-hid",
                "slk1-miss-path-test.bin",
                "",
                17
            ).copy(syncPhase = ru.protolink.communicator.sync.model.CloudItemSyncStatus.PhaseTransferring)
        )
        val resumeStore = MappedSyncResumeCursorStore.memory()
        resumeStore.save(
            MappedSyncResumeCursor(
                mappingId = notes.id,
                step = MappedSyncPipelineStep.FileBytes,
                complete = false
            )
        )
        var notesReads = 0
        val lockingNotes = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (rootPath == notesRoot && relativePath == "notes-lock.html") {
                    notesReads++
                    throw IOException("file busy")
                }
                return inner.readFile(rootPath, relativePath)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, lockingNotes, remote, resumeStore = resumeStore)
                .pushLocalChanges(listOf(mapping, notes))
            assertThat(String(inner.readFile(root, "slk1-miss-path-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(inner.exists(root, "slk1-miss-path-test.bin")).isTrue()
            assertThat(store.getAll("m1").first { it.relativePath == "slk1-miss-path-test.bin" }.remoteId)
                .isEqualTo("live-kid")
            assertThat(remote.get("live-kid")!!.bytes!!.size).isEqualTo(17)
            assertThat(resumeStore.tryGetUnsettled(notes.id)?.step)
                .isEqualTo(MappedSyncPipelineStep.FileBytes)
            assertThat(notesReads).isAtLeast(1)
            assertThat(slept).isNotEmpty()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_landedMissingDest_hiddenLeftover_rematerializesLiveKidWithoutNdr1Skip() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        val planted = "planted-180-bytes".toByteArray()
        val liveBytes = "cloud-180-bytes!!".toByteArray()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("leftover-hid", "cloud-root", "slk1-miss-path-test.bin", planted)
        inner.writeFile(root, "slk1-miss-path-test.bin", planted)
        store.upsert(
            meta(
                "leftover-hid",
                "slk1-miss-path-test.bin",
                ContentHashUtil.sha256Hex(planted),
                planted.size.toLong()
            ).copy(syncPhase = CloudItemSyncStatus.PhaseSynced)
        )
        remote.hide("leftover-hid")
        remote.seedFile("live-kid", "cloud-root", "slk1-miss-path-test.bin", liveBytes)
        inner.delete(root, "slk1-miss-path-test.bin", false)
        try {
            SyncEngine(store, inner, remote).pushLocalChanges(listOf(mapping))
            assertThat(String(inner.readFile(root, "slk1-miss-path-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(slept).isEmpty()
            assertThat(store.getAll("m1").first { it.relativePath == "slk1-miss-path-test.bin" }.remoteId)
                .isEqualTo("live-kid")
            assertThat(store.tombstones.contains("m1", "slk1-miss-path-test.bin", "live-kid")).isFalse()
            assertThat(remote.get("live-kid")!!.bytes!!.contentEquals(liveBytes)).isTrue()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun pushLocal_landedMissingDest_hiddenLeftover_siblingFileBytesUnfinished_rematerializesLiveKid() = runTest {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val notesRoot = "/local/notes"
        val notes = SyncMapping("m-notes", "cloud-notes", notesRoot, "ProtoLinkNotes")
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-notes", "user", "ProtoLinkNotes")
        remote.seedFile("notes-lock", "cloud-notes", "notes-lock.html", "notes-v1".toByteArray())
        inner.writeFile(notesRoot, "notes-lock.html", "notes-v2-longer".toByteArray())
        store.upsert(
            SyncItemMeta(
                mappingId = notes.id,
                remoteId = "notes-lock",
                parentRemoteId = "cloud-notes",
                relativePath = "notes-lock.html",
                isFolder = false,
                sizeBytes = 16,
                contentHash = ContentHashUtil.sha256Hex("notes-v2-longer".toByteArray()),
                remoteUpdateTime = Instant.parse("2026-12-31T15:49:14Z")
            )
        )
        val planted = "planted-180-bytes".toByteArray()
        val liveBytes = "cloud-180-bytes!!".toByteArray()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("leftover-hid", "cloud-root", "slk1-miss-path-test.bin", planted)
        inner.writeFile(root, "slk1-miss-path-test.bin", planted)
        store.upsert(
            meta(
                "leftover-hid",
                "slk1-miss-path-test.bin",
                ContentHashUtil.sha256Hex(planted),
                planted.size.toLong()
            ).copy(syncPhase = CloudItemSyncStatus.PhaseSynced)
        )
        remote.hide("leftover-hid")
        remote.seedFile("live-kid", "cloud-root", "slk1-miss-path-test.bin", liveBytes)
        inner.delete(root, "slk1-miss-path-test.bin", false)
        val resumeStore = MappedSyncResumeCursorStore.memory()
        resumeStore.save(
            MappedSyncResumeCursor(
                mappingId = notes.id,
                step = MappedSyncPipelineStep.FileBytes,
                complete = false
            )
        )
        var notesReads = 0
        val lockingNotes = object : LocalFileSystem by inner {
            override fun readFile(rootPath: String, relativePath: String): ByteArray {
                if (rootPath == notesRoot && relativePath == "notes-lock.html") {
                    notesReads++
                    throw IOException("file busy")
                }
                return inner.readFile(rootPath, relativePath)
            }

            override fun fileLengthBytes(rootPath: String, relativePath: String): Long? =
                inner.fileLengthBytes(rootPath, relativePath)
        }
        try {
            SyncEngine(store, lockingNotes, remote, resumeStore = resumeStore)
                .pushLocalChanges(listOf(mapping, notes))
            assertThat(String(inner.readFile(root, "slk1-miss-path-test.bin")))
                .isEqualTo("cloud-180-bytes!!")
            assertThat(store.getAll("m1").first { it.relativePath == "slk1-miss-path-test.bin" }.remoteId)
                .isEqualTo("live-kid")
            assertThat(store.tombstones.contains("m1", "slk1-miss-path-test.bin", "live-kid")).isFalse()
            assertThat(resumeStore.tryGetUnsettled(notes.id)?.step)
                .isEqualTo(MappedSyncPipelineStep.FileBytes)
            assertThat(notesReads).isAtLeast(1)
            assertThat(slept).isNotEmpty()
        } finally {
            SyncEngine.mapRootRelistLagMs = prevLag
        }
    }

    @Test
    fun forcePush_presentFixture_rebindsHiddenLeftoverRemoteToLiveKid() = runTest {
        val prevLag = SyncEngine.mapRootRelistLagMs
        SyncEngine.mapRootRelistLagMs = 0L
        val store = InMemoryMetadataStore()
        val inner = InMemoryFileSystem()
        val remote = InMemoryRemoteCloud()
        remote.seedFolder("cloud-root", "user", "User_Test_1")
        remote.seedFile("leftover-hid", "cloud-root", "slk1-miss-path-test.bin", "old-hidden-bytes!".toByteArray())
        remote.hide("leftover-hid")
        remote.seedFile("live-kid", "cloud-root", "slk1-miss-path-test.bin", "cloud-180-bytes!!".toByteArray())
        inner.writeFile(root, "slk1-miss-path-test.bin", "local-fixture-180!".toByteArray())
        store.upsert(
            meta(
                "leftover-hid",
                "slk1-miss-path-test.bin",
                ContentHashUtil.sha256Hex("local-fixture-180!".toByteArray()),
                18
            )
        )
        try {
            SyncEngine(store, inner, remote).forcePushMapping(mapping)
            assertThat(store.getAll("m1").first { it.relativePath == "slk1-miss-path-test.bin" }.remoteId)
                .isEqualTo("live-kid")
            assertThat(String(remote.get("live-kid")!!.bytes!!)).isEqualTo("local-fixture-180!")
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
