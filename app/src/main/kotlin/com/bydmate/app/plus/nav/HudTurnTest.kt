package com.bydmate.app.plus.nav

import android.content.Context
import android.graphics.Bitmap
import com.bydmate.app.navdata.NavManeuverCodes

/** Every turn on the glass of a parked car, its name in the street line. A picture of the Maps app
 *  installed here takes the same way as on a route: read, then drawn for the glass. */
internal object HudTurnTest {
    private const val SHOWN_MS = 6_000L
    private const val FIRST_METERS = 100
    private const val OWN_ICON = "(OWN ICON)"

    /** [picture] is Maps' own for the turn, [code] what it has to be read as. No picture: a turn said
     *  by the words alone, and our icon. */
    class Turn(val name: String, val code: Int, val picture: String? = null)

    val TURNS = listOf(
        Turn("LEFT", NavManeuverCodes.GAODE_LEFT, "ic_turn_right mirrored"),
        Turn("RIGHT", NavManeuverCodes.GAODE_RIGHT, "ic_turn_right"),
        Turn("SLIGHT LEFT", NavManeuverCodes.GAODE_SLIGHT_LEFT, "ic_turn_slight_right mirrored"),
        Turn("SLIGHT RIGHT", NavManeuverCodes.GAODE_SLIGHT_RIGHT, "ic_turn_slight_right"),
        Turn("SHARP LEFT", NavManeuverCodes.GAODE_HARD_LEFT, "ic_turn_sharp_right mirrored"),
        Turn("SHARP RIGHT", NavManeuverCodes.GAODE_HARD_RIGHT, "ic_turn_sharp_right"),
        Turn("U-TURN LEFT", NavManeuverCodes.GAODE_UTURN, "ic_u_turn"),
        Turn("U-TURN RIGHT", NavManeuverCodes.GAODE_UTURN_RIGHT, "ic_u_turn mirrored"),
        Turn("STRAIGHT", NavManeuverCodes.GAODE_STRAIGHT, "ic_straight"),
        Turn("EXIT LEFT", NavManeuverCodes.GAODE_SLIGHT_LEFT, "ic_merge_right mirrored"),
        Turn("EXIT RIGHT", NavManeuverCodes.GAODE_SLIGHT_RIGHT, "ic_merge_right"),
        Turn("ROUND SHARP RIGHT", 18, "ic_roundabout_sharp_right"),
        Turn("ROUND RIGHT", 18, "ic_roundabout_right"),
        Turn("ROUND SLIGHT RIGHT", 13, "ic_roundabout_slight_right"),
        Turn("ROUND STRAIGHT", 20, "ic_roundabout_straight"),
        Turn("ROUND SLIGHT LEFT", 15, "ic_roundabout_slight_left"),
        Turn("ROUND LEFT", 15, "ic_roundabout_left"),
        Turn("ROUND SHARP LEFT", 15, "ic_roundabout_sharp_left"),
        Turn("ROUND U-TURN", 22, "ic_roundabout_u_turn"),
        Turn("ROUND EXIT 1", 25),
        Turn("ROUND EXIT 2", 26),
        Turn("ROUND EXIT 3", 27),
        Turn("ROUND EXIT 4", 28),
        Turn("ARRIVE", NavManeuverCodes.GAODE_ARRIVE, "ic_place"),
    )

    /** Slow: draws and reads the pictures. Without Maps, or without one of its pictures, our icons,
     *  and the street line says so. */
    fun screens(context: Context): List<HudTestScreen> {
        // ReVanced, the last one, when both are here: it is the one put here to drive with.
        val pkg = NavigatorFeed.GOOGLE_PACKAGES.lastOrNull { GoogleManeuvers.installed(context, it) != null }
        val res = pkg?.let { runCatching { context.packageManager.getResourcesForApplication(it) }.getOrNull() }
        val maneuvers = GoogleManeuvers { GoogleManeuvers.installed(context, it) }
        return screens(
            picture = { name -> if (res == null) null else GoogleManeuvers.picture(res, pkg, name) },
            read = { bitmap -> pkg?.let { maneuvers.read(it, bitmap) }?.code },
        )
    }

    /** A picture that is not recognised gets no arrow, as on a route. */
    fun screens(picture: (String) -> Bitmap?, read: (Bitmap) -> Int?): List<HudTestScreen> = TURNS.mapIndexed { i, turn ->
        val drawn = turn.picture?.let { name -> runCatching { picture(name) }.getOrNull() }
        val code = if (drawn == null) turn.code else runCatching { read(drawn) }.getOrNull()
        val own = if (turn.picture != null && drawn == null) " $OWN_ICON" else ""
        HudTestScreen(
            distanceMeters = FIRST_METERS + i + 1,
            road = "${i + 1} ${turn.name}$own",
            turn = code ?: 0,
            picture = if (code == null) null else drawn?.let { runCatching { GlassPicture.of(it) }.getOrNull() },
            shownMs = SHOWN_MS,
        )
    }
}
