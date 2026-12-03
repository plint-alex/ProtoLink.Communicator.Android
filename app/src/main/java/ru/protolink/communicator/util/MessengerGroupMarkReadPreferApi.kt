package ru.protolink.communicator.util

/**
 * NFR-API-MGC-RR1 Prefer Api Soft receipts paths — clients call these; never invent ParentIds
 * or pairwise 1:1 receipt fan-out for group mark-read.
 */
object MessengerGroupMarkReadPreferApi {
    const val BATCH_READ_PATH_FORMAT = "api/Messenger/groups/%s/messages/read"
    const val SINGLE_READ_PATH_FORMAT = "api/Messenger/messages/%s/read"

    fun buildBatchReadPath(conversationGroupId: String): String {
        val id = conversationGroupId.trim()
        require(id.length >= 32) { "conversationGroupId required" }
        return BATCH_READ_PATH_FORMAT.format(id)
    }

    fun buildSingleReadPath(messageId: String): String {
        val id = messageId.trim()
        require(id.length >= 32) { "messageId required" }
        return SINGLE_READ_PATH_FORMAT.format(id)
    }

    fun buildBatchBody(messageIds: Collection<String>): Map<String, List<String>> {
        val emptyGuid = "00000000-0000-0000-0000-000000000000"
        val distinct = messageIds
            .map { it.trim() }
            .filter { it.length >= 32 && !it.equals(emptyGuid, ignoreCase = true) }
            .distinctBy { it.lowercase() }
        return mapOf("messageIds" to distinct)
    }

    fun buildSingleBody(conversationGroupId: String): Map<String, String> =
        mapOf("conversationGroupId" to conversationGroupId.trim())

    /** Clients must not invent ParentIds as lasting group mark-read. */
    fun isClientParentIdsMarkReadAllowed(): Boolean = false
}
