package ru.protolink.communicator.util

import com.google.gson.JsonParser
import java.time.Instant
import java.util.UUID

/**
 * NFR-API-MSG-MED1 / M15 — Prefer Api edit + soft-delete only.
 * SoftHide / raw UpdateEntity / invent ParentIds / Cloud revoke are rejected as lasting paths.
 */
object MessengerEditDeletePreferApi {
    const val EDIT_PATH_FORMAT = "api/Messenger/messages/%s"
    const val DELETE_PATH_FORMAT = "api/Messenger/messages/%s/delete"
    const val EDITED_PREFIX = "edited:"
    const val STATUS_DELETED = "status:deleted"

    fun buildEditPath(messageId: String): String {
        val id = requireMessageId(messageId)
        return EDIT_PATH_FORMAT.format(id)
    }

    fun buildDeletePath(messageId: String): String {
        val id = requireMessageId(messageId)
        return DELETE_PATH_FORMAT.format(id)
    }

    fun buildEditBody(bodyText: String?): Map<String, String> =
        mapOf("bodyText" to (bodyText ?: ""))

    /** Lasting edit/delete must call Prefer Api; SoftHide-as-delete is forbidden. */
    fun isSoftHideDeleteAllowed(): Boolean = false

    /** Lasting edit/delete must not use raw client UpdateEntity. */
    fun isRawUpdateEntityEditDeleteAllowed(): Boolean = false

    /** Clients must not invent ParentIds as lasting edit/delete. */
    fun isClientParentIdsEditDeleteAllowed(): Boolean = false

    /**
     * FE menu gate: sender when [isFromMe] (sender: / UserWhoCreatedId)
     * and message is lasting, not deleted, not a date chip, not optimistic local-*.
     */
    fun canSenderMutate(
        isFromMe: Boolean,
        isDateSeparator: Boolean,
        isDeleted: Boolean,
        entityId: String?
    ): Boolean {
        if (!isFromMe || isDateSeparator || isDeleted) return false
        return ShareAccountStrings.formatEntityIdForClipboard(entityId) != null
    }

    /**
     * AT-MED-10: text-only cannot save whitespace-only; attachment caption may be empty.
     */
    fun canSaveEditedBody(bodyText: String?, attachmentCount: Int): Boolean {
        if (attachmentCount > 0) return true
        return !bodyText.isNullOrBlank()
    }

    fun isStatusDeleted(value: String?): Boolean =
        value != null && value.equals(STATUS_DELETED, ignoreCase = true)

    fun isEditedMarker(value: String?): Boolean =
        !value.isNullOrEmpty() && value.startsWith(EDITED_PREFIX)

    fun tryParseEditedAt(value: String?): Instant? {
        if (!isEditedMarker(value)) return null
        return parseInstantLenient(value!!.substring(EDITED_PREFIX.length))
    }

    data class EditResponse(val messageId: String, val editedAt: Instant?)
    data class DeleteResponse(val messageId: String, val deleted: Boolean)

    fun parseEditResponse(json: String?): EditResponse? {
        if (json.isNullOrBlank()) return null
        return try {
            val root = JsonParser.parseString(json).asJsonObject
            val messageId = readGuid(root, "messageId", "MessageId") ?: return null
            val editedRaw = readString(root, "editedAt", "EditedAt")
            val editedAt = editedRaw?.let { parseInstantLenient(it) }
            EditResponse(messageId, editedAt)
        } catch (_: Exception) {
            null
        }
    }

    fun parseDeleteResponse(json: String?): DeleteResponse? {
        if (json.isNullOrBlank()) return null
        return try {
            val root = JsonParser.parseString(json).asJsonObject
            val messageId = readGuid(root, "messageId", "MessageId") ?: return null
            val deletedEl = root.get("deleted") ?: root.get("Deleted")
            val deleted = when {
                deletedEl == null || deletedEl.isJsonNull -> true
                deletedEl.isJsonPrimitive && deletedEl.asJsonPrimitive.isBoolean -> deletedEl.asBoolean
                else -> true
            }
            DeleteResponse(messageId, deleted)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseInstantLenient(raw: String): Instant? =
        runCatching { Instant.parse(raw) }.getOrNull()
            ?: runCatching { java.time.OffsetDateTime.parse(raw).toInstant() }.getOrNull()
            ?: runCatching {
                // .NET round-trip may emit 7 fractional digits; keep first 9 (or fewer).
                val m = Regex("""^(.*?\.)(\d{1,9})\d*(Z|[+-].*)$""").matchEntire(raw) ?: return@runCatching null
                Instant.parse(m.groupValues[1] + m.groupValues[2] + m.groupValues[3])
            }.getOrNull()

    private fun requireMessageId(messageId: String): String {
        val raw = messageId.trim()
        require(raw.isNotEmpty()) { "messageId required" }
        val uuid = UUID.fromString(raw)
        require(uuid.mostSignificantBits != 0L || uuid.leastSignificantBits != 0L) {
            "messageId required"
        }
        return uuid.toString()
    }

    private fun readGuid(root: com.google.gson.JsonObject, camel: String, pascal: String): String? {
        val raw = readString(root, camel, pascal) ?: return null
        return ShareAccountStrings.formatEntityIdForClipboard(raw)
    }

    private fun readString(root: com.google.gson.JsonObject, camel: String, pascal: String): String? {
        val el = root.get(camel) ?: root.get(pascal) ?: return null
        if (el.isJsonNull || !el.isJsonPrimitive) return null
        return el.asString.takeIf { it.isNotBlank() }
    }
}
