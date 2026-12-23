package com.bydmate.app.plus.nav

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import android.util.Log
import com.bydmate.app.media.NaviNotificationLane
import com.bydmate.app.media.NaviNotificationParser
import com.bydmate.app.media.NaviNotificationShape
import com.bydmate.app.navdata.NavGuidance
import com.bydmate.app.navdata.NavGuidanceHub
import com.bydmate.app.navdata.NavGuidanceHub.Owner
import com.bydmate.app.navdata.UnknownManeuverGate
import java.util.concurrent.atomic.AtomicInteger

/** BYDMate+: feeds [NavGuidanceHub] from Vela's ongoing navigation notification. The callbacks run
 *  on the framework's binder thread and only queue work; the icon is read on [executor]. */
class NavigatorFeed(
    private val context: Context,
    private val executor: NaviNotificationLane.LaneExecutor = NaviNotificationLane.ThreadLaneExecutor(),
    private val recorder: NavSampleRecorder = NavSampleRecorder.get(context),
    /** Apart from [executor]: drawing pictures must not make a turn late. */
    private val recordExecutor: NaviNotificationLane.LaneExecutor = NaviNotificationLane.ThreadLaneExecutor(),
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val shapes = UnknownManeuverGate(UnknownManeuverGate.MIN_INTERVAL_MS)
    /** Vela's posts so far: a removal ends the route only if none followed it. */
    private val posts = AtomicInteger()

    /** Google Maps is only recorded, and only while the recorder runs. */
    fun handles(pkg: String): Boolean = pkg == VELA || pkg == NavSampleRecorder.GOOGLE_MAPS && recorder.recording

    fun onPosted(sbn: StatusBarNotification) = guarded {
        if (isVelaDrive(sbn)) {
            posts.incrementAndGet()
            val n = sbn.notification
            executor.execute { guarded { take(n) } }
        }
        if (recorder.recording && sbn.notification.flags and Notification.FLAG_ONGOING_EVENT != 0) {
            recordExecutor.execute { guarded { record(sbn) } }
        }
    }

    /** Vela takes its notification down and puts it up again in one step, so the end waits. */
    fun onRemoved(sbn: StatusBarNotification) = guarded {
        if (!isVelaDrive(sbn)) return@guarded
        val seen = posts.get()
        executor.schedule(END_DELAY_MS) {
            guarded { if (posts.get() == seen) NavGuidanceHub.endFromNavigator(Owner.VELA, nowMs()) }
        }
    }

    fun shutdown() {
        executor.shutdownNow()
        recordExecutor.shutdownNow()
    }

    private fun isVelaDrive(sbn: StatusBarNotification) = sbn.packageName == VELA && sbn.id == VELA_ID

    private fun record(sbn: StatusBarNotification) {
        val n = sbn.notification
        val names = runCatching { context.createPackageContext(sbn.packageName, 0).resources }.getOrNull()
        val views = NaviNotificationParser.views(n) { id -> runCatching { names?.getResourceEntryName(id) }.getOrNull() }
        recorder.record(sbn.packageName, sbn.id, n, views, NotificationPictures.of(context, n))
    }

    private fun take(n: Notification) {
        // The same id also carries Vela's "car connected" card: no route is on then.
        if (!prefs.getBoolean(KEY_VELA, true) || n.category != Notification.CATEGORY_NAVIGATION) {
            NavGuidanceHub.endFromNavigator(Owner.VELA, nowMs())
            return
        }
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        when (val post = VelaParser.parse(title, text, glyph(n))) {
            is NavPost.Guiding -> NavGuidanceHub.updateFromNavigator(Owner.VELA, post.data, nowMs = nowMs())
            NavPost.Blank -> NavGuidanceHub.updateFromNavigator(
                Owner.VELA, NavGuidance(), blank = true, nowMs = nowMs())
            NavPost.Ended -> NavGuidanceHub.endFromNavigator(Owner.VELA, nowMs())
            NavPost.Unreadable -> if (shapes.take(VELA, nowMs())) {
                Log.i(TAG, NaviNotificationShape.line(VELA, n.extras.keySet(), title, text, null, emptyMap()))
            }
        }
    }

    private fun glyph(n: Notification): Glyph? = runCatching {
        val bitmap = NotificationPictures.large(context, n) ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        GlyphMatcher.mask(pixels, bitmap.width, bitmap.height)?.let { GlyphMatcher.match(it, VelaGlyphs.REFS) }
    }.getOrNull()

    /** An exception on the binder thread would unbind the listener, and music and Yandex with it. */
    private inline fun guarded(block: () -> Unit) {
        runCatching(block).onFailure { Log.w(TAG, "post skipped: ${it.javaClass.simpleName}") }
    }

    companion object {
        private const val TAG = "NavigatorFeed"
        const val VELA = "app.vela"
        const val VELA_ID = 42
        const val END_DELAY_MS = 3_000L
        const val PREFS = "plus_nav"
        const val KEY_VELA = "vela_enabled"
    }
}
