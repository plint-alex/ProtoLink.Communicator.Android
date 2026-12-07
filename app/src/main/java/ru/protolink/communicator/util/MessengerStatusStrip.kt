package ru.protolink.communicator.util

/**
 * MLS1/MLS3 — Messenger load/sync chrome docks in a reserved bottom strip under the composer
 * (Cloud status no-jump family). Center Loading / spinner overlays over chat / chats list are forbidden;
 * leave-Loading budget stays elsewhere.
 */
object MessengerStatusStrip {
    const val LoadingStatus = "Loading…"
    const val UpdatingStatus = "Updating…"
    /** Legacy idle label (MLS1). MLS2 keeps strip height but paints blank instead. */
    const val ReadyStatus = "Ready"

    /** Center chat overlay must never paint (MLS1). */
    @Suppress("UNUSED_PARAMETER")
    fun showCenterChatLoading(isChatLoading: Boolean): Boolean = false

    /** Center contacts/chats-list overlay must never paint (MLS1). */
    @Suppress("UNUSED_PARAMETER")
    fun showCenterContactsLoading(isContactsLoading: Boolean): Boolean = false

    /** Reserved bottom strip stays visible across idle↔busy so the list does not reflow. */
    const val showBottomStatusStrip: Boolean = true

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
