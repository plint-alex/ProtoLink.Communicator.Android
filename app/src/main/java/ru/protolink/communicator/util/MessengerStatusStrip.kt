package ru.protolink.communicator.util

/**
 * MLS1/MLS3/MLS4 — Messenger load/sync chrome docks under the composer (or contacts list bottom)
 * when busy. Center Loading / spinner overlays are forbidden. MLS4 collapses the strip when idle
 * (supersedes MLS2 reserved blank height); MLS3 under-composer placement stays when shown.
 */
object MessengerStatusStrip {
    const val LoadingStatus = "Loading…"
    const val UpdatingStatus = "Updating…"
    /** Legacy idle label (MLS1). MLS2/MLS4 never paint Ready. */
    const val ReadyStatus = "Ready"

    /** Center chat overlay must never paint (MLS1). */
    @Suppress("UNUSED_PARAMETER")
    fun showCenterChatLoading(isChatLoading: Boolean): Boolean = false

    /** Center contacts/chats-list overlay must never paint (MLS1). */
    @Suppress("UNUSED_PARAMETER")
    fun showCenterContactsLoading(isContactsLoading: Boolean): Boolean = false

    /**
     * MLS4: strip visible only when there is honest status text (busy/ephemeral).
     * Idle/Ready collapses entirely — no reserved blank chrome.
     */
    fun showBottomStatusStrip(
        isChatLoading: Boolean,
        isContactsLoading: Boolean,
        ephemeralStatus: String? = null
    ): Boolean = resolveBottomStatus(isChatLoading, isContactsLoading, ephemeralStatus).isNotEmpty()

    /** Convenience when status was already resolved. */
    fun showBottomStatusStrip(status: String): Boolean = status.isNotEmpty()

    /**
     * Honest bottom status: chat load wins, then contacts refresh, else blank (MLS2 — no idle Ready).
     * Ephemeral soft status may override when provided.
     */
    fun resolveBottomStatus(
        isChatLoading: Boolean,
        isContactsLoading: Boolean,
        ephemeralStatus: String? = null
    ): String {
        val soft = ephemeralStatus?.trim().orEmpty()
        if (soft.isNotEmpty()) return soft
        if (isChatLoading) return LoadingStatus
        if (isContactsLoading) return UpdatingStatus
        return ""
    }
}
