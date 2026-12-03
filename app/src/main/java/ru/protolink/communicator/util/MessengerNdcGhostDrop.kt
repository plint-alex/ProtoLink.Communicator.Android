package ru.protolink.communicator.util

/**
 * NDC1 client ghost drop — after successful Prefer Api chats, remove local group Chats rows
 * whose ConversationGroupId is omitted (CACHE1/REHYD1 spirit beyond leave-only).
 * Soft-fail Prefer Api must not call this with an empty authority set invented locally.
 */
object MessengerNdcGhostDrop {
    /**
     * Keep peers unchanged; keep only groups present in [apiGroupIds] (case-insensitive).
     * Empty [apiGroupIds] after a successful Prefer Api fetch drops all local groups.
     */
    fun <T> dropOmittedGroups(
        contacts: List<T>,
        apiGroupIds: Collection<String>,
        isGroup: (T) -> Boolean,
        idOf: (T) -> String
    ): List<T> {
        val keep = apiGroupIds
            .map { MessengerConversationScope.normalizeId(it) }
            .filter { it.isNotBlank() }
            .toHashSet()
        return contacts.filter { row ->
            if (!isGroup(row)) true
            else keep.contains(MessengerConversationScope.normalizeId(idOf(row)))
        }
    }

    /** Group ids present locally but omitted by Prefer Api (for disk message wipe). */
    fun <T> omittedGroupIds(
        contacts: List<T>,
        apiGroupIds: Collection<String>,
        isGroup: (T) -> Boolean,
        idOf: (T) -> String
    ): List<String> {
        val keep = apiGroupIds
            .map { MessengerConversationScope.normalizeId(it) }
            .filter { it.isNotBlank() }
            .toHashSet()
        return contacts
            .filter { isGroup(it) }
            .map { idOf(it) }
            .filter { it.isNotBlank() }
            .filter { !keep.contains(MessengerConversationScope.normalizeId(it)) }
            .distinctBy { MessengerConversationScope.normalizeId(it) }
    }

    fun isSelectedGroupDropped(
        selectedId: String?,
        selectedIsGroup: Boolean,
        apiGroupIds: Collection<String>
    ): Boolean {
        if (!selectedIsGroup || selectedId.isNullOrBlank()) return false
        val keep = apiGroupIds
            .map { MessengerConversationScope.normalizeId(it) }
            .filter { it.isNotBlank() }
            .toHashSet()
        return !keep.contains(MessengerConversationScope.normalizeId(selectedId))
    }
}
