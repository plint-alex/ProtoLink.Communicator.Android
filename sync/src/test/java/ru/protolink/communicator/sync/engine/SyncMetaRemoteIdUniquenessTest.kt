package ru.protolink.communicator.sync.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import ru.protolink.communicator.sync.model.SyncItemMeta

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

    @Test
    fun conflictingRows_listsGhostPeersForMsr1Release() {
        val id = "45103757-b713-4304-a6d7-b81339f96869"
        val mapping = "map-msr1"
        val existing = listOf(
            SyncItemMeta(
                mappingId = mapping,
                remoteId = id,
                parentRemoteId = mapRoot,
                relativePath = "old/ghost.txt",
                isFolder = false,
                sizeBytes = 0
            ),
            SyncItemMeta(
                mappingId = mapping,
                remoteId = "other-id",
                parentRemoteId = mapRoot,
                relativePath = "other.txt",
                isFolder = false,
                sizeBytes = 0
            )
        )
        val peers = SyncMetaRemoteIdUniqueness.conflictingRows(
            existing, mapping, "new/path.txt", id
        )
        assertThat(peers).hasSize(1)
        assertThat(peers[0].relativePath).isEqualTo("old/ghost.txt")
        assertThat(
            SyncMetaRemoteIdUniqueness.conflictingRows(existing, mapping, "old/ghost.txt", id)
        ).isEmpty()
    }
}
