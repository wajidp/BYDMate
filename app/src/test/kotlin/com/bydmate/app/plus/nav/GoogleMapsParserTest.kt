package com.bydmate.app.plus.nav

import com.bydmate.app.navdata.NavGuidance
import org.junit.Assert.assertEquals
import org.junit.Test

class GoogleMapsParserTest {

    private val trip = "12 min · 3.4 km · 12:45 ETA"

    private fun guiding(title: String?, text: String? = null, sub: String? = trip, picture: Int? = null): NavGuidance =
        (GoogleMapsParser.parse(title, text, sub, picture) as NavPost.Guiding).data

    @Test fun `the words give the turn`() {
        listOf(
            "Turn left onto Main St" to 1,
            "Turn right onto Main St" to 2,
            "Slight left onto Main St" to 3,
            "Slight right" to 4,
            "Keep right at the fork" to 4,
            "Keep left to stay on I-80 E" to 3,
            "Sharp left" to 7,
            "Turn sharp right" to 8,
            "Make a U-turn at Main St" to 9,
            "Continue straight onto Main St" to 11,
            "Head north on Main St" to 11,
            "At the roundabout, take the 3rd exit onto Main St" to 27,
            "Enter the roundabout" to 13,
            "Take the ramp on the right" to 4,
            "Use the left 2 lanes to turn left onto Main St" to 1,
            "Use any lane to turn right" to 2,
            "Arrive at Home" to 48,
            // What follows the turn does not soften it.
            "Turn right to merge onto I-95 N" to 2,
            "Turn left to take the ramp onto I-5 S" to 1,
            "Use the left 2 lanes to turn left to merge onto I-280 N" to 1,
            "Turn left into Exit Rd" to 1,
            "Turn left before the exit" to 1,
            "Turn left at Roundabout Rd" to 1,
            "Turn right, then make a U-turn" to 2,
            // Nor does the place it is at.
            "At the end of the ramp, turn left onto Main St" to 1,
            "At the fork, turn right" to 2,
            "At the light, turn right" to 2,
            "Take the 2nd exit at the roundabout" to 26,
        ).forEach { (words, code) -> assertEquals(words, code, guiding("300 m - $words").maneuverGaode) }
    }

    /** Better no arrow than a wrong one. */
    @Test fun `unclear words give no arrow`() {
        listOf(
            "Use the right lane to take exit 12", // the lane's side is not the turn's
            "Use the right lane for exit 12",
            "Take exit 5 for Left Fork Rd",
            "Exit the roundabout onto Main St",
            "Continue straight to take exit 12",
            "Continue to exit 12",
            "Continue on Main St, then turn left",
            "Continue on Main St and take the ramp",
            "Continue onto the ramp",
            "Turn left or right",
            "Merge onto I-80 E",
            "Take exit 4A",
            // Street names, not instructions.
            "Left Bank Rd", "Turner Right Rd", "Head St", "Straight St", "Roundabout Rd",
        ).forEach { assertEquals(it, 0, guiding("300 m - $it").maneuverGaode) }
        assertEquals("a street's own name is no turn", 2, guiding("300 m - Turn right onto Roundabout Left Rd").maneuverGaode)
    }

    @Test fun `lane advice to keep straight is straight, never a side`() =
        assertEquals(11, guiding("300 m - Use the left 2 lanes to continue straight").maneuverGaode)

    @Test fun `the instruction may be in either line`() {
        listOf(
            guiding("300 m - Turn right onto Main St"),
            guiding("300 m · Turn right onto Main St"),
            guiding("300 m", "Turn right onto Main St"),
            guiding("300 m – Main St", "Turn right"),
            guiding("Turn right onto Main St", "300 m"),
        ).forEach {
            assertEquals(2, it.maneuverGaode)
            assertEquals(300, it.distanceMeters)
            assertEquals("Main St", it.road)
        }
    }

    @Test fun `without an instruction the distance and street still show`() {
        listOf(guiding("300 m", "Main St"), guiding("300 m - Main St"), guiding("300 m", "toward Main St")).forEach {
            assertEquals(0, it.maneuverGaode)
            assertEquals(300, it.distanceMeters)
            assertEquals("Main St", it.road)
        }
    }

    /** Google Maps 25.16: distance, street, picture. */
    @Test fun `with only a street in the words the picture gives the turn`() {
        val s = guiding("300 m", "Main St", picture = 2)
        assertEquals(listOf(2, 300, "Main St"), listOf(s.maneuverGaode, s.distanceMeters, s.road))
    }

    @Test fun `words and picture together`() {
        listOf(
            Triple("Turn right", 8, 8), // the picture is the exact one
            Triple("Turn right", 1, 0),
            Triple("Turn right", 13, 0),
            Triple("Turn right", 0, 2),
            Triple("Turn right", null, 2),
            Triple("Continue onto Main St", 4, 4),
            Triple("Continue onto Main St", 11, 11),
            Triple("Continue onto Main St", 0, 0), // a merge, or a picture we do not know
            Triple("Continue onto Main St", null, 11),
            Triple("Make a U-turn", 10, 10),
            Triple("At the roundabout, take the 3rd exit", 13, 27),
            Triple("At the roundabout, take the 3rd exit", 20, 27),
            Triple("Enter the roundabout", 20, 20), // the picture says where it is left
            Triple("Turn right", 18, 0),
            Triple("At the roundabout, take the 3rd exit", 1, 0),
            Triple("Merge onto I-80 E", 0, 0),
        ).forEach { (words, picture, code) -> assertEquals("$words $picture", code, guiding("300 m", words, picture = picture).maneuverGaode) }
    }

    @Test fun `the distance may follow the instruction`() {
        listOf("Turn left in 200 m", "In 200 m, turn left", "In 200 m turn left").forEach {
            listOf(guiding(it), guiding(null, it)).forEach { s ->
                assertEquals(it, 1 to 200, s.maneuverGaode to s.distanceMeters)
            }
        }
    }

    @Test fun `the arrival time is neither an arrival nor a street`() =
        listOf("Arrive 11:55 PM", "Arrive at 11:55", "Arrive at 9 PM", "11:55 PM ETA").forEach {
            val s = guiding("300 m", it, picture = 1)
            assertEquals(it, 1 to "", s.maneuverGaode to s.road)
            assertEquals(it, 0, guiding("300 m", it).maneuverGaode)
        }

    @Test fun units() {
        listOf("1.2 km" to 1200, "500 ft" to 152, "1,000 ft" to 305, "0.5 mi" to 805, "0 m" to 0, "80\u00a0m" to 80)
            .forEach { (d, m) -> assertEquals(d, m, guiding("$d - Turn right").distanceMeters) }
    }

    @Test fun `the rest of the trip in any order`() {
        listOf(trip, "12 min - 3.4 km - 12:45 ETA", "12:45 PM ETA · 12 min · 3.4 km", "3.4 km · 12 min").forEach {
            assertEquals(it, 720 to 3400, guiding("300 m - Turn right", sub = it).run { etaSeconds to totalDistMeters })
        }
        assertEquals(3900, guiding("300 m - Turn right", sub = "1 hr 5 min · 80 km").etaSeconds)
        assertEquals(0 to 0, guiding("300 m - Turn right", sub = null).run { etaSeconds to totalDistMeters })
    }

    @Test fun `states without a turn`() {
        listOf("Rerouting…", "Recalculating", "Starting navigation…", "Searching for GPS…", "GPS signal lost")
            .forEach { assertEquals(it, NavPost.Blank, GoogleMapsParser.parse(it, null, trip)) }
        listOf("You have arrived", "Arrived", "You've arrived")
            .forEach { assertEquals(it, NavPost.Ended, GoogleMapsParser.parse(it, null, null)) }
        assertEquals(NavPost.Blank, GoogleMapsParser.parse(null, "Rerouting...", trip))
        assertEquals(NavPost.Ended, GoogleMapsParser.parse("", "You have arrived", null))
        listOf(null, "", "Google Maps", "3 updates").forEach {
            assertEquals("$it", NavPost.Unreadable, GoogleMapsParser.parse(it, "Main St", null))
        }
    }

    /** The journal and the log carry this text. */
    @Test fun `the raw text names no street`() =
        assertEquals("words=turn side=RIGHT picture=none", guiding("300 m - Turn right onto Main St").maneuverRaw)

    /** The glass would lift an unknown distance to 11 m. */
    @Test fun `a turn without a distance is not shown`() {
        assertEquals(NavPost.Blank, GoogleMapsParser.parse("Turn right onto Main St", null, trip))
        assertEquals(NavPost.Blank, GoogleMapsParser.parse("Turn right onto Main St", "12 min", trip))
    }

    @Test fun `the rest of the trip is not the distance to the turn`() {
        assertEquals(NavPost.Blank, GoogleMapsParser.parse("Turn right onto Main St", "3.4 km · 12 min", null))
        assertEquals(NavPost.Blank, GoogleMapsParser.parse("Turn right onto Main St", "3.4 km · 12:45 ETA", null))
        assertEquals(NavPost.Unreadable, GoogleMapsParser.parse("3.4 km · 12 min", "Turn right", null))
    }

    @Test fun `a street that starts like an instruction does not hide the real one`() =
        listOf("Bear Creek Rd", "Exit Rd", "Keep St").forEach { assertEquals(it, 2, guiding("300 m - $it", "Turn right").maneuverGaode) }
}
