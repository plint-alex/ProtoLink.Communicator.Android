package ru.protolink.communicator.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

/**
 * Documents the Kotlin class-body init order that crashed Communicator Android 1.2.75:
 * [MainViewModel.init] launches [ensureCloudRoot], which paints LastOpen listing-disk
 * and Soft Ready mapped-root rows during construction. [knownCloudRootIds] declared
 * below [init] is still null → Iterable.iterator() NPE.
 *
 * Production fix: declare cloud listing fields used from that paint above [init].
 */
class CloudListingInitOrderTest {

    @Test
    fun knownCloudRootIdsUsableFromInit_whenDeclaredAboveInit() {
        class Host {
            private val knownCloudRootIds = linkedSetOf<String>()
            val matchedFromInit: Boolean

            init {
                matchedFromInit = matches("root")
            }

            private fun matches(folderId: String): Boolean =
                knownCloudRootIds.any { it.equals(folderId, ignoreCase = true) }
        }

        assertThat(Host().matchedFromInit).isFalse()
    }

    @Test
    fun knownCloudRootIdsNpeFromInit_whenDeclaredBelowInit_viaMethod() {
        class Broken {
            init {
                matches("root")
            }

            private fun matches(folderId: String): Boolean =
                knownCloudRootIds.any { it.equals(folderId, ignoreCase = true) }

            private val knownCloudRootIds = linkedSetOf<String>()
        }

        assertThrows(NullPointerException::class.java) {
            Broken()
        }
    }

    @Test
    fun mainViewModel_declaresListingFieldsUsedFromInitAboveInit() {
        val src = mainViewModelSource()
        val initAt = src.indexOf("\n    init {")
        assertThat(initAt).isGreaterThan(0)
        val aboveInit = src.substring(0, initAt)
        for (decl in listingFieldsUsedFromInit) {
            assertThat(aboveInit).contains(decl)
        }
        val belowInit = src.substring(initAt)
        for (decl in listingFieldsUsedFromInit) {
            assertThat(belowInit).doesNotContain(decl)
        }
    }

    private fun mainViewModelSource(): String {
        val candidates = listOf(
            File("src/main/java/ru/protolink/communicator/ui/MainViewModel.kt"),
            File("app/src/main/java/ru/protolink/communicator/ui/MainViewModel.kt")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("MainViewModel.kt not found from ${File(".").absolutePath}")
        return file.readText()
    }

    companion object {
        private val listingFieldsUsedFromInit = listOf(
            "private val knownCloudRootIds = linkedSetOf<String>()",
            "private var cloudRootId: String? = null",
            "private var currentFolderId: String? = null",
            "private val localOnlyBrowseById = mutableMapOf<String, LocalOnlyBrowseRef>()"
        )
    }
}
