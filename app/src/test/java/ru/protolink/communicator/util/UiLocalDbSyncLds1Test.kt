package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** LDS1 AT-LDS1-1…4 + 6 Android offline: Sync writes store; UI paints store. */
class UiLocalDbSyncLds1Test {
    @Test
    fun exclusiveSync_doesNotReloadListingAsPipelineStep() {
        assertThat(UiLocalDbSyncLds1.ExclusiveSyncReloadsListingAsPipelineStep).isFalse()
        assertThat(UiLocalDbSyncLds1.PipelineStepMarshalsUiRefresh).isFalse()
    }

    @Test
    fun nav_whenStoreKnowsFolder_doesNotAwaitGetEntities() {
        assertThat(
            UiLocalDbSyncLds1.shouldAwaitLiveGetEntitiesOnNav(
                listingCachePresent = true,
                metaKnown = false
            )
        ).isFalse()
        assertThat(
            UiLocalDbSyncLds1.shouldAwaitLiveGetEntitiesOnNav(
                listingCachePresent = false,
                metaKnown = true
            )
        ).isFalse()
        assertThat(UiLocalDbSyncLds1.storeKnowsListing(true, false)).isTrue()
        assertThat(
            UiLocalDbSyncLds1.shouldAwaitLiveGetEntitiesOnNav(
                listingCachePresent = false,
                metaKnown = false
            )
        ).isTrue()
    }

    @Test
    fun clickPath_doesNotScanMappedDisk() {
        assertThat(UiLocalDbSyncLds1.shouldScanMappedDiskOnClickPath(storeHasFolder = true)).isFalse()
        assertThat(UiLocalDbSyncLds1.shouldScanMappedDiskOnClickPath(storeHasFolder = false)).isFalse()
    }

    @Test
    fun lastOpen_paintsListingCacheBeforeCloudRootResolve() {
        assertThat(
            UiLocalDbSyncLds1.shouldOpenLastOpenFromListingDiskBeforeCloudRootResolve(
                listingCacheHasKids = true
            )
        ).isTrue()
        assertThat(
            UiLocalDbSyncLds1.shouldOpenLastOpenFromListingDiskBeforeCloudRootResolve(
                listingCacheHasKids = false
            )
        ).isFalse()
    }

    @Test
    fun liveEmptyFill_keepsStoreKids() {
        assertThat(
            UiLocalDbSyncLds1.shouldKeepStoreListingWhenLiveFillEmpty(storeCount = 2, liveCount = 0)
        ).isTrue()
        assertThat(
            UiLocalDbSyncLds1.shouldKeepStoreListingWhenLiveFillEmpty(storeCount = 2, liveCount = 2)
        ).isFalse()
        assertThat(
            UiLocalDbSyncLds1.shouldKeepStoreListingWhenLiveFillEmpty(storeCount = 0, liveCount = 0)
        ).isFalse()
    }

    @Test
    fun contentsLook_combinedShowsMyCloudStoreKids() {
        val kids = listOf("Protolink.ru", "User_Test_1")
        val shown = CloudLookFilter.projectItems(
            kids,
            FolderLookMode.Combined
        ) { CloudInteractiveListing.CloudPresenceKind.CloudOnly }
        assertThat(shown).containsExactly("Protolink.ru", "User_Test_1")
    }
}
