package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException

/** SLK1: mapped byte IO sleeps 250/500/1000 ms and retries a busy/locked file (4 I/O attempts). */
class MappedLockedFileRetryTest {
    @After
    fun restoreSleeper() {
        MappedLockedFileRetry.sleepMs = { Thread.sleep(it) }
        MappedLockedFileRetry.waitHook = null
    }

    @Test
    fun lockClass_isNotMissingPath() {
        assertThat(SyncMissingLocalPath.isMissing(IOException("EBUSY"))).isFalse()
        assertThat(SyncLockedFile.isLocked(IOException("EBUSY"))).isTrue()
        assertThat(SyncLockedFile.isLocked(FileNotFoundException("gone"))).isFalse()
        assertThat(SyncLockedFile.isLocked(IllegalStateException("Missing locked.txt"))).isFalse()
        val eacces = FileNotFoundException("open failed: EACCES (Permission denied)")
        assertThat(SyncMissingLocalPath.isMissing(eacces)).isFalse()
        assertThat(SyncLockedFile.isLocked(eacces)).isTrue()
        val perm = FileNotFoundException("/sdcard/map/slk1-upload-retry-test.bin: open failed: EACCES (Permission denied)")
        assertThat(SyncMissingLocalPath.isMissing(perm)).isFalse()
        assertThat(SyncLockedFile.isLocked(perm)).isTrue()
        assertThat(SyncMissingLocalPath.isMissing(FileNotFoundException("open failed: ENOENT (No such file or directory)"))).isTrue()
        assertThat(SyncMissingLocalPath.isMissing(FileNotFoundException("open failed: EEXIST (File exists)"))).isFalse()
    }

    @Test
    fun eaccesFileNotFound_retriesAfterSleepAndSucceeds() {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        var attempts = 0
        val bytes = MappedLockedFileRetry.run("slk1-upload-retry-test.bin") {
            attempts++
            if (attempts < 2) {
                throw FileNotFoundException("open failed: EACCES (Permission denied)")
            }
            byteArrayOf(7, 8, 9)
        }
        assertThat(bytes).isEqualTo(byteArrayOf(7, 8, 9))
        assertThat(attempts).isEqualTo(2)
        assertThat(slept).containsExactly(250L)
    }

    @Test
    fun stillEaccesAfterBound_throwsAfterFourAttemptsAndSleeps() {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        var attempts = 0
        val thrown = runCatching {
            MappedLockedFileRetry.run("slk1-download-retry-test.bin") {
                attempts++
                throw FileNotFoundException("open failed: EACCES (Permission denied)")
            }
        }.exceptionOrNull()
        assertThat(thrown).isInstanceOf(FileNotFoundException::class.java)
        assertThat(thrown!!.message).contains("EACCES")
        assertThat(attempts).isEqualTo(4)
        assertThat(slept).containsExactly(250L, 500L, 1000L).inOrder()
    }

    @Test
    fun missingPath_throwsWithoutLockSleep() {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        var attempts = 0
        val gone = runCatching {
            MappedLockedFileRetry.run("gone.bin") {
                attempts++
                throw FileNotFoundException("gone.bin")
            }
        }.exceptionOrNull()
        assertThat(gone).isInstanceOf(FileNotFoundException::class.java)
        assertThat(gone!!.message).isEqualTo("gone.bin")
        assertThat(attempts).isEqualTo(1)
        assertThat(slept).isEmpty()

        attempts = 0
        val enoent = runCatching {
            MappedLockedFileRetry.run("gone.bin") {
                attempts++
                throw FileNotFoundException("open failed: ENOENT (No such file or directory)")
            }
        }.exceptionOrNull()
        assertThat(enoent).isInstanceOf(FileNotFoundException::class.java)
        assertThat(enoent!!.message).contains("ENOENT")
        assertThat(attempts).isEqualTo(1)
        assertThat(slept).isEmpty()
    }

    @Test
    fun lockedThenReleased_retriesAfterSleepAndSucceeds() {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        var attempts = 0
        val bytes = MappedLockedFileRetry.run("locked.bin") {
            attempts++
            if (attempts < 2) throw IOException("file busy")
            byteArrayOf(4, 5, 6)
        }
        assertThat(bytes).isEqualTo(byteArrayOf(4, 5, 6))
        assertThat(attempts).isEqualTo(2)
        assertThat(slept).containsExactly(250L)
    }

    @Test
    fun stillLockedAfterBound_throwsAfterFourAttemptsAndSleeps() {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        var attempts = 0
        val thrown = runCatching {
            MappedLockedFileRetry.run("locked.bin") {
                attempts++
                throw IOException("sharing violation")
            }
        }.exceptionOrNull()
        assertThat(thrown).isInstanceOf(IOException::class.java)
        assertThat(thrown!!.message).isEqualTo("sharing violation")
        assertThat(attempts).isEqualTo(4)
        assertThat(slept).containsExactly(250L, 500L, 1000L).inOrder()
    }

    @Test
    fun formatStatus_lockedWait_keepsSps1LineAndNamesFile() {
        val live = MappedSyncLiveStatus(
            "User_Test_1",
            MappedSyncPipelineStep.FileBytes,
            "index.html",
            MappedSyncByteDirection.Download,
            "films",
            "index.html"
        )
        assertThat(MappedSyncStatusFormat.formatStatus(live))
            .isEqualTo("Syncing User_Test_1 · films · file bytes · download · index.html · locked · index.html")
        assertThat(MappedSyncStatusFormat.formatStatus(live).startsWith("Syncing")).isTrue()
    }
}
