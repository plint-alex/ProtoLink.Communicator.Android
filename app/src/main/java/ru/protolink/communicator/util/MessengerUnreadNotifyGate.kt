package ru.protolink.communicator.util

/**
 * UN1 OS-notify suppress: notify only when inbound is from another user and the matching
 * chat is not focused, or the app is not foreground (AT-UN-4 / AT-UN-5).
 */
object MessengerUnreadNotifyGate {
    fun shouldShowOsNotification(
        fromOther: Boolean,
        chatOpen: Boolean,
        isAppForeground: Boolean
    ): Boolean = fromOther && (!chatOpen || !isAppForeground)
}
