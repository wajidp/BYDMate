package com.bydmate.app.plus.nav

import android.graphics.Bitmap
import com.bydmate.app.R
import com.bydmate.app.navdata.NavGuidance
import java.io.File
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavTurnLogTest {

    @get:Rule val tmp = TemporaryFolder()
    private lateinit var log: NavTurnLog

    @Before fun setUp() { log = NavTurnLog(File(tmp.root, "log"), maxBytes = 2_000, ours = { byteArrayOf(it.toByte()) }) }

    private fun picture(argb: Int) = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(argb) }

    private fun add(title: String = "300 m", text: String = "Main St", argb: Int = -1, code: Int = 20, png: ByteArray? = null) =
        log.add(GooglePost(0, title, text, picture(argb), GoogleManeuvers.Seen(code, "ic_x", 0.95, 0.5),
            NavPost.Guiding(NavGuidance(maneuverGaode = code), png)))

    private fun page() = log.export()!!.readText()

    @Test fun `the distance counting down adds nothing, a new street, picture or turn does`() {
        listOf("300 m", "250 m", "10 m").forEach { add(title = it) }
        assertEquals(1, log.count())
        add(text = "Next St")
        add(text = "Next St", argb = 0xFF00FF00.toInt())
        add(text = "Next St", argb = 0xFF00FF00.toInt(), code = 18)
        assertEquals(4, log.count())
    }

    @Test fun `a row shows both pictures, Maps' own for the glass before ours`() {
        add(png = byteArrayOf(1, 2, 3))
        assertTrue("AQID" in page())
        add(code = 18)
        assertTrue("base64,Eg==" in page())
        assertTrue("ic_x 0.95, next 0.50" in page())
    }

    @Test fun `posts without a turn say so`() {
        log.add(GooglePost(0, "Rerouting…", null, null, null, NavPost.Blank))
        log.add(GooglePost(0, "Something", null, null, null, NavPost.Unreadable))
        assertTrue("no turn to show" in page() && "not understood" in page())
    }

    @Test fun `the answers of a parked test are a row`() {
        log.note("Parked test: turns", HudTestResult(2, "CWN-"))
        assertEquals(1, log.count())
        assertTrue("HUD method 2, 3/4; correct: 1; wrong: 2; nothing: 3" in page())
    }

    @Test fun `words cannot break the page`() {
        add(text = "<script>x</script>\n& Sons")
        assertFalse("<script>" in page())
        assertTrue("&lt;script&gt;x&lt;/script&gt; &amp; Sons" in page())
        assertEquals(1, log.count())
    }

    @Test fun `old rows give way and the newest stay`() {
        repeat(60) { add(text = "Street $it") }
        assertTrue(log.count() in 5..40)
        assertTrue("Street 59<" in page())
        assertFalse("Street 0<" in page())
    }

    @Test fun `cleared there is nothing to download, and the same turn is written again`() {
        assertNull(log.export())
        add()
        log.clear()
        assertEquals(0, log.count())
        assertNull(log.export())
        add()
        assertEquals(1, log.count())
    }

    @Test fun `the page is served until closed`() {
        add()
        val shown = mutableListOf<Pair<String?, Int>>()
        val session = NavTurnLogSession(log, { "127.0.0.1" }) { url, text -> shown += url to text }
        session.start()
        val url = shown.single().first!!
        assertTrue("Main St" in URL(url).readText())
        session.close()
        assertTrue(runCatching { URL(url).readText() }.isFailure)
    }

    @Test fun `closed at the very end of a download it does not throw`() {
        add()
        repeat(200) {
            var url = ""
            val session = NavTurnLogSession(log, { "127.0.0.1" }) { u, _ -> url = u ?: url }
            session.start()
            URL(url).readText()
            session.close()
        }
    }

    @Test fun `without Wi-Fi or rows it says so, and closed early nothing is served`() {
        val shown = mutableListOf<Pair<String?, Int>>()
        NavTurnLogSession(log, { null }) { u, t -> shown += u to t }.start()
        NavTurnLogSession(log, { "127.0.0.1" }) { u, t -> shown += u to t }.start()
        assertEquals(listOf(null to R.string.settings_log_qr_no_wifi, null to R.string.settings_log_qr_file_missing), shown)
        add()
        NavTurnLogSession(log, { "127.0.0.1" }) { u, t -> shown += u to t }.run { close(); start() }
        assertEquals(2, shown.size)
    }
}
