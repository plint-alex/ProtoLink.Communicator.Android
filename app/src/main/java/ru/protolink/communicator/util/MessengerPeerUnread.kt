package ru.protolink.communicator.util

import ru.protolink.communicator.data.api.EntityDto
import ru.protolink.communicator.data.api.EntityValueDto

/**
 * 1:1 Chats unread derivation for conversation-scoped GetEntities (UN1 AT-UN-1).
 * Prod `parentIds:[MESSAGE]` alone returns [] / misses live rows — callers must fetch
 * with `conversationUserIds` per peer (same FAIL_CLASS as web AT-UN-7).
 * CONV1 messages often omit `sender:`/`receiver:` StringValues — use `userWhoCreatedId`.
 */
object MessengerPeerUnread {
    /** Per-peer badge page; keep below global 5000 scan. */
    const val BADGE_PAGE_TAKE = 500

    fun resolveSender(values: List<EntityValueDto>?, userWhoCreatedId: String?): String? {
        val fromValues = values
            ?.asSequence()
            ?.mapNotNull { JsonValues.asText(it.value)?.trim()?.takeIf { t -> t.isNotEmpty() } }
            ?.firstOrNull { it.startsWith("sender:", ignoreCase = true) }
            ?.substringAfter(":")
            ?.takeIf { it.isNotBlank() }
        if (!fromValues.isNullOrBlank()) return fromValues
        return userWhoCreatedId?.takeIf { it.isNotBlank() }
    }

    fun resolveReceiver(values: List<EntityValueDto>?): String? =
        values
            ?.asSequence()
            ?.mapNotNull { JsonValues.asText(it.value)?.trim()?.takeIf { t -> t.isNotEmpty() } }
            ?.firstOrNull { it.startsWith("receiver:", ignoreCase = true) }
            ?.substringAfter(":")
            ?.takeIf { it.isNotBlank() }

    /**
     * Inbound from [peerUserId] to me, no durable `status:read`, after local open watermark.
     * When `receiver:` is absent (CONV1), conversation scope implies the peer thread.
     */
    fun countsAsUnread1to1(
        myUserId: String,
        peerUserId: String,
        sender: String?,
        receiver: String?,
        hasStatusRead: Boolean,
        stampMs: Long,
        openedUtcMs: Long
    ): Boolean {
        if (myUserId.isBlank() || peerUserId.isBlank()) return false
        if (sender.isNullOrBlank()) return false
        if (sender.equals(myUserId, ignoreCase = true)) return false
        if (!sender.equals(peerUserId, ignoreCase = true)) return false
        if (!receiver.isNullOrBlank() && !receiver.equals(myUserId, ignoreCase = true)) return false
        if (hasStatusRead) return false
        return stampMs > openedUtcMs
    }

    fun countUnreadInPeerConversation(
        messages: List<EntityDto>?,
        myUserId: String,
        peerUserId: String,
        openedUtcMillis: Long
    ): Int {
        if (messages.isNullOrEmpty()) return 0
        var n = 0
        for (e in messages) {
            val vals = e.values
            val sender = resolveSender(vals, e.userWhoCreatedId) ?: continue
            val receiver = resolveReceiver(vals)
            val texts = vals?.mapNotNull {
                JsonValues.asText(it.value)?.trim()?.takeIf { t -> t.isNotEmpty() }
            }.orEmpty()
            val valueDateRaw = texts.firstOrNull { ChatTime.looksLikeIsoDate(it) }
            val stamp = ChatTime.resolveMessageMillis(e.creationTime, e.updateTime, valueDateRaw)
            if (
                countsAsUnread1to1(
                    myUserId = myUserId,
                    peerUserId = peerUserId,
                    sender = sender,
                    receiver = receiver,
                    hasStatusRead = MessengerReadReceiptPersist.hasStatusRead(vals),
                    stampMs = stamp,
                    openedUtcMs = openedUtcMillis
                )
            ) {
                n++
            }
        }
        return n
    }
}
