package com.bydmate.app.plus.nav

import java.io.File
import java.nio.ByteBuffer
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

class GlyphMatcherTest {

    private val teal = 0xFF14857A.toInt()
    private val white = 0xFFFFFFFF.toInt()

    private fun recognise(pixels: IntArray, w: Int, h: Int): Glyph? =
        GlyphMatcher.mask(pixels, w, h)?.let { GlyphMatcher.match(it, VelaGlyphs.REFS) }

    /** A tile whose cells are blended towards white by a reference's own coverage. */
    private fun tile(ref: GlyphMask, size: Int, tile: Int): IntArray = IntArray(size * size) { i ->
        val cover = ref.cells[i / size * GlyphMatcher.GRID / size * GlyphMatcher.GRID + i % size * GlyphMatcher.GRID / size]
        fun channel(shift: Int): Int {
            val t = tile shr shift and 0xFF
            return (t + (255 - t) * cover / 15) shl shift
        }
        0xFF000000.toInt() or channel(16) or channel(8) or channel(0)
    }

    @Test fun `all eleven glyphs have a reference`() =
        assertEquals(Glyph.entries.toSet(), VelaGlyphs.REFS.keys)

    @Test fun `every reference is recognised at any size and tile colour`() {
        for ((glyph, ref) in VelaGlyphs.REFS) for (size in listOf(64, 96, 101, 150, 192))
            for (colour in listOf(teal, 0xFF3F51B5.toInt(), 0xFF000000.toInt()))
                assertEquals("$glyph $size", glyph, recognise(tile(ref, size, colour), size, size))
    }

    @Test fun `a plain tile has no glyph`() =
        assertNull(GlyphMatcher.mask(IntArray(96 * 96) { teal }, 96, 96))

    @Test fun `an all white or transparent picture has no glyph`() {
        assertNull(GlyphMatcher.mask(IntArray(96 * 96) { white }, 96, 96))
        assertNull(GlyphMatcher.mask(IntArray(96 * 96), 96, 96))
    }

    @Test fun `a picture smaller than the grid has no glyph`() =
        assertNull(GlyphMatcher.mask(IntArray(100) { teal }, 10, 10))

    @Test fun `an unknown shape gives no match`() {
        val dot = IntArray(96 * 96) { i -> if (i % 96 in 34..61 && i / 96 in 34..61) white else teal }
        assertNotNull(GlyphMatcher.mask(dot, 96, 96))
        assertNull(recognise(dot, 96, 96))
    }

    /** The real pictures as raw ARGB squares made outside the repo: -PglyphDir=<dir>, else skipped. */
    @Test fun `rendered icons all match`() {
        val dir = System.getProperty("glyphDir")
        assumeTrue(dir != null)
        val files = File(dir!!).listFiles { f -> f.extension == "argb" }!!
        assertEquals(66, files.size)
        files.forEach { f ->
            val pixels = IntArray((f.length() / 4).toInt()).also { ByteBuffer.wrap(f.readBytes()).asIntBuffer().get(it) }
            val size = sqrt(pixels.size.toDouble()).toInt()
            assertEquals(f.name, f.name.substringBeforeLast('_').substringBeforeLast('_'),
                recognise(pixels, size, size)?.name)
        }
    }
}
