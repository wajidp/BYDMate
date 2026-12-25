package com.bydmate.app.plus.nav

import android.content.res.Resources
import android.graphics.Bitmap
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GoogleManeuversTest {

    /** A post with an arm to one side, in a 10 x 10 drawing scaled to [size] with [pad] around it. */
    private fun arm(left: Boolean, size: Int = 100, pad: Int = 0, ink: Int = -1, paper: Int = 0): Bitmap {
        val full = size + 2 * pad
        return Bitmap.createBitmap(IntArray(full * full) { i ->
            val x = (i % full - pad) * 10.0 / size; val y = (i / full - pad) * 10.0 / size
            val mine = if (left) x else 10 - x
            val inside = x in 0.0..9.99 && y in 0.0..9.99
            if (inside && (mine >= 7 || y < 3)) ink else paper
        }, full, full, Bitmap.Config.ARGB_8888)
    }

    private fun shape(b: Bitmap): GlyphMask? {
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        return GoogleManeuvers.shape(px, b.width, b.height)
    }

    /** One picture per code: 1 and 7 to the left, 2 to the right. */
    private fun shapes(vararg codes: Int) = codes.map { GoogleManeuvers.Reference("$it", shape(arm(it != 2))!!, it) }

    @Test fun `any size, margin and colour is the same turn`() {
        val maneuvers = GoogleManeuvers { GoogleManeuvers.Loaded(1) { shapes(1, 2) } }
        listOf(
            arm(true), arm(true, size = 64), arm(true, size = 113, pad = 20), arm(true, ink = 0xFF202124.toInt()),
            arm(true, pad = 10, paper = 0xFF1A73E8.toInt()), arm(true, pad = 10, ink = 0xFF000000.toInt(), paper = -1),
        ).forEachIndexed { i, picture -> assertEquals("$i", 1, maneuvers.code("maps", picture)) }
        assertEquals(2, maneuvers.code("maps", arm(false)))
    }

    @Test fun `another picture, an empty one and two alike give nothing`() {
        val maneuvers = GoogleManeuvers { GoogleManeuvers.Loaded(1) { shapes(1) } }
        assertNull(maneuvers.code("maps", arm(false)))
        assertNull(maneuvers.code("maps", Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)))
        val alike = GoogleManeuvers { GoogleManeuvers.Loaded(1) { shapes(1, 7) } }
        assertNull(alike.code("maps", arm(true)))
        assertNull(GoogleManeuvers { null }.code("maps", arm(true)))
    }

    @Test fun `the app's pictures are read once, and again after its update`() {
        var version = 1L
        var reads = 0
        val maneuvers = GoogleManeuvers {
            GoogleManeuvers.Loaded(version) { reads++; shapes(if (version == 1L) 2 else 1) }
        }
        repeat(3) { assertNull(maneuvers.code("maps", arm(true))) }
        assertEquals(1, reads)
        version = 2
        repeat(3) { assertEquals(1, maneuvers.code("maps", arm(true))) }
        assertEquals(2, reads)
    }

    /** The resources of an app that has only these files. */
    @Test fun `an SVG turn is read as it is and mirrored, a file of another kind or size is skipped`() {
        val arrow = """<svg viewBox="0 0 24 24"><rect x="0" y="0" fill="black" opacity="0.5" width="4" height="24"/><path d="M4,0H24v8H4z"/></svg>"""
        val res = mockk<Resources> {
            every { getIdentifier(any(), any(), any()) } returns 0
            every { getIdentifier("ic_turn_right", "raw", "maps") } returns 7
            every { getIdentifier("ic_straight", "raw", "maps") } returns 8
            every { getIdentifier("ic_place", "raw", "maps") } returns 9
            every { openRawResource(9) } answers { (arrow + " ".repeat(20_000)).byteInputStream() }
            every { openRawResource(7) } answers { arrow.byteInputStream() }
            every { openRawResource(8) } answers { "not a picture".byteInputStream() }
        }
        val found = GoogleManeuvers.references(res, "maps")
        assertEquals(listOf(2, 1), found.map { it.code })
        val (right, left) = found.map { it.shape.cells.toList().chunked(GoogleManeuvers.GRID) }
        assertEquals(right, left.map { it.reversed() })
        assertEquals("half transparent", 127, right[20][1])
        assertEquals("solid", 255, right[2][20])
        assertEquals("empty", 0, right[20][20])
    }
}
