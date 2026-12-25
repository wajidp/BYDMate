package com.bydmate.app.plus.nav

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import android.util.Log
import com.bydmate.app.media.NaviNotificationLane
import com.bydmate.app.media.NaviNotificationParser
import com.bydmate.app.media.NaviNotificationShape
import com.bydmate.app.navdata.NavGuidanceHub.Owner
import com.bydmate.app.navdata.UnknownManeuverGate

/** BYDMate+: feeds NavGuidanceHub from Vela's and Google Maps' ongoing navigation notifications.
 *  The callbacks run on the framework's binder thread and only queue work; posts are read on [executor]. */
class NavigatorFeed(
    private val context: Context,
    private val executor: NaviNotificationLane.LaneExecutor = NaviNotificationLane.ThreadLaneExecutor(),
    private val recorder: NavSampleRecorder = NavSampleRecorder.get(context),
    /** Apart from [executor]: drawing pictures must not make a turn late. */
    private val recordExecutor: NaviNotificationLane.LaneExecutor = NaviNotificationLane.ThreadLaneExecutor(),
    private val maneuvers: GoogleManeuvers = GoogleManeuvers { GoogleManeuvers.installed(context, it) },
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val shapes = UnknownManeuverGate(UnknownManeuverGate.MIN_INTERVAL_MS)
    private val vela = NavigatorSource(Owner.VELA, KEY_VELA, prefs, nowMs)
    private val google = NavigatorSource(Owner.GOOGLE_MAPS, KEY_GOOGLE, prefs, nowMs)

    fun handles(pkg: String): Boolean = pkg == VELA || pkg in GOOGLE_PACKAGES

    fun onPosted(sbn: StatusBarNotification) = guarded {
        if (sbn.packageName != VELA || sbn.id == VELA_ID) executor.execute { guarded { take(sbn) } }
        if (recorder.recording && sbn.notification.flags and Notification.FLAG_ONGOING_EVENT != 0) {
            recordExecutor.execute { guarded { record(sbn) } }
        }
    }

    /** Vela takes its notification down and puts it up again in one step, so the end waits. */
    fun onRemoved(sbn: StatusBarNotification) = guarded {
        executor.execute {
            guarded {
                val end = (if (sbn.packageName == VELA) vela else google).removed(sbn.key)
                if (end != null) executor.schedule(END_DELAY_MS) { guarded(end) }
            }
        }
    }

    fun shutdown() {
        executor.shutdownNow()
        recordExecutor.shutdownNow()
    }

    private fun record(sbn: StatusBarNotification) {
        val n = sbn.notification
        val names = runCatching { context.createPackageContext(sbn.packageName, 0).resources }.getOrNull()
        val views = NaviNotificationParser.views(n) { id -> runCatching { names?.getResourceEntryName(id) }.getOrNull() }
        recorder.record(sbn.packageName, sbn.id, n, views, NotificationPictures.of(context, n))
    }

    private fun take(sbn: StatusBarNotification) {
        if (sbn.packageName in GOOGLE_PACKAGES) return takeGoogle(sbn)
        val n = sbn.notification
        // Vela's id also carries its "car connected" card: no route is on then.
        val post = if (n.category != Notification.CATEGORY_NAVIGATION) NavPost.Ended
        else VelaParser.parse(n.text(Notification.EXTRA_TITLE), n.text(Notification.EXTRA_TEXT), glyph(n))
        if (post == NavPost.Unreadable) logShape(sbn)
        vela.take(sbn.key, post)
    }

    /** Google Maps' ids are not fixed: any ongoing notification that reads as guidance is the one,
     *  and from then on whatever is posted in its place. */
    private fun takeGoogle(sbn: StatusBarNotification) {
        val n = sbn.notification
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        val shown = google.shows(sbn.key)
        if (!ongoing && !shown) return
        // Reading Maps' pictures for the first time takes a while: only for guidance that is wanted.
        val wanted = prefs.getBoolean(KEY_GOOGLE, true) && (shown || n.category == Notification.CATEGORY_NAVIGATION)
        val picture = if (wanted) maneuvers.picture(context, sbn) else null
        val post = GoogleMapsParser.parse(n.text(Notification.EXTRA_TITLE), n.text(Notification.EXTRA_TEXT),
            n.text(Notification.EXTRA_SUB_TEXT), picture)
        if (post == NavPost.Unreadable) logShape(sbn)
        val step = post is NavPost.Guiding
        val guidance = step || n.category == Notification.CATEGORY_NAVIGATION && post != NavPost.Unreadable
        when {
            !ongoing && !step -> google.take(sbn.key, NavPost.Ended) // the arrival card
            shown || guidance -> google.take(sbn.key, post)
        }
    }

    private fun logShape(sbn: StatusBarNotification) {
        if (!shapes.take(sbn.packageName, nowMs())) return
        val n = sbn.notification
        Log.i(TAG, NaviNotificationShape.line(sbn.packageName, n.extras.keySet(), n.text(Notification.EXTRA_TITLE),
            n.text(Notification.EXTRA_TEXT), n.text(Notification.EXTRA_SUB_TEXT), emptyMap()))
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
        const val GOOGLE_MAPS = "com.google.android.apps.maps"
        /** The second is the same app rebuilt by ReVanced, installable without Google's services. */
        val GOOGLE_PACKAGES = setOf(GOOGLE_MAPS, "app.revanced.android.apps.maps")
        const val KEY_GOOGLE = "google_maps_enabled"
        /** [ClusterTurnOn]. */
        const val KEY_TURN_ON = "cluster_turn_on_navi"
    }
}

private fun Notification.text(key: String): String? = extras.getCharSequence(key)?.toString()

/** The turn's code, 0 for a picture it does not know; null when the post has none. */
private fun GoogleManeuvers.picture(context: Context, sbn: StatusBarNotification): Int? {
    if (sbn.notification.getLargeIcon() == null) return null
    return runCatching { NotificationPictures.large(context, sbn.notification)?.let { code(sbn.packageName, it) } }.getOrNull() ?: 0
}
