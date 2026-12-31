package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.UUID

class FolderTreeLocalStoreTest {
    @Test
    fun tryResolve_unknownWhenNoStoreSource() {
        val result = FolderTreeLocalStore.tryResolveFolderKids(
            listingCachePresent = false,
            listingKids = null,
            metaKnown = false,
            metaKids = null,
            diskFolderKids = null
        )
        assertThat(result.known).isFalse()
        assertThat(result.folderKids).isEmpty()
    }

    @Test
    fun tryResolve_listingCacheKnownEmptyIsLeaf() {
        val result = FolderTreeLocalStore.tryResolveFolderKids(
            listingCachePresent = true,
            listingKids = emptyList(),
            metaKnown = false,
            metaKids = null,
            diskFolderKids = null
        )
        assertThat(result.known).isTrue()
        assertThat(result.folderKids).isEmpty()
    }

    @Test
    fun tryResolve_mergesListingMetaAndDiskFolderKids() {
        val cacheId = UUID.randomUUID().toString()
        val metaId = UUID.randomUUID().toString()
        val diskId = UUID.randomUUID().toString()
        val result = FolderTreeLocalStore.tryResolveFolderKids(
            listingCachePresent = true,
            listingKids = listOf(FolderTreeLocalStore.StoreKid(cacheId, "CacheKid", true)),
            metaKnown = true,
            metaKids = listOf(
                FolderTreeLocalStore.StoreKid(metaId, "MetaKid", true),
                FolderTreeLocalStore.StoreKid(UUID.randomUUID().toString(), "file.txt", false)
            ),
            diskFolderKids = listOf(FolderTreeLocalStore.StoreKid(diskId, "DiskKid", true))
        )
        assertThat(result.known).isTrue()
        assertThat(result.folderKids).hasSize(3)
        assertThat(result.folderKids.any { it.id == cacheId }).isTrue()
        assertThat(result.folderKids.any { it.id == metaId }).isTrue()
        assertThat(result.folderKids.any { it.id == diskId }).isTrue()
    }

    @Test
    fun tryResolve_diskEmptyAloneStaysUnknown() {
        val result = FolderTreeLocalStore.tryResolveFolderKids(
            listingCachePresent = false,
            listingKids = null,
            metaKnown = false,
            metaKids = null,
            diskFolderKids = emptyList()
        )
        assertThat(result.known).isFalse()
    }

    @Test
    fun folderKidsFromListing_keepsFoldersOnly() {
        val folder = UUID.randomUUID().toString()
        val file = UUID.randomUUID().toString()
        val kids = FolderTreeLocalStore.folderKidsFromListing(
            listOf(
                Triple(folder, "Notes", true),
                Triple(file, "readme.txt", false)
            )
        )
        assertThat(kids).hasSize(1)
        assertThat(kids[0].id).isEqualTo(folder)
    }
}
