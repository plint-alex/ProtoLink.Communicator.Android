package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** AT-SYN1-3 Android: mapped folder tree / navigate / Refresh read the local DB only. */
class SyncPipelineLocalDbPhasesSyn1AndroidTest {
    @Test
    fun mappedNavigateAndTree_paintLocalDb_noSafOrGetEntities() {
        val vm = readRepoFile("ui", "MainViewModel.kt")
        val load = extractFun(vm, "loadCloudFolder")
        assertThat(load).contains("isSyn1MappedFolderNav")
        assertThat(load).contains("paintMappedFolderFromLocalDb")

        val paint = extractFun(vm, "paintMappedFolderFromLocalDb")
        assertThat(paint).contains("refreshCurrentFolderFromLocalDb")
        assertThat(paint).doesNotContain("getEntities")
        assertThat(paint).doesNotContain("mappedSafFolderStoreKids")

        val storeFirst = extractFun(vm, "tryCompleteStoreFirstNav")
        assertThat(storeFirst).contains("isSyn1MappedFolderNav")

        val ensure = extractFun(vm, "ensureFolderTreeChildrenLoaded")
        assertThat(ensure).contains("isSyn1MappedFolderNav")
        val mappedAt = ensure.indexOf("isSyn1MappedFolderNav")
        val getAt = ensure.indexOf("api.getEntities")
        assertThat(mappedAt).isAtLeast(0)
        assertThat(getAt).isGreaterThan(mappedAt)
        val mappedBlock = ensure.substring(mappedAt, getAt)
        assertThat(mappedBlock).doesNotContain("mappedSafFolderStoreKids")
        assertThat(mappedBlock).doesNotContain("listMappedLocalDiskChildren")

        val storeKids = extractFun(vm, "tryApplyFolderTreeChildrenFromLocalStore")
        assertThat(storeKids).contains("storedMappedLocalOnlyFolderKids")
        assertThat(storeKids).contains("mergeStoredMappedLocalOnlyTreeKids")

        val toggle = extractFun(vm, "toggleFolderTreeExpand")
        assertThat(toggle).doesNotContain("ensureFolderTreeChildrenLoaded")
        assertThat(toggle).doesNotContain("getEntities")
        assertThat(toggle).doesNotContain("mappedSafFolderStoreKids")

        val refresh = extractFun(vm, "refreshCurrentFolderFromLocalDb")
        assertThat(refresh).doesNotContain("loadCloudFolder")
        assertThat(refresh).doesNotContain("mappedSafFolderStoreKids")
        assertThat(refresh).doesNotContain("getEntities")

        val listingUnion = extractFun(vm, "applyMappedLocalUnion")
        assertThat(listingUnion).contains("isSyn1MappedFolderNav")
        val soft = extractFun(vm, "softReadyStampMappedRootsUnderMapKids")
        assertThat(soft).contains("mergeStoredMappedLocalOnlyTreeKids")

        val kind = extractFun(vm, "detectFolderTreeContentKind")
        assertThat(kind).contains("detectMappedFolderTreeContentKindFromStore")
    }

    @Test
    fun room_persistsLocalUpdateTime() {
        val room = readAppFile("data", "db", "RoomMetadataStore.kt")
        assertThat(room).contains("localUpdateTimeEpochMs")
        assertThat(room).contains("MIGRATION_3_4")
        assertThat(room).contains("version = 4")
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

    private fun readAppFile(vararg parts: String): String = readRepoFile(*parts)

    private fun extractFun(src: String, name: String): String {
        val markers = listOf(
            "fun $name(",
            "private fun $name(",
            "private suspend fun $name(",
            "suspend fun $name("
        )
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
