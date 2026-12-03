package ru.protolink.communicator.util

import com.google.gson.JsonParser

/**
 * Prefer Api `GET /api/Messenger/chats` row DTO (NFR-GRAPH-CHATS1 PeerRows ∪ GroupRows).
 */
object MessengerChatsUnion {
    const val CHATS_PATH = "api/Messenger/chats"

    data class ChatRow(
        val kind: String,
        val partnerUserId: String?,
        val conversationGroupId: String?,
        val title: String
    )

    fun parseRows(json: String): List<ChatRow> {
        val root = runCatching { JsonParser.parseString(json) }.getOrNull() ?: return emptyList()
        if (!root.isJsonArray) return emptyList()
        val rows = mutableListOf<ChatRow>()
        for (el in root.asJsonArray) {
            if (el == null || !el.isJsonObject) continue
            val obj = el.asJsonObject
            val kind = readString(obj, "kind") ?: readString(obj, "Kind").orEmpty()
            val title = readString(obj, "title") ?: readString(obj, "Title").orEmpty()
            val partner = readGuid(obj, "partnerUserId") ?: readGuid(obj, "PartnerUserId")
            val group = readGuid(obj, "conversationGroupId") ?: readGuid(obj, "ConversationGroupId")

            if (MessengerConversationScope.isGroupKind(kind)) {
                if (group.isNullOrBlank()) continue
                if (!MessengerConversationScope.isValidXorSelection(null, group)) continue
                rows.add(
                    ChatRow(
                        kind = MessengerConversationScope.KIND_GROUP,
                        partnerUserId = null,
                        conversationGroupId = group,
                        title = title
                    )
                )
                continue
            }

            if (MessengerConversationScope.isPeerKind(kind)) {
                if (partner.isNullOrBlank()) continue
                if (!MessengerConversationScope.isValidXorSelection(partner, null)) continue
                rows.add(
                    ChatRow(
                        kind = MessengerConversationScope.KIND_PEER,
                        partnerUserId = partner,
                        conversationGroupId = null,
                        title = title
                    )
                )
            }
        }
        return rows
    }

    /** Group rows only — peers stay on UserContacts bag path for prefer-online reconcile. */
    fun groupRowsOnly(rows: Iterable<ChatRow>): List<ChatRow> =
        rows.filter { MessengerConversationScope.isGroupKind(it.kind) }

    private fun readString(obj: com.google.gson.JsonObject, name: String): String? {
        val el = obj.get(name) ?: return null
        if (el.isJsonNull || !el.isJsonPrimitive) return null
        return el.asString?.takeIf { it.isNotBlank() }
    }

    private fun readGuid(obj: com.google.gson.JsonObject, name: String): String? {
        val el = obj.get(name) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonPrimitive) return null
        val raw = el.asString?.trim().orEmpty()
        return raw.takeIf { it.length >= 32 }
    }
}
