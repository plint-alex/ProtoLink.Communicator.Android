package ru.protolink.communicator.data

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID

class MessengerDiskCacheTest {
    private lateinit var dir: File
    private lateinit var cache: MessengerDiskCache

    @Before
    fun setUp() {
        dir = File(
            System.getProperty("java.io.tmpdir"),
            "protolink-messenger-disk-cache-${UUID.randomUUID()}"
        )
        dir.mkdirs()
        cache = MessengerDiskCache(dir)
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun contacts_saveAsap_thenLoad_roundTrips() {
        val owner = UUID.randomUUID().toString()
        val a = UUID.randomUUID().toString()
        val b = UUID.randomUUID().toString()
        val bag = UUID.randomUUID().toString()
        cache.saveContactsAsap(
            owner,
            listOf(
                MessengerDiskCache.CachedContact(a, "Alice"),
                MessengerDiskCache.CachedContact(b, "Bob")
            ),
            bag
        )

        val loaded = cache.tryLoadContacts(owner)
        assertThat(loaded).hasSize(2)
        assertThat(loaded.any { it.id == a && it.name == "Alice" }).isTrue()
        assertThat(loaded.any { it.id == b && it.name == "Bob" }).isTrue()
        assertThat(cache.tryLoadUserContactsBagId(owner)).isEqualTo(bag)
        assertThat(cache.tryLoadContacts(UUID.randomUUID().toString())).isEmpty()
        assertThat(cache.tryLoadUserContactsBagId(UUID.randomUUID().toString())).isNull()
    }

    @Test
    fun contacts_saveAsap_preservesBagId_whenPartnerBearingAndOmitted() {
        val owner = UUID.randomUUID().toString()
        val bag = UUID.randomUUID().toString()
        val a = UUID.randomUUID().toString()
        val b = UUID.randomUUID().toString()
        cache.saveContactsAsap(
            owner,
            listOf(
                MessengerDiskCache.CachedContact(a, "A"),
                MessengerDiskCache.CachedContact(b, "B")
            ),
            bag
        )
        cache.saveContactsAsap(
            owner,
            listOf(
                MessengerDiskCache.CachedContact(a, "A"),
                MessengerDiskCache.CachedContact(b, "B")
            )
        )
        assertThat(cache.tryLoadUserContactsBagId(owner)).isEqualTo(bag)
    }

    @Test
    fun contacts_saveAsap_clearsThinBagAuthority() {
        val owner = UUID.randomUUID().toString()
        val bag = UUID.randomUUID().toString()
        val a = UUID.randomUUID().toString()
        val b = UUID.randomUUID().toString()
        cache.saveContactsAsap(
            owner,
            listOf(
                MessengerDiskCache.CachedContact(a, "A"),
                MessengerDiskCache.CachedContact(b, "B")
            ),
            bag
        )
        assertThat(cache.tryLoadUserContactsBagId(owner)).isEqualTo(bag)

        // Self-only rewrite must drop sticky thin priorBag (UC_BAG_PICK_STARTUPFAST).
        cache.saveContactsAsap(owner, listOf(MessengerDiskCache.CachedContact(a, "A")), bag)
        assertThat(cache.tryLoadUserContactsBagId(owner)).isNull()
        assertThat(cache.tryLoadContacts(owner)).hasSize(1)
    }

    @Test
    fun messages_saveAsap_thenLoad_preferOnlineRoundTrip() {
        val owner = UUID.randomUUID().toString()
        val partner = UUID.randomUUID().toString()
        val msgId = UUID.randomUUID().toString()
        val att = UUID.randomUUID().toString()
        cache.saveMessagesAsap(
            owner,
            partner,
            listOf(
                MessengerDiskCache.CachedMessage(
                    entityId = msgId,
                    text = "hello",
                    senderName = "Alice",
                    timestampUtcMillis = 1_732_096_800_000L,
                    isFromMe = false,
                    attachmentIds = listOf(att)
                )
            )
        )

        val loaded = cache.tryLoadMessages(owner, partner)
        assertThat(loaded).hasSize(1)
        assertThat(loaded[0].entityId).isEqualTo(msgId)
        assertThat(loaded[0].text).isEqualTo("hello")
        assertThat(loaded[0].attachmentIds).containsExactly(att)
        assertThat(loaded[0].isDeleted).isFalse()
        assertThat(loaded[0].isEdited).isFalse()
        assertThat(cache.tryLoadMessages(owner, UUID.randomUUID().toString())).isEmpty()
    }

    @Test
    fun messages_saveAsap_roundTripsDeletedAndEditedFlags() {
        val owner = UUID.randomUUID().toString()
        val partner = UUID.randomUUID().toString()
        val editedId = UUID.randomUUID().toString()
        val deletedId = UUID.randomUUID().toString()
        cache.saveMessagesAsap(
            owner,
            partner,
            listOf(
                MessengerDiskCache.CachedMessage(
                    entityId = editedId,
                    text = "typo fixed",
                    senderName = "Me",
                    timestampUtcMillis = 2L,
                    isFromMe = true,
                    isEdited = true
                ),
                MessengerDiskCache.CachedMessage(
                    entityId = deletedId,
                    text = "",
                    senderName = "Me",
                    timestampUtcMillis = 3L,
                    isFromMe = true,
                    isDeleted = true,
                    isEdited = true // should clear on load when deleted
                )
            )
        )
        val loaded = cache.tryLoadMessages(owner, partner)
        assertThat(loaded).hasSize(2)
        val edited = loaded.first { it.entityId == editedId }
        val deleted = loaded.first { it.entityId == deletedId }
        assertThat(edited.isEdited).isTrue()
        assertThat(edited.isDeleted).isFalse()
        assertThat(deleted.isDeleted).isTrue()
        assertThat(deleted.isEdited).isFalse()
    }

    @Test
    fun contacts_roundTrip_preservesIsGroup() {
        val owner = UUID.randomUUID().toString()
        val peer = UUID.randomUUID().toString()
        val group = "0506d4b3-3a74-4a84-9c8b-4687b6ca7ba9"
        cache.saveContactsAsap(
            owner,
            listOf(
                MessengerDiskCache.CachedContact(peer, "Tina", isGroup = false),
                MessengerDiskCache.CachedContact(group, "alex+owner+Tina", isGroup = true)
            )
        )
        val loaded = cache.tryLoadContacts(owner)
        assertThat(loaded.any { it.id == peer && !it.isGroup }).isTrue()
        assertThat(
            loaded.any { it.id == group && it.isGroup && it.name == "alex+owner+Tina" }
        ).isTrue()
    }

    @Test
    fun hiddenPeers_roundTrip_andGroupMessagesDelete() {
        val owner = UUID.randomUUID().toString()
        val peer = UUID.randomUUID().toString()
        val group = "0506d4b3-3a74-4a84-9c8b-4687b6ca7ba9"
        cache.saveHiddenPeerIdsAsap(owner, listOf(peer))
        assertThat(cache.tryLoadHiddenPeerIds(owner)).containsExactly(peer)

        cache.saveMessagesAsap(
            owner,
            group,
            listOf(
                MessengerDiskCache.CachedMessage(
                    entityId = UUID.randomUUID().toString(),
                    text = "ghost",
                    senderName = "A",
                    timestampUtcMillis = 1L,
                    isFromMe = false
                )
            ),
            isGroup = true
        )
        assertThat(cache.tryLoadMessages(owner, group, isGroup = true)).hasSize(1)
        cache.deleteGroupMessagesAsap(owner, group)
        assertThat(cache.tryLoadMessages(owner, group, isGroup = true)).isEmpty()
    }

    @Test
    fun messages_groupNamespace_doesNotCollideWithPeer() {
        val owner = UUID.randomUUID().toString()
        val id = UUID.randomUUID().toString()
        val groupMsg = UUID.randomUUID().toString()
        val peerMsg = UUID.randomUUID().toString()
        cache.saveMessagesAsap(
            owner,
            id,
            listOf(
                MessengerDiskCache.CachedMessage(
                    entityId = peerMsg,
                    text = "peer",
                    senderName = "A",
                    timestampUtcMillis = 1L,
                    isFromMe = true
                )
            ),
            isGroup = false
        )
        cache.saveMessagesAsap(
            owner,
            id,
            listOf(
                MessengerDiskCache.CachedMessage(
                    entityId = groupMsg,
                    text = "group",
                    senderName = "B",
                    timestampUtcMillis = 2L,
                    isFromMe = false
                )
            ),
            isGroup = true
        )

        val peerLoaded = cache.tryLoadMessages(owner, id, isGroup = false)
        val groupLoaded = cache.tryLoadMessages(owner, id, isGroup = true)
        assertThat(peerLoaded).hasSize(1)
        assertThat(peerLoaded[0].entityId).isEqualTo(peerMsg)
        assertThat(groupLoaded).hasSize(1)
        assertThat(groupLoaded[0].entityId).isEqualTo(groupMsg)
        assertThat(cache.tryLoadMessages(owner, id, isGroup = true).map { it.text })
            .containsExactly("group")
    }
}
