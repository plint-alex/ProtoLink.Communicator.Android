package ru.protolink.communicator.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** FIC1: composite icon toggles when expandable; name opens; leaves open via icon. */
class FolderTreeIconClickTest {
    @Test
    fun chevron_alwaysToggles() {
        assertThat(
            FolderTreeIconClick.resolve(
                FolderTreeIconClick.Target.ExpandChevron,
                showExpandAffordance = false
            )
        ).isEqualTo(FolderTreeIconClick.Intent.ToggleExpand)
        assertThat(
            FolderTreeIconClick.resolve(
                FolderTreeIconClick.Target.ExpandChevron,
                showExpandAffordance = true
            )
        ).isEqualTo(FolderTreeIconClick.Intent.ToggleExpand)
    }

    @Test
    fun compositeIcon_expandable_toggles() {
        assertThat(
            FolderTreeIconClick.resolve(
                FolderTreeIconClick.Target.CompositeIcon,
                showExpandAffordance = true
            )
        ).isEqualTo(FolderTreeIconClick.Intent.ToggleExpand)
    }

    @Test
    fun compositeIcon_leaf_opens() {
        assertThat(
            FolderTreeIconClick.resolve(
                FolderTreeIconClick.Target.CompositeIcon,
                showExpandAffordance = false
            )
        ).isEqualTo(FolderTreeIconClick.Intent.Open)
    }

    @Test
    fun nameOrBody_alwaysOpens() {
        assertThat(
            FolderTreeIconClick.resolve(
                FolderTreeIconClick.Target.NameOrBody,
                showExpandAffordance = true
            )
        ).isEqualTo(FolderTreeIconClick.Intent.Open)
        assertThat(
            FolderTreeIconClick.resolve(
                FolderTreeIconClick.Target.NameOrBody,
                showExpandAffordance = false
            )
        ).isEqualTo(FolderTreeIconClick.Intent.Open)
    }

    @Test
    fun showExpandAffordance_matchesChevronEnable() {
        assertThat(FolderTreeIconClick.showExpandAffordance(true, false, false)).isTrue()
        assertThat(FolderTreeIconClick.showExpandAffordance(false, true, false)).isTrue()
        assertThat(FolderTreeIconClick.showExpandAffordance(false, false, true)).isTrue()
        assertThat(FolderTreeIconClick.showExpandAffordance(false, false, false)).isFalse()
    }
}
