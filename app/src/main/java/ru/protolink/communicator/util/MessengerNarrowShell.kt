package ru.protolink.communicator.util

/**
 * MBP1 — Messenger ← Back visibility + shell placement.
 * Show ← only when the chat list is off-screen (narrow + open conversation).
 * Wide two-pane always paints the list ⇒ never show ←.
 * Placement: TopAppBar actions, left of Settings (not chat-header chrome).
 */
object MessengerNarrowShell {
    const val COMPACT_BREAKPOINT_DP = 600

    fun isNarrow(widthDp: Int): Boolean = widthDp < COMPACT_BREAKPOINT_DP

    fun isNarrow(widthDp: Float): Boolean = widthDp < COMPACT_BREAKPOINT_DP

    /** Shell ← Back — same gate as Win MessengerShellBackChrome.ShouldShowShellBack. */
    fun shouldShowShellBack(compactWidth: Boolean, inChat: Boolean): Boolean =
        compactWidth && inChat

    /**
     * MBP1: never hide the shell TopAppBar for Messenger — Settings panel must stay
     * painted so ← can sit left of Settings. Notes editor may still hide the bar.
     */
    fun shouldHideTopBarForMessenger(): Boolean = false
}
