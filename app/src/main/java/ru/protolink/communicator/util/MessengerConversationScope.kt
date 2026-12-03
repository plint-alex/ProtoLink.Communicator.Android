package ru.protolink.communicator.util

/**
 * Conversation-scoped GetEntities / send for messenger (NFR-GRAPH-CONV1 + MGC1 / CHATS1).
 * Chats selection is XOR peer|group — never both, never ConversationUserIds length > 2.
 */
object MessengerConversationScope {
    /** Newest page size for one conversation; do not raise without paging older history. */
    const val MESSAGE_PAGE_SIZE = MessengerMessageHistoryPage.PAGE_SIZE

    const val KIND_PEER = "peer"
    const val KIND_GROUP = "group"

    /** True when open chat is the signed-in user (self contact / ConversationUserIds=[me]). */
    fun isSelfChat(me: String?, partner: String?): Boolean =
        !me.isNullOrBlank() && !partner.isNullOrBlank() && me.equals(partner, ignoreCase = true)

    /** 1 id for self-chat; 2 ids for a pair. */
    fun conversationUserIds(me: String, partner: String): List<String> =
        if (isSelfChat(me, partner)) listOf(me) else listOf(me, partner)

    /** True when exactly one of peer / group is set (CHATS1 XOR). */
    fun isValidXorSelection(partnerUserId: String?, conversationGroupId: String?): Boolean {
        val hasPeer = !partnerUserId.isNullOrBlank()
        val hasGroup = !conversationGroupId.isNullOrBlank()
        return hasPeer != hasGroup
    }

    fun isGroupKind(kind: String?): Boolean =
        kind.equals(KIND_GROUP, ignoreCase = true)

    fun isPeerKind(kind: String?): Boolean =
        kind.isNullOrBlank() || kind.equals(KIND_PEER, ignoreCase = true)

    /**
     * Disk/cache namespace so group ids never share 1:1 partner message files (CHATS1 XOR).
     * Peer keeps historical `messages-{owner}-{partner}`; groups use `messages-group-…`.
     */
    fun messagesDiskFileName(ownerUserId: String, isGroup: Boolean, conversationId: String): String {
        val owner = normalizeId(ownerUserId)
        val id = normalizeId(conversationId)
        return if (isGroup) {
            "messages-group-$owner-$id.json"
        } else {
            "messages-$owner-$id.json"
        }
    }

    fun normalizeId(id: String): String = id.replace("-", "").lowercase()
}
