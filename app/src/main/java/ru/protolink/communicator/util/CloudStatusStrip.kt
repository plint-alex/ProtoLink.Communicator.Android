package ru.protolink.communicator.util

/**
 * CSB3/STP1 — Cloud/Quick store status text in the shell tabs/bottom-nav panel.
 * CSB3: quiet Ready/idle hides the status text and never paints the word Ready.
 */
object CloudStatusStrip {
    const val ReadyStatus = "Ready"

    /** Quiet Ready / blank / Notes-ready — strip must collapse (CSB3/NER1). */
    fun isQuietReadyStatus(status: String?): Boolean {
        val t = status?.trim().orEmpty()
        if (t.isEmpty() || t.equals(ReadyStatus, ignoreCase = true)) return true
        // NER1: never paint quiet Notes-ready chrome (Notes always local-ready offline).
        if (t.contains("Notes", ignoreCase = true)
            && t.contains("ready", ignoreCase = true)
            && t.length <= 40
        ) {
            return true
        }
        return false
    }

    /**
     * Whether the Cloud/Quick store status row should paint.
     * Hides quiet Ready; keeps Loading/Syncing/Cancelling/errors/Force/ephemeral.
     */
    fun showStatusBanner(status: String?): Boolean = !isQuietReadyStatus(status)
}
