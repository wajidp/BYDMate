package com.bydmate.app.plus.nav

import android.content.Context
import com.bydmate.app.BuildConfig
import com.bydmate.app.hud.HudIconLoader
import java.io.File
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale

/** BYDMate+: every change of Google Maps' turn with its picture beside the one made for the glass, as
 *  one HTML page, to find wrong arrows after a drive. It names streets: it stays in the app's own
 *  folder until the owner downloads it. One row is one line. */
class NavTurnLog(
    private val dir: File,
    private val maxBytes: Long = MAX_BYTES,
    private val ours: (Int) -> ByteArray? = HudIconLoader::iconFor,
) {
    private var last: Int? = null
    private val now get() = File(dir, "now.rows")
    private val before get() = File(dir, "before.rows")

    /** One post of Maps; only a new street, picture or result makes a row. */
    @Synchronized
    internal fun add(from: GooglePost) {
        val post = from.post
        val guiding = post as? NavPost.Guiding
        val code = guiding?.data?.maneuverGaode ?: 0
        val drawn = from.drawn?.png()
        // While a turn is shown the title only counts its distance down.
        val key = listOf(from.text, from.title.takeIf { guiding == null }, drawn?.contentHashCode(), code, state(post)).hashCode()
        if (key == last) return
        last = key
        val glass = guiding?.let { it.picture ?: ours(code) }
        val read = from.seen?.let { "%s %.2f, next %.2f".format(Locale.US, it.name, it.score, it.other) } ?: "-"
        val cells = listOf(
            time(from.atMs),
            image(drawn), image(glass), "$code", escape(guiding?.data?.maneuverRaw ?: state(post)), escape(read),
            escape(from.title), escape(from.text),
        )
        write(cells)
    }

    /** The answers of a parked test, a row of its own. */
    @Synchronized
    internal fun note(title: String, result: HudTestResult) {
        val said = HudTestSession.Answer.entries.joinToString("; ") { "${it.name.lowercase()}: ${result.numbers(it)}" }
        write(listOf(time(System.currentTimeMillis()), "-", "-", "-", "-", "-", escape(title), escape("HUD method ${result.way}, ${result.answered}; $said")))
    }

    private fun time(ms: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    private fun write(cells: List<String>) {
        dir.mkdirs()
        if (now.length() > maxBytes) {
            before.delete()
            now.renameTo(before)
        }
        now.appendText(cells.joinToString("", "<tr>", "</tr>\n") { "<td>$it</td>" })
    }

    /** Rows kept. */
    @Synchronized
    fun count(): Int = listOf(before, now).filter { it.isFile }.sumOf { f -> f.useLines { it.count() } }

    /** The page to download; null when there is nothing in it. */
    @Synchronized
    fun export(): File? {
        val rows = listOf(before, now).filter { it.isFile }
        if (rows.isEmpty()) return null
        return File(dir, PAGE).also { page ->
            page.outputStream().use { out ->
                out.write("$HEAD<p>${BuildConfig.VERSION_NAME}</p>$TABLE".toByteArray())
                rows.forEach { f -> f.inputStream().use { it.copyTo(out) } }
                out.write("</table>\n".toByteArray())
            }
        }
    }

    @Synchronized
    fun clear() {
        dir.listFiles().orEmpty().forEach { it.delete() }
        last = null
    }

    private fun state(post: NavPost) = when (post) {
        is NavPost.Guiding -> "turn"
        NavPost.Blank -> "no turn to show"
        NavPost.Ended -> "ended"
        NavPost.Unreadable -> "not understood"
    }

    private fun image(png: ByteArray?) =
        if (png == null) "-" else "<img src=\"data:image/png;base64,${Base64.getEncoder().encodeToString(png)}\">"

    private fun escape(s: String?) = s.orEmpty().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace(BREAKS, " ")

    companion object {
        /** About 400 turns; as many again are kept from before. */
        const val MAX_BYTES = 1_500_000L
        const val PAGE = "bydmate-turns.html"
        private val BREAKS = Regex("[\\r\\n]+")
        private const val HEAD = "<!DOCTYPE html><meta charset=\"utf-8\"><title>BYDMate+ turns</title><style>" +
            "body{background:#1b2733;color:#eee;font:14px sans-serif}td,th{padding:4px 10px;text-align:left;border-bottom:1px solid #456}" +
            "img{height:44px;max-width:88px}</style>"
        private const val TABLE = "<table><tr><th>Time<th>Google Maps<th>For the windshield<th>Code<th>Read from<th>Picture<th>Title<th>Text</tr>\n"

        @Volatile private var shared: NavTurnLog? = null

        /** The one the listener writes to and the settings read. */
        fun get(context: Context): NavTurnLog = shared ?: synchronized(this) {
            shared ?: NavTurnLog(File(context.noBackupFilesDir, "turn-log")).also { shared = it }
        }
    }
}
