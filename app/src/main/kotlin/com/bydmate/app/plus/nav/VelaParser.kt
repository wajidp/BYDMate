package com.bydmate.app.plus.nav

import com.bydmate.app.navdata.NavGuidance
import com.bydmate.app.navdata.NavManeuverCodes

/** What one navigator notification means for the HUD. */
sealed interface NavPost {
    /** [picture]: the navigator's own turn picture for the glass; null = our arrow for the code. */
    class Guiding(val data: NavGuidance, val picture: ByteArray? = null) : NavPost

    /** A route is on, with no turn to show. */
    data object Blank : NavPost
    data object Ended : NavPost
    data object Unreadable : NavPost
}

/** Vela's notification texts and recognised picture to one [NavPost]. Pure. */
object VelaParser {

    fun parse(title: String?, text: String?, glyph: Glyph?): NavPost = when (val t = VelaText.title(title)) {
        null -> NavPost.Unreadable
        VelaTitle.Arrived -> NavPost.Ended
        VelaTitle.Blank -> NavPost.Blank
        is VelaTitle.Step -> {
            val (seconds, metres) = VelaText.remaining(text)
            NavPost.Guiding(NavGuidance(
                maneuverGaode = code(t.instruction, glyph),
                distanceMeters = t.distanceMeters,
                road = road(t.instruction, glyph),
                etaSeconds = seconds,
                totalDistMeters = metres,
                maneuverRaw = "glyph=${glyph ?: "none"} side=${VelaText.side(t.instruction)}",
            ))
        }
    }

    /** The pictures that point to one side. */
    private val TURNS = mapOf(
        Glyph.LEFT to (TurnSide.LEFT to NavManeuverCodes.GAODE_LEFT),
        Glyph.RIGHT to (TurnSide.RIGHT to NavManeuverCodes.GAODE_RIGHT),
        Glyph.SLIGHT_LEFT to (TurnSide.LEFT to NavManeuverCodes.GAODE_SLIGHT_LEFT),
        Glyph.SLIGHT_RIGHT to (TurnSide.RIGHT to NavManeuverCodes.GAODE_SLIGHT_RIGHT),
        Glyph.SHARP_LEFT to (TurnSide.LEFT to NavManeuverCodes.GAODE_HARD_LEFT),
        Glyph.SHARP_RIGHT to (TurnSide.RIGHT to NavManeuverCodes.GAODE_HARD_RIGHT),
    )

    /** The picture decides; without one, the words. 0 when the two name opposite sides. */
    private fun code(instruction: String, glyph: Glyph?): Int {
        val side = VelaText.side(instruction)
        TURNS[glyph]?.let { (drawn, code) -> return if (side == TurnSide.NONE || side == drawn) code else 0 }
        return when (glyph) {
            Glyph.UTURN -> NavManeuverCodes.GAODE_UTURN
            Glyph.STRAIGHT -> straight(instruction)
            Glyph.MERGE -> when (side) {
                TurnSide.LEFT -> NavManeuverCodes.GAODE_SLIGHT_LEFT
                TurnSide.RIGHT -> NavManeuverCodes.GAODE_SLIGHT_RIGHT
                TurnSide.NONE -> straight(instruction)
            }
            Glyph.ROUNDABOUT -> VelaText.roundaboutCode(instruction)
            Glyph.FLAG -> NavManeuverCodes.GAODE_ARRIVE
            else -> VelaText.turnCode(instruction)
        }
    }

    /** Vela also draws straight and merge when it does not know the side: then the words name a
     *  turn, and a straight arrow would send the driver past it. */
    private fun straight(instruction: String): Int =
        if (VelaText.leavesRoad(instruction)) 0 else NavManeuverCodes.GAODE_STRAIGHT

    /** At a stop the title is the stop's name alone. */
    private fun road(instruction: String, glyph: Glyph?): String {
        val stopName = glyph == Glyph.FLAG && !instruction.startsWith("arrive", ignoreCase = true)
        return if (stopName) instruction else VelaText.street(instruction)
    }
}
