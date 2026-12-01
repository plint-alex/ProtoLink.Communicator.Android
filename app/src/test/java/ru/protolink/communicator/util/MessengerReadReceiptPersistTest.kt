package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import com.google.gson.JsonPrimitive
import org.junit.Test
import ru.protolink.communicator.data.SystemEntities
import ru.protolink.communicator.data.api.AddValueRequest
import ru.protolink.communicator.data.api.EntityValueDto

class MessengerReadReceiptPersistTest {
    private val sender = "11111111-1111-1111-1111-111111111111"
    private val receiver = "22222222-2222-2222-2222-222222222222"

    @Test
    fun buildFullRewriteValues_keepsBodySenderReceiver_andAddsStatusRead() {
        val current = listOf(
            ev("StringValue", "hi", SystemEntities.MESSAGE),
            ev("StringValue", "sender:$sender", SystemEntities.SENT),
            ev("StringValue", "receiver:$receiver", SystemEntities.RECEIVED),
            ev("DateTimeValue", "2026-11-28T11:00:00.000Z", SystemEntities.MESSAGE)
        )

        val built = MessengerReadReceiptPersist.buildFullRewriteValues(current)

        assertThat(built.map { it.value.toString() }).contains("hi")
        assertThat(built.map { it.value.toString() }).contains("sender:$sender")
        assertThat(built.map { it.value.toString() }).contains("receiver:$receiver")
        assertThat(built.any { it.type == AddValueRequest.TYPE_DATETIME }).isTrue()
        val status = built.single {
            it.type == AddValueRequest.TYPE_STRING &&
                it.value.toString().equals(MessengerReadReceiptPersist.STATUS_READ, ignoreCase = true)
        }
        assertThat(status.parentIds).containsExactly(SystemEntities.MESSAGE)
    }

    @Test
    fun buildFullRewriteValues_doesNotDuplicateStatusRead() {
        val current = listOf(
            ev("StringValue", "hi", SystemEntities.MESSAGE),
            ev("StringValue", MessengerReadReceiptPersist.STATUS_READ, SystemEntities.MESSAGE)
        )
        val built = MessengerReadReceiptPersist.buildFullRewriteValues(current)
        assertThat(
            built.count {
                it.type == AddValueRequest.TYPE_STRING &&
                    it.value.toString().equals(MessengerReadReceiptPersist.STATUS_READ, ignoreCase = true)
            }
        ).isEqualTo(1)
        assertThat(MessengerReadReceiptPersist.hasStatusRead(current)).isTrue()
    }

    @Test
    fun hasStatusRead_falseWhenMissing() {
        val current = listOf(ev("StringValue", "hi", SystemEntities.MESSAGE))
        assertThat(MessengerReadReceiptPersist.hasStatusRead(current)).isFalse()
    }

    @Test
    fun readerOpen_mustPersistDurable_andSelectsIncomingOnly() {
        assertThat(MessengerReadReceiptPersist.READER_OPEN_MUST_PERSIST_DURABLE).isTrue()
        assertThat(MessengerReadReceiptPersist.UPDATE_ENTITY_PATH).isEqualTo("api/Entities/UpdateEntity")

        assertThat(
            MessengerReadReceiptPersist.isIncomingEligibleForReaderPersist(
                isFromMe = false,
                messageId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
            )
        ).isTrue()
        assertThat(
            MessengerReadReceiptPersist.isIncomingEligibleForReaderPersist(
                isFromMe = true,
                messageId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
            )
        ).isFalse()
        assertThat(
            MessengerReadReceiptPersist.isIncomingEligibleForReaderPersist(
                isFromMe = false,
                messageId = "local-1"
            )
        ).isFalse()
        assertThat(
            MessengerReadReceiptPersist.isIncomingEligibleForReaderPersist(
                isFromMe = false,
                messageId = ""
            )
        ).isFalse()
    }

    private fun ev(type: String, value: String, parent: String) = EntityValueDto(
        value = JsonPrimitive(value),
        parents = listOf(parent),
        type = type
    )
}
