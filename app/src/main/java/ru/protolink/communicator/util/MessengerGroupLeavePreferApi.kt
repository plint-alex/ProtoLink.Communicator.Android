package ru.protolink.communicator.util

/**
 * NFR-API-MGC-LEAVE1 / NDC1 — Prefer Api self-leave path only.
 * SoftHide / DeleteEntity / Permission-as-leave / invent ParentIds are rejected for leave.
 */
object MessengerGroupLeavePreferApi {
    const val LEAVE_PATH_FORMAT = "api/Messenger/groups/%s/leave"

    fun buildLeavePath(conversationGroupId: String): String {
        val id = conversationGroupId.trim()
        require(id.length >= 32) { "conversationGroupId required" }
        return LEAVE_PATH_FORMAT.format(id)
    }

    /** Lasting leave must call Prefer Api; SoftHide-as-leave is forbidden (AT-NDC-5). */
    fun isSoftHideLeaveAllowed(): Boolean = false

    /** Lasting leave must not DeleteEntity GroupConversation / MessagesToGroup bag. */
    fun isDeleteEntityLeaveAllowed(): Boolean = false

    /** Clients must not invent ParentIds detach as lasting leave. */
    fun isClientParentIdsLeaveAllowed(): Boolean = false

    fun shouldDropChatsRowAfterLeaveHttp(success: Boolean): Boolean = success
}
