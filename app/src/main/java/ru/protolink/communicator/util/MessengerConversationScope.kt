package ru.protolink.communicator.util

/**
 * Conversation-scoped GetEntities for messenger messages (API ConversationUserIds).
 */
object MessengerConversationScope {
    /** Newest page size for one conversation; do not raise without paging older history. */
    const val MESSAGE_PAGE_SIZE = MessengerMessageHistoryPage.PAGE_SIZE

    /** True when open chat is the signed-in user (Note to self). */
    fun isSelfChat(me: String?, partner: String?): Boolean =
        !me.isNullOrBlank() && !partner.isNullOrBlank() && me.equals(partner, ignoreCase = true)

    /** 1 id for self-chat; 2 ids for a pair. */
    fun conversationUserIds(me: String, partner: String): List<String> =
        if (isSelfChat(me, partner)) listOf(me) else listOf(me, partner)
}
