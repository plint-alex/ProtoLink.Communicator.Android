package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** MLS1/MLS2 — loading ⇒ bottom status visible; idle Ready blank; center overlay absent. */
class MessengerStatusStripTest {

    @Test
    fun resolveBottomStatus_loadingGoesToBottom() {
        assertThat(MessengerStatusStrip.resolveBottomStatus(true, false))
            .isEqualTo(MessengerStatusStrip.LoadingStatus)
        assertThat(MessengerStatusStrip.resolveBottomStatus(false, true))
            .isEqualTo(MessengerStatusStrip.UpdatingStatus)
        assertThat(MessengerStatusStrip.resolveBottomStatus(true, true))
            .isEqualTo(MessengerStatusStrip.LoadingStatus)
        assertThat(MessengerStatusStrip.resolveBottomStatus(false, false))
            .isEmpty()
        assertThat(MessengerStatusStrip.resolveBottomStatus(false, false, "Copied"))
            .isEqualTo("Copied")
    }

    @Test
    fun resolveBottomStatus_idleDoesNotPaintReady() {
        val idle = MessengerStatusStrip.resolveBottomStatus(false, false)
        assertThat(idle).isEmpty()
        assertThat(idle).isNotEqualTo(MessengerStatusStrip.ReadyStatus)
    }

    @Test
    fun centerOverlays_alwaysAbsent() {
        assertThat(MessengerStatusStrip.showCenterChatLoading(true)).isFalse()
        assertThat(MessengerStatusStrip.showCenterChatLoading(false)).isFalse()
        assertThat(MessengerStatusStrip.showCenterContactsLoading(true)).isFalse()
        assertThat(MessengerStatusStrip.showCenterContactsLoading(false)).isFalse()
    }

    @Test
    fun bottomStrip_reservedAlwaysVisible() {
        assertThat(MessengerStatusStrip.showBottomStatusStrip).isTrue()
    }
}
