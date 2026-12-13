package ru.protolink.communicator.util

/**
 * E9h pure helpers: narrow Cloud shell (&lt;700dp) shows Folders tree XOR contents.
 * Wide (≥700) keeps E9e two-panel. Parity with Win CloudView.CompactBreakpoint = 700.
 *
 * Shell chrome (Screens Cloud tab): after 1.1.21–1.1.23 LazyColumn(weight) tips still left
 * h=183 on ADY-LX9, the contents viewport must be Messenger-style **Box(weight) →
 * LazyColumn(fillMaxSize)** (no nested LazyColumn weight). Cap the Cloud title Row with
 * heightIn so it cannot steal the weight budget (a11y had icons centered at y≈837). Tree
 * keeps verticalScroll Column. Map/unmap stay above the weight pane. Wide keeps Row(weight).
 */
object CloudNarrowShell {
    /** Layout contract: narrow contents = Box(weight) + LazyColumn(fillMaxSize). */
    const val NARROW_CONTENTS_BOX_WEIGHT_LAZY_FILL = true
    const val COMPACT_BREAKPOINT_DP = 700

    enum class Panel {
        Tree,
        Contents
    }

    /** Narrow = shell width strictly below 700 logical/dp px. */
    fun isNarrow(widthDp: Float): Boolean = widthDp < COMPACT_BREAKPOINT_DP

    fun isNarrow(widthDp: Int): Boolean = widthDp < COMPACT_BREAKPOINT_DP

    /** Cold open / return-to-tree visible panel. */
    fun coldOpenPanel(): Panel = Panel.Tree

    fun afterOpenFolderFromTree(): Panel = Panel.Contents

    /** Locations / mapped / list open while narrow → show contents. */
    fun afterOpenBrowseTarget(): Panel = Panel.Contents

    fun afterBackToTree(): Panel = Panel.Tree

    /**
     * Whether the Folders tree column/panel should paint.
     * Wide: always when non-empty. Narrow: only when stack is on Tree.
     */
    fun showTreePanel(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean {
        if (!hasTreeRows) return false
        return if (isNarrow) panel == Panel.Tree else true
    }

    /**
     * Whether the contents/details panel should paint.
     * Wide: always. Narrow with tree: only when stack is on Contents.
     * Narrow without tree: contents only (E9d empty-tree).
     */
    fun showContentsPanel(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean {
        if (!isNarrow) return true
        if (!hasTreeRows) return true
        return panel == Panel.Contents
    }

    /** AT-CE26 / HBT1: Back → tree only on narrow contents (tree off-screen). */
    fun shouldShowBackToTree(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean =
        isNarrow && hasTreeRows && panel == Panel.Contents

    /**
     * QBP1 shell ← (TopAppBar left of Settings): same gate as [shouldShowBackToTree].
     * Wide two-pane never shows ←; narrow tree panel never shows ←.
     */
    fun shouldShowShellBack(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean =
        shouldShowBackToTree(isNarrow, panel, hasTreeRows)

    fun shouldHandleSystemBackToTree(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean =
        shouldShowBackToTree(isNarrow, panel, hasTreeRows)

    /**
     * HBT1 / AT-HBT1: ← chrome may paint only when the Folders tree panel is not painted.
     * Wide two-pane and narrow panel=tree keep Back hidden.
     */
    fun mayPaintBackChrome(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean =
        !showTreePanel(isNarrow, panel, hasTreeRows)

    /** HBT1: file-preview close ← must not co-paint with a visible Folders tree. */
    fun shouldShowFileCloseBack(showTreePanel: Boolean, hasOpenFile: Boolean): Boolean =
        hasOpenFile && !showTreePanel
}
