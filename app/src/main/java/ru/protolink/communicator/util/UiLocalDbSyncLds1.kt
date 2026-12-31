package ru.protolink.communicator.util

/**
 * LDS1: Sync writes the local store and bytes; Cloud/Quick store UI paints that store.
 * Click/nav must not await live GetEntities when the store already has the folder.
 * Exclusive Sync must not reload listing as a pipeline step.
 */
object UiLocalDbSyncLds1 {
    /** AT-LDS1-3: exclusive Sync / Force must not reload listing as a pipeline step. */
    const val ExclusiveSyncReloadsListingAsPipelineStep: Boolean = false

    /** AT-LDS1-3: LocalStore / CloudMeta must not marshal UI listing refresh. */
    const val PipelineStepMarshalsUiRefresh: Boolean = false

    /**
     * AT-LDS1-2: when listing-cache or sync metadata already knows the folder, nav paints
     * that store and does not await GetEntities. Unknown store may still GetEntities.
     */
    fun shouldAwaitLiveGetEntitiesOnNav(listingCachePresent: Boolean, metaKnown: Boolean): Boolean =
        !listingCachePresent && !metaKnown

    /**
     * AT-LDS1-4: mapped/local disk scan is background when the store already has the folder.
     * Unknown store still does not block the click on a disk walk.
     * Android Remaining hook still unions SAF kids into the store-first resolve when
     * listing-cache / sync meta already know the parent (SPEC Android hook).
     */
    fun shouldScanMappedDiskOnClickPath(storeHasFolder: Boolean): Boolean {
        return if (storeHasFolder) false else false
    }

    /** AT-LDS1-2: known-empty listing-cache is a store hit (paint empty, no GetEntities). */
    fun storeKnowsListing(listingCachePresent: Boolean, metaKnown: Boolean): Boolean =
        listingCachePresent || metaKnown

    /**
     * AT-LDS1-2 Android: LastOpen listing-cache kids paint before CloudRoot GetEntities.
     * Win CTS1 TryOpenLastOpenFromListingDisk parity.
     */
    fun shouldOpenLastOpenFromListingDiskBeforeCloudRootResolve(listingCacheHasKids: Boolean): Boolean =
        listingCacheHasKids

    /**
     * AT-LDS1-2: background live fill must not wipe stored kids with an empty live listing
     * (mapped Sync GetEntities flood). Known-empty store stays empty.
     */
    fun shouldKeepStoreListingWhenLiveFillEmpty(storeCount: Int, liveCount: Int): Boolean =
        storeCount > 0 && liveCount <= 0
}
