package com.bydmate.app.plus.nav

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.service.notification.StatusBarNotification
import android.util.Log
import com.bydmate.app.media.NaviNotificationLane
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
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val shapes = UnknownManeuverGate(UnknownManeuverGate.MIN_INTERVAL_MS)
    /** Vela's posts so far: a removal ends the route only if none followed it. */
    private val posts = AtomicInteger()

    fun handles(pkg: String): Boolean = pkg == VELA

    fun onPosted(sbn: StatusBarNotification) = guarded {
        if (sbn.id != VELA_ID) return@guarded
        posts.incrementAndGet()
        val n = sbn.notification
        executor.execute { guarded { take(n) } }
    }

    /** Vela takes its notification down and puts it up again in one step, so the end waits. */
    fun onRemoved(sbn: StatusBarNotification) = guarded {
        if (sbn.id != VELA_ID) return@guarded
        val seen = posts.get()
        executor.schedule(END_DELAY_MS) {
            guarded { if (posts.get() == seen) NavGuidanceHub.endFromNavigator(Owner.VELA, nowMs()) }
        }
    }

    fun shutdown() = executor.shutdownNow()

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
        val bitmap = largeIcon(context, n) ?: return null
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
        private const val MAX_ICON_PX = 192

        /** The large icon as pixels, at most [MAX_ICON_PX] wide. */
        internal fun largeIcon(context: Context, n: Notification): Bitmap? {
            val drawable = n.getLargeIcon()?.loadDrawable(context) ?: return null
            val width = drawable.intrinsicWidth.coerceIn(1, MAX_ICON_PX)
            val height = drawable.intrinsicHeight.coerceIn(1, MAX_ICON_PX)
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                drawable.setBounds(0, 0, width, height)
                drawable.draw(Canvas(it))
            }
        }
    }
}
