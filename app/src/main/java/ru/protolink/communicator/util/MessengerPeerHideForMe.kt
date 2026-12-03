package ru.protolink.communicator.util

/**
 * NDC1 1:1 delete-from-list = durable local hide-for-me (not message DeleteEntity / Cloud revoke).
 * Keyed by partnerUserId for the actor; re-applied after contacts refresh.
 */
object MessengerPeerHideForMe {
    fun <T> omitHiddenPeers(
        contacts: List<T>,
        hiddenPartnerIds: Collection<String>,
        isGroup: (T) -> Boolean,
        idOf: (T) -> String
    ): List<T> {
        if (hiddenPartnerIds.isEmpty()) return contacts
        val hidden = hiddenPartnerIds
            .map { MessengerConversationScope.normalizeId(it) }
            .filter { it.isNotBlank() }
            .toHashSet()
        return contacts.filter { row ->
            if (isGroup(row)) true
            else !hidden.contains(MessengerConversationScope.normalizeId(idOf(row)))
        }
    }

    fun withHiddenPartner(
        hiddenPartnerIds: Collection<String>,
        partnerUserId: String
    ): Set<String> {
        val id = partnerUserId.trim()
        if (id.length < 32) return hiddenPartnerIds.toSet()
        return (hiddenPartnerIds + id)
            .filter { it.length >= 32 }
            .distinctBy { MessengerConversationScope.normalizeId(it) }
            .toSet()
    }

    /** Groups and self-chat are not hide-for-me targets in cycle-1. */
    fun canHidePeer(isGroup: Boolean, selfUserId: String?, partnerUserId: String?): Boolean {
        if (isGroup) return false
        if (partnerUserId.isNullOrBlank() || partnerUserId.length < 32) return false
        if (MessengerConversationScope.isSelfChat(selfUserId, partnerUserId)) return false
        return true
    }
}
