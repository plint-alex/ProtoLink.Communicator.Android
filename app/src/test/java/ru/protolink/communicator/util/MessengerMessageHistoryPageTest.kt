package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MessengerMessageHistoryPageTest {
    @Test
    fun pageSize_isModestBoundedWindow() {
        assertThat(MessengerMessageHistoryPage.PAGE_SIZE).isEqualTo(100)
        assertThat(MessengerMessageHistoryPage.PAGE_SIZE).isAtMost(100)
    }

    @Test
    fun hasMoreOlder_whenPageFull() {
        assertThat(MessengerMessageHistoryPage.hasMoreOlder(100)).isTrue()
        assertThat(MessengerMessageHistoryPage.hasMoreOlder(99)).isFalse()
        assertThat(MessengerMessageHistoryPage.hasMoreOlder(0)).isFalse()
    }

    @Test
    fun nextOlderSkip_andHighWater() {
        assertThat(MessengerMessageHistoryPage.nextOlderSkip(0)).isEqualTo(0)
        assertThat(MessengerMessageHistoryPage.nextOlderSkip(100)).isEqualTo(100)
        assertThat(MessengerMessageHistoryPage.afterRecentFetch(250, 100)).isEqualTo(250)
        assertThat(MessengerMessageHistoryPage.afterOlderFetch(100, 100)).isEqualTo(200)
    }

    @Test
    fun isStickingThroughLayout_keepsStickOnSettle_clearsOnScrollUp() {
        // Open/stick settle: not at bottom yet, no upward delta → keep stick.
        assertThat(
            MessengerMessageHistoryPage.isStickingThroughLayout(
                stickToBottom = true,
                lastVisibleIndex = 40,
                lastIndex = 99,
                scrollDeltaTowardTop = 0,
            )
        ).isTrue()

        // Real user scroll toward older while stick still true → clear path (not sticking).
        assertThat(
            MessengerMessageHistoryPage.isStickingThroughLayout(
                stickToBottom = true,
                lastVisibleIndex = 40,
                lastIndex = 99,
                scrollDeltaTowardTop = 3,
            )
        ).isFalse()

        // Already at bottom — not a through-layout settle frame.
        assertThat(
            MessengerMessageHistoryPage.isStickingThroughLayout(
                stickToBottom = true,
                lastVisibleIndex = 98,
                lastIndex = 99,
                scrollDeltaTowardTop = 0,
            )
        ).isFalse()

        assertThat(
            MessengerMessageHistoryPage.isStickingThroughLayout(
                stickToBottom = false,
                lastVisibleIndex = 40,
                lastIndex = 99,
                scrollDeltaTowardTop = 0,
            )
        ).isFalse()
    }

    @Test
    fun shouldRequestOlderOnScroll_openLayoutAtTop_doesNotAutoPage() {
        // Open/layout: firstVisible still 0, no upward delta — must not LoadOlder.
        assertThat(
            MessengerMessageHistoryPage.shouldRequestOlderOnScroll(
                stickToBottom = false,
                loadingOlder = false,
                canLoadOlder = true,
                firstVisibleIndex = 0,
                scrollDeltaTowardTop = 0,
            )
        ).isFalse()

        assertThat(
            MessengerMessageHistoryPage.shouldRequestOlderOnScroll(
                stickToBottom = true,
                loadingOlder = false,
                canLoadOlder = true,
                firstVisibleIndex = 0,
                scrollDeltaTowardTop = 0,
            )
        ).isFalse()

        // Stick settle scrolls down (firstVisible increases) — still no older page.
        assertThat(
            MessengerMessageHistoryPage.shouldRequestOlderOnScroll(
                stickToBottom = false,
                loadingOlder = false,
                canLoadOlder = true,
                firstVisibleIndex = 0,
                scrollDeltaTowardTop = 0,
            )
        ).isFalse()
    }

    @Test
    fun shouldRequestOlderOnScroll_userScrollUpNearTop_requestsPage() {
        assertThat(
            MessengerMessageHistoryPage.shouldRequestOlderOnScroll(
                stickToBottom = false,
                loadingOlder = false,
                canLoadOlder = true,
                firstVisibleIndex = 1,
                scrollDeltaTowardTop = 3,
            )
        ).isTrue()

        assertThat(
            MessengerMessageHistoryPage.shouldRequestOlderOnScroll(
                stickToBottom = false,
                loadingOlder = false,
                canLoadOlder = true,
                firstVisibleIndex = 12,
                scrollDeltaTowardTop = 3,
            )
        ).isFalse()

        assertThat(
            MessengerMessageHistoryPage.shouldRequestOlderOnScroll(
                stickToBottom = false,
                loadingOlder = true,
                canLoadOlder = true,
                firstVisibleIndex = 0,
                scrollDeltaTowardTop = 3,
            )
        ).isFalse()

        assertThat(
            MessengerMessageHistoryPage.shouldRequestOlderOnScroll(
                stickToBottom = false,
                loadingOlder = false,
                canLoadOlder = false,
                firstVisibleIndex = 0,
                scrollDeltaTowardTop = 3,
            )
        ).isFalse()
    }
}
