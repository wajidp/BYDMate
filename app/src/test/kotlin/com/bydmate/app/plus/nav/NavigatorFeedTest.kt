package com.bydmate.app.plus.nav

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Process
import android.service.notification.StatusBarNotification
import android.widget.RemoteViews
import com.bydmate.app.media.MediaSessionListenerService
import com.bydmate.app.media.NaviNotificationLane
import com.bydmate.app.navdata.NavGuidanceHub
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavigatorFeedTest {

    /** Runs a task at once and keeps the delayed ones for the test to run. */
    private class FakeExecutor : NaviNotificationLane.LaneExecutor {
        var executed = 0
        val delayed = mutableListOf<Pair<Long, Runnable>>()
        override fun execute(task: Runnable) { executed++; task.run() }
        override fun schedule(delayMs: Long, task: Runnable) { delayed.add(delayMs to task) }
        override fun shutdownNow() = Unit
    }

    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences(NavigatorFeed.PREFS, Context.MODE_PRIVATE)
    private val exec = FakeExecutor()
    private var now = 1_000_000L
    private val samples = File(context.cacheDir, "samples")
    private val recorder = NavSampleRecorder(samples) { now }
    private val recordExec = FakeExecutor()
    private val feed = NavigatorFeed(context, exec, recorder, recordExec) { now }

    @Before fun reset() {
        NavGuidanceHub.reset()
        prefs.edit().clear().commit()
        samples.deleteRecursively()
    }

    private fun hub() = NavGuidanceHub.snapshot(now)

    private fun notification(
        title: String?, category: String = Notification.CATEGORY_NAVIGATION, glyph: Glyph? = null,
    ): Notification = Notification.Builder(context, "vela_nav_drive")
        .setContentTitle(title)
        .setContentText("12 min · 3.4 km · Arrive 12:45")
        .setCategory(category)
        .apply {
            if (glyph != null) setLargeIcon(Icon.createWithBitmap(Bitmap.createBitmap(
                tilePixels(VelaGlyphs.REFS.getValue(glyph), 96, 0xFF14857A.toInt()), 96, 96, Bitmap.Config.ARGB_8888)))
        }
        .build()

    private fun sbn(n: Notification, id: Int = NavigatorFeed.VELA_ID, pkg: String = NavigatorFeed.VELA) =
        StatusBarNotification(pkg, pkg, id, null, 10_000, 1, 0, n, Process.myUserHandle(), now)

    private val rightTurn = "In 300 m · Turn right onto Main St"

    @Test fun `a Vela drive reaches the hub`() {
        feed.onPosted(sbn(notification(rightTurn)))
        val s = hub()
        assertTrue(s.active)
        assertEquals(NavGuidanceHub.Owner.VELA, s.owner)
        assertEquals(2, s.maneuverGaode)
        assertEquals(300, s.distanceMeters)
        assertEquals("Main St", s.road)
    }

    @Test fun `the picture alone gives the turn`() {
        feed.onPosted(sbn(notification("In 300 m · Al Wasl", glyph = Glyph.SLIGHT_LEFT)))
        assertEquals(3, hub().maneuverGaode)
    }

    @Test fun `rerouting blanks and the next step draws`() {
        feed.onPosted(sbn(notification(rightTurn)))
        feed.onPosted(sbn(notification("Rerouting…")))
        assertTrue(hub().active && hub().blank)
        feed.onPosted(sbn(notification(rightTurn)))
        assertFalse(hub().blank)
    }

    @Test fun `other ids and other packages are ignored`() {
        feed.onPosted(sbn(notification(rightTurn), id = 7))
        assertFalse(hub().active)
        assertTrue(feed.handles("app.vela"))
        assertFalse(feed.handles("ru.yandex.yandexnavi"))
        assertFalse(feed.handles("com.example"))
    }

    @Test fun `the car card on id 42 ends guidance`() {
        feed.onPosted(sbn(notification(rightTurn)))
        feed.onPosted(sbn(notification("Vela is ready", category = Notification.CATEGORY_SERVICE)))
        assertFalse(hub().active)
    }

    @Test fun `arrived ends at once`() {
        feed.onPosted(sbn(notification(rightTurn)))
        feed.onPosted(sbn(notification("Arrived")))
        assertFalse(hub().active)
    }

    @Test fun `an unreadable post keeps what the hub holds`() {
        feed.onPosted(sbn(notification(rightTurn)))
        feed.onPosted(sbn(notification(null)))
        assertEquals(2, hub().maneuverGaode)
    }

    @Test fun `removal ends after 3 s`() {
        feed.onPosted(sbn(notification(rightTurn)))
        feed.onRemoved(sbn(notification(rightTurn)))
        assertTrue(hub().active)
        val (delay, task) = exec.delayed.single()
        assertEquals(3_000L, delay)
        task.run()
        assertFalse(hub().active)
    }

    @Test fun `a post after removal cancels the end`() {
        feed.onPosted(sbn(notification(rightTurn)))
        feed.onRemoved(sbn(notification(rightTurn)))
        feed.onPosted(sbn(notification(rightTurn)))
        exec.delayed.single().second.run()
        assertTrue(hub().active)
    }

    @Test fun `removing another Vela notification ends nothing`() {
        feed.onPosted(sbn(notification(rightTurn)))
        feed.onRemoved(sbn(notification(rightTurn), id = 7))
        assertTrue(exec.delayed.isEmpty())
    }

    @Test fun `switched off, Vela posts are ignored, and mid-drive the next post ends guidance`() {
        feed.onPosted(sbn(notification(rightTurn)))
        prefs.edit().putBoolean(NavigatorFeed.KEY_VELA, false).commit()
        feed.onPosted(sbn(notification(rightTurn)))
        assertFalse(hub().active)
        feed.onPosted(sbn(notification(rightTurn)))
        assertFalse(hub().active)
    }

    @Test fun `a notification that cannot be read never escapes`() {
        feed.onPosted(sbn(notification(rightTurn).apply { extras = null }))
        feed.onRemoved(sbn(notification(rightTurn).apply { extras = null }))
        assertFalse(hub().active)
    }

    @Test fun `Google Maps is only recorded, and only while the recorder runs`() {
        val maps = "com.google.android.apps.maps"
        assertFalse(feed.handles(maps))
        recorder.start()
        assertTrue(feed.handles(maps))
        feed.onPosted(sbn(notification(rightTurn, glyph = Glyph.RIGHT).apply { flags = Notification.FLAG_ONGOING_EVENT }, pkg = maps))
        feed.onRemoved(sbn(notification(rightTurn), pkg = maps))
        assertFalse(hub().active)
        assertTrue(exec.delayed.isEmpty())
        assertEquals(1, recorder.count())
        assertTrue(samples.list()!!.any { it.endsWith("-large.png") })
    }

    @Test fun `a picture inside a custom view is recorded`() {
        val views = RemoteViews(context.packageName, android.R.layout.activity_list_item)
        views.setImageViewBitmap(android.R.id.icon, Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))
        val n = Notification.Builder(context, "x").setCustomContentView(views).build()
        assertTrue(NotificationPictures.of(context, n).keys.any { it.startsWith("view") })
    }

    @Test fun `recording runs apart from the guidance and skips what is not ongoing`() {
        recorder.start()
        feed.onPosted(sbn(notification(rightTurn)))
        assertEquals(1, exec.executed)
        assertEquals(0, recordExec.executed)
        feed.onPosted(sbn(notification(rightTurn).apply { flags = Notification.FLAG_ONGOING_EVENT }))
        assertEquals(2, exec.executed)
        assertEquals(1, recordExec.executed)
    }

    @Test fun `a picture that cannot be read costs only itself`() {
        recorder.start()
        val dead = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { recycle() }
        feed.onPosted(sbn(notification(rightTurn, glyph = Glyph.RIGHT).apply {
            flags = Notification.FLAG_ONGOING_EVENT
            extras.putParcelable("turn", dead)
        }))
        assertEquals(1, recorder.count())
        assertTrue(samples.list()!!.any { it.endsWith("-large.png") })
    }

    @Test fun `Vela is recorded and still guides`() {
        recorder.start()
        feed.onPosted(sbn(notification(rightTurn).apply { flags = Notification.FLAG_ONGOING_EVENT }))
        assertEquals(1, recorder.count())
        assertEquals(2, hub().maneuverGaode)
    }

    @Test fun `the listener sends Vela to the feed and Yandex to its lane`() {
        val lane = FakeExecutor()
        val service = MediaSessionListenerService()
        service.lane = NaviNotificationLane(lane)
        service.feed = feed
        service.onNotificationPosted(sbn(notification(rightTurn)))
        assertEquals(1, exec.executed)
        assertEquals(0, lane.executed)
        service.onNotificationPosted(sbn(notification("x"), pkg = "ru.yandex.yandexnavi"))
        assertEquals(1, exec.executed)
        assertEquals(1, lane.executed)
        service.onNotificationRemoved(sbn(notification(rightTurn)))
        assertEquals(1, exec.delayed.size)
    }
}
