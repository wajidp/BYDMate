package com.bydmate.app.plus.nav

/** A turn picture as Vela draws it: [ref]'s cells blended from the [tile] colour towards white. */
internal fun tilePixels(ref: GlyphMask, size: Int, tile: Int): IntArray = IntArray(size * size) { i ->
    val cover = ref.cells[i / size * GlyphMatcher.GRID / size * GlyphMatcher.GRID + i % size * GlyphMatcher.GRID / size]
    fun channel(shift: Int): Int {
        val t = tile shr shift and 0xFF
        return (t + (255 - t) * cover / 15) shl shift
    }
    0xFF000000.toInt() or channel(16) or channel(8) or channel(0)
}
