package ru.protolink.communicator.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ru.protolink.communicator.sync.model.SyncItemMeta
import ru.protolink.communicator.sync.engine.PathUtil
import ru.protolink.communicator.data.CloudListingDiskCache
import ru.protolink.communicator.sync.ports.MetadataStore
import ru.protolink.communicator.sync.ports.SyncTombstone
import ru.protolink.communicator.sync.ports.SyncTombstoneStore
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val key: String,
    val mappingId: String,
    val remoteId: String,
    val parentRemoteId: String,
    val relativePath: String,
    val isFolder: Boolean,
    val sizeBytes: Long,
    val remoteUpdateTimeEpochMs: Long?,
    val contentHash: String = "",
    val localUpdateTimeEpochMs: Long? = null
)

@Entity(tableName = "sync_root")
data class SyncRootEntity(
    @PrimaryKey val mappingId: String,
    val lastSyncEpochMs: Long
)

@Entity(tableName = "sync_tombstone", primaryKeys = ["mappingId", "relativePath"])
data class SyncTombstoneEntity(
    val mappingId: String,
    val relativePath: String,
    val remoteId: String,
    val isFolder: Boolean,
    val kind: String
)

@Dao
interface SyncMetaDao {
    @Query("SELECT * FROM sync_meta WHERE mappingId = :mappingId")
    suspend fun getAll(mappingId: String): List<SyncMetaEntity>

    @Query("SELECT * FROM sync_meta")
    suspend fun getAll(): List<SyncMetaEntity>

    @Query("SELECT * FROM sync_meta WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findByRemoteId(remoteId: String): SyncMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SyncMetaEntity)

    @Query("DELETE FROM sync_meta WHERE mappingId = :mappingId AND relativePath = :relativePath")
    suspend fun delete(mappingId: String, relativePath: String)

    @Query("DELETE FROM sync_meta WHERE remoteId = :remoteId")
    suspend fun deleteByRemoteId(remoteId: String)

    @Query("DELETE FROM sync_meta WHERE lower(replace(remoteId, '-', '')) IN (:normalizedIds)")
    suspend fun deleteByNormalizedRemoteIds(normalizedIds: List<String>)

    @Query("DELETE FROM sync_meta WHERE mappingId = :mappingId")
    suspend fun clearMapping(mappingId: String)

    @Query("SELECT * FROM sync_root WHERE mappingId = :mappingId LIMIT 1")
    suspend fun getRoot(mappingId: String): SyncRootEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoot(entity: SyncRootEntity)
}

@Dao
interface SyncTombstoneDao {
    @Query("SELECT * FROM sync_tombstone")
    suspend fun getAll(): List<SyncTombstoneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SyncTombstoneEntity)

    @Query("DELETE FROM sync_tombstone WHERE mappingId = :mappingId AND relativePath = :relativePath")
    suspend fun deletePath(mappingId: String, relativePath: String)

    @Query("DELETE FROM sync_tombstone WHERE lower(replace(remoteId, '-', '')) = :normalizedId")
    suspend fun deleteRemoteId(normalizedId: String)

    @Query("DELETE FROM sync_tombstone WHERE mappingId = :mappingId")
    suspend fun clearMapping(mappingId: String)

    @Query(
        "DELETE FROM sync_tombstone WHERE mappingId = :mappingId AND (" +
            "relativePath = :relativePath OR lower(replace(remoteId, '-', '')) = :normalizedId)"
    )
    suspend fun deletePathOrRemote(mappingId: String, relativePath: String, normalizedId: String)
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sync_meta ADD COLUMN contentHash TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS sync_tombstone (" +
                "mappingId TEXT NOT NULL, " +
                "relativePath TEXT NOT NULL, " +
                "remoteId TEXT NOT NULL, " +
                "isFolder INTEGER NOT NULL, " +
                "kind TEXT NOT NULL, " +
                "PRIMARY KEY(mappingId, relativePath))"
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sync_meta ADD COLUMN localUpdateTimeEpochMs INTEGER")
    }
}

@Database(
    entities = [SyncMetaEntity::class, SyncRootEntity::class, SyncTombstoneEntity::class],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun syncMetaDao(): SyncMetaDao
    abstract fun syncTombstoneDao(): SyncTombstoneDao
}

@Singleton
class RoomMetadataStore @Inject constructor(
    private val dao: SyncMetaDao,
    tombstoneDao: SyncTombstoneDao,
    private val listingCache: CloudListingDiskCache?
) : MetadataStore {
    constructor(dao: SyncMetaDao, tombstoneDao: SyncTombstoneDao) : this(dao, tombstoneDao, null)

    override val tombstones: SyncTombstoneStore = RoomSyncTombstoneStore(tombstoneDao)

    private fun key(mappingId: String, path: String) = "$mappingId|$path"

    override fun getAll(mappingId: String): List<SyncItemMeta> =
        kotlinx.coroutines.runBlocking { dao.getAll(mappingId).map { it.toModel() } }

    override fun getAllRemoteIds(): Set<String> =
        kotlinx.coroutines.runBlocking { dao.getAll().map { it.remoteId }.toSet() }

    override fun findByRemoteId(remoteId: String): SyncItemMeta? =
        kotlinx.coroutines.runBlocking { dao.findByRemoteId(remoteId)?.toModel() }

    override fun upsert(item: SyncItemMeta) {
        kotlinx.coroutines.runBlocking {
            val prior = if (item.localUpdateTime == null) {
                dao.getAll(item.mappingId).firstOrNull {
                    PathUtil.normalize(it.relativePath) == PathUtil.normalize(item.relativePath)
                }
            } else {
                null
            }
            val localMs = item.localUpdateTime?.toEpochMilli() ?: prior?.localUpdateTimeEpochMs
            dao.upsert(
                SyncMetaEntity(
                    key = key(item.mappingId, item.relativePath),
                    mappingId = item.mappingId,
                    remoteId = item.remoteId,
                    parentRemoteId = item.parentRemoteId,
                    relativePath = item.relativePath,
                    isFolder = item.isFolder,
                    sizeBytes = item.sizeBytes,
                    remoteUpdateTimeEpochMs = item.remoteUpdateTime?.toEpochMilli(),
                    contentHash = item.contentHash,
                    localUpdateTimeEpochMs = localMs
                )
            )
        }
    }

    override fun delete(mappingId: String, relativePath: String) {
        kotlinx.coroutines.runBlocking { dao.delete(mappingId, relativePath) }
    }

    override fun deleteByRemoteId(remoteId: String) {
        kotlinx.coroutines.runBlocking { dao.deleteByRemoteId(remoteId) }
    }

    override fun removeByRemoteIds(remoteIds: Collection<String>): Int {
        val normalized = remoteIds
            .asSequence()
            .map { it.replace("-", "").lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (normalized.isEmpty()) return 0
        return kotlinx.coroutines.runBlocking {
            var removed = 0
            for (chunk in normalized.chunked(200)) {
                val before = dao.getAll().count { row ->
                    row.remoteId.replace("-", "").lowercase() in chunk
                }
                dao.deleteByNormalizedRemoteIds(chunk)
                removed += before
            }
            removed
        }
    }

    override fun getLastSyncUtc(mappingId: String): Instant? =
        kotlinx.coroutines.runBlocking {
            dao.getRoot(mappingId)?.lastSyncEpochMs?.let { Instant.ofEpochMilli(it) }
        }

    override fun setLastSyncUtc(mappingId: String, time: Instant) {
        kotlinx.coroutines.runBlocking {
            dao.upsertRoot(SyncRootEntity(mappingId, time.toEpochMilli()))
        }
    }

    override fun clearMapping(mappingId: String) {
        kotlinx.coroutines.runBlocking { dao.clearMapping(mappingId) }
        tombstones.clearMapping(mappingId)
    }

    override fun dropListingCacheRemoteIds(remoteIds: Collection<String>) {
        listingCache?.removeRemoteIds(remoteIds)
    }

    private fun SyncMetaEntity.toModel() = SyncItemMeta(
        mappingId = mappingId,
        remoteId = remoteId,
        parentRemoteId = parentRemoteId,
        relativePath = relativePath,
        isFolder = isFolder,
        sizeBytes = sizeBytes,
        remoteUpdateTime = remoteUpdateTimeEpochMs?.let { Instant.ofEpochMilli(it) },
        contentHash = contentHash,
        localUpdateTime = localUpdateTimeEpochMs?.let { Instant.ofEpochMilli(it) }
    )
}

class RoomSyncTombstoneStore(
    private val dao: SyncTombstoneDao
) : SyncTombstoneStore {
    override fun persistDelete(mappingId: String, relativePath: String, remoteId: String, isFolder: Boolean) =
        persist(mappingId, relativePath, remoteId, isFolder, SyncTombstone.KIND_DELETE)

    override fun persistHide(mappingId: String, relativePath: String, remoteId: String, isFolder: Boolean) =
        persist(mappingId, relativePath, remoteId, isFolder, SyncTombstone.KIND_HIDE)

    override fun persistNoResurrect(mappingId: String, relativePath: String, remoteId: String, isFolder: Boolean) =
        persist(mappingId, relativePath, remoteId, isFolder, SyncTombstone.KIND_NO_RESURRECT)

    override fun contains(mappingId: String, relativePath: String?, remoteId: String): Boolean =
        find(mappingId, relativePath, remoteId) != null

    override fun isUnderTombstone(mappingId: String, relativePath: String?): Boolean {
        val path = PathUtil.normalize(relativePath ?: "")
        return kotlinx.coroutines.runBlocking {
            dao.getAll().any { row ->
                row.mappingId.equals(mappingId, ignoreCase = true) && run {
                    val root = PathUtil.normalize(row.relativePath)
                    path.equals(root, ignoreCase = true) ||
                        (root.isNotEmpty() && path.startsWith("$root/", ignoreCase = true))
                }
            }
        }
    }

    override fun kindOf(mappingId: String, relativePath: String?, remoteId: String): String? =
        find(mappingId, relativePath, remoteId)?.kind

    override fun isHideTombstone(mappingId: String, relativePath: String?, remoteId: String): Boolean =
        kindOf(mappingId, relativePath, remoteId).equals(SyncTombstone.KIND_HIDE, ignoreCase = true)

    override fun blocksAddEntity(mappingId: String, relativePath: String?): Boolean =
        contains(mappingId, relativePath, "") || isUnderTombstone(mappingId, relativePath)

    override fun liftPath(mappingId: String, relativePath: String?) {
        kotlinx.coroutines.runBlocking {
            dao.deletePath(mappingId, PathUtil.normalize(relativePath ?: ""))
        }
    }

    override fun liftRemoteId(remoteId: String) {
        if (remoteId.isBlank()) return
        kotlinx.coroutines.runBlocking {
            dao.deleteRemoteId(remoteId.replace("-", "").lowercase())
        }
    }

    override fun clearMapping(mappingId: String) {
        if (mappingId.isBlank()) return
        kotlinx.coroutines.runBlocking { dao.clearMapping(mappingId) }
    }

    override fun snapshot(): List<SyncTombstone> =
        kotlinx.coroutines.runBlocking {
            dao.getAll().map {
                SyncTombstone(it.mappingId, it.relativePath, it.remoteId, it.isFolder, it.kind)
            }
        }

    private fun persist(
        mappingId: String,
        relativePath: String,
        remoteId: String,
        isFolder: Boolean,
        kind: String
    ) {
        if (remoteId.isBlank() && relativePath.isBlank()) return
        val path = PathUtil.normalize(relativePath)
        kotlinx.coroutines.runBlocking {
            dao.deletePathOrRemote(mappingId, path, remoteId.replace("-", "").lowercase())
            dao.upsert(SyncTombstoneEntity(mappingId, path, remoteId, isFolder, kind))
        }
    }

    private fun find(mappingId: String, relativePath: String?, remoteId: String): SyncTombstoneEntity? {
        val path = PathUtil.normalize(relativePath ?: "")
        return kotlinx.coroutines.runBlocking {
            val rows = dao.getAll()
            rows.firstOrNull {
                it.mappingId.equals(mappingId, ignoreCase = true) &&
                    PathUtil.normalize(it.relativePath).equals(path, ignoreCase = true)
            } ?: if (remoteId.isBlank()) {
                null
            } else {
                val want = remoteId.replace("-", "").lowercase()
                rows.firstOrNull {
                    it.mappingId.equals(mappingId, ignoreCase = true) &&
                        it.remoteId.replace("-", "").lowercase() == want
                }
            }
        }
    }
}
