package com.bydmate.app.plus.nav

import kotlin.math.max
import kotlin.math.min

/** The turn pictures a navigator draws. */
enum class Glyph {
    LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, SHARP_LEFT, SHARP_RIGHT, UTURN, STRAIGHT, MERGE, ROUNDABOUT, FLAG,
}

/** How much of each of [GlyphMatcher.GRID] x GRID cells the picture covers, 0..15, row by row. */
class GlyphMask(val cells: IntArray)

/** Recognises a white turn picture on a one-colour tile of any size and colour. Pure. */
object GlyphMatcher {
    const val GRID = 16
    private const val FULL = 15
    /** The tile's outer edge: rounded corners, never the picture. */
    private const val MARGIN = 0.08
    /** A tile this light has no white picture to tell from it. */
    private const val LIGHT_TILE = 200
    /** Total coverage below this is noise; the thinnest of Vela's pictures has about 200. */
    private const val MIN_INK = 60
    private const val MIN_SCORE = 0.85
    private const val MIN_LEAD = 0.15

    /** Null when the tile carries no clear picture. */
    fun mask(pixels: IntArray, width: Int, height: Int): GlyphMask? {
        if (width < GRID || height < GRID || pixels.size < width * height) return null
        val light = IntArray(width * height) { lightness(pixels[it]) }
        val tile = mostCommon(light)
        if (tile >= LIGHT_TILE) return null
        val cover = DoubleArray(GRID * GRID)
        for (y in 0 until height) for (x in 0 until width) {
            val ink = (light[y * width + x] - tile).toDouble() / (255 - tile)
            if (ink > 0 && inside(x, width) && inside(y, height)) spread(cover, ink, x, width, y, height)
        }
        val cells = IntArray(cover.size) { min(FULL, (cover[it] * FULL + 0.5).toInt()) }
        return GlyphMask(cells).takeIf { cells.sum() >= MIN_INK }
    }

    /** The best reference, only when it is close and clearly ahead of the next one. */
    fun match(mask: GlyphMask, refs: Map<Glyph, GlyphMask>): Glyph? {
        val ranked = refs.map { (glyph, ref) -> glyph to score(mask, ref) }.sortedByDescending { it.second }
        val (best, bestScore) = ranked.firstOrNull() ?: return null
        val next = ranked.getOrNull(1)?.second ?: 0.0
        return best.takeIf { bestScore >= MIN_SCORE && bestScore - next >= MIN_LEAD }
    }

    /** Adds one pixel's [ink] to the cells it lies in, by the share of the cell it fills. */
    @Suppress("LongParameterList") // one pixel's place on both axes
    private fun spread(cover: DoubleArray, ink: Double, x: Int, width: Int, y: Int, height: Int) {
        for (row in y * GRID / height..min(GRID - 1, (y + 1) * GRID / height)) {
            val tall = overlap(y, height, row)
            if (tall <= 0) continue
            for (col in x * GRID / width..min(GRID - 1, (x + 1) * GRID / width)) {
                val wide = overlap(x, width, col)
                if (wide > 0) cover[row * GRID + col] += ink * tall * wide
            }
        }
    }

    /** The share of [cell] that pixel [at] of [size] fills along one axis. */
    private fun overlap(at: Int, size: Int, cell: Int): Double =
        min((at + 1).toDouble() * GRID / size, cell + 1.0) - max(at.toDouble() * GRID / size, cell.toDouble())

    internal fun score(a: GlyphMask, b: GlyphMask): Double {
        val shared = a.cells.indices.sumOf { min(a.cells[it], b.cells[it]) }
        val all = a.cells.indices.sumOf { max(a.cells[it], b.cells[it]) }
        return if (all == 0) 0.0 else shared.toDouble() / all
    }

    private fun mostCommon(values: IntArray): Int {
        val counts = IntArray(256)
        values.forEach { counts[it]++ }
        return counts.indices.maxBy { counts[it] }
    }

    private fun inside(at: Int, size: Int): Boolean = at >= size * MARGIN && at < size * (1 - MARGIN)

    /** 255 for opaque white, 0 for transparent; any colour is as dark as its weakest channel. */
    private fun lightness(argb: Int): Int =
        minOf(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF) * (argb ushr 24) / 255
}
