package com.bydmate.app.plus.nav

/** The hub's codes for a roundabout with its way out: the nearest of the pictures in assets/navi,
 *  which have no slight or sharp ones. 13 leaves to the upper right, 14 to the upper left. */
internal object Roundabouts {
    val CODES = 13..22
    /** The first to the tenth exit: a ring with the number in it. */
    val NUMBERED = 25..34

    /** Where it is left, as in the names of Maps' pictures; "" does not say. */
    private val COUNTER_CLOCKWISE = mapOf(
        "" to 13, "_straight" to 20, "_u_turn" to 22, "_left" to 15, "_right" to 18,
        "_slight_left" to 15, "_slight_right" to 13, "_sharp_left" to 15, "_sharp_right" to 18,
    )
    private val CLOCKWISE = mapOf(
        "" to 14, "_straight" to 19, "_u_turn" to 21, "_left" to 16, "_right" to 17,
        "_slight_left" to 14, "_slight_right" to 17, "_sharp_left" to 16, "_sharp_right" to 17,
    )
    val ENDS = COUNTER_CLOCKWISE.keys

    /** [end] is the side as the driver sees it. */
    fun code(end: String, clockwise: Boolean): Int = (if (clockwise) CLOCKWISE else COUNTER_CLOCKWISE).getValue(end)

    fun mirrored(end: String): String =
        if ("left" in end) end.replace("left", "right") else end.replace("right", "left")

    fun saysExit(code: Int) = code in 15..22

    /** One number for both ways round to the same exit, 15 and 16 up to 21 and 22; others as they are. */
    fun exit(code: Int): Int = if (saysExit(code)) (code + 1) / 2 * 2 else code
}
