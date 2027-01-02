package ru.protolink.communicator.data

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID

class CloudListingDiskCacheTest {
    private lateinit var dir: File
    private lateinit var cache: CloudListingDiskCache

    @Before
    fun setUp() {
        dir = File(
            System.getProperty("java.io.tmpdir"),
            "protolink-cloud-listing-disk-cache-${UUID.randomUUID()}"
        )
        dir.mkdirs()
        cache = CloudListingDiskCache(dir)
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun listing_saveAsap_thenLoad_roundTrips() {
        val folder = UUID.randomUUID().toString()
        val a = UUID.randomUUID().toString()
        val b = UUID.randomUUID().toString()
        cache.saveAsap(
            folder,
            listOf(
                CloudListingDiskCache.CachedListingItem(
                    id = a,
                    name = "Notes",
                    isFolder = true,
                    mimeType = null,
                    updateTimeUtcMillis = 100L
                ),
                CloudListingDiskCache.CachedListingItem(
                    id = b,
                    name = "readme.txt",
                    isFolder = false,
                    mimeType = "text/plain",
                    updateTimeUtcMillis = 200L
                )
            )
        )

        val loaded = cache.tryLoad(folder)
        assertThat(loaded).hasSize(2)
        assertThat(loaded.any { it.id == a && it.name == "Notes" && it.isFolder }).isTrue()
        assertThat(loaded.any { it.id == b && it.mimeType == "text/plain" }).isTrue()
        assertThat(cache.tryLoad(UUID.randomUUID().toString())).isEmpty()
    }

    @Test
    fun listing_saveAsap_empty_stillCreatesFile() {
        val folder = UUID.randomUUID().toString()
        cache.saveAsap(folder, emptyList())
        val path = File(dir, "listing-${folder.replace("-", "").lowercase()}.json")
        assertThat(path.isFile).isTrue()
        assertThat(cache.tryLoad(folder)).isEmpty()
        assertThat(cache.hasSavedListing(folder)).isTrue()
    }

    @Test
    fun hasSavedListing_distinguishesMissingAndEmpty() {
        val folder = UUID.randomUUID().toString()
        assertThat(cache.hasSavedListing(folder)).isFalse()
        cache.saveAsap(folder, emptyList())
        assertThat(cache.hasSavedListing(folder)).isTrue()
        assertThat(cache.tryLoad(folder)).isEmpty()
    }

    @Test
    fun removeRemoteIds_dropsDeletedFromParentAndDeletesFolderCache() {
        val parent = UUID.randomUUID().toString()
        val gone = UUID.randomUUID().toString()
        val keep = UUID.randomUUID().toString()
        cache.saveAsap(
            parent,
            listOf(
                CloudListingDiskCache.CachedListingItem(gone, "gone_test", true),
                CloudListingDiskCache.CachedListingItem(keep, "keep_test", true)
            )
        )
        cache.saveAsap(gone, listOf(CloudListingDiskCache.CachedListingItem(keep, "nested", false)))

        val touched = cache.removeRemoteIds(listOf(gone))
        assertThat(touched).isGreaterThan(0)
        assertThat(cache.tryLoad(parent).map { it.id }).containsExactly(keep)
        assertThat(cache.hasSavedListing(gone)).isFalse()
    }
}
