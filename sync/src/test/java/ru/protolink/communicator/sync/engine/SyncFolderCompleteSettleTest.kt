package ru.protolink.communicator.sync.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncFolderCompleteSettleTest {
    @Test
    fun countUnsetLocalPaths_ignoresPathsAlreadyInMeta() {
        val local = listOf("a", "a/b", "a/b/file.txt", "orphan.txt")
        val meta = listOf("a", "a/b")
        assertEquals(2, SyncFolderCompleteSettle.countUnsetLocalPaths(local, meta))
    }

    @Test
    fun boundMetaRelativePaths_ignoresUnboundLocalOnlyRows() {
        val meta = listOf(
            ru.protolink.communicator.sync.model.SyncItemMeta("m", "bound-id", "p", "bound.txt", false, 1),
            ru.protolink.communicator.sync.model.SyncItemMeta(
                "m", "00000000-0000-0000-0000-000000000000", "p", "unbound.txt", false, 1
            )
        )
        val bound = SyncFolderCompleteSettle.boundMetaRelativePaths(meta)
        assertEquals(listOf("bound.txt"), bound)
        assertEquals(
            1,
            SyncFolderCompleteSettle.countUnsetLocalPaths(listOf("bound.txt", "unbound.txt"), bound)
        )
    }

    @Test
    fun shouldRunAnotherPass_continuesWhenAppliedUnlockedChildren() {
        val last = SyncFolderCompleteSettle.PassResult(applied = 1, remainingUnsetLocal = 2, retriableSkips = 0)
        assertTrue(SyncFolderCompleteSettle.shouldRunAnotherPass(1, last))
    }

    @Test
    fun shouldRunAnotherPass_oneRetriableListingRetryOnly() {
        val stagnant = SyncFolderCompleteSettle.PassResult(
            applied = 0, remainingUnsetLocal = 3, retriableSkips = 2
        )
        assertTrue(SyncFolderCompleteSettle.shouldRunAnotherPass(1, stagnant))
        assertFalse(SyncFolderCompleteSettle.shouldRunAnotherPass(2, stagnant))
    }

    @Test
    fun shouldRunAnotherPass_wouldCollapseOnlyDoesNotLoop() {
        val collapseOnly = SyncFolderCompleteSettle.PassResult(
            applied = 0, remainingUnsetLocal = 2, retriableSkips = 0
        )
        assertFalse(SyncFolderCompleteSettle.shouldRunAnotherPass(1, collapseOnly))
    }
}
