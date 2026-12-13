package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QuickStoreLocalRootIdsTest {
    @Test
    fun rootAndChild_ids_stable_and_marked() {
        val uri = "content://com.android.externalstorage.documents/tree/primary%3AQSL1"
        val root = QuickStoreLocalRootIds.rootId(uri)
        val child = QuickStoreLocalRootIds.childId(uri, "doc:1")
        assertThat(QuickStoreLocalRootIds.isLocalBrowseId(root)).isTrue()
        assertThat(QuickStoreLocalRootIds.isLocalBrowseId(child)).isTrue()
        assertThat(root).isNotEqualTo(child)
        assertThat(QuickStoreLocalRootIds.rootId(uri.uppercase())).isEqualTo(root)
        assertThat(QuickStoreLocalRootIds.isLocalBrowseId("api-guid")).isFalse()
    }
}
