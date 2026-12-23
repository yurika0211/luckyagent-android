package com.luckyagent.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationIconTest {

    @Test
    fun allNavItemsSwitchBetweenOutlinedAndFilledIcons() {
        assertEquals(7, navItems.size)
        navItems.forEach { spec ->
            assertNotEquals("Expected distinct outlined/filled icon for ${spec.dest}", spec.outlinedIcon, spec.filledIcon)
            assertEquals(spec.filledIcon, navDestinationIcon(spec, selected = true))
            assertEquals(spec.outlinedIcon, navDestinationIcon(spec, selected = false))
        }
    }

    @Test
    fun isCompactNavigationOpenNeverOpensWhenRailOrSetupActive() {
        assertTrue(
            isCompactNavigationOpen(
                useRail = false,
                setupRequired = false,
                destination = AppDestination.Settings,
                pagerPage = 0,
            ),
        )
        assertFalse(
            isCompactNavigationOpen(
                useRail = true,
                setupRequired = false,
                destination = AppDestination.Settings,
                pagerPage = 0,
            ),
        )
        assertFalse(
            isCompactNavigationOpen(
                useRail = false,
                setupRequired = true,
                destination = AppDestination.Settings,
                pagerPage = 0,
            ),
        )
        assertFalse(
            isCompactNavigationOpen(
                useRail = false,
                setupRequired = false,
                destination = AppDestination.Chat,
                pagerPage = 0,
            ),
        )
        assertFalse(
            isCompactNavigationOpen(
                useRail = false,
                setupRequired = false,
                destination = AppDestination.Settings,
                pagerPage = 1,
            ),
        )
    }
}
