package com.bydmate.app.plus.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class VelaParserTest {

    private val trip = "12 min · 3.4 km · Arrive 12:45"

    private fun guiding(instruction: String, glyph: Glyph?) =
        (VelaParser.parse("In 300 m · $instruction", trip, glyph) as NavPost.Guiding).data

    @Test fun `picture and words give one turn code`() {
        listOf(
            Triple("Turn right onto Main St", Glyph.RIGHT, 2),
            Triple("Turn right onto Main St", null, 2),
            Triple("Turn right onto Main St", Glyph.LEFT, 0), // they disagree
            Triple("Keep left", Glyph.SLIGHT_RIGHT, 0),
            Triple("Turn right, then turn left", Glyph.RIGHT, 2),
            Triple("Continue on A St", Glyph.LEFT, 1),
            Triple("Keep left", Glyph.SLIGHT_LEFT, 3),
            Triple("Turn sharp right", Glyph.SHARP_RIGHT, 8),
            Triple("Turn sharp left", Glyph.SHARP_LEFT, 7),
            Triple("Make a U-turn", Glyph.UTURN, 9),
            Triple("Continue on A St", Glyph.STRAIGHT, 11),
            Triple("Merge onto I-80 E", Glyph.MERGE, 11),
            Triple("Merge left onto I-80 E", Glyph.MERGE, 3),
            Triple("Merge right onto I-80 E", Glyph.MERGE, 4),
            Triple("Take the 3rd exit", Glyph.ROUNDABOUT, 27),
            Triple("Enter the circle", Glyph.ROUNDABOUT, 13),
            Triple("Arrive at Home", Glyph.FLAG, 48),
            Triple("Take the ferry", null, 0),
            // Vela draws straight and merge also when it does not know the side.
            Triple("Keep left at the fork", Glyph.STRAIGHT, 0),
            Triple("Turn onto Main St", Glyph.STRAIGHT, 0),
            Triple("Take the exit", Glyph.STRAIGHT, 0),
            Triple("Take exit 4A to merge onto I-5 N", Glyph.MERGE, 0),
            Triple("Take the ramp toward Airport", Glyph.MERGE, 0),
            Triple("Take the ramp on the right toward Airport", Glyph.MERGE, 4),
            Triple("Return to the route", Glyph.STRAIGHT, 11),
            Triple("Continue on Exit Rd", Glyph.STRAIGHT, 11),
        ).forEach { (text, glyph, code) -> assertEquals("$text / $glyph", code, guiding(text, glyph).maneuverGaode) }
    }

    @Test fun `distance, street and the rest of the trip`() {
        val g = guiding("Turn right onto Main St", Glyph.RIGHT)
        assertEquals(300, g.distanceMeters)
        assertEquals("Main St", g.road)
        assertEquals(720, g.etaSeconds)
        assertEquals(3400, g.totalDistMeters)
    }

    /** The journal and the log carry this text. */
    @Test fun `the raw text names no street`() =
        assertEquals("glyph=RIGHT side=RIGHT", guiding("Turn right onto Main St", Glyph.RIGHT).maneuverRaw)

    @Test fun `a stop's title is its name`() {
        val g = guiding("Left Bank Cafe", Glyph.FLAG)
        assertEquals(48, g.maneuverGaode)
        assertEquals("Left Bank Cafe", g.road)
    }

    @Test fun `titles without a step`() {
        assertEquals(NavPost.Blank, VelaParser.parse("Rerouting…", trip, null))
        assertEquals(NavPost.Ended, VelaParser.parse("Arrived", "", Glyph.FLAG))
        assertEquals(NavPost.Unreadable, VelaParser.parse("", trip, Glyph.RIGHT))
        assertEquals(NavPost.Unreadable, VelaParser.parse(null, null, null))
    }
}
