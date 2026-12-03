package ru.protolink.communicator.data

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import ru.protolink.communicator.util.MessengerConversationScope
import ru.protolink.communicator.util.PreferOnlineUiCache
import java.io.File

/**
 * Last-good Messenger contacts + open-chat pages for sick-connection paint.
 * Writes ASAP on successful Api fetch; never blocks UI (best-effort IO).
 * Parity with Windows MessengerDiskCache (filesDir instead of LocalAppData).
 */
class MessengerDiskCache(
    rootDir: File
) {
    private val root = rootDir.also { it.mkdirs() }
    private val gson = Gson()
    private val io = Any()

    data class CachedContact(
        val id: String,
        val name: String,
        val isGroup: Boolean = false
    )

    data class CachedMessage(
        val entityId: String,
        val text: String,
        val senderName: String,
        val timestampUtcMillis: Long,
        val isFromMe: Boolean,
        val attachmentIds: List<String> = emptyList(),
        val isDeleted: Boolean = false,
        val isEdited: Boolean = false
    )

    fun tryLoadContacts(ownerUserId: String): List<CachedContact> {
        if (ownerUserId.isBlank()) return emptyList()
        synchronized(io) {
            return try {
                val dto = readContactsFile(ownerUserId) ?: return emptyList()
                dto.contacts.orEmpty()
                    .filter { it.id.isNotBlank() }
                    .map {
                        CachedContact(
                            id = it.id,
                            name = it.name.ifBlank { it.id },
                            isGroup = it.isGroup || MessengerConversationScope.isGroupKind(it.kind)
                        )
                    }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    /** Last-good UserContacts bag id for StartupFast prefer-online cold start. */
    fun tryLoadUserContactsBagId(ownerUserId: String): String? {
        if (ownerUserId.isBlank()) return null
        synchronized(io) {
            return try {
                val dto = readContactsFile(ownerUserId) ?: return null
                if (!dto.ownerUserId.equals(ownerUserId, ignoreCase = true)) return null
                dto.userContactsBagId?.takeIf { it.isNotBlank() }
            } catch (_: Exception) {
                null
            }
        }
    }

    fun saveContactsAsap(
        ownerUserId: String,
        contacts: Iterable<CachedContact>,
        userContactsBagId: String? = null
    ) {
        if (ownerUserId.isBlank()) return
        if (!PreferOnlineUiCache.shouldWriteCacheAsap(onlineFetchSucceeded = true)) return
        synchronized(io) {
            try {
                root.mkdirs()
                val contactDtos = contacts
                    .filter { it.id.isNotBlank() }
                    .map {
                        ContactDto(
                            id = it.id,
                            name = it.name,
                            isGroup = it.isGroup,
                            kind = if (it.isGroup) {
                                MessengerConversationScope.KIND_GROUP
                            } else {
                                MessengerConversationScope.KIND_PEER
                            }
                        )
                    }
                // Self-only / empty must not keep a sticky thin priorBag as cold-start authority.
                val partnerBearing =
                    PreferOnlineUiCache.shouldPersistUserContactsBagId(contactDtos.size)
                val priorBag = runCatching {
                    readContactsFile(ownerUserId)?.userContactsBagId?.takeIf { it.isNotBlank() }
                }.getOrNull()
                val bagId = when {
                    !partnerBearing -> ""
                    !userContactsBagId.isNullOrBlank() -> userContactsBagId
                    else -> priorBag.orEmpty()
                }
                val dto = ContactsFile(
                    ownerUserId = ownerUserId,
                    savedUtcMillis = System.currentTimeMillis(),
                    userContactsBagId = bagId,
                    contacts = contactDtos
                )
                contactsPath(ownerUserId).writeText(gson.toJson(dto))
            } catch (_: Exception) {
                // Best-effort; UI must not fail.
            }
        }
    }

    fun tryLoadMessages(
        ownerUserId: String,
        conversationId: String,
        isGroup: Boolean = false
    ): List<CachedMessage> {
        if (ownerUserId.isBlank() || conversationId.isBlank()) return emptyList()
        synchronized(io) {
            return try {
                val path = messagesPath(ownerUserId, conversationId, isGroup)
                if (!path.isFile) return emptyList()
                val dto = gson.fromJson(path.readText(), MessagesFile::class.java) ?: return emptyList()
                if (!dto.ownerUserId.equals(ownerUserId, ignoreCase = true)) return emptyList()
                if (isGroup) {
                    if (!dto.conversationGroupId.equals(conversationId, ignoreCase = true) ||
                        dto.kind.equals(MessengerConversationScope.KIND_PEER, ignoreCase = true)
                    ) {
                        return emptyList()
                    }
                } else if (!dto.partnerUserId.equals(conversationId, ignoreCase = true) ||
                    dto.kind.equals(MessengerConversationScope.KIND_GROUP, ignoreCase = true)
                ) {
                    return emptyList()
                }
                dto.messages.orEmpty()
                    .filter { it.entityId.isNotBlank() }
                    .map {
                        CachedMessage(
                            entityId = it.entityId,
                            text = it.text.orEmpty(),
                            senderName = it.senderName.orEmpty(),
                            timestampUtcMillis = it.timestampUtcMillis,
                            isFromMe = it.isFromMe,
                            attachmentIds = it.attachmentIds.orEmpty().filter { id -> id.isNotBlank() },
                            isDeleted = it.isDeleted,
                            isEdited = it.isEdited && !it.isDeleted
                        )
                    }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun saveMessagesAsap(
        ownerUserId: String,
        conversationId: String,
        messages: Iterable<CachedMessage>,
        isGroup: Boolean = false
    ) {
        if (ownerUserId.isBlank() || conversationId.isBlank()) return
        if (!PreferOnlineUiCache.shouldWriteCacheAsap(onlineFetchSucceeded = true)) return
        synchronized(io) {
            try {
                root.mkdirs()
                val dto = MessagesFile(
                    ownerUserId = ownerUserId,
                    partnerUserId = if (isGroup) "" else conversationId,
                    conversationGroupId = if (isGroup) conversationId else "",
                    kind = if (isGroup) {
                        MessengerConversationScope.KIND_GROUP
                    } else {
                        MessengerConversationScope.KIND_PEER
                    },
                    savedUtcMillis = System.currentTimeMillis(),
                    messages = messages.map {
                        MessageDto(
                            entityId = it.entityId,
                            text = it.text,
                            senderName = it.senderName,
                            timestampUtcMillis = it.timestampUtcMillis,
                            isFromMe = it.isFromMe,
                            attachmentIds = it.attachmentIds,
                            isDeleted = it.isDeleted,
                            isEdited = it.isEdited && !it.isDeleted
                        )
                    }
                )
                messagesPath(ownerUserId, conversationId, isGroup).writeText(gson.toJson(dto))
            } catch (_: Exception) {
                // Best-effort.
            }
        }
    }

    /** NDC1 1:1 hide-for-me — durable partner omit keyed by owner. */
    fun tryLoadHiddenPeerIds(ownerUserId: String): Set<String> {
        if (ownerUserId.isBlank()) return emptySet()
        synchronized(io) {
            return try {
                val path = hiddenPeersPath(ownerUserId)
                if (!path.isFile) return emptySet()
                val dto = gson.fromJson(path.readText(), HiddenPeersFile::class.java) ?: return emptySet()
                if (!dto.ownerUserId.equals(ownerUserId, ignoreCase = true)) return emptySet()
                dto.partnerUserIds.orEmpty()
                    .map { it.trim() }
                    .filter { it.length >= 32 }
                    .distinctBy { MessengerConversationScope.normalizeId(it) }
                    .toSet()
            } catch (_: Exception) {
                emptySet()
            }
        }
    }

    fun saveHiddenPeerIdsAsap(ownerUserId: String, partnerUserIds: Collection<String>) {
        if (ownerUserId.isBlank()) return
        synchronized(io) {
            try {
                root.mkdirs()
                val ids = partnerUserIds
                    .map { it.trim() }
                    .filter { it.length >= 32 }
                    .distinctBy { MessengerConversationScope.normalizeId(it) }
                val dto = HiddenPeersFile(
                    ownerUserId = ownerUserId,
                    savedUtcMillis = System.currentTimeMillis(),
                    partnerUserIds = ids
                )
                hiddenPeersPath(ownerUserId).writeText(gson.toJson(dto))
            } catch (_: Exception) {
                // Best-effort.
            }
        }
    }

    /** CACHE1/NDC1 — wipe local group message page after Prefer Api omit or leave. */
    fun deleteGroupMessagesAsap(ownerUserId: String, conversationGroupId: String) {
        if (ownerUserId.isBlank() || conversationGroupId.isBlank()) return
        synchronized(io) {
            runCatching { messagesPath(ownerUserId, conversationGroupId, isGroup = true).delete() }
        }
    }

    private fun readContactsFile(ownerUserId: String): ContactsFile? {
        val path = contactsPath(ownerUserId)
        if (!path.isFile) return null
        val dto = gson.fromJson(path.readText(), ContactsFile::class.java) ?: return null
        if (!dto.ownerUserId.equals(ownerUserId, ignoreCase = true)) return null
        return dto
    }

    private fun contactsPath(ownerUserId: String): File =
        File(root, "contacts-${MessengerConversationScope.normalizeId(ownerUserId)}.json")

    private fun hiddenPeersPath(ownerUserId: String): File =
        File(root, "hidden-peers-${MessengerConversationScope.normalizeId(ownerUserId)}.json")

    private fun messagesPath(ownerUserId: String, conversationId: String, isGroup: Boolean): File =
        File(root, MessengerConversationScope.messagesDiskFileName(ownerUserId, isGroup, conversationId))

    private data class HiddenPeersFile(
        @SerializedName("ownerUserId") val ownerUserId: String = "",
        @SerializedName("savedUtcMillis") val savedUtcMillis: Long = 0L,
        @SerializedName("partnerUserIds") val partnerUserIds: List<String>? = null
    )

    private data class ContactsFile(
        @SerializedName("ownerUserId") val ownerUserId: String = "",
        @SerializedName("savedUtcMillis") val savedUtcMillis: Long = 0L,
        @SerializedName("userContactsBagId") val userContactsBagId: String? = null,
        @SerializedName("contacts") val contacts: List<ContactDto>? = null
    )

    private data class ContactDto(
        @SerializedName("id") val id: String = "",
        @SerializedName("name") val name: String = "",
        @SerializedName("isGroup") val isGroup: Boolean = false,
        @SerializedName("kind") val kind: String = ""
    )

    private data class MessagesFile(
        @SerializedName("ownerUserId") val ownerUserId: String = "",
        @SerializedName("partnerUserId") val partnerUserId: String = "",
        @SerializedName("conversationGroupId") val conversationGroupId: String = "",
        @SerializedName("kind") val kind: String = "",
        @SerializedName("savedUtcMillis") val savedUtcMillis: Long = 0L,
        @SerializedName("messages") val messages: List<MessageDto>? = null
    )

    private data class MessageDto(
        @SerializedName("entityId") val entityId: String = "",
        @SerializedName("text") val text: String? = null,
        @SerializedName("senderName") val senderName: String? = null,
        @SerializedName("timestampUtcMillis") val timestampUtcMillis: Long = 0L,
        @SerializedName("isFromMe") val isFromMe: Boolean = false,
        @SerializedName("attachmentIds") val attachmentIds: List<String>? = null,
        @SerializedName("isDeleted") val isDeleted: Boolean = false,
        @SerializedName("isEdited") val isEdited: Boolean = false
    )
}
