package com.samuschat

import com.samuschat.ui.home.visibleSpacePages
import org.junit.Assert.*
import org.junit.Test

class SpaceNavigationTest {
    @Test fun personalAccountCanSwipeBetweenCommunitiesPersonalAndProfileWithoutWorkplace() {
        assertEquals(listOf(0, 1, 3), visibleSpacePages(false))
        assertFalse(visibleSpacePages(false).contains(2))
        assertEquals(3, visibleSpacePages(false)[2])
    }
    @Test fun TeamMembershipAddsWorkplaceWithoutChangingLogicalProfileOrPersonalRoutes() {
        assertEquals(listOf(0, 1, 2, 3), visibleSpacePages(true))
        assertEquals(1, visibleSpacePages(true).indexOf(1))
        assertEquals(3, visibleSpacePages(true).last())
    }
}
