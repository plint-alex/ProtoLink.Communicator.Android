package ru.protolink.communicator.util

/**
 * STP1 — shell tab / bottom-nav panel always stays visible; Messenger + Cloud/Quick store status
 * texts live in that same panel. Idle/Ready hides only the status text (never the tabs; never
 * paint Ready). Supersedes MLS3 under-composer / CSB2 under-info display placement.
 */
object ShellTabStatusPanel {
    const val NetworkStatusText = "Waiting for network…"

    /** STP1 — tab chrome must never collapse for idle/Ready status. */
    const val TabsAlwaysVisible = true

    /** Whether the status text row inside the tabs panel should paint. */
    fun showStatusText(displayText: String?): Boolean = !displayText.isNullOrBlank()

    /**
     * Resolve the single status string for the shell tabs-panel slot from the active tab.
     * Quiet Ready / blank ⇒ null (hide text only).
     */
    fun resolveDisplayText(
        isMessengerTab: Boolean,
        isQuickStoreTab: Boolean,
        messengerBottomStatus: String?,
        cloudStatus: String?,
        cloudShowNetwork: Boolean = false
    ): String? {
        if (isMessengerTab) {
            val msg = messengerBottomStatus?.trim().orEmpty()
            return msg.ifEmpty { null }
        }
        if (isQuickStoreTab) {
            if (cloudShowNetwork) return NetworkStatusText
            return if (CloudStatusStrip.showStatusBanner(cloudStatus)) {
                cloudStatus?.trim()?.ifEmpty { null }
            } else {
                null
            }
        }
        return null
    }
}
