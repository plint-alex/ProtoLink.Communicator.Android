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
}
