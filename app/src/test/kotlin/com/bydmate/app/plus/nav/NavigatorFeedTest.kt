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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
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
    /** Stands in for the Maps app's own pictures: a bar on the left or on the right. */
    private val turns = NavTurnLog(File(context.cacheDir, "turns"))
    private var pictureReads = 0
    private val maneuvers = GoogleManeuvers { pkg ->
        pictureReads++
        GoogleManeuvers.Loaded(1) {
            listOf(1 to bar(0), 2 to bar(1))
                .map { (code, b) -> GoogleManeuvers.Reference("$code", GoogleManeuvers.shape(pixels(b), b.width, b.height)!!, code) }
        }.takeIf { pkg == REVANCED }
    }
    private val feed = NavigatorFeed(context, exec, recorder, recordExec, turns, maneuvers) { now }

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    /** An L that opens to one side. */
    private fun bar(side: Int): Bitmap = Bitmap.createBitmap(
        IntArray(64 * 64) { i -> val x = i % 64; if (i / 64 < 12 || (if (side == 0) x < 12 else x >= 52)) -1 else 0 },
        64, 64, Bitmap.Config.ARGB_8888)

    @Before fun reset() {
        NavGuidanceHub.reset()
        prefs.edit().clear().commit()
        samples.deleteRecursively()
        turns.clear()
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

    private fun maps(
        title: String?, text: String? = null, category: String? = Notification.CATEGORY_NAVIGATION, id: Int = 1, ongoing: Boolean = true,
    ) = sbn(
        Notification.Builder(context, "maps").setContentTitle(title).setContentText(text)
            .setSubText("12 min · 3.4 km · 12:45 ETA").setCategory(category).setOngoing(ongoing).build(),
        id = id, pkg = NavigatorFeed.GOOGLE_MAPS,
    )

    @Test fun `a Google Maps drive reaches the hub`() {
        assertTrue(feed.handles("com.google.android.apps.maps"))
        feed.onPosted(maps("300 m - Turn right onto Main St"))
        val s = hub()
        assertEquals(NavGuidanceHub.Owner.GOOGLE_MAPS, s.owner)
        assertEquals(listOf(2, 300, 720, 3400), listOf(s.maneuverGaode, s.distanceMeters, s.etaSeconds, s.totalDistMeters))
        assertEquals("Main St", s.road)
        feed.onPosted(maps("You have arrived"))
        assertFalse(hub().active)
    }

    @Test fun `ReVanced Maps gives the street in words and the turn in the picture`() {
        assertTrue(feed.handles(REVANCED))
        val drawn = Notification.Builder.recoverBuilder(context, maps("300 m", "Main St").notification).setLargeIcon(Icon.createWithBitmap(bar(1))).build()
        feed.onPosted(sbn(drawn, id = 1, pkg = REVANCED))
        val s = hub()
        assertEquals(NavGuidanceHub.Owner.GOOGLE_MAPS, s.owner)
        assertEquals(listOf(2, 300, "Main St"), listOf(s.maneuverGaode, s.distanceMeters, s.road))
        recorder.start()
        feed.onPosted(sbn(drawn, id = 1, pkg = REVANCED))
        assertEquals(1, recorder.count())
    }

    @Test fun `Maps' own picture goes to the glass only when it is surely the turn`() {
        fun post(text: String, picture: Bitmap?) {
            feed.onPosted(sbn(Notification.Builder(context, "c").setContentTitle("300 m").setContentText(text).setOngoing(true)
                .setCategory(Notification.CATEGORY_NAVIGATION)
                .apply { if (picture != null) setLargeIcon(Icon.createWithBitmap(picture)) }.build(), pkg = REVANCED))
        }
        post("Main St", bar(1))
        assertTrue(hub().maneuverPng!!.isNotEmpty())
        post("Turn left onto Main St", bar(1)) // the words contradict it
        assertEquals(0 to null, hub().maneuverGaode to hub().maneuverPng)
        post("Turn left onto Main St", Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) })
        assertEquals(1 to null, hub().maneuverGaode to hub().maneuverPng)
        post("Turn left onto Main St", null)
        assertEquals(1 to null, hub().maneuverGaode to hub().maneuverPng)
        assertEquals(4, turns.count())
    }

    /** A drawn exit says more than a number, a number more than a ring without an exit or a merge. */
    @Test fun `the words' exit number keeps its icon unless the picture shows the exit`() {
        fun picture(words: String, code: Int): ByteArray? {
            val one = GoogleManeuvers { GoogleManeuvers.Loaded(1) {
                listOf(GoogleManeuvers.Reference("x", GoogleManeuvers.shape(pixels(bar(1)), 64, 64)!!, code)) } }
            val n = Notification.Builder(context, "c").setContentTitle("300 m").setContentText(words)
                .setLargeIcon(Icon.createWithBitmap(bar(1))).build()
            return ((GooglePost.read(context, sbn(n, pkg = REVANCED), one, 0).post) as NavPost.Guiding).picture
        }
        val second = "At the roundabout, take the 2nd exit"
        listOf(second to 20, second to 18, "Main St" to 13, "Main St" to 0, "Turn right" to 2, "Turn right" to 8)
            .forEach { (words, code) -> assertTrue("$words $code", picture(words, code) != null) }
        listOf(second to 13, second to 14, second to 0, "Turn right" to 0, "Turn right" to 1, "Turn right" to 18)
            .forEach { (words, code) -> assertEquals("$words $code", null, picture(words, code)) }
    }

    @Test fun `an unknown picture takes the arrow off continue, and none is read while switched off`() {
        fun post(words: String, icon: Bitmap) = sbn(
            Notification.Builder.recoverBuilder(context, maps("300 m", words).notification)
                .setLargeIcon(Icon.createWithBitmap(icon)).build(), id = 1, pkg = REVANCED)
        val square = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(-1); setPixel(0, 0, 0) }
        feed.onPosted(post("Continue onto Main St", square))
        assertEquals(0 to 300, hub().maneuverGaode to hub().distanceMeters)
        feed.onPosted(post("Turn right onto Main St", square))
        assertEquals(2, hub().maneuverGaode)
        prefs.edit().putBoolean(NavigatorFeed.KEY_GOOGLE, false).commit()
        val read = pictureReads
        feed.onPosted(post("Main St", bar(1)))
        assertEquals(read, pictureReads)
    }

    @Test fun `Google Maps without the navigation category needs a distance, other notes are left alone`() {
        feed.onPosted(maps("Downloading offline maps", category = null))
        feed.onPosted(maps("300 m - Turn right", ongoing = false))
        assertFalse(hub().active)
        feed.onPosted(maps("300 m - Turn right", category = null))
        assertTrue(hub().active)
        feed.onPosted(maps("Sharing location", category = null, id = 9))
        assertEquals(2, hub().maneuverGaode)
    }

    @Test fun `an unreadable Google Maps post takes the old turn down but starts no route`() {
        feed.onPosted(maps("Google Maps"))
        assertFalse(hub().active)
        feed.onPosted(maps("300 m - Turn right"))
        feed.onPosted(maps("Google Maps"))
        assertTrue(hub().active && hub().blank)
        assertEquals(0, hub().maneuverGaode)
    }

    @Test fun `Google Maps' old id going away does not end the route, its last one does`() {
        feed.onPosted(maps("300 m - Turn right", id = 1))
        feed.onPosted(maps("200 m - Turn right", id = 2))
        feed.onRemoved(maps("300 m - Turn right", id = 1))
        assertTrue(exec.delayed.isEmpty())
        feed.onRemoved(maps("200 m - Turn right", id = 2))
        exec.delayed.single().second.run()
        assertFalse(hub().active)
    }

    @Test fun `an unreadable companion of Google Maps' notification changes nothing`() {
        feed.onPosted(maps("300 m - Turn right", id = 1))
        feed.onPosted(maps(null, id = 2))
        assertEquals(2, hub().maneuverGaode)
        feed.onRemoved(maps("300 m - Turn right", id = 1))
        exec.delayed.single().second.run()
        assertFalse(hub().active)
    }

    @Test fun `Google Maps' notification that stops being ongoing ends the route unless it still guides`() {
        feed.onPosted(maps("300 m - Turn right"))
        feed.onPosted(maps("200 m - Turn right", ongoing = false))
        assertEquals(200, hub().distanceMeters)
        feed.onPosted(maps("Home", ongoing = false))
        assertFalse(hub().active)
    }

    @Test fun `Google Maps switched off shows nothing and leaves Vela's route alone`() {
        prefs.edit().putBoolean(NavigatorFeed.KEY_GOOGLE, false).commit()
        feed.onPosted(sbn(notification(rightTurn)))
        feed.onPosted(maps("100 m - Turn left"))
        assertEquals(NavGuidanceHub.Owner.VELA, hub().owner)
        assertEquals(2, hub().maneuverGaode)
    }

    @Test fun `two navigators at once, the first keeps the guidance`() {
        feed.onPosted(sbn(notification(rightTurn)))
        feed.onPosted(maps("100 m - Turn left"))
        feed.onRemoved(maps("100 m - Turn left"))
        exec.delayed.single().second.run()
        assertTrue(hub().active)
        assertEquals(NavGuidanceHub.Owner.VELA, hub().owner)
    }

    @Test fun `Google Maps is recorded while the recorder runs`() {
        recorder.start()
        feed.onPosted(maps("300 m - Turn right"))
        assertEquals(1, recorder.count())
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
        service.onNotificationPosted(maps("300 m - Turn right"))
        assertEquals(2, exec.executed)
        assertEquals(1, lane.executed)
        service.onNotificationRemoved(sbn(notification(rightTurn)))
        assertEquals(1, exec.delayed.size)
    }

    @Test fun `a route already on when the listener is bound is picked up`() {
        val service = Robolectric.buildService(MediaSessionListenerService::class.java).create().get()
        service.feed = feed
        shadowOf(service).addActiveNotification(maps("300 m - Turn right"))
        service.onListenerConnected()
        assertEquals(2, hub().maneuverGaode)
    }

    private companion object {
        const val REVANCED = "app.revanced.android.apps.maps"
    }
}
