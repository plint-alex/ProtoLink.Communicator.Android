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

    /** Near-top LazyColumn index threshold to request the next older page. */
    const val LOAD_OLDER_NEAR_TOP_INDEX = 1

    /**
     * Stick-to-bottom settle may briefly show mid/top rows while we intentionally scroll
     * to the tail (Win: ExtentHeightChange != 0). Keep stick only for that layout settle —
     * a real upward scroll delta means the user left the bottom (clear stick so LoadOlder can fire).
     */
    fun isStickingThroughLayout(
        stickToBottom: Boolean,
        lastVisibleIndex: Int,
        lastIndex: Int,
        scrollDeltaTowardTop: Int,
    ): Boolean {
        if (!stickToBottom || lastIndex <= 0) return false
        if (lastVisibleIndex >= lastIndex - 1) return false
        // User scrolled toward older — not layout settle.
        return scrollDeltaTowardTop <= 0
    }

    /**
     * True only for a real user scroll toward older messages near the top.
     * Layout/open settle (firstVisible briefly ≤1 with no upward delta) must not auto-page.
     * [scrollDeltaTowardTop] > 0 when firstVisible index/offset moves toward older (top).
     */
    fun shouldRequestOlderOnScroll(
        stickToBottom: Boolean,
        loadingOlder: Boolean,
        canLoadOlder: Boolean,
        firstVisibleIndex: Int,
        scrollDeltaTowardTop: Int,
        nearTopIndexThreshold: Int = LOAD_OLDER_NEAR_TOP_INDEX,
    ): Boolean {
        if (stickToBottom || loadingOlder || !canLoadOlder) return false
        if (scrollDeltaTowardTop <= 0) return false
        val threshold = if (nearTopIndexThreshold < 0) 0 else nearTopIndexThreshold
        return firstVisibleIndex <= threshold
    }
}
