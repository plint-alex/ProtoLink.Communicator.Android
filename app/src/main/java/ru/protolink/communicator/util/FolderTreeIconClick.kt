package ru.protolink.communicator.util

/**
 * FIC1: Folders-tree hit → ToggleExpand vs Open.
 * Composite folder/status icon toggles when the row can expand; otherwise opens (leaves).
 * Chevron always toggles; name/body always opens.
 */
object FolderTreeIconClick {
    enum class Target {
        ExpandChevron,
        CompositeIcon,
        NameOrBody
    }

    enum class Intent {
        ToggleExpand,
        Open
    }

    /**
     * @param showExpandAffordance true when the row shows ▸/▾ (canExpand/loading) or is already expanded.
     */
    fun resolve(target: Target, showExpandAffordance: Boolean): Intent =
        when (target) {
            Target.ExpandChevron -> Intent.ToggleExpand
            Target.CompositeIcon ->
                if (showExpandAffordance) Intent.ToggleExpand else Intent.Open
            Target.NameOrBody -> Intent.Open
        }

    /** Affordance for icon/chevron toggle: expandable, loading, or already expanded. */
    fun showExpandAffordance(canExpand: Boolean, isExpanded: Boolean, isLoading: Boolean): Boolean =
        canExpand || isExpanded || isLoading
}
