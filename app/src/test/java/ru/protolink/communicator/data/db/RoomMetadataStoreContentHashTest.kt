package ru.protolink.communicator.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.protolink.communicator.sync.model.SyncItemMeta
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class RoomMetadataStoreContentHashTest {
    private lateinit var db: AppDatabase
    private lateinit var store: RoomMetadataStore

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        store = RoomMetadataStore(db.syncMetaDao(), db.syncTombstoneDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun upsert_roundTripsContentHash() {
        val hash = "abcdef0123456789"
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "r1",
                parentRemoteId = "root",
                relativePath = "films/index.html",
                isFolder = false,
                sizeBytes = 4,
                remoteUpdateTime = Instant.EPOCH,
                contentHash = hash
            )
        )
        val loaded = store.getAll("m1").single()
        assertThat(loaded.contentHash).isEqualTo(hash)
        assertThat(loaded.relativePath).isEqualTo("films/index.html")
    }

    @Test
    fun tombstone_persistsOutsideSyncMeta_andSurvivesReload() {
        store.tombstones.persistDelete("m1", "gone_test/folder", "rid-1", isFolder = true)
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "keep",
                parentRemoteId = "root",
                relativePath = "keep.txt",
                isFolder = false,
                sizeBytes = 1
            )
        )
        assertThat(store.getAll("m1").none { it.relativePath == "gone_test/folder" }).isTrue()
        assertThat(store.tombstones.contains("m1", "gone_test/folder", "rid-1")).isTrue()

        val restarted = RoomMetadataStore(db.syncMetaDao(), db.syncTombstoneDao())
        assertThat(restarted.tombstones.contains("m1", "gone_test/folder", "rid-1")).isTrue()
        assertThat(restarted.getAll("m1").single().relativePath).isEqualTo("keep.txt")
    }

    @Test
    fun upsert_roundTripsLocalUpdateTime() {
        val whenUtc = Instant.parse("2027-01-02T15:00:00Z")
        store.upsert(
            SyncItemMeta(
                mappingId = "m1",
                remoteId = "r1",
                parentRemoteId = "root",
                relativePath = "syn1.txt",
                isFolder = false,
                sizeBytes = 4,
                localUpdateTime = whenUtc
            )
        )
        val loaded = store.getAll("m1").single()
        assertThat(loaded.localUpdateTime).isEqualTo(whenUtc)
        store.upsert(loaded.copy(sizeBytes = 5, localUpdateTime = null))
        assertThat(store.getAll("m1").single().localUpdateTime).isEqualTo(whenUtc)
    }
}
