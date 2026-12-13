package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** MBP1 — Messenger shell ← visibility / TopAppBar placement gate (offline). */
class MessengerNarrowShellTest {

    @Test
    fun isNarrow_below600_true_atOrAbove_false() {
        assertThat(MessengerNarrowShell.isNarrow(599)).isTrue()
        assertThat(MessengerNarrowShell.isNarrow(599f)).isTrue()
        assertThat(MessengerNarrowShell.isNarrow(600)).isFalse()
        assertThat(MessengerNarrowShell.isNarrow(600f)).isFalse()
        assertThat(MessengerNarrowShell.COMPACT_BREAKPOINT_DP).isEqualTo(600)
    }

    @Test
    fun shouldShowShellBack_onlyNarrowOpenConversation() {
        assertThat(MessengerNarrowShell.shouldShowShellBack(compactWidth = false, inChat = false))
            .isFalse()
        assertThat(MessengerNarrowShell.shouldShowShellBack(compactWidth = false, inChat = true))
            .isFalse()
        assertThat(MessengerNarrowShell.shouldShowShellBack(compactWidth = true, inChat = false))
            .isFalse()
        assertThat(MessengerNarrowShell.shouldShowShellBack(compactWidth = true, inChat = true))
            .isTrue()
    }

    @Test
    fun mbp1_neverHideTopBarForMessenger_settingsPanelOwnsBack() {
        assertThat(MessengerNarrowShell.shouldHideTopBarForMessenger()).isFalse()
    }

    @Test
    fun phoneWidth_narrow_openChat_showsShellBack() {
        val phoneWidthDp = 372
        assertThat(MessengerNarrowShell.isNarrow(phoneWidthDp)).isTrue()
        assertThat(
            MessengerNarrowShell.shouldShowShellBack(
                compactWidth = MessengerNarrowShell.isNarrow(phoneWidthDp),
                inChat = true
            )
        ).isTrue()
    }
}
