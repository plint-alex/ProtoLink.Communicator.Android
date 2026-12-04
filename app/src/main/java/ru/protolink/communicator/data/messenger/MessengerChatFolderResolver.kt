package ru.protolink.communicator.data.messenger

import retrofit2.HttpException
import ru.protolink.communicator.data.CloudCodes
import ru.protolink.communicator.data.CloudEntityClassify
import ru.protolink.communicator.data.SettingsStore
import ru.protolink.communicator.data.api.AddEntityRequest
import ru.protolink.communicator.data.api.AddValueRequest
import ru.protolink.communicator.data.api.GetEntitiesRequest
import ru.protolink.communicator.data.api.ProtoLinkApi
import ru.protolink.communicator.util.ChatFolderNaming
import ru.protolink.communicator.util.CloudInteractiveListing
import ru.protolink.communicator.util.CloudRootSelection
import ru.protolink.communicator.util.EntityMeta

/**
 * Cache-first chat folder under CloudRoot/Chats/{contact} (client-contract §4).
 * Never grants the folder to the peer — only CloudFile entities get Permissions on create.
 */
class MessengerChatFolderResolver(
    private val api: ProtoLinkApi,
    private val settingsStore: SettingsStore
) {
    fun cacheKey(ownerUserId: String, partnerUserId: String): String =
        "${ownerUserId.lowercase()}:${partnerUserId.lowercase()}"

    fun tryGetCached(ownerUserId: String, partnerUserId: String): String? {
        val key = cacheKey(ownerUserId, partnerUserId)
        val id = settingsStore.load().messengerChatFolderIds[key]
        return id?.takeIf { it.isNotBlank() }
    }

    fun setCached(ownerUserId: String, partnerUserId: String, folderId: String) {
        val key = cacheKey(ownerUserId, partnerUserId)
        val s = settingsStore.load()
        val map = s.messengerChatFolderIds.toMutableMap()
        map[key] = folderId
        settingsStore.save(s.copy(messengerChatFolderIds = map))
    }

    fun clearCached(ownerUserId: String, partnerUserId: String) {
        val key = cacheKey(ownerUserId, partnerUserId)
        val s = settingsStore.load()
        if (!s.messengerChatFolderIds.containsKey(key)) return
        val map = s.messengerChatFolderIds.toMutableMap()
        map.remove(key)
        settingsStore.save(s.copy(messengerChatFolderIds = map))
    }

    suspend fun resolveOrCreate(
        ownerUserId: String,
        partnerUserId: String,
        partnerDisplayName: String?
    ): String {
        val cached = tryGetCached(ownerUserId, partnerUserId)
        if (!cached.isNullOrBlank()) return cached
        return reResolveAndCreate(ownerUserId, partnerUserId, partnerDisplayName)
    }

    /** Single-call fallback after 403/404 on file create (stale cache). */
    suspend fun reResolveAndCreate(
        ownerUserId: String,
        partnerUserId: String,
        partnerDisplayName: String?
    ): String {
        clearCached(ownerUserId, partnerUserId)

        val cloudRootId = ensureCloudRoot(ownerUserId)
        val chatsId = ensureNamedFolder(cloudRootId, ChatFolderNaming.CHATS_FOLDER_NAME)

        val siblings = api.getEntities(
            GetEntitiesRequest(parentIds = listOf(chatsId), includeValues = true, take = 500)
        )
        val siblingNames = siblings
            .filter { CloudEntityClassify.isFolder(it.typeEntityId, it.code) }
            .map { EntityMeta.displayName(it) }

        val folderName = ChatFolderNaming.chooseFolderName(partnerDisplayName, partnerUserId, siblingNames)
        val existing = siblings.firstOrNull { e ->
            CloudEntityClassify.isFolder(e.typeEntityId, e.code) &&
                EntityMeta.displayName(e).equals(folderName, ignoreCase = true)
        }

        val folderId = existing?.id ?: addFolder(chatsId, folderName)
        if (folderId.isBlank()) error("Chat folder create returned empty id")
        setCached(ownerUserId, partnerUserId, folderId)
        return folderId
    }

    companion object {
        fun isStaleFolderFailure(ex: Throwable): Boolean {
            val http = ex as? HttpException
            if (http != null) {
                return http.code() == 403 || http.code() == 404
            }
            val msg = ex.message.orEmpty()
            return msg.contains("HTTP 403", ignoreCase = true) ||
                msg.contains("HTTP 404", ignoreCase = true) ||
                msg.contains(" 403", ignoreCase = true) ||
                msg.contains(" 404", ignoreCase = true)
        }
    }

    private suspend fun ensureCloudRoot(ownerUserId: String): String {
        // Win-parity: kind-parent merge + page under-user fully; MainParentId for non-self prefer.
        val byId = LinkedHashMap<String, CloudRootSelection.Candidate>()
        fun absorb(id: String, creationTime: String?, mainParentId: String?) {
            val key = id.lowercase()
            val next = CloudRootSelection.Candidate(id, creationTime, mainParentId)
            val prev = byId[key]
            if (prev == null) byId[key] = next
            else if (prev.mainParentId.isNullOrBlank() && !mainParentId.isNullOrBlank()) {
                byId[key] = prev.copy(mainParentId = mainParentId)
            }
        }
        runCatching {
            var skip = 0
            while (skip <= 5_000) {
                val kindRoots = api.getEntities(
                    GetEntitiesRequest(
                        parentIds = listOf(
                            CloudCodes.ROOT_KIND_ENTITY_ID,
                            CloudCodes.FOLDER_KIND_ENTITY_ID,
                            ownerUserId
                        ),
                        parentIdsMatchAny = false,
                        includeValues = false,
                        skip = skip,
                        take = 200
                    )
                )
                if (kindRoots.isEmpty()) break
                for (e in kindRoots) absorb(e.id, e.creationTime, e.mainParentId)
                if (kindRoots.size < 200) break
                skip += 200
            }
        }
        var skip = 0
        val pageSize = 200
        while (skip <= 5_000) {
            val underUser = api.getEntities(
                GetEntitiesRequest(
                    parentIds = listOf(ownerUserId),
                    includeValues = false,
                    skip = skip,
                    take = pageSize
                )
            )
            if (underUser.isEmpty()) break
            for (e in underUser) {
                if (!e.code.equals(CloudCodes.CLOUD_ROOT, ignoreCase = true)) continue
                absorb(e.id, e.creationTime, e.mainParentId)
            }
            if (underUser.size < pageSize) break
            skip += pageSize
        }
        val distinct = byId.values.toList()
        if (distinct.isEmpty()) {
            val created = api.addEntity(
                AddEntityRequest(code = CloudCodes.CLOUD_ROOT, parentIds = listOf(ownerUserId))
            )
            return created.id ?: error("CloudRoot create returned empty id")
        }
        val lastOpen = settingsStore.load().lastOpenCloudEntityId
        val preferred = CloudRootSelection.resolvePreferredCloudRootId(
            knownCloudRootIds = distinct.map { it.id }.toSet(),
            lastOpenCloudEntityId = lastOpen,
            currentMyCloudRootId = null
        )
        val counts = if (distinct.size > 1) {
            val map = HashMap<String, Int>(distinct.size)
            for (c in distinct) {
                val kids = runCatching {
                    api.getEntities(
                        GetEntitiesRequest(
                            parentIds = listOf(c.id),
                            includeValues = false,
                            take = CloudInteractiveListing.PAGE_SIZE
                        )
                    )
                }.getOrNull() ?: continue
                map[c.id.lowercase()] = CloudInteractiveListing.folderChildCount(kids)
            }
            map
        } else {
            emptyMap()
        }
        return CloudRootSelection.pickCanonicalPreferringRichness(
            roots = distinct,
            preferredId = preferred,
            folderChildCountByRemoteId = counts
        ) ?: distinct.first().id
    }

    private suspend fun ensureNamedFolder(parentId: String, name: String): String {
        val children = api.getEntities(
            GetEntitiesRequest(parentIds = listOf(parentId), includeValues = true, take = 200)
        )
        val hit = children.firstOrNull { e ->
            CloudEntityClassify.isFolder(e.typeEntityId, e.code) &&
                EntityMeta.displayName(e).equals(name, ignoreCase = true)
        }
        if (hit?.id != null) return hit.id
        return addFolder(parentId, name)
    }

    private suspend fun addFolder(parentId: String, name: String): String {
        val res = api.addEntity(
            AddEntityRequest(
                code = CloudCodes.CLOUD_FOLDER,
                parentIds = listOf(parentId),
                values = listOf(
                    AddValueRequest(value = name, parentIds = listOf(CloudCodes.NAME_TYPE_ID))
                )
            )
        )
        return res.id ?: error("AddEntity folder returned empty id")
    }
}
