package ru.protolink.communicator.util

import ru.protolink.communicator.data.SystemEntities
import ru.protolink.communicator.data.api.AddValueRequest
import ru.protolink.communicator.data.api.EntityValueDto

/**
 * Safe durable mark-read: rewrite the full current value set + `status:read` via UpdateEntity.
 * Never call AddValue(status:read) alone — Api AddValuesInOneVersionAsync stores only supplied values.
 */
object MessengerReadReceiptPersist {
    const val STATUS_READ = "status:read"
    const val UPDATE_ENTITY_PATH = "api/Entities/UpdateEntity"

    /** Reader tip open must durable-mark via UpdateEntity; SignalR message_read alone is not durable. */
    const val READER_OPEN_MUST_PERSIST_DURABLE = true

    /** Incoming (not mine) server message ids eligible for reader-open Persist. */
    fun isIncomingEligibleForReaderPersist(isFromMe: Boolean, messageId: String): Boolean {
        if (isFromMe) return false
        if (messageId.isBlank() || messageId.startsWith("local-", ignoreCase = true)) return false
        return true
    }

    fun hasStatusRead(values: List<EntityValueDto>?): Boolean {
        if (values == null) return false
        for (ev in values) {
            val s = JsonValues.asText(ev.value) ?: continue
            if (s.equals(STATUS_READ, ignoreCase = true)) return true
        }
        return false
    }

    /**
     * NFR-GRAPH-MGC-RR1: group Soft receipts are reader-scoped — `status:read` with the
     * reader User id as a value parent. Bare unscoped `status:read` does not clear group unread.
     */
    fun hasReaderScopedStatusRead(values: List<EntityValueDto>?, readerUserId: String): Boolean {
        if (values == null || readerUserId.isBlank()) return false
        for (ev in values) {
            val s = JsonValues.asText(ev.value) ?: continue
            if (!s.equals(STATUS_READ, ignoreCase = true)) continue
            val parents = ev.parents ?: continue
            if (parents.any { it.equals(readerUserId, ignoreCase = true) }) return true
        }
        return false
    }

    /**
     * MRA1: named readers = distinct user Parents on reader-scoped `status:read` values.
     * Excludes Message/Sent/Received/Contacts system parents and blank/Empty.
     */
    fun listReaderUserIds(values: List<EntityValueDto>?): List<String> {
        if (values == null) return emptyList()
        val set = linkedSetOf<String>()
        for (ev in values) {
            val s = JsonValues.asText(ev.value) ?: continue
            if (!s.equals(STATUS_READ, ignoreCase = true)) continue
            val parents = ev.parents ?: continue
            for (raw in parents) {
                val p = raw.trim()
                if (p.isEmpty()) continue
                if (p.equals(SystemEntities.MESSAGE, ignoreCase = true)
                    || p.equals(SystemEntities.SENT, ignoreCase = true)
                    || p.equals(SystemEntities.RECEIVED, ignoreCase = true)
                    || p.equals(SystemEntities.CONTACTS, ignoreCase = true)
                ) {
                    continue
                }
                if (p.equals("00000000-0000-0000-0000-000000000000", ignoreCase = true)) continue
                set.add(p.lowercase())
            }
        }
        return set.toList()
    }

    /**
     * Build the complete [AddValueRequest] list for UpdateEntity, preserving prior rows
     * and ensuring exactly one `status:read` string value.
     */
    fun buildFullRewriteValues(
        currentValues: List<EntityValueDto>,
        statusReadParentId: String = SystemEntities.MESSAGE
    ): List<AddValueRequest> {
        val result = mutableListOf<AddValueRequest>()
        var hasStatusRead = false

        for (ev in currentValues) {
            val parents = ev.parents ?: emptyList()
            val typeName = ev.type.orEmpty()
            val raw = ev.value ?: continue
            val text = JsonValues.asText(raw)

            when {
                typeName.equals("DateTimeValue", ignoreCase = true) -> {
                    result.add(
                        AddValueRequest(
                            type = AddValueRequest.TYPE_DATETIME,
                            value = text ?: raw.toString().trim('"'),
                            parentIds = parents
                        )
                    )
                }
                else -> {
                    // StringValue or unknown/missing type — treat as string (message cube is string-valued).
                    val s = text ?: continue
                    if (s.equals(STATUS_READ, ignoreCase = true)) {
                        if (hasStatusRead) continue
                        hasStatusRead = true
                    }
                    result.add(
                        AddValueRequest(
                            type = AddValueRequest.TYPE_STRING,
                            value = s,
                            parentIds = parents
                        )
                    )
                }
            }
        }

        if (!hasStatusRead) {
            result.add(
                AddValueRequest(
                    type = AddValueRequest.TYPE_STRING,
                    value = STATUS_READ,
                    parentIds = listOf(statusReadParentId)
                )
            )
        }
        return result
    }
}
