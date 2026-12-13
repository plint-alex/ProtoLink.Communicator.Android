package ru.protolink.communicator.util

/**
 * MCA1 — Messenger contacts chrome: no Chats title / Refresh / New-group text panel.
 * New group lives as an icon in shell TopAppBar actions near Settings (CLOSED WSA1 family).
 * Contacts/chats list refreshes via loadContacts + realtime/poll (no manual Refresh).
 */
object MessengerContactsChrome {
    /** Former contacts header must not paint these chrome labels. */
    val FORBIDDEN_CONTACTS_HEADER_LABELS = listOf("Chats", "Refresh", "New group")

    /** Shell TopAppBar hosts New group when Messenger tab is selected. */
    fun shouldShowShellNewGroup(isMessengerTab: Boolean): Boolean = isMessengerTab

    /**
     * Auto-refresh honesty: list updates without a contacts-chrome Refresh control
     * (loadContacts / SignalR / poll paths).
     */
    const val RELIES_ON_AUTOMATIC_CONTACTS_REFRESH = true
}
