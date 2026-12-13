package ru.protolink.communicator.util

/**
 * CSB2/CSB3 — Cloud/Quick store status chrome under info (when shown).
 * CSB3: quiet Ready/idle collapses the strip and never paints the word Ready.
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
