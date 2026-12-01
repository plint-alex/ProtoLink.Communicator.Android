package ru.protolink.communicator.util

import ru.protolink.communicator.ui.MessageItem

/**
 * Soft-merge helpers so conversation reload cannot blank a just-sent attachment bubble
 * (Wave B File… empty-green race: Sent → loadMessages cancels/clobbers attachmentIds /
 * pendingLocalAttachments before remote settle finishes).
 */
object MessengerConversationMerge {
    /**
     * Keep prior attachment ids and local draft metadata when the server row for the same
     * message id arrives thinner (empty attachmentIds) or without client-only fields.
     */
    fun retainClientAttachmentState(prev: MessageItem?, server: MessageItem): MessageItem {
        if (prev == null) return server
        if (!prev.id.equals(server.id, ignoreCase = true)) return server

        val ids =
            if (server.attachmentIds.isEmpty() && prev.attachmentIds.isNotEmpty()) {
                prev.attachmentIds
            } else {
                server.attachmentIds
            }

        val pending =
            when {
                !prev.pendingLocalAttachments.isNullOrEmpty() -> prev.pendingLocalAttachments
                else -> server.pendingLocalAttachments
            }

        if (ids == server.attachmentIds && pending == server.pendingLocalAttachments) {
            return server
        }
        return server.copy(attachmentIds = ids, pendingLocalAttachments = pending)
    }

    fun mergeServerAndPending(
        previous: List<MessageItem>,
        serverMessages: List<MessageItem>,
        pendingForChat: List<MessageItem>
    ): List<MessageItem> {
        // Empty ConversationUserIds match is not proven-empty history — keep last-good paint
        // (MSG_LIST_BLANK_AFTER_LOAD: disk count=4 wiped by raw=0 → "No messages yet.").
        if (MessengerChatLoad.shouldKeepPaintedOnEmptyOnline(previous.size, serverMessages.size)) {
            return (previous + pendingForChat)
                .distinctBy { it.id.lowercase() }
                .sortedWith(compareBy({ it.timestampMillis }, { it.id }))
        }
        // Recent-window refresh: union keeps already-loaded older history (lazy pages).
        return mergeRecentWindow(previous, serverMessages, pendingForChat)
    }

    /**
     * Merge a Skip=0 recent page with any already-loaded older rows + pending sends.
     * Overlapping ids prefer the recent server row (with client attachment retain).
     */
    fun mergeRecentWindow(
        previous: List<MessageItem>,
        recentServer: List<MessageItem>,
        pendingForChat: List<MessageItem> = emptyList()
    ): List<MessageItem> {
        val prevById = previous.associateBy { it.id.lowercase() }
        val recentIds = recentServer.map { it.id.lowercase() }.toHashSet()
        val olderKept = previous.filter { it.id.lowercase() !in recentIds }
        val enriched = recentServer.map { retainClientAttachmentState(prevById[it.id.lowercase()], it) }
        return (olderKept + enriched + pendingForChat)
            .distinctBy { it.id.lowercase() }
            .sortedWith(compareBy({ it.timestampMillis }, { it.id }))
    }

    /**
     * Merge an older Skip page under the current thread. Overlapping ids keep existing.
     */
    fun mergeOlderWindow(
        previous: List<MessageItem>,
        olderServer: List<MessageItem>
    ): List<MessageItem> {
        val prevIds = previous.map { it.id.lowercase() }.toHashSet()
        val added = olderServer.filter { it.id.lowercase() !in prevIds }
        return (previous + added)
            .distinctBy { it.id.lowercase() }
            .sortedWith(compareBy({ it.timestampMillis }, { it.id }))
    }
}
