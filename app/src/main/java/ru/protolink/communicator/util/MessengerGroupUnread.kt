package ru.protolink.communicator.util

import ru.protolink.communicator.data.api.EntityValueDto

/**
 * NFR-GRAPH-MGC-RR1 unread derivation for group Chats badges: shared MessagesToGroup message,
 * current member, not sender, no reader-scoped `status:read` for U. Local open watermark
 * may accelerate UI clear but must not become a lasting dual unread ledger.
 */
object MessengerGroupUnread {
    fun tryResolveGroupReceiver(receiver: String?, knownGroupIds: Set<String>): String? {
        if (receiver.isNullOrBlank() || knownGroupIds.isEmpty()) return null
        val key = receiver.trim().lowercase()
        if (key.length < 32) return null
        return knownGroupIds.firstOrNull { it.equals(receiver.trim(), ignoreCase = true) }
    }

    fun countsAsUnreadForReader(
        readerUserId: String,
        sender: String?,
        values: List<EntityValueDto>?,
        messageUtcMillis: Long,
        openedUtcMillis: Long
    ): Boolean {
        if (readerUserId.isBlank()) return false
        if (sender.isNullOrBlank()) return false
        if (sender.equals(readerUserId, ignoreCase = true)) return false
        if (MessengerReadReceiptPersist.hasReaderScopedStatusRead(values, readerUserId)) return false
        return messageUtcMillis > openedUtcMillis
    }
}
