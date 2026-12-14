package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** E9h narrow single-panel XOR / stack helpers. */
class CloudNarrowShellTest {

    @Test
    fun isNarrow_below700_true_atOrAbove_false() {
        assertThat(CloudNarrowShell.isNarrow(699)).isTrue()
        assertThat(CloudNarrowShell.isNarrow(699f)).isTrue()
        assertThat(CloudNarrowShell.isNarrow(700)).isFalse()
        assertThat(CloudNarrowShell.isNarrow(700f)).isFalse()
        assertThat(CloudNarrowShell.isNarrow(1200)).isFalse()
        assertThat(CloudNarrowShell.COMPACT_BREAKPOINT_DP).isEqualTo(700)
        assertThat(CloudNarrowShell.NARROW_CONTENTS_BOX_WEIGHT_LAZY_FILL).isTrue()
    }

    @Test
    fun coldOpen_and_stack_transitions() {
        assertThat(CloudNarrowShell.coldOpenPanel()).isEqualTo(CloudNarrowShell.Panel.Tree)
        assertThat(CloudNarrowShell.afterOpenFolderFromTree())
            .isEqualTo(CloudNarrowShell.Panel.Contents)
        assertThat(CloudNarrowShell.afterOpenBrowseTarget())
            .isEqualTo(CloudNarrowShell.Panel.Contents)
        assertThat(CloudNarrowShell.afterBackToTree())
            .isEqualTo(CloudNarrowShell.Panel.Tree)
    }

    @Test
    fun narrow_xor_tree_or_contents_never_both() {
        val tree = CloudNarrowShell.Panel.Tree
        val contents = CloudNarrowShell.Panel.Contents

        assertThat(CloudNarrowShell.showTreePanel(true, tree, hasTreeRows = true)).isTrue()
        assertThat(CloudNarrowShell.showContentsPanel(true, tree, hasTreeRows = true)).isFalse()

        assertThat(CloudNarrowShell.showTreePanel(true, contents, hasTreeRows = true)).isFalse()
        assertThat(CloudNarrowShell.showContentsPanel(true, contents, hasTreeRows = true)).isTrue()
    }

    @Test
    fun wide_shows_both_when_tree_present() {
        val tree = CloudNarrowShell.Panel.Tree
        assertThat(CloudNarrowShell.showTreePanel(false, tree, hasTreeRows = true)).isTrue()
        assertThat(CloudNarrowShell.showContentsPanel(false, tree, hasTreeRows = true)).isTrue()
        assertThat(CloudNarrowShell.showTreePanel(false, CloudNarrowShell.Panel.Contents, true))
            .isTrue()
        assertThat(CloudNarrowShell.showContentsPanel(false, CloudNarrowShell.Panel.Contents, true))
            .isTrue()
    }

    @Test
    fun empty_tree_contents_only_narrow_and_wide() {
        assertThat(CloudNarrowShell.showTreePanel(true, CloudNarrowShell.Panel.Tree, false))
            .isFalse()
        assertThat(CloudNarrowShell.showContentsPanel(true, CloudNarrowShell.Panel.Tree, false))
            .isTrue()
        assertThat(CloudNarrowShell.showTreePanel(false, CloudNarrowShell.Panel.Tree, false))
            .isFalse()
        assertThat(CloudNarrowShell.showContentsPanel(false, CloudNarrowShell.Panel.Tree, false))
            .isTrue()
    }

    @Test
    fun back_to_tree_only_on_narrow_contents_with_tree() {
        assertThat(
            CloudNarrowShell.shouldShowBackToTree(true, CloudNarrowShell.Panel.Contents, true)
        ).isTrue()
        assertThat(
            CloudNarrowShell.shouldHandleSystemBackToTree(
                true,
                CloudNarrowShell.Panel.Contents,
                true
            )
        ).isTrue()
        assertThat(
            CloudNarrowShell.shouldShowBackToTree(true, CloudNarrowShell.Panel.Tree, true)
        ).isFalse()
        assertThat(
            CloudNarrowShell.shouldShowBackToTree(false, CloudNarrowShell.Panel.Contents, true)
        ).isFalse()
        assertThat(
            CloudNarrowShell.shouldShowBackToTree(true, CloudNarrowShell.Panel.Contents, false)
        ).isFalse()
    }

    @Test
    fun qbp1_shouldShowShellBack_matches_back_to_tree_gate() {
        val contents = CloudNarrowShell.Panel.Contents
        val tree = CloudNarrowShell.Panel.Tree
        assertThat(CloudNarrowShell.shouldShowShellBack(true, contents, true)).isTrue()
        assertThat(CloudNarrowShell.shouldShowShellBack(true, tree, true)).isFalse()
        assertThat(CloudNarrowShell.shouldShowShellBack(false, contents, true)).isFalse()
        assertThat(CloudNarrowShell.shouldShowShellBack(true, contents, false)).isFalse()
        assertThat(
            CloudNarrowShell.shouldShowShellBack(true, contents, true)
        ).isEqualTo(CloudNarrowShell.shouldShowBackToTree(true, contents, true))
    }

    @Test
    fun nbp1_openNote_shellBack_matches_folder_xor_tree_paint() {
        // Open note must share folder shell ←: tree painted ⇒ hide; tree off-screen ⇒ show.
        assertThat(CloudNarrowShell.shouldShowShellBackForTreePaint(treePainted = true, hasTreeRows = true))
            .isFalse()
        assertThat(CloudNarrowShell.shouldShowShellBackForTreePaint(treePainted = false, hasTreeRows = true))
            .isTrue()
        assertThat(CloudNarrowShell.shouldShowShellBackForTreePaint(treePainted = false, hasTreeRows = false))
            .isFalse()
        assertThat(
            CloudNarrowShell.shouldShowShellBack(true, CloudNarrowShell.Panel.Contents, true)
        ).isEqualTo(
            CloudNarrowShell.shouldShowShellBackForTreePaint(treePainted = false, hasTreeRows = true)
        )
        assertThat(
            CloudNarrowShell.shouldShowShellBack(true, CloudNarrowShell.Panel.Tree, true)
        ).isEqualTo(
            CloudNarrowShell.shouldShowShellBackForTreePaint(treePainted = true, hasTreeRows = true)
        )
    }

    @Test
    fun hbt1_mayPaintBackChrome_hidden_when_tree_panel_visible() {
        val tree = CloudNarrowShell.Panel.Tree
        val contents = CloudNarrowShell.Panel.Contents

        assertThat(CloudNarrowShell.mayPaintBackChrome(false, tree, true)).isFalse()
        assertThat(CloudNarrowShell.mayPaintBackChrome(false, contents, true)).isFalse()
        assertThat(CloudNarrowShell.mayPaintBackChrome(true, tree, true)).isFalse()
        assertThat(CloudNarrowShell.mayPaintBackChrome(true, contents, true)).isTrue()
        assertThat(CloudNarrowShell.mayPaintBackChrome(true, tree, false)).isTrue()
        assertThat(CloudNarrowShell.mayPaintBackChrome(false, tree, false)).isTrue()
    }

    @Test
    fun hbt1_file_close_back_hidden_when_tree_visible() {
        assertThat(CloudNarrowShell.shouldShowFileCloseBack(showTreePanel = true, hasOpenFile = true))
            .isFalse()
        assertThat(CloudNarrowShell.shouldShowFileCloseBack(showTreePanel = false, hasOpenFile = true))
            .isTrue()
        assertThat(CloudNarrowShell.shouldShowFileCloseBack(showTreePanel = false, hasOpenFile = false))
            .isFalse()
    }

    /** QDN1 residual: tree painted ⇒ shell ← never co-visible (wide + narrow tree). */
    @Test
    fun qdn1_shellBack_hidden_whenever_tree_painted() {
        val tree = CloudNarrowShell.Panel.Tree
        val contents = CloudNarrowShell.Panel.Contents
        assertThat(CloudNarrowShell.shouldShowShellBack(false, tree, true)).isFalse()
        assertThat(CloudNarrowShell.shouldShowShellBack(false, contents, true)).isFalse()
        assertThat(CloudNarrowShell.shouldShowShellBack(true, tree, true)).isFalse()
        assertThat(CloudNarrowShell.shouldShowShellBack(true, contents, true)).isTrue()
    }

    /**
     * Phone-width ADY-LX9 (~372–418dp) stays on narrow XOR contents — that path had the
     * fillMaxSize Row overflow that clipped MyNotesFolder kids to one visible row.
     */
    @Test
    fun phoneWidth_isNarrow_contentsXorTree() {
        val phoneWidthDp = 372
        assertThat(CloudNarrowShell.isNarrow(phoneWidthDp)).isTrue()
        assertThat(
            CloudNarrowShell.showContentsPanel(
                isNarrow = true,
                panel = CloudNarrowShell.Panel.Contents,
                hasTreeRows = true
            )
        ).isTrue()
        assertThat(
            CloudNarrowShell.showTreePanel(
                isNarrow = true,
                panel = CloudNarrowShell.Panel.Contents,
                hasTreeRows = true
            )
        ).isFalse()
    }

    /** TWX1 AT-TWX1-1: wide + rows ⇒ tree stays regardless of panel leftover. */
    @Test
    fun twx1_widePermanence_treeStaysRegardlessOfPanel() {
        val tree = CloudNarrowShell.Panel.Tree
        val contents = CloudNarrowShell.Panel.Contents
        assertThat(CloudNarrowShell.mustKeepWideTreePainted(isNarrow = false, hasTreeRows = true))
            .isTrue()
        assertThat(CloudNarrowShell.mustKeepWideTreePainted(isNarrow = false, hasTreeRows = false))
            .isFalse()
        assertThat(CloudNarrowShell.mustKeepWideTreePainted(isNarrow = true, hasTreeRows = true))
            .isFalse()
        assertThat(CloudNarrowShell.showTreePanel(false, tree, true)).isTrue()
        assertThat(CloudNarrowShell.showTreePanel(false, contents, true)).isTrue()
        assertThat(CloudNarrowShell.mayPaintBackChrome(false, contents, true)).isFalse()
        assertThat(CloudNarrowShell.shouldShowShellBack(false, contents, true)).isFalse()
    }

    /** TWX1 AT-TWX1-2: tree painted XOR MayPaint / paint-based shell ←. */
    @Test
    fun twx1_hardXor_treePaintedVsBack() {
        val tree = CloudNarrowShell.Panel.Tree
        val contents = CloudNarrowShell.Panel.Contents
        assertThat(CloudNarrowShell.treeXorBackHolds(false, tree, true)).isTrue()
        assertThat(CloudNarrowShell.treeXorBackHolds(false, contents, true)).isTrue()
        assertThat(CloudNarrowShell.treeXorBackHolds(true, tree, true)).isTrue()
        assertThat(CloudNarrowShell.treeXorBackHolds(true, contents, true)).isTrue()
        assertThat(CloudNarrowShell.treeXorBackHolds(true, contents, false)).isTrue()

        // Paint-based shell ← (TopAppBar) tracks CloudScreen paint, not config width.
        assertThat(CloudNarrowShell.shouldShowShellBackForTreePaint(treePainted = true, hasTreeRows = true))
            .isFalse()
        assertThat(CloudNarrowShell.shouldShowShellBackForTreePaint(treePainted = false, hasTreeRows = true))
            .isTrue()
        assertThat(CloudNarrowShell.shouldShowShellBackForTreePaint(treePainted = false, hasTreeRows = false))
            .isFalse()
    }
}
