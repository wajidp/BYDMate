package com.bydmate.app.plus.nav

import android.content.SharedPreferences
import com.bydmate.app.navdata.NavGuidance
import com.bydmate.app.navdata.NavGuidanceHub
import com.bydmate.app.navdata.NavGuidanceHub.Owner

/** One navigator's posts on their way to [NavGuidanceHub]; touched on the feed's executor only. */
internal class NavigatorSource(
    private val owner: Owner,
    private val key: String,
    private val prefs: SharedPreferences,
    private val nowMs: () -> Long,
) {
    /** The notification that guides now: Google Maps may post its next one under a new id. */
    private var shown: String? = null
    private var posts = 0

    fun shows(sbnKey: String) = shown == sbnKey

    fun take(sbnKey: String, post: NavPost) {
        posts++
        shown = sbnKey
        if (enabled()) apply(post)
        // Asked again: the switch may have gone off meanwhile, and its own end came too early.
        if (!enabled()) end()
    }

    /** What to run once the wait is over: it ends the route only if no post followed the removal.
     *  Null when [sbnKey] is not the one that guides. */
    fun removed(sbnKey: String): (() -> Unit)? {
        if (!shows(sbnKey)) return null
        val seen = posts
        return { if (posts == seen) end() }
    }

    private fun apply(post: NavPost) {
        when (post) {
            is NavPost.Guiding -> NavGuidanceHub.updateFromNavigator(owner, post.data, picture = post.picture, nowMs = nowMs())
            NavPost.Blank -> blank()
            NavPost.Ended -> end()
            // Google's layout is not known for sure: the last turn must not stay up beside it.
            NavPost.Unreadable -> if (owner == Owner.GOOGLE_MAPS && guides()) blank()
        }
    }

    private fun enabled() = prefs.getBoolean(key, true)

    private fun guides() = NavGuidanceHub.snapshot(nowMs()).let { it.active && it.owner == owner }

    private fun blank() {
        NavGuidanceHub.updateFromNavigator(owner, NavGuidance(), blank = true, nowMs = nowMs())
    }

    private fun end() = NavGuidanceHub.endFromNavigator(owner, nowMs())
}
