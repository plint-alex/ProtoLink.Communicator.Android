package ru.protolink.communicator.util

/**
 * CSB3/STP1 — Cloud/Quick store status text in the shell tabs/bottom-nav panel.
 * CSB3: quiet Ready/idle hides the status text and never paints the word Ready.
 */
object CloudStatusStrip {
    const val ReadyStatus = "Ready"

    /** Quiet Ready / blank — strip must collapse (CSB3). */
    fun isQuietReadyStatus(status: String?): Boolean {
        val t = status?.trim().orEmpty()
        return t.isEmpty() || t.equals(ReadyStatus, ignoreCase = true)
    }

    /**
     * Whether the Cloud/Quick store status row should paint.
     * Hides quiet Ready; keeps Loading/Syncing/Cancelling/errors/Force/ephemeral.
     */
    fun showStatusBanner(status: String?): Boolean = !isQuietReadyStatus(status)
}
