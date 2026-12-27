package com.bydmate.app.plus.nav

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.bydmate.app.hud.HudSpeedSign
import com.bydmate.app.navdata.NavManeuverCodes

/** BYDMate+: one screen of a parked HUD test: a [turn] with its [picture] (null = our own icon).
 *  [sign] goes to the speed sign's spot (f7), [eta] to
 *  the arrival time's own field (f26), [limit] is the number a real route sends with its sign (f11).
 *  [road] and [distanceMeters] tell the screens apart. */
@Suppress("LongParameterList") // the frame's own fields
class HudTestScreen(
    val distanceMeters: Int, val road: String, val sign: ByteArray? = null, val limit: Int = 0, val eta: String? = null,
    val turn: Int = NavManeuverCodes.GAODE_RIGHT, val picture: ByteArray? = null,
) {
    /** The longest it stays; null = as long as the check's steps. */
    var shownMs: Long? = null
    /** Looked at between two frames: true ends the screen, or passes over it. */
    @Volatile var done: () -> Boolean = { false }
}

/** What the glass can show of an arrival time apart from the street line. */
internal object HudEtaTest {
    private const val SIDE = 96
    private const val LIMIT = 80

    /** Another time on each: one that stays on the glass shows whose it is. */
    fun screens(): List<HudTestScreen> = listOf(
        // As a route sends it: whether this glass draws the spot at all.
        HudTestScreen(111, "TEST 1", sign = HudSpeedSign.render(LIMIT), limit = LIMIT),
        HudTestScreen(222, "TEST 2", sign = text(SIDE, "18:42")),
        HudTestScreen(333, "TEST 3", sign = text(SIDE, "18", "43")),
        HudTestScreen(444, "TEST 4", sign = text(SIDE * 2, "18:44")),
        // The spot may need the number beside the picture.
        HudTestScreen(555, "TEST 5", sign = text(SIDE, "18:45"), limit = LIMIT),
        HudTestScreen(666, "TEST 6", eta = "18:46"),
    )

    fun text(time: String): ByteArray = text(SIDE * 2, time)

    /** White [lines] on nothing, as large as [width] x [SIDE] lets them be. */
    internal fun text(width: Int, vararg lines: String): ByteArray {
        val bitmap = Bitmap.createBitmap(width, SIDE, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            textSize = SIDE.toFloat()
        }
        val row = SIDE.toFloat() / lines.size
        val widest = lines.maxOf(paint::measureText)
        // Digits are about 0.72 of the text size high.
        paint.textSize = minOf(SIDE * (width - 4) / widest, row / 0.8f)
        lines.forEachIndexed { i, line ->
            Canvas(bitmap).drawText(line, width / 2f, row * (i + 0.5f) + paint.textSize * 0.36f, paint)
        }
        return bitmap.png()
    }
}
