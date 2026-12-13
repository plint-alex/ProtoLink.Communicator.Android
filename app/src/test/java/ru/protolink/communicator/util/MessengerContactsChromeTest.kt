package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** MCA1 — drop contacts Chats/Refresh panel; New group icon near Settings (offline). */
class MessengerContactsChromeTest {

    @Test
    fun shellNewGroup_OnlyOnMessengerTab() {
        assertThat(MessengerContactsChrome.shouldShowShellNewGroup(isMessengerTab = true)).isTrue()
        assertThat(MessengerContactsChrome.shouldShowShellNewGroup(isMessengerTab = false)).isFalse()
    }

    @Test
    fun autoRefresh_ReliesOnLoadAndRealtime() {
        assertThat(MessengerContactsChrome.RELIES_ON_AUTOMATIC_CONTACTS_REFRESH).isTrue()
        assertThat(MessengerContactsChrome.FORBIDDEN_CONTACTS_HEADER_LABELS)
            .containsExactly("Chats", "Refresh", "New group")
            .inOrder()
    }

    @Test
    fun contactsPaneSource_HasNoChatsRefreshNewGroupHeader() {
        val source = readScreensSource()
        // MCA1 marker + shell New group; contacts pane no longer hosts Chats/Refresh/New-group row.
        assertThat(source).contains("MCA1")
        assertThat(source).contains("shouldShowShellNewGroup")
        assertThat(source).contains("Icons.Default.GroupAdd")
        assertThat(source).contains("contentDescription = \"New group\"")
        assertThat(source).doesNotContain("Text(\"Chats\", style = MaterialTheme.typography.titleLarge")
        assertThat(source).doesNotContain(
            "TextButton(onClick = { showCreateGroup = true }) { Text(\"New group\") }"
        )
        assertThat(source).doesNotContain("onRefresh = { vm.loadContacts() }")
        // Former contacts header TextButton Refresh gone (Notes/Cloud Refresh OOS / untouched).
        assertThat(source).doesNotContain(
            "TextButton(onClick = onRefresh) { Text(\"Refresh\") }\n            TextButton(onClick = { showCreateGroup"
        )
    }

    private fun readScreensSource(): String {
        var dir = File(System.getProperty("user.dir") ?: ".")
        repeat(8) {
            val candidate = File(dir, "app/src/main/java/ru/protolink/communicator/ui/Screens.kt")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile ?: return@repeat
        }
        error("Screens.kt not found from ${System.getProperty("user.dir")}")
    }
}
