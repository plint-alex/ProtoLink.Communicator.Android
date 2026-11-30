package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Messenger message Copy text (M14) — label + body gate (offline; no clipboard). */
class MessengerCopyTextTest {
    @Test
    fun copyTextLabel_englishAndRussian_distinctFromCopyIdAndContact() {
        assertThat(ShareAccountStrings.copyTextLabel("en")).isEqualTo("Copy text")
        assertThat(ShareAccountStrings.copyTextLabel("ru-RU")).isEqualTo("Копировать текст")
        assertThat(ShareAccountStrings.copyTextLabel("en"))
            .isNotEqualTo(ShareAccountStrings.copyIdLabel("en"))
        assertThat(ShareAccountStrings.copyTextLabel("ru"))
            .isNotEqualTo(ShareAccountStrings.copyIdLabel("ru"))
        assertThat(ShareAccountStrings.copyTextLabel("en"))
            .isNotEqualTo(ShareAccountStrings.copyContactIdLabel("en"))
        assertThat(ShareAccountStrings.copyTextLabel("ru"))
            .isNotEqualTo(ShareAccountStrings.copyContactIdLabel("ru"))
    }

    @Test
    fun canCopyMessageText_requiresNonWhitespaceBody() {
        assertThat(ShareAccountStrings.canCopyMessageText(null)).isFalse()
        assertThat(ShareAccountStrings.canCopyMessageText("")).isFalse()
        assertThat(ShareAccountStrings.canCopyMessageText("   ")).isFalse()
        assertThat(ShareAccountStrings.canCopyMessageText("\n\t")).isFalse()
        assertThat(ShareAccountStrings.tryGetMessageTextForClipboard(null)).isNull()
        assertThat(ShareAccountStrings.tryGetMessageTextForClipboard("  ")).isNull()

        assertThat(ShareAccountStrings.canCopyMessageText("Hello peer")).isTrue()
        assertThat(ShareAccountStrings.tryGetMessageTextForClipboard("Hello peer\nline 2"))
            .isEqualTo("Hello peer\nline 2")
    }

    @Test
    fun tryGetMessageTextForClipboard_returnsBody_notGuid() {
        val lastingId = "A1B2C3D4-E5F6-7890-ABCD-EF1234567890"
        val body = "Hello peer\nline 2"
        assertThat(ShareAccountStrings.tryGetMessageTextForClipboard(body)).isEqualTo(body)
        assertThat(ShareAccountStrings.tryGetMessageTextForClipboard(body))
            .isNotEqualTo(ShareAccountStrings.formatEntityIdForClipboard(lastingId))
        assertThat(ShareAccountStrings.tryGetMessageTextForClipboard(body))
            .isNotEqualTo(lastingId)
    }
}
