package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SyncMetaRemoteIdUniquenessTest {

    private val mapRoot = "756506b1-fe65-4121-8bc4-448acc5c3b16"
    private val parent = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"

    @Test
    fun resolveCreateParentId_emptyParent_usesMapRoot() {
        assertThat(
            SyncMetaRemoteIdUniqueness.resolveCreateParentId(mapRoot, "", null)
        ).isEqualTo(mapRoot)
        assertThat(
            SyncMetaRemoteIdUniqueness.resolveCreateParentId(mapRoot, "", parent)
        ).isEqualTo(mapRoot)
    }

    @Test
    fun resolveCreateParentId_nestedMissing_doesNotHoistToMapRoot() {
        // Flatten-to-root regression: nested rename/create must never fall back to map root
        // when parent meta is missing (?: cloudFolderId hoist class).
        assertThat(
            SyncMetaRemoteIdUniqueness.resolveCreateParentId(
                mapRoot, "child/nested", null
            )
        ).isNull()
        assertThat(
            SyncMetaRemoteIdUniqueness.resolveCreateParentId(
                mapRoot, "child/nested", ""
            )
        ).isNull()
        assertThat(
            SyncMetaRemoteIdUniqueness.resolveCreateParentId(
                mapRoot, "child", "   "
            )
        ).isNull()
    }

    @Test
    fun resolveCreateParentId_nestedResolved_returnsParent() {
        assertThat(
            SyncMetaRemoteIdUniqueness.resolveCreateParentId(
                mapRoot, "protolink.ru/agents/roles/frontend-developer", parent
            )
        ).isEqualTo(parent)
    }
}
