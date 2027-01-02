package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import ru.protolink.communicator.sync.model.FsEntry
import ru.protolink.communicator.sync.ports.LocalFileSystem
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

/** FTI1 / AT-FTI1-1 / AT-FTI1-5: mapped SAF listing stays off the caller thread; missing path soft-fails. */
class MappedSafUiListingTest {
    @Test
    fun listImmediateSoft_missingPath_returnsEmptyWithoutThrowing() = runBlocking {
        val fs = FakeFs(throwMissing = true)
        val kids = MappedSafUiListing.listImmediateSoft(fs, "content://tree", "at_sps1_parent_test")
        assertThat(kids).isEmpty()
    }

    @Test
    fun listImmediateSoft_runsOffCallerThread() = runBlocking {
        val listedOn = AtomicReference<Thread>()
        val fs = FakeFs(onList = { listedOn.set(Thread.currentThread()) })
        MappedSafUiListing.listImmediateSoft(fs, "content://tree", "")
        assertThat(listedOn.get()).isNotNull()
        assertThat(listedOn.get()).isNotSameInstanceAs(Thread.currentThread())
    }

    @Test
    fun listImmediateSoft_returnsListedKids() = runBlocking {
        val fs = FakeFs()
        fs.folders.add("child")
        val kids = MappedSafUiListing.listImmediateSoft(fs, "root", "")
        assertThat(kids.map { it.relativePath }).contains("child")
    }

    @Test
    fun listChildrenSoft_missingPath_returnsEmptyWithoutThrowing() = runBlocking {
        val entries = MappedSafUiListing.listChildrenSoft<String> {
            throw FileNotFoundException("at_sps1_parent_test")
        }
        assertThat(entries).isEmpty()
    }

    @Test
    fun listImmediateSoft_eacces_rethrowsLockClass() = runBlocking {
        val fs = FakeFs(throwEacces = true)
        val thrown = runCatching {
            MappedSafUiListing.listImmediateSoft(fs, "content://tree", "locked.bin")
        }.exceptionOrNull()
        assertThat(thrown).isInstanceOf(FileNotFoundException::class.java)
        assertThat(thrown!!.message).contains("EACCES")
    }

    @Test
    fun listChildrenSoft_eacces_rethrowsLockClass() = runBlocking {
        val thrown = runCatching {
            MappedSafUiListing.listChildrenSoft<String> {
                throw FileNotFoundException("open failed: EACCES (Permission denied)")
            }
        }.exceptionOrNull()
        assertThat(thrown).isInstanceOf(FileNotFoundException::class.java)
        assertThat(thrown!!.message).contains("EACCES")
    }

    @Test
    fun listChildrenSoft_runsOffCallerThread() = runBlocking {
        val listedOn = AtomicReference<Thread>()
        MappedSafUiListing.listChildrenSoft {
            listedOn.set(Thread.currentThread())
            emptyList<String>()
        }
        assertThat(listedOn.get()).isNotNull()
        assertThat(listedOn.get()).isNotSameInstanceAs(Thread.currentThread())
    }

    private class FakeFs(
        private val throwMissing: Boolean = false,
        private val throwEacces: Boolean = false,
        private val onList: (() -> Unit)? = null
    ) : LocalFileSystem {
        val folders = ConcurrentHashMap.newKeySet<String>()
        val files = ConcurrentHashMap<String, ByteArray>()

        override fun snapshot(
            rootPath: String,
            computeContentHashes: Boolean,
            skipRelativePath: ((String) -> Boolean)?
        ): List<FsEntry> = emptyList()

        override fun listImmediate(rootPath: String, relativePath: String): List<FsEntry> {
            onList?.invoke()
            if (throwEacces) throw FileNotFoundException("open failed: EACCES (Permission denied)")
            if (throwMissing) throw FileNotFoundException(relativePath)
            return folders.map { FsEntry(it, true, 0) }
        }

        override fun createDirectory(rootPath: String, relativePath: String) {
            folders.add(relativePath)
        }

        override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
            files[relativePath] = bytes
        }

        override fun readFile(rootPath: String, relativePath: String): ByteArray =
            files[relativePath] ?: throw FileNotFoundException(relativePath)

        override fun delete(rootPath: String, relativePath: String, isFolder: Boolean) = Unit

        override fun move(rootPath: String, fromRelative: String, toRelative: String, isFolder: Boolean) = Unit

        override fun exists(rootPath: String, relativePath: String): Boolean =
            folders.contains(relativePath) || files.containsKey(relativePath)
    }
}
