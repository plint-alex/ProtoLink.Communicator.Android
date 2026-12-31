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
    }

    @Test
    fun missingPath_throwsWithoutLockSleep() {
        val slept = mutableListOf<Long>()
        MappedLockedFileRetry.sleepMs = { slept.add(it) }
        var attempts = 0
        try {
            MappedLockedFileRetry.run("gone.bin") {
                attempts++
                throw FileNotFoundException("gone.bin")
            }
            throw AssertionError("missing path must throw")
        } catch (e: FileNotFoundException) {
            assertThat(e.message).isEqualTo("gone.bin")
        }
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
        try {
            MappedLockedFileRetry.run("locked.bin") {
                attempts++
                throw IOException("sharing violation")
            }
            throw AssertionError("still-locked must throw after bound")
        } catch (e: IOException) {
            assertThat(e.message).isEqualTo("sharing violation")
        }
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
