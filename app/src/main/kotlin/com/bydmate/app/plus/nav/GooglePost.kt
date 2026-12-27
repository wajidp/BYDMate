package com.bydmate.app.plus.nav

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.service.notification.StatusBarNotification

/** One notification of Google Maps: its lines, its turn picture, what the picture was read as, and
 *  what all of it means for the HUD. */
@Suppress("LongParameterList") // one row of the turn log
internal class GooglePost(
    val atMs: Long, val title: String?, val text: String?, val drawn: Bitmap?, val seen: GoogleManeuvers.Seen?, val post: NavPost,
) {
    companion object {
        /** [maneuvers] null = the picture is not looked at. */
        fun read(context: Context, sbn: StatusBarNotification, maneuvers: GoogleManeuvers?, nowMs: Long): GooglePost {
            val n = sbn.notification
            val title = n.text(Notification.EXTRA_TITLE)
            val text = n.text(Notification.EXTRA_TEXT)
            val drawn = if (maneuvers == null) null else runCatching { NotificationPictures.large(context, n) }.getOrNull()
            val seen = drawn?.let { runCatching { maneuvers?.read(sbn.packageName, it) }.getOrNull() }
            // 0 also for a picture that cannot be read; null when the post has none.
            val picture = if (maneuvers == null || n.getLargeIcon() == null) null else seen?.code ?: 0
            val post = GoogleMapsParser.parse(title, text, n.text(Notification.EXTRA_SUB_TEXT), picture)
            return GooglePost(nowMs, title, text, drawn, seen, withPicture(post, drawn, seen?.code))
        }

        /** Maps' own picture goes to the glass when the turn was read from it, or when it says which way
         *  a roundabout is left and the words only which exit it is. */
        private fun withPicture(post: NavPost, drawn: Bitmap?, code: Int?): NavPost {
            if (post !is NavPost.Guiding || drawn == null || code == null) return post
            val turn = post.data.maneuverGaode
            if (turn != code && !(Roundabouts.saysExit(code) && turn in Roundabouts.NUMBERED)) return post
            return NavPost.Guiding(post.data, runCatching { GlassPicture.of(drawn) }.getOrNull())
        }
    }
}
