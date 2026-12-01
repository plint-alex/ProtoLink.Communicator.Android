package ru.protolink.communicator.util

/**
 * Conversation message history windowing: newest-first Skip/Take on GetEntities
 * (conversationUserIds). Open chat fetches one recent page; older pages use nextOlderSkip.
 */
object MessengerMessageHistoryPage {
    /** Bounded open-chat / older-page size. Do not raise without Skip paging. */
    const val PAGE_SIZE = 100

    /** True when a newest-first page was full — more older rows may exist. */
    fun hasMoreOlder(pageRowCount: Int, pageSize: Int = PAGE_SIZE): Boolean =
        pageRowCount >= pageSize

    /** Skip for the next older page after [fetchedNewestFirstCount] rows. */
    fun nextOlderSkip(fetchedNewestFirstCount: Int): Int =
        if (fetchedNewestFirstCount < 0) 0 else fetchedNewestFirstCount

    /**
     * After Skip=0 recent fetch: keep a higher water mark if older pages were already loaded.
     */
    fun afterRecentFetch(priorFetchedCount: Int, recentRowCount: Int): Int {
        val recent = if (recentRowCount < 0) 0 else recentRowCount
        val prior = if (priorFetchedCount < 0) 0 else priorFetchedCount
        return maxOf(prior, recent)
    }

    /** After an older-page fetch: advance the newest-first high-water mark. */
    fun afterOlderFetch(priorFetchedCount: Int, olderRowCount: Int): Int {
        val prior = if (priorFetchedCount < 0) 0 else priorFetchedCount
        val older = if (olderRowCount < 0) 0 else olderRowCount
        return prior + older
    }
}
