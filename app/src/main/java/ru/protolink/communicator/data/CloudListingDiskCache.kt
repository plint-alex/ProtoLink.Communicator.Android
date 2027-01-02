package ru.protolink.communicator.data

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import ru.protolink.communicator.util.PreferOnlineUiCache
import java.io.File

/**
 * Last-good Cloud folder listings for sick-connection paint.
 * Writes ASAP on successful listing; lazy deeper expand stays on live tree load.
 * Parity with Windows CloudListingDiskCache.
 */
class CloudListingDiskCache(
    rootDir: File
) {
    private val root = rootDir.also { it.mkdirs() }
    private val gson = Gson()
    private val io = Any()

    data class CachedListingItem(
        val id: String,
        val name: String,
        val isFolder: Boolean,
        val mimeType: String? = null,
        val updateTimeUtcMillis: Long = 0L,
        val presence: String? = null,
        val isLocalProvisional: Boolean = false,
        val localRelativePath: String? = null
    )

    /**
     * LDS1: true when a listing file parses as this folder (empty listing is known-empty).
     * Corrupt / mismatched files are missing, not known-empty.
     */
    fun hasSavedListing(folderId: String): Boolean {
        if (folderId.isBlank()) return false
        synchronized(io) {
            return readUnlocked(folderId) != null
        }
    }

    fun tryLoad(folderId: String): List<CachedListingItem> {
        if (folderId.isBlank()) return emptyList()
        synchronized(io) {
            return readUnlocked(folderId).orEmpty()
        }
    }

    /**
     * After NDR1 / Cloud delete: drop deleted ids from every cached parent listing and
     * remove listing files for deleted folders so Soft Ready / last-open cannot paint Both.
     */
    fun removeRemoteIds(remoteIds: Collection<String>): Int {
        val set = remoteIds
            .map { it.replace("-", "").lowercase() }
            .filter { it.isNotEmpty() }
            .toHashSet()
        if (set.isEmpty()) return 0
        synchronized(io) {
            var touched = 0
            try {
                if (!root.isDirectory) return 0
                for (id in remoteIds) {
                    if (id.isBlank()) continue
                    val folderPath = pathFor(id)
                    if (folderPath.isFile && folderPath.delete()) touched++
                }
                val files = root.listFiles { file -> file.name.startsWith("listing-") && file.name.endsWith(".json") }
                    ?: return touched
                for (file in files) {
                    try {
                        val dto = gson.fromJson(file.readText(), ListingFile::class.java) ?: continue
                        val items = dto.items.orEmpty()
                        if (items.isEmpty()) continue
                        val kept = items.filter { it.id.replace("-", "").lowercase() !in set }
                        if (kept.size == items.size) continue
                        touched += items.size - kept.size
                        if (kept.isEmpty()) {
                            file.delete()
                        } else {
                            val next = dto.copy(
                                savedUtcMillis = System.currentTimeMillis(),
                                items = kept
                            )
                            file.writeText(gson.toJson(next))
                        }
                    } catch (_: Exception) {
                        // Best-effort NFR-SYNC-1.
                    }
                }
            } catch (_: Exception) {
                // Best-effort.
            }
            return touched
        }
    }

    fun saveAsap(folderId: String, items: Iterable<CachedListingItem>) {
        if (folderId.isBlank()) return
        if (!PreferOnlineUiCache.shouldWriteCacheAsap(onlineFetchSucceeded = true)) return
        synchronized(io) {
            try {
                root.mkdirs()
                val dto = ListingFile(
                    folderId = folderId,
                    savedUtcMillis = System.currentTimeMillis(),
                    items = items
                        .filter { it.id.isNotBlank() }
                        .map {
                            ItemDto(
                                id = it.id,
                                name = it.name,
                                isFolder = it.isFolder,
                                mimeType = it.mimeType,
                                updateTimeUtcMillis = it.updateTimeUtcMillis,
                                presence = it.presence,
                                isLocalProvisional = it.isLocalProvisional,
                                localRelativePath = it.localRelativePath
                            )
                        }
                )
                pathFor(folderId).writeText(gson.toJson(dto))
            } catch (_: Exception) {
                // Best-effort.
            }
        }
    }

    private fun readUnlocked(folderId: String): List<CachedListingItem>? {
        return try {
            val path = pathFor(folderId)
            if (!path.isFile) return null
            val dto = gson.fromJson(path.readText(), ListingFile::class.java) ?: return null
            if (!dto.folderId.equals(folderId, ignoreCase = true)) return null
            dto.items.orEmpty()
                .filter { it.id.isNotBlank() }
                .map {
                    CachedListingItem(
                        id = it.id,
                        name = it.name.ifBlank { it.id },
                        isFolder = it.isFolder,
                        mimeType = it.mimeType,
                        updateTimeUtcMillis = it.updateTimeUtcMillis,
                        presence = it.presence,
                        isLocalProvisional = it.isLocalProvisional ||
                            it.id.replace("-", "").lowercase().startsWith("c101"),
                        localRelativePath = it.localRelativePath
                    )
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun pathFor(folderId: String): File =
        File(root, "listing-${folderId.replace("-", "").lowercase()}.json")

    private data class ListingFile(
        @SerializedName("folderId") val folderId: String = "",
        @SerializedName("savedUtcMillis") val savedUtcMillis: Long = 0L,
        @SerializedName("items") val items: List<ItemDto>? = null
    )

    private data class ItemDto(
        @SerializedName("id") val id: String = "",
        @SerializedName("name") val name: String = "",
        @SerializedName("isFolder") val isFolder: Boolean = false,
        @SerializedName("mimeType") val mimeType: String? = null,
        @SerializedName("updateTimeUtcMillis") val updateTimeUtcMillis: Long = 0L,
        @SerializedName("presence") val presence: String? = null,
        @SerializedName("isLocalProvisional") val isLocalProvisional: Boolean = false,
        @SerializedName("localRelativePath") val localRelativePath: String? = null
    )
}
