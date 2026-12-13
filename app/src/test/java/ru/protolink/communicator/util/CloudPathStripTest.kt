package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** CBR1/CIT1 helpers (title omit + residual ForPathStrip) — UI path strip removed by QSB1. */
class CloudPathStripTest {
    private val myCloud = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    private val docs = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
    private val nested = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"

    @Test
    fun forPathStrip_atMyCloudRoot_omitsHead_emptyStrip() {
        val trail = listOf(myCloud to "My Cloud")
        val strip = CloudPathStrip.forPathStrip(trail, myCloud)
        assertThat(strip).isEmpty()
    }

    @Test
    fun forPathStrip_nestedUnderMyCloud_omitsHead_keepsAbsoluteIndex() {
        val trail = listOf(
            myCloud to "Моё облако",
            docs to "Docs",
            nested to "Nested"
        )
        val strip = CloudPathStrip.forPathStrip(trail, myCloud)
        assertThat(strip).hasSize(2)
        assertThat(strip[0].id).isEqualTo(docs)
        assertThat(strip[0].absoluteIndex).isEqualTo(1)
        assertThat(strip[1].id).isEqualTo(nested)
        assertThat(strip[1].absoluteIndex).isEqualTo(2)
        assertThat(strip.none { it.name == "My Cloud" || it.name == "Моё облако" }).isTrue()
    }

    @Test
    fun forPathStrip_sharedWithMe_keepsVirtualHead() {
        val swm = CloudVirtualNodes.SHARED_WITH_ME_ID
        val share = "22222222-2222-4222-8222-222222222222"
        val trail = listOf(
            swm to "Shared with me",
            share to "Team folder"
        )
        val strip = CloudPathStrip.forPathStrip(trail, myCloud)
        assertThat(strip).hasSize(2)
        assertThat(strip[0].id).isEqualTo(swm)
        assertThat(strip[0].name).isEqualTo("Shared with me")
        assertThat(strip[0].absoluteIndex).isEqualTo(0)
    }

    @Test
    fun forPathStrip_unresolvedRootId_omitsByCanonicalLabel() {
        val unknown = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
        val child = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee"
        val trail = listOf(
            unknown to "My Cloud",
            child to "Photos"
        )
        val strip = CloudPathStrip.forPathStrip(trail, myCloudRootId = null)
        assertThat(strip).hasSize(1)
        assertThat(strip[0].id).isEqualTo(child)
        assertThat(strip[0].absoluteIndex).isEqualTo(1)
    }

    @Test
    fun forPathStrip_recent_keepsVirtualHead() {
        val recent = CloudVirtualNodes.RECENT_ID
        val trail = listOf(recent to "Recent")
        val strip = CloudPathStrip.forPathStrip(trail, myCloud)
        assertThat(strip).hasSize(1)
        assertThat(strip[0].id).isEqualTo(recent)
        assertThat(strip[0].name).isEqualTo("Recent")
    }

    @Test
    fun forEntityHeaderTitle_atMyCloudRoot_omitsCanonicalLabel() {
        assertThat(CloudPathStrip.forEntityHeaderTitle(myCloud, "My Cloud", myCloud)).isEmpty()
        assertThat(CloudPathStrip.forEntityHeaderTitle(myCloud, "Моё облако", myCloud)).isEmpty()
    }

    @Test
    fun forEntityHeaderTitle_nestedFolder_keepsName() {
        assertThat(CloudPathStrip.forEntityHeaderTitle(docs, "Docs", myCloud)).isEqualTo("Docs")
    }

    @Test
    fun forPathStrip_andHeader_rejectSyntheticFolderLabel_csf1() {
        val synthetic = "folder-${nested.replace("-", "")}"
        val placeholder = CloudInteractiveListing.unresolvedFolderUiPlaceholder(nested)
        val trail = listOf(
            myCloud to "My Cloud",
            docs to "Docs",
            nested to synthetic
        )
        val strip = CloudPathStrip.forPathStrip(trail, myCloud)
        assertThat(strip).hasSize(2)
        assertThat(strip[1].name).isEqualTo(placeholder)
        assertThat(strip[1].name.lowercase()).doesNotContain("folder-")
        assertThat(CloudPathStrip.forEntityHeaderTitle(nested, synthetic, myCloud))
            .isEqualTo(placeholder)
        assertThat(CloudPathStrip.forEntityHeaderTitle(nested, nested, myCloud))
            .isEqualTo(placeholder)
    }

    @Test
    fun forEntityHeaderTitle_virtualRoots_keepOwnTitles() {
        assertThat(
            CloudPathStrip.forEntityHeaderTitle(
                CloudVirtualNodes.SHARED_WITH_ME_ID,
                "Shared with me",
                myCloud
            )
        ).isEqualTo("Shared with me")
        assertThat(
            CloudPathStrip.forEntityHeaderTitle(
                CloudVirtualNodes.SHARED_BY_ME_ID,
                "Shared by me",
                myCloud
            )
        ).isEqualTo("Shared by me")
        assertThat(
            CloudPathStrip.forEntityHeaderTitle(CloudVirtualNodes.RECENT_ID, "Recent", myCloud)
        ).isEqualTo("Recent")
    }

    @Test
    fun forEntityHeaderTitle_unresolvedRootId_omitsByCanonicalLabel() {
        val unknown = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
        assertThat(
            CloudPathStrip.forEntityHeaderTitle(unknown, "My Cloud", myCloudRootId = null)
        ).isEmpty()
        assertThat(
            CloudPathStrip.forEntityHeaderTitle(unknown, "Photos", myCloudRootId = null)
        ).isEqualTo("Photos")
    }
}
