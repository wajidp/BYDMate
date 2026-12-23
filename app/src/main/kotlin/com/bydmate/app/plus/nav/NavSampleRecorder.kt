package com.bydmate.app.plus.nav

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import com.bydmate.app.media.NaviNotificationParser
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** BYDMate+: saves navigators' ongoing notifications on this car, to learn what they carry. Runs
 *  only after [start], for [LIMIT_MS] or [MAX_SAMPLES]. The files name streets; nothing sends them. */
class NavSampleRecorder(private val dir: File, private val nowMs: () -> Long = { System.currentTimeMillis() }) {

    // Volatile: the listener asks [recording] on a binder thread and must not wait for the disk.
    @Volatile private var startedMs: Long? = null
    @Volatile private var sequence = 0
    private val last = HashMap<String, Last>()

    private class Last(val content: Int, val pictures: Int, val atMs: Long)

    val recording: Boolean
        get() {
            val since = startedMs ?: return false
            return nowMs() - since < LIMIT_MS && sequence < MAX_SAMPLES
        }

    @Synchronized
    fun start() {
        startedMs = nowMs()
        sequence = 0
        last.clear()
    }

    @Synchronized
    fun stop() {
        startedMs = null
    }

    /** One post. A new picture is saved at once, new words at most every [TEXT_GAP_MS]. */
    @Synchronized
    fun record(
        pkg: String, id: Int, n: Notification,
        views: Map<String, List<NaviNotificationParser.RvAction>>, pictures: Map<String, Bitmap>,
    ) {
        if (!recording || pkg !in PACKAGES || n.flags and Notification.FLAG_ONGOING_EVENT == 0) return
        val now = nowMs()
        val json = describe(pkg, id, n, views)
        val drawn = pictures.mapValues { pixels(it.value).contentHashCode() }.hashCode()
        val content = json.toString().hashCode() * 31 + drawn
        val before = last[pkg]
        if (before?.content == content) return
        if (before?.pictures == drawn && now - before.atMs < TEXT_GAP_MS) return
        last[pkg] = Last(content, drawn, now)

        dir.mkdirs()
        val name = "$PREFIX$now-${sequence++}"
        val files = JSONObject()
        pictures.forEach { (key, bitmap) ->
            val file = File(dir, "$name-${key.replace(UNSAFE, "_")}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            files.put(key, file.name)
        }
        File(dir, "$name.json").writeText(json.put("time", now).put("pictures", files).toString(2))
    }

    /** Samples kept on this car. */
    fun count(): Int = samples().count { it.extension == "json" }

    @Synchronized
    fun clear() {
        samples().forEach { it.delete() }
        last.clear()
    }

    private fun samples(): List<File> = dir.listFiles().orEmpty()
        .filter { it.name.startsWith(PREFIX) && it.extension in setOf("json", "png") }

    @Suppress("DEPRECATION") // Bundle.get: every extra, whatever its type
    private fun describe(
        pkg: String, id: Int, n: Notification, views: Map<String, List<NaviNotificationParser.RvAction>>,
    ): JSONObject {
        val extras = JSONObject()
        for (key in n.extras.keySet().sorted()) {
            val value = n.extras.get(key) ?: continue
            extras.put(key, if (value is CharSequence || value is Number || value is Boolean) value.toString() else value.javaClass.name)
        }
        val shown = JSONObject()
        for ((field, actions) in views) shown.put(field, JSONArray(actions.map {
            JSONObject().put("view", it.viewName).put("method", it.method).put("value", it.value)
        }))
        return JSONObject().put("package", pkg).put("id", id).put("category", n.category).put("channel", n.channelId)
            .put("extras", extras).put("views", shown)
    }

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    companion object {
        const val LIMIT_MS = 30 * 60_000L
        const val MAX_SAMPLES = 400
        const val TEXT_GAP_MS = 5_000L
        const val GOOGLE_MAPS = "com.google.android.apps.maps"
        val PACKAGES = setOf(NavigatorFeed.VELA, GOOGLE_MAPS)
        private const val PREFIX = "nav-"
        private val UNSAFE = Regex("[^A-Za-z0-9_]")

        @Volatile private var shared: NavSampleRecorder? = null

        /** The one the listener writes to and the settings switch. */
        fun get(context: Context): NavSampleRecorder = shared ?: synchronized(this) {
            shared ?: NavSampleRecorder(File(context.getExternalFilesDir(null) ?: context.filesDir, "nav-samples"))
                .also { shared = it }
        }
    }
}
