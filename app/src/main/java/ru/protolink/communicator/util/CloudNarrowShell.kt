package ru.protolink.communicator.util

/**
 * E9h / TWX1 pure helpers: narrow Cloud shell (&lt;700dp) shows Folders tree XOR contents.
 * Wide (≥700) keeps E9e two-panel with TWX1 permanence when rows exist.
 * Parity with Win CloudView.CompactBreakpoint = 700.
 *
 * Shell chrome (Screens Cloud tab): after 1.1.21–1.1.23 LazyColumn(weight) tips still left
 * h=183 on ADY-LX9, the contents viewport must be Messenger-style **Box(weight) →
 * LazyColumn(fillMaxSize)** (no nested LazyColumn weight). Cap the Cloud title Row with
 * heightIn so it cannot steal the weight budget (a11y had icons centered at y≈837). Tree
 * keeps verticalScroll Column. Map/unmap stay above the weight pane. Wide keeps Row(weight).
 *
 * TWX1: shell ← must XOR with the **painted** tree panel (CloudScreen maxWidth), not a
 * separate config.screenWidthDp guess — hoist [shouldShowShellBackForTreePaint].
 * NBP1: open-note uses the same shell ← gate (never a note-only Back strip / hideTopBar).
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
     * Wide (TWX1): always when non-empty — [panel] ignored (never contents-only while rows exist).
     * Narrow: only when stack is on Tree.
     */
    fun showTreePanel(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean {
        if (!hasTreeRows) return false
        return if (isNarrow) panel == Panel.Tree else true
    }

    /**
     * TWX1 AT-TWX1-1: wide + rows ⇒ tree must stay painted (panel leftover must not hide it).
     */
    fun mustKeepWideTreePainted(isNarrow: Boolean, hasTreeRows: Boolean): Boolean =
        !isNarrow && hasTreeRows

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
     * QBP1 shell ← from narrow/panel inputs (unit parity with Win). Prefer
     * [shouldShowShellBackForTreePaint] in UI so XOR tracks the painted panel.
     */
    fun shouldShowShellBack(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean =
        shouldShowBackToTree(isNarrow, panel, hasTreeRows)

    /**
     * TWX1 AT-TWX1-2 hard XOR for TopAppBar ←: show only when the Folders tree panel is
     * **not** painted and rows exist to return to. Uses CloudScreen paint truth — never
     * a divergent config.screenWidthDp guess that can co-paint with a wide tree.
     */
    fun shouldShowShellBackForTreePaint(treePainted: Boolean, hasTreeRows: Boolean): Boolean =
        hasTreeRows && !treePainted

    /** TWX1: tree painted ⇔ MayPaintBack must be the opposite. */
    fun treeXorBackHolds(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean {
        val tree = showTreePanel(isNarrow, panel, hasTreeRows)
        val back = mayPaintBackChrome(isNarrow, panel, hasTreeRows)
        return tree != back
    }

    fun shouldHandleSystemBackToTree(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean =
        shouldShowBackToTree(isNarrow, panel, hasTreeRows)

    /**
     * HBT1 / TWX1: ← chrome may paint only when the Folders tree panel is not painted.
     * Wide two-pane and narrow panel=tree keep Back hidden.
     */
    fun mayPaintBackChrome(isNarrow: Boolean, panel: Panel, hasTreeRows: Boolean): Boolean =
        !showTreePanel(isNarrow, panel, hasTreeRows)

    /** HBT1: file-preview close ← must not co-paint with a visible Folders tree. */
    fun shouldShowFileCloseBack(showTreePanel: Boolean, hasOpenFile: Boolean): Boolean =
        hasOpenFile && !showTreePanel
}
