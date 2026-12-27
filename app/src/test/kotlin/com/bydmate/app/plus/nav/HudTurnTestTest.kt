package com.bydmate.app.plus.nav

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pictures of a real Maps app are tried in [GoogleMapsApkTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HudTurnTestTest {
    private val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        .also { Canvas(it).drawRect(80f, 20f, 110f, 170f, Paint()) }

    @Test fun `each turn has its own number in the street line and the distance`() {
        val screens = HudTurnTest.screens(picture = { null }, read = { null })
        assertEquals("Maps' picture is missing, and the glass says so", "1 LEFT (OWN ICON)", screens.first().road)
        assertEquals("never had one", "20 ROUND EXIT 1", screens[19].road)
        assertEquals((101..100 + screens.size).toList(), screens.map { it.distanceMeters })
        assertTrue(screens.all { it.shownMs == 6_000L })
    }

    @Test fun `without Maps every turn has an icon of ours`() {
        val app = RuntimeEnvironment.getApplication()
        val screens = HudTurnTest.screens(app)
        assertEquals(HudTurnTest.TURNS.map { it.code }, screens.map { it.turn })
        assertTrue(screens.all { it.picture == null })
        val icons = app.assets.list("navi").orEmpty().map { it.lowercase() }
        for (turn in HudTurnTest.TURNS) assertTrue(turn.name, "0x%x.png".format(turn.code) in icons || "0x%02x.png".format(turn.code) in icons)
    }

    @Test fun `what is shown is what the picture was read as, and nothing when it was not`() {
        val wrong = HudTurnTest.screens(picture = { bitmap }, read = { 2 })
        assertEquals(2, wrong.first().turn)
        assertEquals("1 LEFT", wrong.first().road)
        assertNotNull(wrong.first().picture)
        val unread = HudTurnTest.screens(picture = { bitmap }, read = { null })
        assertEquals(0, unread.first().turn)
        assertNull(unread.first().picture)
        val broken = HudTurnTest.screens(picture = { error("no memory") }, read = { 1 })
        assertEquals("1 LEFT (OWN ICON)", broken.first().road)
        assertEquals(0, HudTurnTest.screens(picture = { bitmap }, read = { error("Maps was replaced") }).first().turn)
        assertEquals("a turn said by words alone", 25, unread.first { it.road.endsWith("EXIT 1") }.turn)
    }
}
