package ru.protolink.communicator.util

/**
 * QS1 Quick store / Notes-without-login shell policy
 * (#quick-store-notes-cloud-combine · #notes-without-login)
 * + signed-in Messenger main tab (#messenger-startup-priority).
 *
 * Unsigned users keep the tab shell; Messenger requires login.
 * Quick store allows local browse + Notes edit unsigned; Map/Sync/remote stay op-gated.
 */
object AuthShellGate {
    const val MESSENGER_TAB = 0

    /** QS1 single surface (was Notes tab index 1 + Cloud tab index 2). */
    const val QUICK_STORE_TAB = 1

    /** Legacy alias — Quick store (was standalone Notes). */
    const val NOTES_TAB = QUICK_STORE_TAB

    /** Legacy alias — Quick store (was standalone Cloud at index 2). */
    const val CLOUD_TAB = QUICK_STORE_TAB

    fun tabRequiresLogin(tab: Int): Boolean =
        tab == MESSENGER_TAB

    fun shouldPromptLoginForTab(authenticated: Boolean, tab: Int): Boolean =
        !authenticated && tabRequiresLogin(tab)

    fun unsignedDefaultTab(): Int = QUICK_STORE_TAB

    /** Cold start / after login: Messenger is the main signed-in tab (Job #2). */
    fun signedInDefaultTab(): Int = MESSENGER_TAB

    /**
     * Initial tab for a fresh shell: signed-in → Messenger; unsigned → Quick store.
     * Does not bounce intentional Quick store selection while already authenticated.
     */
    fun resolveInitialTab(authenticated: Boolean): Int =
        if (authenticated) signedInDefaultTab() else unsignedDefaultTab()

    /**
     * After logout (or unsigned boot), bounce Messenger selection to Quick store.
     * Signed-in users keep their current tab.
     */
    fun resolveTabAfterAuthChange(authenticated: Boolean, currentTab: Int): Int =
        if (shouldPromptLoginForTab(authenticated, currentTab)) unsignedDefaultTab() else currentTab

    fun loginRequiredMessageForTab(tab: Int): String = when (tab) {
        MESSENGER_TAB ->
            "Sign in to open Messenger. Quick store (local Notes) stays available without login."
        QUICK_STORE_TAB ->
            "Sign in for Cloud map, sync, and remote folders. Local Quick store stays available without login."
        else ->
            "Sign in required for this feature. Quick store stays available without login."
    }
}
