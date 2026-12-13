package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Offline QFR1 gates for Quick store folder Rename. */
class CloudFolderRenameTest {
    @Test
    fun sanitizeFolderName_trimsAndReplacesInvalid() {
        assertThat(CloudFolderRename.sanitizeFolderName("  My folder  ")).isEqualTo("My folder")
        assertThat(CloudFolderRename.sanitizeFolderName("a:b")).isEqualTo("a_b")
        assertThat(CloudFolderRename.sanitizeFolderName("   ")).isEmpty()
    }

    @Test
    fun canRenameFolder_falseForVirtualHubCloudRootReadOnly() {
        val id = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        assertThat(
            CloudFolderRename.canRenameFolder(
                isFolder = true,
                isVirtualEntry = true,
                itemId = id,
                allowsWrite = true,
                myCloudRootId = null,
                knownCloudRootIds = emptySet()
            )
        ).isFalse()
        assertThat(
            CloudFolderRename.canRenameFolder(
                isFolder = true,
                isVirtualEntry = false,
                itemId = CloudVirtualNodes.SHARED_WITH_ME_ID,
                allowsWrite = true,
                myCloudRootId = null,
                knownCloudRootIds = emptySet()
            )
        ).isFalse()
        assertThat(
            CloudFolderRename.canRenameFolder(
                isFolder = true,
                isVirtualEntry = false,
                itemId = QuickStoreLocalRootIds.BROWSE_HUB_ID,
                allowsWrite = true,
                myCloudRootId = null,
                knownCloudRootIds = emptySet()
            )
        ).isFalse()
        assertThat(
            CloudFolderRename.canRenameFolder(
                isFolder = true,
                isVirtualEntry = false,
                itemId = id,
                allowsWrite = true,
                myCloudRootId = id,
                knownCloudRootIds = emptySet()
            )
        ).isFalse()
        assertThat(
            CloudFolderRename.canRenameFolder(
                isFolder = true,
                isVirtualEntry = false,
                itemId = id,
                allowsWrite = true,
                myCloudRootId = null,
                knownCloudRootIds = setOf(id)
            )
        ).isFalse()
        assertThat(
            CloudFolderRename.canRenameFolder(
                isFolder = true,
                isVirtualEntry = false,
                itemId = id,
                allowsWrite = false,
                myCloudRootId = null,
                knownCloudRootIds = emptySet()
            )
        ).isFalse()
        assertThat(
            CloudFolderRename.canRenameFolder(
                isFolder = false,
                isVirtualEntry = false,
                itemId = id,
                allowsWrite = true,
                myCloudRootId = null,
                knownCloudRootIds = emptySet()
            )
        ).isFalse()
    }

    @Test
    fun canRenameFolder_trueForWritableCloudFolder() {
        val id = "11111111-2222-4333-8444-555555555555"
        assertThat(
            CloudFolderRename.canRenameFolder(
                isFolder = true,
                isVirtualEntry = false,
                itemId = id,
                allowsWrite = true,
                myCloudRootId = "99999999-9999-4999-8999-999999999999",
                knownCloudRootIds = emptySet()
            )
        ).isTrue()
    }

    @Test
    fun siblingRelative_buildsDestAndRejectsSame() {
        assertThat(CloudFolderRename.siblingRelative("Docs/Old", "New")).isEqualTo("Docs/New")
        assertThat(CloudFolderRename.siblingRelative("Old", "New")).isEqualTo("New")
        assertThat(CloudFolderRename.siblingRelative("Same", "Same")).isNull()
        assertThat(CloudFolderRename.siblingRelative("", "New")).isNull()
    }
}
