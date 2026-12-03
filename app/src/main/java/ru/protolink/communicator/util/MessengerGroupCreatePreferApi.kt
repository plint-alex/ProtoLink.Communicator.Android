package ru.protolink.communicator.util

import com.google.gson.JsonParser

/**
 * NDC1 Prefer Api CreateGroup — clients POST here only; never invent ParentIds / SoftHide recreate.
 * Api MinMembers=3 including caller → UI must pick ≥2 other contacts + non-empty title.
 */
object MessengerGroupCreatePreferApi {
    const val CREATE_PATH = "api/Messenger/groups"
    const val MIN_OTHER_MEMBERS = 2

    data class CreateResult(
        val groupId: String,
        val title: String,
        val reused: Boolean
    )

    fun canSubmit(otherMemberIds: Collection<String>, title: String): Boolean {
        val others = distinctValidIds(otherMemberIds)
        return others.size >= MIN_OTHER_MEMBERS && title.trim().isNotEmpty()
    }

    /** Caller-included membership list for Prefer Api body (order-insensitive on server). */
    fun memberUserIdsForRequest(
        selfUserId: String,
        otherMemberIds: Collection<String>
    ): List<String> {
        val self = selfUserId.trim()
        require(self.isNotBlank()) { "selfUserId required" }
        val others = distinctValidIds(otherMemberIds)
            .filter { !it.equals(self, ignoreCase = true) }
        require(others.size >= MIN_OTHER_MEMBERS) {
            "CreateGroup needs ≥$MIN_OTHER_MEMBERS other contacts"
        }
        return (listOf(self) + others).distinctBy { MessengerConversationScope.normalizeId(it) }
    }

    fun parseCreateResponse(json: String): CreateResult? {
        val root = runCatching { JsonParser.parseString(json) }.getOrNull() ?: return null
        if (!root.isJsonObject) return null
        val obj = root.asJsonObject
        val groupId = readGuid(obj, "groupId")
            ?: readGuid(obj, "GroupId")
            ?: readGuid(obj, "conversationGroupId")
            ?: readGuid(obj, "ConversationGroupId")
            ?: return null
        val title = readString(obj, "title") ?: readString(obj, "Title").orEmpty()
        val reused = readBool(obj, "reused") || readBool(obj, "Reused")
        return CreateResult(groupId = groupId, title = title, reused = reused)
    }

    private fun distinctValidIds(ids: Collection<String>): List<String> =
        ids.map { it.trim() }
            .filter { it.length >= 32 }
            .distinctBy { MessengerConversationScope.normalizeId(it) }

    private fun readString(obj: com.google.gson.JsonObject, name: String): String? {
        val el = obj.get(name) ?: return null
        if (el.isJsonNull || !el.isJsonPrimitive) return null
        return el.asString?.takeIf { it.isNotBlank() }
    }

    private fun readGuid(obj: com.google.gson.JsonObject, name: String): String? {
        val raw = readString(obj, name)?.trim().orEmpty()
        return raw.takeIf { it.length >= 32 }
    }

    private fun readBool(obj: com.google.gson.JsonObject, name: String): Boolean {
        val el = obj.get(name) ?: return false
        if (el.isJsonNull || !el.isJsonPrimitive) return false
        return runCatching { el.asBoolean }.getOrDefault(false)
    }
}
