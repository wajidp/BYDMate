package com.bydmate.app.navdata

import com.bydmate.app.navdata.NavGuidanceHub.ACTIVE_TIMEOUT_MS
import com.bydmate.app.navdata.NavGuidanceHub.Owner.GOOGLE_MAPS
import com.bydmate.app.navdata.NavGuidanceHub.Owner.VELA
import com.bydmate.app.navdata.NavGuidanceHub.Owner.YANDEX
import com.bydmate.app.navdata.NavGuidanceHub.Source.A11Y
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** One navigator at a time holds the guidance (BYDMate+). */
class NavGuidanceHubOwnerTest {

    private val hub = NavGuidanceHub
    private val right = NavGuidance(
        maneuverGaode = 2, distanceMeters = 300, road = "Main St", etaSeconds = 720, totalDistMeters = 3400,
    )

    @Before fun reset() = hub.reset()

    @Test fun `a full read replaces, so an unknown turn clears the arrow`() {
        assertTrue(hub.updateFromNavigator(VELA, right, nowMs = 1000))
        hub.updateFromNavigator(VELA, right.copy(maneuverGaode = 0, distanceMeters = 900, road = ""), nowMs = 2000)
        val s = hub.snapshot(2000)
        assertTrue(s.active)
        assertEquals(VELA, s.owner)
        assertEquals(0, s.maneuverGaode)
        assertEquals(900, s.distanceMeters)
        assertEquals("", s.road)
    }

    @Test fun `blank keeps the route active with nothing to draw`() {
        hub.updateFromNavigator(VELA, right, nowMs = 1000)
        hub.updateFromNavigator(VELA, NavGuidance(), blank = true, nowMs = 2000)
        val s = hub.snapshot(2000)
        assertTrue(s.active)
        assertTrue(s.blank)
        assertEquals(0, s.maneuverGaode)
        assertEquals(0, s.distanceMeters)
        hub.updateFromNavigator(VELA, right, nowMs = 3000)
        assertFalse(hub.snapshot(3000).blank)
    }

    @Test fun `idle Yandex cannot touch a Vela route`() {
        hub.updateFromNavigator(VELA, right, nowMs = 1000)
        hub.update(NavGuidance(maneuverGaode = 1, distanceMeters = 50), A11Y, nowMs = 2000)
        hub.updateFromNotification(NavGuidanceHub.RichUpdate(maneuverGaode = 1, distanceMeters = 50), nowMs = 2000)
        hub.updateFromNotification(NavGuidanceHub.RichUpdate(), nowMs = 2000)
        hub.countA11yNoGuidance()
        hub.countNotifEmpty()
        hub.a11yBlind(true, 2000)
        hub.keepAlive(80_000)
        val s = hub.snapshot(80_000)
        assertEquals(2, s.maneuverGaode) // no 30 s expiry was armed
        assertEquals(300, s.distanceMeters)
        assertFalse(hub.snapshot(1001 + ACTIVE_TIMEOUT_MS).active) // and no life was added
    }

    @Test fun `Vela waits while Yandex guides, then takes over`() {
        hub.update(NavGuidance(maneuverGaode = 1, distanceMeters = 50, speedLimit = 60), A11Y, nowMs = 1000)
        assertFalse(hub.updateFromNavigator(VELA, right, nowMs = 2000))
        assertEquals(1, hub.snapshot(2000).maneuverGaode)
        val later = 1001 + ACTIVE_TIMEOUT_MS
        assertTrue(hub.updateFromNavigator(VELA, right, nowMs = later))
        assertEquals(VELA, hub.snapshot(later).owner)
        assertEquals(0, hub.snapshot(later).speedLimit)
    }

    @Test fun `end works only for the owner and leaves nothing behind`() {
        hub.updateFromNavigator(VELA, right, nowMs = 1000)
        hub.endFromNavigator(GOOGLE_MAPS, 1500)
        assertTrue(hub.snapshot(1500).active)
        hub.endFromNavigator(VELA, 2000)
        assertFalse(hub.snapshot(2000).active)
        hub.update(NavGuidance(distanceMeters = 70), A11Y, nowMs = 3000)
        val s = hub.snapshot(3000)
        assertTrue(s.active)
        assertEquals(YANDEX, s.owner)
        assertEquals(0, s.maneuverGaode)
        assertEquals("", s.road)
        assertEquals(0, s.totalDistMeters)
    }

    @Test fun `Yandex takes over a Vela route that went silent, without its leftovers`() {
        hub.updateFromNavigator(VELA, right, nowMs = 1000)
        hub.update(NavGuidance(distanceMeters = 70), A11Y, nowMs = 1001 + ACTIVE_TIMEOUT_MS)
        val s = hub.snapshot(1001 + ACTIVE_TIMEOUT_MS)
        assertEquals(YANDEX, s.owner)
        assertEquals("", s.road)
    }
}
