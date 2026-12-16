package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** SMP1 Phase 2: cadenced status updates coalesce overlapping rebuild requests. */
class FolderTreeStatusCadenceTest {
    @Test
    fun run_coalescesOverlappingRequests_intoFollowUpPass() {
        val busy = booleanArrayOf(false)
        val queued = booleanArrayOf(false)
        var runs = 0
        var nestedQueued = false

        FolderTreeStatusCadence.run(busy, queued) {
            runs++
            if (!nestedQueued) {
                nestedQueued = true
                FolderTreeStatusCadence.run(busy, queued) { runs++ }
                assertThat(queued[0]).isTrue()
                assertThat(runs).isEqualTo(1)
            }
        }

        assertThat(busy[0]).isFalse()
        assertThat(queued[0]).isFalse()
        assertThat(runs).isEqualTo(2)
    }

    @Test
    fun run_idle_runsOnce() {
        val busy = booleanArrayOf(false)
        val queued = booleanArrayOf(false)
        var runs = 0
        FolderTreeStatusCadence.run(busy, queued) { runs++ }
        assertThat(runs).isEqualTo(1)
        assertThat(busy[0]).isFalse()
        assertThat(queued[0]).isFalse()
    }
}
