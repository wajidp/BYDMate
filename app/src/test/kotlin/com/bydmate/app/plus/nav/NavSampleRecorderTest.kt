package com.bydmate.app.plus.nav

import android.app.Notification
import android.graphics.Bitmap
import com.bydmate.app.media.NaviNotificationParser.RvAction
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavSampleRecorderTest {

    @get:Rule val tmp = TemporaryFolder()
    private val maps = "com.google.android.apps.maps"
    private var now = 1_000_000L
    private lateinit var dir: File
    private lateinit var recorder: NavSampleRecorder

    @Before fun setUp() {
        dir = File(tmp.root, "nav-samples")
        recorder = NavSampleRecorder(dir) { now }
    }

    private fun notification(title: String = "Turn right", ongoing: Boolean = true): Notification =
        Notification.Builder(RuntimeEnvironment.getApplication(), "nav_channel")
            .setContentTitle(title).setSubText("4 min").setOngoing(ongoing)
            .setCategory(Notification.CATEGORY_NAVIGATION).build()

    private fun picture(argb: Int): Bitmap =
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF000000.toInt() or argb) }

    private fun record(
        pkg: String = maps, n: Notification = notification(), pictures: Map<String, Bitmap> = mapOf("large" to picture(1)),
    ) = recorder.record(pkg, 5, n, mapOf("contentView" to listOf(RvAction("title", "setText", "300 m"))), pictures)

    private fun files(ext: String) = dir.listFiles().orEmpty().filter { it.extension == ext }

    @Test fun `off by default writes nothing`() {
        record()
        assertFalse(recorder.recording)
        assertEquals(0, recorder.count())
        assertFalse(dir.exists())
    }

    @Test fun `a sample holds the texts, views, category, channel, id and the picture`() {
        recorder.start()
        record()
        val json = JSONObject(files("json").single().readText())
        assertEquals(maps, json.getString("package"))
        assertEquals(5, json.getInt("id"))
        assertEquals("navigation", json.getString("category"))
        assertEquals("nav_channel", json.getString("channel"))
        assertEquals("Turn right", json.getJSONObject("extras").getString("android.title"))
        assertEquals("4 min", json.getJSONObject("extras").getString("android.subText"))
        val action = json.getJSONObject("views").getJSONArray("contentView").getJSONObject(0)
        assertEquals("300 m", action.getString("value"))
        assertEquals("setText", action.getString("method"))
        val png = files("png").single()
        assertEquals(png.name, json.getJSONObject("pictures").getString("large"))
        assertTrue(png.length() > 0)
    }

    @Test fun `other packages are never written`() {
        recorder.start()
        record(pkg = "ru.yandex.yandexnavi")
        record(pkg = "com.example")
        assertEquals(0, recorder.count())
    }

    @Test fun `a notification that is not ongoing is not guidance and not written`() {
        recorder.start()
        record(n = notification(ongoing = false))
        assertEquals(0, recorder.count())
    }

    @Test fun `stops after 30 minutes`() {
        recorder.start()
        now += NavSampleRecorder.LIMIT_MS
        assertFalse(recorder.recording)
        record()
        assertEquals(0, recorder.count())
    }

    @Test fun `stops at 400 samples`() {
        recorder.start()
        repeat(NavSampleRecorder.MAX_SAMPLES + 5) { record(pictures = mapOf("large" to picture(it))) }
        assertEquals(400, recorder.count())
        assertFalse(recorder.recording)
    }

    @Test fun `an identical repeat is written once`() {
        recorder.start()
        record()
        now += 60_000
        record()
        assertEquals(1, recorder.count())
    }

    @Test fun `new words wait 5 s, a new picture does not`() {
        recorder.start()
        record()
        now += 1_000
        record(n = notification("In 200 m"))
        assertEquals(1, recorder.count())
        record(n = notification("In 200 m"), pictures = mapOf("large" to picture(2)))
        assertEquals(2, recorder.count())
        now += 5_000
        record(n = notification("In 100 m"), pictures = mapOf("large" to picture(2)))
        assertEquals(3, recorder.count())
    }

    @Test fun `stop ends it and clear removes the samples only`() {
        recorder.start()
        record()
        recorder.stop()
        assertFalse(recorder.recording)
        val other = File(dir, "notes.txt").apply { writeText("x") }
        recorder.clear()
        assertEquals(0, recorder.count())
        assertEquals(listOf(other.name), dir.list()!!.toList())
    }
}
