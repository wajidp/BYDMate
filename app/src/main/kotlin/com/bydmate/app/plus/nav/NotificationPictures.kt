package com.bydmate.app.plus.nav

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The pictures a notification carries, drawn to bitmaps. */
internal object NotificationPictures {
    private const val MAX_PX = 192
    private const val RENDER_WAIT_MS = 3_000L

    fun large(context: Context, n: Notification): Bitmap? = n.getLargeIcon()?.loadDrawable(context)?.let(::draw)

    /** Every picture by where it is: the icons, the extras and the images inside custom views.
     *  Waits for the main thread, so never call it on a binder thread. */
    fun of(context: Context, n: Notification): Map<String, Bitmap> {
        val found = LinkedHashMap<String, Bitmap>()
        fun add(name: String, bitmap: () -> Bitmap?) {
            runCatching(bitmap).getOrNull()?.let { found[name] = it }
        }
        add("large") { large(context, n) }
        add("small") { n.smallIcon?.loadDrawable(context)?.let(::draw) }
        for (key in n.extras.keySet()) add("extra_$key") { picture(context, n, key) }
        @Suppress("DEPRECATION")
        val views = listOfNotNull(n.contentView, n.bigContentView, n.headsUpContentView)
        views.forEachIndexed { i, rv ->
            onMain { images(context, rv) }.orEmpty().forEachIndexed { j, bitmap -> found["view${i}_$j"] = bitmap }
        }
        return found
    }

    @Suppress("DEPRECATION") // Bundle.get: the type is what is asked
    private fun picture(context: Context, n: Notification, key: String): Bitmap? = when (val value = n.extras.get(key)) {
        is Bitmap -> value.copy(Bitmap.Config.ARGB_8888, false) // a hardware one has no readable pixels
        is Icon -> value.loadDrawable(context)?.let(::draw)
        else -> null
    }

    private fun images(context: Context, rv: RemoteViews): List<Bitmap> {
        val out = mutableListOf<Bitmap>()
        fun walk(v: View) {
            if (v is ImageView) v.drawable?.let { out.add(draw(it)) }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(rv.apply(context, FrameLayout(context)))
        return out
    }

    private fun <T> onMain(block: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return runCatching(block).getOrNull()
        var result: T? = null
        val done = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            result = runCatching(block).getOrNull()
            done.countDown()
        }
        return if (done.await(RENDER_WAIT_MS, TimeUnit.MILLISECONDS)) result else null
    }

    private fun draw(d: Drawable): Bitmap {
        val width = d.intrinsicWidth.coerceIn(1, MAX_PX)
        val height = d.intrinsicHeight.coerceIn(1, MAX_PX)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            d.setBounds(0, 0, width, height)
            d.draw(Canvas(it))
        }
    }
}
