package com.bydmate.app.plus.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VelaTextTest {

    private fun metres(raw: String) = (VelaText.title(raw) as VelaTitle.Step).distanceMeters

    @Test fun `metric and imperial distances`() {
        assertEquals(VelaTitle.Step(300, "Turn right onto Main St"), VelaText.title("In 300 m · Turn right onto Main St"))
        assertEquals(1400, metres("In 1.4 km · Merge onto I-80 E"))
        assertEquals(152, metres("In 500 ft · Turn left"))
        assertEquals(91, metres("In 100 yd · Turn left"))
        assertEquals(322, metres("In 0.2 mi · Turn left"))
    }

    @Test fun `title without a distance is a step at 0`() =
        assertEquals(VelaTitle.Step(0, "Turn right onto Main St"), VelaText.title("Turn right onto Main St"))

    @Test fun `titles that are not a step`() {
        assertEquals(VelaTitle.Blank, VelaText.title("Rerouting…"))
        assertEquals(VelaTitle.Blank, VelaText.title("No signal · Route is 200 m to your left"))
        assertEquals(VelaTitle.Blank, VelaText.title("Navigating"))
        assertEquals(VelaTitle.Arrived, VelaText.title("Arrived"))
        assertNull(VelaText.title("  "))
        assertNull(VelaText.title(null))
    }

    @Test fun `remaining reads only the first two parts`() {
        assertEquals(720 to 3400, VelaText.remaining("12 min · 3.4 km · Arrive 12:45"))
        assertEquals(3900 to 80000, VelaText.remaining("1 h 5 min · 80.0 km · Arrive 1:45 PM · to 24 min Gym"))
        assertEquals(60 to 90, VelaText.remaining("<1 min · 90 m · Arrive 12:45"))
        assertEquals(0 to 0, VelaText.remaining(null))
    }

    @Test fun `street is the road the step leads to`() {
        assertEquals("Main St", VelaText.street("Turn right onto Main St"))
        assertEquals("Al Wasl Rd", VelaText.street("Continue on Al Wasl Rd"))
        assertEquals("I-80 E", VelaText.street("Take exit 12 onto I-80 E toward Reno"))
        assertEquals("Airport", VelaText.street("Take the ramp toward Airport"))
        assertEquals("Home", VelaText.street("Arrive at Home"))
        assertEquals("", VelaText.street("Turn right"))
    }

    @Test fun `a turn word inside the street is ignored`() {
        assertEquals(TurnSide.RIGHT, VelaText.side("Turn right onto Left Bank Rd"))
        assertEquals(2, VelaText.turnCode("Turn right onto Left Bank Rd"))
    }

    /** Wordings Vela's own phrase builder makes. */
    @Test fun `a ramp on the right is a side, not a road`() {
        val ramp = "Take the ramp on the right toward I 80 East"
        assertEquals("I 80 East", VelaText.street(ramp))
        assertEquals(TurnSide.RIGHT, VelaText.side(ramp))
        assertEquals(4, VelaText.turnCode(ramp))
        assertEquals("", VelaText.street("Take the ramp on the left"))
    }

    @Test fun `straight through a roundabout keeps the exit out of the street`() {
        val through = "At the roundabout, go straight through onto Oak Avenue, the 2nd exit"
        assertEquals("Oak Avenue", VelaText.street(through))
        assertEquals(26, VelaText.turnCode(through))
    }

    @Test fun `words before the turn do not hide it`() =
        assertEquals(1, VelaText.turnCode("At the light, turn left onto Main Street"))

    @Test fun `two sides in one instruction name none`() {
        assertEquals(TurnSide.NONE, VelaText.side("Use the left lane to turn right"))
        assertEquals(0, VelaText.turnCode("Use the left lane to turn right"))
    }

    @Test fun `roundabout exits as digits and words`() {
        assertEquals(3, VelaText.roundaboutExit("At the roundabout, take the 3rd exit onto Elm St"))
        assertEquals(2, VelaText.roundaboutExit("Take the second exit"))
        assertEquals(10, VelaText.roundaboutExit("Take the 10th exit"))
        assertNull(VelaText.roundaboutExit("Take the 11th exit"))
        assertNull(VelaText.roundaboutExit("Take exit 12 onto I-80 E"))
    }

    @Test fun `turn codes from text`() {
        mapOf(
            "Turn left" to 1, "Turn right" to 2, "Turn slightly left" to 3, "Keep right" to 4,
            "Turn sharp left" to 7, "Turn sharp right" to 8, "Make a U-turn" to 9, "Continue on A St" to 11,
            "At the roundabout, take the 3rd exit" to 27, "Enter the roundabout" to 13,
            "Arrive at Home" to 48, "Take the ferry" to 0,
        ).forEach { (text, code) -> assertEquals(text, code, VelaText.turnCode(text)) }
    }
}
