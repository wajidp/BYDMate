package com.bydmate.app.plus.nav

import android.content.res.AssetManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.PorterDuff
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every turn picture of a real Google Maps app against the matcher. Skipped unless MAPS_APK names
 *  the file (MAPS_PKG its package): the app is Google's and is not kept here. MAPS_PNG may name a
 *  folder of its raw/ic_*.svg files drawn by another program, as <size>/<name>.svg.png. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GoogleMapsApkTest {
    private val pkg = System.getenv("MAPS_PKG") ?: "app.revanced.android.apps.maps"
    private val res: Resources by lazy {
        val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
        AssetManager::class.java.getMethod("addAssetPath", String::class.java).invoke(assets, System.getenv("MAPS_APK"))
        val app = RuntimeEnvironment.getApplication().resources
        @Suppress("DEPRECATION") Resources(assets, app.displayMetrics, app.configuration)
    }
    private val refs by lazy { GoogleManeuvers.references(res, pkg) }
    private val report = StringBuilder()

    private fun check(name: String, bitmap: Bitmap) {
        val px = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val mask = GoogleManeuvers.shape(px, bitmap.width, bitmap.height)!!
        // To look at: what the glass gets.
        if (name.startsWith("ic_")) File("build/maps-glass").apply { mkdirs() }.resolve("$name.png").writeBytes(GlassPicture.of(bitmap)!!)
        val want = refs.first { it.name == name }.code
        val got = GoogleManeuvers.match(mask, refs)?.code
        val own = refs.filter { it.code == want }.maxOf { GlyphMatcher.score(mask, it.shape) }
        val other = refs.filter { it.code != want }.maxBy { GlyphMatcher.score(mask, it.shape) }
        report.append("%-50s want=%-3s got=%-5s own=%.2f other=%.2f %s\n"
            .format("$name ${bitmap.width}", want, got, own, GlyphMatcher.score(mask, other.shape), other.name))
        if (got != want) wrong += "$name ${bitmap.width}: $want was $got"
    }

    private val wrong = mutableListOf<String>()

    private fun finish(file: String) {
        File("build/$file").writeText(report.toString())
        assertEquals(emptyList<String>(), wrong)
    }

    private fun draw(size: Int, pad: Int, draw: (Canvas) -> Unit): Bitmap {
        val inner = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        draw(Canvas(inner))
        inner.setHasAlpha(true)
        return Bitmap.createBitmap(size + 2 * pad, size + pad, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(inner, pad.toFloat(), 0f, null)
        }
    }

    @Suppress("DiscouragedApi")
    @Test fun `every picture of the real app is read as its own turn`() {
        assumeTrue(File(System.getenv("MAPS_APK").orEmpty()).isFile)
        assertTrue("${refs.size}", refs.count { "ic_" in it.name } >= 40)
        for (ref in refs) for ((size, pad) in listOf(64 to 0, 113 to 5, 256 to 0)) {
            val name = ref.name.removeSuffix(" mirrored")
            check(ref.name, draw(size, pad) { canvas ->
                if (name != ref.name) canvas.scale(-1f, 1f, size / 2f, 0f)
                if (name.startsWith("ic_")) {
                    MapsSvg.draw(res.openRawResource(res.getIdentifier(name, "raw", pkg)).bufferedReader().readText(), canvas)
                } else res.getDrawable(res.getIdentifier(name, "drawable", pkg), null).mutate().apply {
                    setBounds(0, 0, size, size)
                    setColorFilter(-1, PorterDuff.Mode.SRC_IN)
                }.draw(canvas)
            })
        }
        finish("maps-apk.txt")
    }

    @Test fun `the parked turn test shows every turn as it is named`() {
        assumeTrue(File(System.getenv("MAPS_APK").orEmpty()).isFile)
        val screens = HudTurnTest.screens(
            picture = { GoogleManeuvers.picture(res, pkg, it) },
            read = { bitmap -> GoogleManeuvers.match(GoogleManeuvers.shape(bitmap.argb(), bitmap.width, bitmap.height)!!, refs)?.code },
        )
        val dir = File("build/hud-turns").apply { mkdirs() }
        HudTurnTest.TURNS.zip(screens).forEach { (turn, screen) ->
            assertEquals(turn.name, turn.code, screen.turn)
            assertEquals(turn.name, turn.picture != null, screen.picture != null)
            val png = screen.picture ?: File("src/main/assets/navi").listFiles()!!
                .first { it.name.removePrefix("0x").removeSuffix(".png").toIntOrNull(16) == screen.turn }.readBytes()
            dir.resolve("%02d.png".format(screen.distanceMeters - 100)).writeBytes(png) // to look at
        }
    }

    @Test fun `the same pictures drawn by another program`() {
        val dir = File(System.getenv("MAPS_PNG").orEmpty())
        assumeTrue(System.getenv("MAPS_PNG") != null && dir.isDirectory)
        dir.walk().filter { it.extension == "png" }.forEach { file ->
            val bitmap = BitmapFactory.decodeFile(file.path)
            val name = file.name.removeSuffix(".svg.png")
            check(name, bitmap)
            val flip = Matrix().apply { setScale(-1f, 1f) }
            check("$name mirrored", Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, flip, false))
        }
        finish("maps-png.txt")
    }
}
