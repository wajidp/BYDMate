package com.bydmate.app.plus.nav

import com.bydmate.app.navdata.NavGuidance
import com.bydmate.app.navdata.NavManeuverCodes

/** What one navigator notification means for the HUD. */
sealed interface NavPost {
    data class Guiding(val data: NavGuidance) : NavPost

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

    /** The picture decides; without one, the words. 0 when the two name opposite sides. */
    private fun code(instruction: String, glyph: Glyph?): Int {
        val side = VelaText.side(instruction)
        fun turn(drawn: TurnSide, code: Int) = if (side == TurnSide.NONE || side == drawn) code else 0
        return when (glyph) {
            null -> VelaText.turnCode(instruction)
            Glyph.LEFT -> turn(TurnSide.LEFT, NavManeuverCodes.GAODE_LEFT)
            Glyph.RIGHT -> turn(TurnSide.RIGHT, NavManeuverCodes.GAODE_RIGHT)
            Glyph.SLIGHT_LEFT -> turn(TurnSide.LEFT, NavManeuverCodes.GAODE_SLIGHT_LEFT)
            Glyph.SLIGHT_RIGHT -> turn(TurnSide.RIGHT, NavManeuverCodes.GAODE_SLIGHT_RIGHT)
            Glyph.SHARP_LEFT -> turn(TurnSide.LEFT, NavManeuverCodes.GAODE_HARD_LEFT)
            Glyph.SHARP_RIGHT -> turn(TurnSide.RIGHT, NavManeuverCodes.GAODE_HARD_RIGHT)
            Glyph.UTURN -> NavManeuverCodes.GAODE_UTURN
            Glyph.STRAIGHT -> NavManeuverCodes.GAODE_STRAIGHT
            Glyph.MERGE -> when (side) {
                TurnSide.LEFT -> NavManeuverCodes.GAODE_SLIGHT_LEFT
                TurnSide.RIGHT -> NavManeuverCodes.GAODE_SLIGHT_RIGHT
                TurnSide.NONE -> NavManeuverCodes.GAODE_STRAIGHT
            }
            Glyph.ROUNDABOUT -> VelaText.roundaboutCode(instruction)
            Glyph.FLAG -> NavManeuverCodes.GAODE_ARRIVE
        }
    }

    /** At a stop the title is the stop's name alone. */
    private fun road(instruction: String, glyph: Glyph?): String {
        val stopName = glyph == Glyph.FLAG && !instruction.startsWith("arrive", ignoreCase = true)
        return if (stopName) instruction else VelaText.street(instruction)
    }
}
