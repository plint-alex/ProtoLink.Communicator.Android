package ru.protolink.communicator.data

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafPrimaryPathTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun resolve_primaryDocumentsTree_toEmulatedPath() {
        val tree = Uri.parse(
            "content://com.android.externalstorage.documents/tree/" +
                "primary%3ADocuments%2FMyNotesFolder%2Fmynotesfolder"
        )
        // JVM/Windows File may prefix a drive letter; device uses absolute /storage/….
        fun norm(p: String?) = p?.replace('\\', '/')?.trimStart('D', 'd', ':')
        val root = SafPrimaryPath.tryResolve(tree)
        assertThat(norm(root?.absolutePath))
            .endsWith("/storage/emulated/0/Documents/MyNotesFolder/mynotesfolder")
        val child = SafPrimaryPath.tryResolve(tree, "at-sync-threeway-upload-test/readme-test.txt")
        assertThat(norm(child?.absolutePath)).endsWith(
            "/storage/emulated/0/Documents/MyNotesFolder/mynotesfolder/" +
                "at-sync-threeway-upload-test/readme-test.txt"
        )
    }

    @Test
    fun resolve_nonPrimary_returnsNull() {
        val tree = Uri.parse("content://com.android.externalstorage.documents/tree/ABCD-EFGH%3ANotes")
        assertThat(SafPrimaryPath.tryResolve(tree)).isNull()
    }

    @Test
    fun listChildNames_seesNestedAdbStyleFixture() {
        // Win File.Exists parity for shell creates: merge must not depend on listFiles alone.
        val root = tmp.newFolder("mynotesfolder")
        val fixture = java.io.File(root, "at-sync-threeway-upload-test-20261121").also { it.mkdirs() }
        java.io.File(fixture, "readme-test.txt").writeText("hello")
        val names = SafPrimaryPath.listChildNames(root)
        assertThat(names.map { it.lowercase() }).contains("at-sync-threeway-upload-test-20261121")
        assertThat(SafPrimaryPath.listChildNames(fixture).map { it.lowercase() })
            .contains("readme-test.txt")
    }

    @Test
    fun listChildNames_includesFilesBesideFolders() {
        // MSC3: folder-only File.list must not hide sibling files (Os.listdir / Files.list union).
        val root = tmp.newFolder("msc3-list-root")
        java.io.File(root, "agents").mkdirs()
        java.io.File(root, "sibling-keep-msc3-test.txt").writeText("keep")
        java.io.File(java.io.File(root, "agents"), "index.html").writeText("page")
        val names = SafPrimaryPath.listChildNames(root).map { it.lowercase() }
        assertThat(names).contains("agents")
        assertThat(names).contains("sibling-keep-msc3-test.txt")
        assertThat(SafPrimaryPath.listChildNames(java.io.File(root, "agents")).map { it.lowercase() })
            .contains("index.html")
    }

    @Test
    fun isAccessDenied_eaccesAndPermissionDenied() {
        assertThat(
            SafPrimaryPath.isAccessDenied(
                java.io.FileNotFoundException("open failed: EACCES (Permission denied)")
            )
        ).isTrue()
        assertThat(SafPrimaryPath.isAccessDenied(java.io.IOException("disk full"))).isFalse()
    }

    @Test
    fun destPresentForWrite_listedNameCountsWhenExists() {
        val file = tmp.newFile("listed-empty-dest.bin")
        file.writeBytes(ByteArray(0))
        assertThat(SafPrimaryPath.destPresentForWrite(file)).isTrue()
        file.delete()
        assertThat(SafPrimaryPath.destPresentForWrite(file)).isFalse()
    }

    @Test
    fun mappedDestUnreadableLock_chmod660Unreadable_isNotLock() {
        val file = tmp.newFile("slk1-leftover-owner.bin")
        file.writeBytes(ByteArray(0))
        file.setReadable(false, false)
        file.setWritable(false, false)
        val mode = SafPrimaryPath.destModeBits(file)
        if (mode != null && (mode and 0x1FF) != 0 && !file.canRead()) {
            assertThat(SafPrimaryPath.mappedDestUnreadableLock(file)).isFalse()
        }
        file.setReadable(true, false)
        file.setWritable(true, false)
    }

    @Test
    fun writeBytesOverwrite_presentUnreadableDest_throwsLockWithoutReplace() {
        val file = tmp.newFile("slk1-download-retry-test.bin")
        file.writeBytes(ByteArray(0))
        file.setReadable(false, false)
        file.setWritable(false, false)
        val thrown = runCatching {
            SafPrimaryPath.writeBytesOverwrite(file, "cloud-180-bytes!!".toByteArray())
        }.exceptionOrNull()
        if (!file.canRead()) {
            assertThat(thrown).isNotNull()
            assertThat(SafPrimaryPath.isAccessDenied(thrown!!)).isTrue()
            assertThat(file.length()).isEqualTo(0L)
        }
        file.setReadable(true, false)
        file.setWritable(true, false)
    }

    @Test
    fun writeBytesOverwrite_recreatesAfterGoneLocal() {
        val file = tmp.newFile("kid_cloudonly_test.txt")
        file.writeText("old")
        file.delete()
        SafPrimaryPath.writeBytesOverwrite(file, "cloud-bytes".toByteArray())
        assertThat(file.readText()).isEqualTo("cloud-bytes")
        SafPrimaryPath.writeBytesOverwrite(file, "cloud-bytes-2".toByteArray())
        assertThat(file.readText()).isEqualTo("cloud-bytes-2")
    }

    @Test
    fun isAlreadyExists_eexistAndFileExists() {
        assertThat(
            SafPrimaryPath.isAlreadyExists(
                java.io.FileNotFoundException("open failed: EEXIST (File exists)")
            )
        ).isTrue()
        assertThat(SafPrimaryPath.isAlreadyExists(java.io.IOException("disk full"))).isFalse()
    }

    @Test
    fun writeBytesOverwrite_eexistWhenDestGone_landsBytesOnRecoveryCreate() {
        // AT-SLK1-5: first MediaProvider EEXIST after FUSE-first rm must not leak.
        val file = java.io.File(tmp.root, "slk1-miss-path-test.bin")
        var writes = 0
        SafPrimaryPath.writeBytesOverwrite(file, "cloud-180-bytes!!".toByteArray()) { dest, bytes ->
            writes++
            if (writes == 1) {
                throw java.io.FileNotFoundException(
                    "${dest.absolutePath}: open failed: EEXIST (File exists)"
                )
            }
            dest.writeBytes(bytes)
        }
        assertThat(file.readText()).isEqualTo("cloud-180-bytes!!")
        assertThat(writes).isAtLeast(2)
    }

    @Test
    fun writeBytesOverwrite_secondEexistOnRecoveryCreate_stillLandsBytes() {
        // Live 1.2.96: recovery create after first EEXIST can throw EEXIST again.
        val file = java.io.File(tmp.root, "slk1-miss-path-test.bin")
        var writes = 0
        SafPrimaryPath.writeBytesOverwrite(file, "cloud-180-bytes!!".toByteArray()) { dest, bytes ->
            writes++
            if (writes <= 2) {
                throw java.io.FileNotFoundException(
                    "${dest.absolutePath}: open failed: EEXIST (File exists)"
                )
            }
            dest.writeBytes(bytes)
        }
        assertThat(file.readText()).isEqualTo("cloud-180-bytes!!")
        assertThat(writes).isAtLeast(3)
    }

    @Test
    fun flushListing_nonPrimary_isNoOp() {
        val tree = Uri.parse("content://com.android.externalstorage.documents/tree/ABCD-EFGH%3ANotes")
        SafPrimaryPath.flushListing(RuntimeEnvironment.getApplication(), tree)
    }

    @Test
    fun flushListing_nestedWaitZero_returnsImmediately() {
        // Per-dir 1.5s await starved Force on MyNotesFolder — nested must not block.
        val tree = Uri.parse(
            "content://com.android.externalstorage.documents/tree/" +
                "primary%3ADocuments%2FMyNotesFolder%2Fmynotesfolder"
        )
        val started = System.nanoTime()
        SafPrimaryPath.flushListing(
            RuntimeEnvironment.getApplication(),
            tree,
            relativePath = "at-sync-threeway-upload-test",
            waitMs = SafPrimaryPath.FLUSH_WAIT_NESTED_MS
        )
        val elapsedMs = (System.nanoTime() - started) / 1_000_000L
        assertThat(elapsedMs).isLessThan(500L)
    }
}
