package ru.protolink.communicator.sync.engine

import ru.protolink.communicator.sync.ports.RemoteCloud

/**
 * Ordinary Sync listing-miss guard: parent listChildren can omit a still-visible Cloud kid.
 * Default GetEntities by id hides DeleteEntity rows, so a returned id is still Cloud-visible.
 */
internal object SyncMappedVisibleConfirm {
    private const val PAGE = 200

    suspend fun loadVisibleIds(remote: RemoteCloud, ids: Collection<String>): Set<String> {
        val visible = linkedSetOf<String>()
        val list = ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        for (chunk in list.chunked(PAGE)) {
            val rows = remote.getEntitiesByIds(chunk, includeValues = false)
            for (row in rows) visible.add(row.id)
        }
        return visible
    }
}
