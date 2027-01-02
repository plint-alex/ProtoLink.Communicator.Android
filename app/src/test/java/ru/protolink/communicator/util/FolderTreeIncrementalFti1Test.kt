package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** FTI1 / AT-FTI1-2: Android Folders tree patches add/remove/change; unchanged row identity stays. */
class FolderTreeIncrementalFti1Test {
    private data class Row(val id: String, val name: String)

    @Test
    fun reconcileById_fti1_unchangedIdsKeepInstanceIdentity() {
        val a = Row("a", "A")
        val b = Row("b", "B")
        val c = Row("c", "C")
        val painted = listOf(a, b, c)
        val next = listOf(Row("a", "A"), Row("b", "B"), Row("c", "C"))

        val patched = FolderTreeRowPatch.reconcileById(painted, next) { it.id }

        assertThat(patched).isSameInstanceAs(painted)
        assertThat(patched[0]).isSameInstanceAs(a)
        assertThat(patched[1]).isSameInstanceAs(b)
        assertThat(patched[2]).isSameInstanceAs(c)
    }

    @Test
    fun reconcileById_fti1_insertsAndRemovesOnlyChangedChildren() {
        val a = Row("a", "A")
        val b = Row("b", "B")
        val c = Row("c", "C")
        val painted = listOf(a, b, c)
        val next = listOf(Row("a", "A"), Row("x", "X"), Row("c", "C"))

        val patched = FolderTreeRowPatch.reconcileById(painted, next) { it.id }

        assertThat(patched).hasSize(3)
        assertThat(patched[0]).isSameInstanceAs(a)
        assertThat(patched[1].id).isEqualTo("x")
        assertThat(patched[2]).isSameInstanceAs(c)
        assertThat(patched.map { it.id }).doesNotContain("b")
    }

    @Test
    fun reconcileById_fti1_moveKeepsSelectedInstance() {
        val a = Row("a", "A")
        val b = Row("b", "B")
        val c = Row("c", "C")
        val painted = listOf(a, b, c)
        val next = listOf(Row("c", "C"), Row("a", "A"), Row("b", "B"))

        val patched = FolderTreeRowPatch.reconcileById(painted, next) { it.id }

        assertThat(patched.map { it.id }).containsExactly("c", "a", "b").inOrder()
        assertThat(patched[2]).isSameInstanceAs(b)
    }

    @Test
    fun reconcileById_fti1_changeKeepsOtherInstances() {
        val a = Row("a", "A")
        val b = Row("b", "B")
        val painted = listOf(a, b)
        val next = listOf(Row("a", "A"), Row("b", "B2"))

        val patched = FolderTreeRowPatch.reconcileById(painted, next) { it.id }

        assertThat(patched[0]).isSameInstanceAs(a)
        assertThat(patched[1].name).isEqualTo("B2")
        assertThat(patched[1]).isNotSameInstanceAs(b)
    }

    @Test
    fun reconcileById_fti1_emptyPaintedReturnsNextFirstPaint() {
        val next = listOf(Row("a", "A"))
        val patched = FolderTreeRowPatch.reconcileById(emptyList(), next) { it.id }
        assertThat(patched).isEqualTo(next)
    }

    @Test
    fun reconcileById_fti1_emptyNextMayClear() {
        val painted = listOf(Row("a", "A"))
        val patched = FolderTreeRowPatch.reconcileById(painted, emptyList()) { it.id }
        assertThat(patched).isEmpty()
    }

    @Test
    fun rebuildFolderTreeRowsCore_fti1_patchesWithoutWholeListReplace() {
        val src = readRepoFile("ui", "MainViewModel.kt")
        val core = extractFun(src, "rebuildFolderTreeRowsCore")
        assertThat(core).contains("FolderTreeRowPatch.reconcileById")
        assertThat(core).doesNotContain("cloudFolderTree = stamped.mapIndexed")
        val clear = extractFun(src, "clearFolderTree")
        assertThat(clear).contains("cloudFolderTree = emptyList()")
    }

    @Test
    fun cloudFolderTreePane_fti1_usesKeyRowIdAndKeepsMenuUntilGone() {
        val src = readRepoFile("ui", "Screens.kt")
        val pane = extractFun(src, "CloudFolderTreePane")
        assertThat(pane).contains("key(row.id)")
        assertThat(pane).contains("treeMenuId")
        assertThat(pane).contains("state.cloudFolderTree.none")
    }

    @Test
    fun mappedSafListing_fti1_runsOffMainAndSoftFailsMissingPath() {
        val vm = readRepoFile("ui", "MainViewModel.kt")
        val listing = readRepoFile("util", "MappedSafUiListing.kt")
        assertThat(listing).contains("Dispatchers.IO")
        assertThat(listing).contains("SyncMissingLocalPath.isMissing")
        assertThat(listing).contains("throw e")
        for (name in listOf(
            "applyMappedLocalUnion",
            "mappedSafFolderStoreKids",
            "applyMappedLocalUnionToFolderTreeKids",
            "buildMappedLocalOnlyFolderTreeKids",
            "listLocalOnlyChildren"
        )) {
            val body = extractFun(vm, name)
            assertThat(body.contains("MappedSafUiListing") || body.contains("listMappedLocalDiskChildren")).isTrue()
            assertThat(body).doesNotContain("localFs.listImmediate")
            if (name == "listLocalOnlyChildren") {
                assertThat(body).contains("MappedSafUiListing.listChildrenSoft")
            } else {
                assertThat(body).doesNotContain("SafTreeLister.listChildren")
            }
        }
        val diskKids = extractFun(vm, "listMappedLocalDiskChildren")
        assertThat(diskKids).contains("MappedSafUiListing.listImmediateSoft")
        val resolveKind = extractFun(vm, "resolveFolderTreeContentKind")
        assertThat(resolveKind).contains("prefetchFolderTreeContentKind")
        assertThat(resolveKind).doesNotContain("detectFolderTreeContentKind")
        val prefetchKind = extractFun(vm, "prefetchFolderTreeContentKind")
        assertThat(prefetchKind).contains("Dispatchers.IO")
        assertThat(vm).doesNotContain("runBlocking")

        val adapters = readRepoFile("syncadapt", "Adapters.kt")
        val listImmediate = extractFun(adapters, "listImmediate")
        assertThat(listImmediate).contains("SyncMissingLocalPath.isMissing")
        assertThat(listImmediate).contains("throw e")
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
        val markers = listOf("fun $name(", "private fun $name(", "fun CloudFolderTreePane(")
        val start = if (name == "CloudFolderTreePane") {
            src.indexOf("fun CloudFolderTreePane(")
        } else {
            markers.map { src.indexOf(it) }.firstOrNull { it >= 0 } ?: -1
        }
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
