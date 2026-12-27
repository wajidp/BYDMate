package com.bydmate.app.plus.nav

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.bydmate.app.hud.HudProtobufBuilder
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HudEtaTestTest {

    @Test fun `each screen has its own number, and only one place for the time`() {
        val screens = HudEtaTest.screens()
        assertEquals(listOf("TEST 1", "TEST 2", "TEST 3", "TEST 4", "TEST 5", "TEST 6"), screens.map { it.road })
        assertEquals(6, screens.map { it.distanceMeters }.toSet().size)
        assertTrue(screens.all { (it.sign == null) != (it.eta == null) })
        assertTrue(screens.all { (it.sign?.size ?: 0) < HudProtobufBuilder.MAX_PAYLOAD_BYTES / 2 })
    }

    @Test fun `the time is large and not cut off`() {
        listOf(HudEtaTest.text(96, "18:42"), HudEtaTest.text(96, "18", "42"), HudEtaTest.text(192, "18:42")).forEachIndexed { n, png ->
            File("build/hud-eta").apply { mkdirs() }.resolve("$n.png").writeBytes(png) // to look at
            val b: Bitmap = BitmapFactory.decodeByteArray(png, 0, png.size)
            val px = b.argb()
            val inked = px.indices.filter { px[it] ushr 24 > 128 }
            val xs = inked.map { it % b.width }; val ys = inked.map { it / b.width }
            assertTrue("$n left and right", xs.min() > 0 && xs.max() < b.width - 1)
            assertTrue("$n top and bottom", ys.min() > 0 && ys.max() < b.height - 1)
            assertTrue("$n fills the width or height", xs.max() - xs.min() > b.width * 0.7 || ys.max() - ys.min() > b.height * 0.7)
        }
    }
}
