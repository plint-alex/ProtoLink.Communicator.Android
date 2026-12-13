package ru.protolink.communicator.util

/**
 * MLS1/MLS3/MLS4/MLS5 — Messenger load/sync chrome docks under the composer (or contacts list bottom)
 * when busy. Center Loading / spinner overlays are forbidden. MLS4 collapses the strip when idle
 * (supersedes MLS2 reserved blank height); MLS3 under-composer placement stays when shown.
 * MLS5: when ≥2 honest candidates apply concurrently, paint exactly one text and rotate.
 */
object MessengerStatusStrip {
    const val LoadingStatus = "Loading…"
    const val UpdatingStatus = "Updating…"
    /** Legacy idle label (MLS1). MLS2/MLS4 never paint Ready. */
    const val ReadyStatus = "Ready"

    /** MLS5 — sequential rotate interval while multiple candidates are concurrent. */
    const val RotateIntervalMs = 2500

    /** Center chat overlay must never paint (MLS1). */
    @Suppress("UNUSED_PARAMETER")
    fun showCenterChatLoading(isChatLoading: Boolean): Boolean = false

    /** Center contacts/chats-list overlay must never paint (MLS1). */
    @Suppress("UNUSED_PARAMETER")
    fun showCenterContactsLoading(isContactsLoading: Boolean): Boolean = false

    /**
     * MLS5 — stable list of concurrent honest status texts (never concatenated).
     * Order: Loading…, Updating…, then optional ephemeral soft status.
     */
    fun listConcurrentCandidates(
        isChatLoading: Boolean,
        isContactsLoading: Boolean,
        ephemeralStatus: String? = null
    ): List<String> {
        val list = ArrayList<String>(3)
        if (isChatLoading) list.add(LoadingStatus)
        if (isContactsLoading) list.add(UpdatingStatus)
        val soft = ephemeralStatus?.trim().orEmpty()
        if (soft.isNotEmpty() && soft !in list) list.add(soft)
        return list
    }

    /**
     * MLS5 — exactly one visible text. Single candidate shows immediately; multi rotates by clock.
     */
    fun resolveVisibleStatus(candidates: List<String>, clockMs: Long = 0L): String {
        if (candidates.isEmpty()) return ""
        if (candidates.size == 1) return candidates[0]
        val interval = RotateIntervalMs.toLong()
        if (interval <= 0L) return candidates[0]
        val tick = if (clockMs < 0L) 0L else clockMs
        var index = ((tick / interval) % candidates.size).toInt()
        if (index < 0) index += candidates.size
        return candidates[index]
    }

    /**
     * MLS4: strip visible only when there is honest status text (busy/ephemeral).
     * Idle/Ready collapses entirely — no reserved blank chrome.
     */
    fun showBottomStatusStrip(
        isChatLoading: Boolean,
        isContactsLoading: Boolean,
        ephemeralStatus: String? = null
    ): Boolean = listConcurrentCandidates(isChatLoading, isContactsLoading, ephemeralStatus).isNotEmpty()

    /** Convenience when status was already resolved. */
    fun showBottomStatusStrip(status: String): Boolean = status.isNotEmpty()

    /**
     * Honest bottom status (MLS5): concurrent candidates rotate; single shows immediately;
     * idle blank (MLS2/MLS4 — no Ready). Optional clock drives multi rotate.
     */
    fun resolveBottomStatus(
        isChatLoading: Boolean,
        isContactsLoading: Boolean,
        ephemeralStatus: String? = null,
        clockMs: Long = 0L
    ): String = resolveVisibleStatus(
        listConcurrentCandidates(isChatLoading, isContactsLoading, ephemeralStatus),
        clockMs
    )
}
