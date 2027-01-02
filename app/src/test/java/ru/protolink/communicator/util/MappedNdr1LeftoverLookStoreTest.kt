package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** AT-NDR1-24…49: leftover LocalOnly store snapshot, Soft Ready, last-open, looks. */
class MappedNdr1LeftoverLookStoreTest {
    @Test
    fun lookMode_storedLeftoverLocalOnly_localKeeps_cloudOmits() {
        val relFolder = "Agents/roles/wiki-curator/done/ndr1_test_folder"
        val relFile = "$relFolder/ndr1_file_test.txt"
        val folderId = FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId(relFolder, "")
        val fileId = FolderTreeExpandCollapseRefreshLocalFxc1.storedLocalOnlyId(relFile, "")
        assertThat(CloudInteractiveListing.isProvisionalLocalId(folderId)).isTrue()
        assertThat(CloudInteractiveListing.isProvisionalLocalId(fileId)).isTrue()

        val leftover = CloudLookFilter.resolveMappedLookPresence(
            CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            cloudInventoryId = false
        )
        assertThat(leftover).isEqualTo(CloudInteractiveListing.CloudPresenceKind.LocalOnly)
        assertThat(CloudLookFilter.isVisible(leftover, FolderLookMode.Combined)).isTrue()
        assertThat(CloudLookFilter.isVisible(leftover, FolderLookMode.Local)).isTrue()
        assertThat(CloudLookFilter.isVisible(leftover, FolderLookMode.Cloud)).isFalse()

        val staleCloudGuid = CloudLookFilter.resolveMappedLookPresence(
            CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            CloudInteractiveListing.CloudPresenceKind.LocalOnly,
            cloudInventoryId = true
        )
        assertThat(CloudLookFilter.isVisible(staleCloudGuid, FolderLookMode.Cloud)).isTrue()
    }

    @Test
    fun storeFirstPaint_unionsStoredLeftoverLocalOnly() {
        val vm = readRepoFile("ui", "MainViewModel.kt")
        val lastOpen = extractFun(vm, "beginFolderListingLoad")
        assertThat(lastOpen).contains("unionStoredLeftoverLocalOnly")
        assertThat(lastOpen).doesNotContain("listMappedLocalDiskChildren")

        val soft = extractFun(vm, "softReadyCloudItems")
        assertThat(soft).contains("unionStoredLeftoverLocalOnly")
        assertThat(soft).doesNotContain("listMappedLocalDiskChildren")

        val stored = extractFun(vm, "buildFxc1StoredListing")
        assertThat(stored).contains("isUnboundLocalOnly")
        assertThat(stored).contains("LocalOnly")
        assertThat(stored).doesNotContain("listMappedLocalDiskChildren")

        val union = extractFun(vm, "unionStoredLeftoverLocalOnly")
        assertThat(union).contains("storedLocalOnlyId")
        assertThat(union).contains("LocalOnly")
        assertThat(union).contains("isUnboundLocalOnly")
        assertThat(union).doesNotContain("listMappedLocalDiskChildren")

        val treeKids = extractFun(vm, "folderTreeMetaFolderKids")
        assertThat(treeKids).contains("storedLocalOnlyId")
        assertThat(treeKids).contains("isUnboundLocalOnly")

        val look = extractFun(vm, "lookPresenceForItem")
        assertThat(look).contains("isProvisionalLocalId")
        assertThat(look).contains("resolveMappedLookPresence")

        val treeLook = extractFun(vm, "projectFolderTreeChildrenForLook")
        assertThat(treeLook).contains("isProvisionalLocalId")
        assertThat(treeLook).contains("resolveMappedLookPresence")
    }

    @Test
    fun cfdDelete_persistsDurableTombstone_beforeBindDrop() {
        val src = readRepoFile("ui", "MainViewModel.kt")
        val deleteAt = src.indexOf("tombstones.persistDelete")
        val dropAt = src.indexOf("removeByRemoteIds(deletedIds)")
        assertThat(deleteAt).isAtLeast(0)
        assertThat(dropAt).isGreaterThan(deleteAt)
        val around = src.substring((deleteAt - 400).coerceAtLeast(0), (deleteAt + 800).coerceAtMost(src.length))
        assertThat(around).doesNotContain("isUnderAgentsTree")
    }

    private fun readRepoFile(vararg parts: String): String {
        val rel = parts.joinToString(File.separator)
        val candidates = listOf(
            File("src/main/java/ru/protolink/communicator/$rel"),
            File("app/src/main/java/ru/protolink/communicator/$rel"),
            File("../app/src/main/java/ru/protolink/communicator/$rel")
        )
        val hit = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate $rel from ${File(".").absolutePath}")
        return hit.readText()
    }

    private fun extractFun(src: String, name: String): String {
        val markers = listOf("fun $name(", "private fun $name(", "private suspend fun $name(")
        val start = markers.map { src.indexOf(it) }.firstOrNull { it >= 0 } ?: -1
        check(start >= 0) { "missing $name" }
        val brace = src.indexOf('{', start)
        check(brace > start)
        var depth = 0
        for (i in brace until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return src.substring(start, i + 1)
                }
            }
        }
        error("unclosed $name")
    }
}
