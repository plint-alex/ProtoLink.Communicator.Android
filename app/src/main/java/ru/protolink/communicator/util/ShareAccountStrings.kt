package ru.protolink.communicator.util

import java.util.UUID

/** Account / share chrome (share-sheet-ux §4 Copy my ID). Parity with Windows ShareAccountStrings. */
object ShareAccountStrings {
    fun copyMyIdLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Скопировать мой ID" else "Copy my ID"

    fun copyMyIdHint(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang))
            "Отправьте это тем, кто хочет дать вам доступ"
        else
            "Share this with people who want to give you access"

    fun copiedLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Скопировано" else "Copied"

    /** Messenger: copy another contact’s user Guid (not own Copy my ID). */
    fun copyContactIdLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Скопировать ID контакта" else "Copy contact id"

    /** Messenger: open contact’s public user home in the browser. */
    fun contactInformationLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Информация о контакте" else "Contact information"

    /** Cloud / Notes: copy entity Guid (raw D), not the canonical URL. */
    fun copyIdLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Копировать id" else "Copy id"

    /** Messenger M14: copy lasting-message bubble body text (not Guid / Copy id). */
    fun copyTextLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Копировать текст" else "Copy text"

    /** M15 lasting-message menu — Edit (sender). */
    fun editMessageLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Редактировать" else "Edit"

    /** M15 lasting-message menu — Delete (sender). */
    fun deleteMessageLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Удалить" else "Delete"

    /** M15 muted bubble marker near time/ticks. */
    fun editedMarkerLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "изменено" else "edited"

    /** M15 soft tombstone (≠ File removed). */
    fun messageDeletedTombstone(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Сообщение удалено" else "Message deleted"

    /** M15 confirm before Prefer Api soft delete. */
    fun deleteMessageConfirm(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang))
            "Удалить это сообщение у всех?"
        else
            "Delete this message for everyone?"

    fun editingBannerText(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Редактирование сообщения" else "Editing message"

    fun cancelEditLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Отмена" else "Cancel"

    fun saveEditLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Сохранить" else "Save"

    /** MRA1 on-demand readers detail menu (my group messages). */
    fun whoReadLabel(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Кто прочитал" else "Who read"

    /** MRA1 readers detail title. */
    fun whoReadTitle(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Прочитали" else "Read by"

    /** MRA1 empty readers detail. */
    fun noOneHasReadYet(lang: String?): String =
        if (ShareSheetCloudStrings.isRussian(lang)) "Пока никто не прочитал" else "No one has read yet"

    /** D-format Guid for Add contact / Share paste / Cloud Copy id; null when unresolved. */
    fun formatUserIdForClipboard(userId: String?): String? {
        val raw = userId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return try {
            val uuid = UUID.fromString(raw)
            if (uuid.mostSignificantBits == 0L && uuid.leastSignificantBits == 0L) null
            else uuid.toString()
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Entity Guid D for Cloud Copy id; same gate as [formatUserIdForClipboard]. */
    fun formatEntityIdForClipboard(entityId: String?): String? = formatUserIdForClipboard(entityId)

    /**
     * Messenger M13: lasting message entity Guid may be copied; optimistic `local-*` /
     * Empty / invalid → false (disable Copy id, no Empty Guid on clipboard).
     */
    fun canCopyMessageEntityId(messageId: String?): Boolean =
        formatEntityIdForClipboard(messageId) != null

    /**
     * Messenger M14: plain bubble body for clipboard; null when gated
     * (null / empty / whitespace-only — attachment-only or empty chrome).
     */
    fun tryGetMessageTextForClipboard(body: String?): String? {
        val text = body ?: return null
        return if (text.isBlank()) null else text
    }

    /** True when bubble has non-whitespace body text (enable Copy text). */
    fun canCopyMessageText(body: String?): Boolean =
        tryGetMessageTextForClipboard(body) != null
}
