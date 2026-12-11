package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Offline coverage for QS1 Quick store / Notes-without-login shell gate. */
class AuthShellGateTest {
    @Test
    fun tabRequiresLogin_onlyMessenger() {
        assertThat(AuthShellGate.tabRequiresLogin(AuthShellGate.MESSENGER_TAB)).isTrue()
        assertThat(AuthShellGate.tabRequiresLogin(AuthShellGate.QUICK_STORE_TAB)).isFalse()
        assertThat(AuthShellGate.tabRequiresLogin(AuthShellGate.NOTES_TAB)).isFalse()
        assertThat(AuthShellGate.tabRequiresLogin(AuthShellGate.CLOUD_TAB)).isFalse()
    }

    @Test
    fun shouldPromptLoginForTab_whenUnsignedMessengerOnly() {
        assertThat(AuthShellGate.shouldPromptLoginForTab(false, AuthShellGate.MESSENGER_TAB)).isTrue()
        assertThat(AuthShellGate.shouldPromptLoginForTab(false, AuthShellGate.QUICK_STORE_TAB)).isFalse()
        assertThat(AuthShellGate.shouldPromptLoginForTab(false, AuthShellGate.CLOUD_TAB)).isFalse()
        assertThat(AuthShellGate.shouldPromptLoginForTab(true, AuthShellGate.MESSENGER_TAB)).isFalse()
        assertThat(AuthShellGate.shouldPromptLoginForTab(true, AuthShellGate.QUICK_STORE_TAB)).isFalse()
    }

    @Test
    fun resolveTabAfterAuthChange_bouncesMessengerToQuickStoreWhenUnsigned() {
        assertThat(
            AuthShellGate.resolveTabAfterAuthChange(false, AuthShellGate.MESSENGER_TAB)
        ).isEqualTo(AuthShellGate.QUICK_STORE_TAB)
        assertThat(
            AuthShellGate.resolveTabAfterAuthChange(false, AuthShellGate.QUICK_STORE_TAB)
        ).isEqualTo(AuthShellGate.QUICK_STORE_TAB)
        assertThat(
            AuthShellGate.resolveTabAfterAuthChange(true, AuthShellGate.MESSENGER_TAB)
        ).isEqualTo(AuthShellGate.MESSENGER_TAB)
    }

    @Test
    fun unsignedDefaultTab_isQuickStore() {
        assertThat(AuthShellGate.unsignedDefaultTab()).isEqualTo(AuthShellGate.QUICK_STORE_TAB)
    }

    @Test
    fun signedInDefaultTab_isMessenger() {
        assertThat(AuthShellGate.signedInDefaultTab()).isEqualTo(AuthShellGate.MESSENGER_TAB)
    }

    @Test
    fun resolveInitialTab_signedInMessenger_unsignedQuickStore() {
        assertThat(AuthShellGate.resolveInitialTab(true)).isEqualTo(AuthShellGate.MESSENGER_TAB)
        assertThat(AuthShellGate.resolveInitialTab(false)).isEqualTo(AuthShellGate.QUICK_STORE_TAB)
    }

    @Test
    fun resolveTabAfterAuthChange_keepsQuickStoreWhenSignedIn() {
        assertThat(
            AuthShellGate.resolveTabAfterAuthChange(true, AuthShellGate.QUICK_STORE_TAB)
        ).isEqualTo(AuthShellGate.QUICK_STORE_TAB)
    }

    @Test
    fun legacyAliases_pointAtQuickStore() {
        assertThat(AuthShellGate.NOTES_TAB).isEqualTo(AuthShellGate.QUICK_STORE_TAB)
        assertThat(AuthShellGate.CLOUD_TAB).isEqualTo(AuthShellGate.QUICK_STORE_TAB)
    }
}
