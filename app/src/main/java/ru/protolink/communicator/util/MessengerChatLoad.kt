package ru.protolink.communicator.util

import java.util.concurrent.TimeUnit

/**
 * Open-chat history load contract (#android-messenger-messages-missing / Win MessengerChatLoad).
 * Paint Loading immediately on cold/miss; leave within Interactive budget — never blank chrome-only
 * while ConversationUserIds GetEntities is in flight. Soft-fail surfaces when empty+failed.
 * Empty ConversationUserIds GE with last-good paint is not proven-empty history
 * (MSG_LIST_BLANK_AFTER_LOAD residual: disk paint wiped by raw=0 → silent EmptyHint).
 */
object MessengerChatLoad {
    /**
     * Leave Loading within this wall-clock budget from contact select.
     * Device ConversationUserIds GE often 5–10s; align with contacts Interactive (12s), not Win 8s.
     */
    val InteractiveHttpTimeoutMs: Long = TimeUnit.SECONDS.toMillis(12)

    const val LoadingStatus = "Loading…"
    const val EmptyHint = "No messages yet."
    /** Self-chat empty copy — distinct from peer EmptyHint (ANDROID_MSG_LIST_BLANK mis-open). */
    const val SelfEmptyHint = "No notes yet."
    const val LoadFailedSoft = "Couldn't load messages."

    fun shouldShowLoading(isLoading: Boolean): Boolean = isLoading

    /** True empty thread after a finished load — never confuse with in-flight empty. */
    fun shouldShowEmpty(isLoading: Boolean, messageCount: Int): Boolean =
        !isLoading && messageCount <= 0

    /** Empty chrome text: self-chat vs peer. */
    fun emptyHint(isSelfChat: Boolean): String =
        if (isSelfChat) SelfEmptyHint else EmptyHint

    /** Fire-and-forget loadMessages must clear loading for any fault. */
    fun shouldClearLoadingOnFault(ex: Throwable?): Boolean = ex != null

    /**
     * Cold/miss open: show Loading when a partner is selected and no last-good thread is painted yet.
     */
    fun shouldShowLoadingOnSelect(hasSelectedContact: Boolean, hasCachedThread: Boolean): Boolean =
        hasSelectedContact && !hasCachedThread

    /**
     * Online ConversationUserIds returned no matched rows while last-good / disk paint exists —
     * keep painted history (empty GE ≠ authoritative wipe). Honest empty only when paint is empty.
     */
    fun shouldKeepPaintedOnEmptyOnline(paintedCount: Int, onlineMatchedCount: Int): Boolean =
        paintedCount > 0 && onlineMatchedCount <= 0
}
