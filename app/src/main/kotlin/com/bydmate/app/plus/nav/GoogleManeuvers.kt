package com.bydmate.app.plus.nav

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import com.bydmate.app.navdata.NavManeuverCodes
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Tells Google Maps' turn picture by comparing it with the pictures inside the Maps app installed
 *  on this car. None of them ships with us. 25.16 draws its notification from small SVG files
 *  (raw/ic_turn_right), mirrored for the left; the maneuver_* drawables beside them are its newer set. */
class GoogleManeuvers(private val load: (pkg: String) -> Loaded?) {

    /** [version] changes when Maps is updated. */
    class Loaded(val version: Long, val references: () -> List<Reference>)

    class Reference(val name: String, val shape: GlyphMask, val code: Int)

    /** What a picture was read as: the closest of Maps' own, how close, and how close the closest one
     *  meaning another turn is. [code]: the hub's maneuver code; null when it is not clearly one of
     *  them, 0 when it is one the glass has no arrow for. */
    class Seen(val code: Int?, val name: String, val score: Double, val other: Double)

    private class Refs(val pkg: String, val version: Long, val shapes: List<Reference>)

    private var refs: Refs? = null

    /** Null when there is nothing to compare. Slow the first time: never on a binder thread. */
    fun read(pkg: String, picture: Bitmap): Seen? {
        val mask = shape(picture.argb(), picture.width, picture.height) ?: return null
        val seen = refs?.takeIf { it.pkg == pkg }?.let { match(mask, it.shapes) }
        if (seen?.code != null) return seen
        // Not recognised: Maps may have been updated since its pictures were read.
        val loaded = load(pkg) ?: return null
        if (refs?.let { it.pkg == pkg && it.version == loaded.version } == true) return seen
        val fresh = loaded.references()
        refs = Refs(pkg, loaded.version, fresh)
        return match(mask, fresh)
    }

    companion object {
        const val GRID = 24
        const val MIRRORED = " mirrored"
        private const val SAMPLES = 6
        private const val RENDER_PX = 192
        private const val MIN_ALPHA = 24
        private const val MAX_SVG_BYTES = 16 * 1024
        /** In 25.16 a turn reaches 0.9 with its own picture and 0.51 at most with another turn's. */
        private const val MIN_SCORE = 0.70
        /** How far a picture meaning another turn must stay behind. */
        private const val MIN_LEAD = 0.15

        /** A picture's code as it is and mirrored. */
        private val RAW: Map<String, Pair<Int, Int>> = mapOf(
            "ic_straight" to (NavManeuverCodes.GAODE_STRAIGHT to NavManeuverCodes.GAODE_STRAIGHT),
            "ic_depart" to (NavManeuverCodes.GAODE_STRAIGHT to NavManeuverCodes.GAODE_STRAIGHT),
            "ic_place" to (NavManeuverCodes.GAODE_ARRIVE to NavManeuverCodes.GAODE_ARRIVE),
            "ic_arrive_right" to (NavManeuverCodes.GAODE_ARRIVE to NavManeuverCodes.GAODE_ARRIVE),
            "ic_turn_right" to (NavManeuverCodes.GAODE_RIGHT to NavManeuverCodes.GAODE_LEFT),
            "ic_turn_slight_right" to (NavManeuverCodes.GAODE_SLIGHT_RIGHT to NavManeuverCodes.GAODE_SLIGHT_LEFT),
            "ic_turn_sharp_right" to (NavManeuverCodes.GAODE_HARD_RIGHT to NavManeuverCodes.GAODE_HARD_LEFT),
            // A way off the road and a fork.
            "ic_merge_right" to (NavManeuverCodes.GAODE_SLIGHT_RIGHT to NavManeuverCodes.GAODE_SLIGHT_LEFT),
            "ic_merge_slight_right" to (NavManeuverCodes.GAODE_SLIGHT_RIGHT to NavManeuverCodes.GAODE_SLIGHT_LEFT),
            "ic_u_turn" to (NavManeuverCodes.GAODE_UTURN to NavManeuverCodes.GAODE_UTURN_RIGHT),
            // No side in the picture; a roundabout's exit number is not in it either.
            "ic_merge" to (0 to 0),
            "ic_roundabout_exit" to (0 to 0),
            // Drawn for driving on the right; mirrored, for driving on the left.
        ) + Roundabouts.ENDS.associate { "ic_roundabout$it" to (Roundabouts.code(it, clockwise = false) to Roundabouts.code(Roundabouts.mirrored(it), clockwise = true)) }

        private val DRAWN: Map<String, Int> = drawn()

        /** The maneuver_* drawables. */
        private fun drawn(): Map<String, Int> {
            val names = HashMap<String, Int>()
            for (name in listOf("straight", "depart", "name_change")) names[name] = NavManeuverCodes.GAODE_STRAIGHT
            for (name in listOf("merge", "merge_left", "merge_right", "roundabout_exit_cw", "roundabout_exit_ccw")) names[name] = 0
            for (end in listOf("", "_left", "_right", "_straight")) names["destination$end"] = NavManeuverCodes.GAODE_ARRIVE
            for (way in listOf("cw", "ccw")) {
                for (end in Roundabouts.ENDS) {
                    val name = if (end == "_left" || end == "_right") "_normal$end" else end
                    names["roundabout_enter_and_exit_$way$name"] = Roundabouts.code(end, clockwise = way == "cw")
                }
                names["roundabout_enter_$way"] = Roundabouts.code("", clockwise = way == "cw")
            }
            for ((bend, left, right) in listOf(
                Triple("normal", NavManeuverCodes.GAODE_LEFT, NavManeuverCodes.GAODE_RIGHT),
                Triple("slight", NavManeuverCodes.GAODE_SLIGHT_LEFT, NavManeuverCodes.GAODE_SLIGHT_RIGHT),
                Triple("keep", NavManeuverCodes.GAODE_SLIGHT_LEFT, NavManeuverCodes.GAODE_SLIGHT_RIGHT),
                Triple("sharp", NavManeuverCodes.GAODE_HARD_LEFT, NavManeuverCodes.GAODE_HARD_RIGHT),
                Triple("u_turn", NavManeuverCodes.GAODE_UTURN, NavManeuverCodes.GAODE_UTURN_RIGHT),
            )) for (road in listOf("turn_", "on_ramp_", "off_ramp_", "")) {
                names["$road${bend}_left"] = left
                names["$road${bend}_right"] = right
            }
            // An exit is drawn beside the road it leaves: the same picture as ic_merge_right.
            for (name in listOf("fork", "off_ramp_normal")) {
                names["${name}_left"] = NavManeuverCodes.GAODE_SLIGHT_LEFT
                names["${name}_right"] = NavManeuverCodes.GAODE_SLIGHT_RIGHT
            }
            return names.mapKeys { "maneuver_${it.key}" }
        }

        /** The best picture; its code only when it is close and every picture meaning something else
         *  is clearly further away. */
        internal fun match(mask: GlyphMask, refs: List<Reference>): Seen? {
            val scored = refs.map { GlyphMatcher.score(mask, it.shape) to it }
            val (best, ref) = scored.maxByOrNull { it.first } ?: return null
            val other = scored.filter { Roundabouts.exit(it.second.code) != Roundabouts.exit(ref.code) }.maxOfOrNull { it.first } ?: 0.0
            return Seen(ref.code.takeIf { best >= MIN_SCORE && best - other >= MIN_LEAD }, ref.name, best, other)
        }

        /** The picture alone, cut out of its margins and centred: any size, colour and padding. */
        internal fun shape(pixels: IntArray, width: Int, height: Int, grid: Int = GRID): GlyphMask? {
            if (width < GRID || height < GRID || pixels.size < width * height) return null
            val ink = ink(pixels, width, height)
            var left = width; var right = -1; var top = height; var bottom = -1
            for (y in 0 until height) for (x in 0 until width) if (ink[y * width + x] > MIN_ALPHA) {
                left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y)
            }
            if (right < 0) return null
            val size = max(right - left, bottom - top) + 1.0
            val x0 = (left + right + 1 - size) / 2
            val y0 = (top + bottom + 1 - size) / 2
            val step = size / (grid * SAMPLES)
            val sums = IntArray(grid * grid)
            for (j in 0 until grid * SAMPLES) for (i in 0 until grid * SAMPLES) {
                val x = (x0 + (i + 0.5) * step).toInt(); val y = (y0 + (j + 0.5) * step).toInt()
                if (x in left..right && y in top..bottom) sums[j / SAMPLES * grid + i / SAMPLES] += ink[y * width + x]
            }
            return GlyphMask(IntArray(sums.size) { sums[it] / (SAMPLES * SAMPLES) })
        }

        /** 0..255 per pixel. Maps draws one colour on nothing; on a filled tile, what differs from it. */
        private fun ink(pixels: IntArray, width: Int, height: Int): IntArray {
            val corners = listOf(0, width - 1, (height - 1) * width, width * height - 1).map { pixels[it] }
            if (corners.any { it ushr 24 < 128 }) return IntArray(width * height) { pixels[it] ushr 24 }
            val tile = corners[0]
            return IntArray(width * height) { i ->
                listOf(16, 8, 0).maxOf { s -> abs((pixels[i] shr s and 0xFF) - (tile shr s and 0xFF)) }
            }
        }

        /** Reads the pictures of the Maps app installed as [pkg]; null when it is not. */
        internal fun installed(context: Context, pkg: String): Loaded? = runCatching {
            @Suppress("DEPRECATION")
            val version = context.packageManager.getPackageInfo(pkg, 0).lastUpdateTime
            Loaded(version) { references(context.packageManager.getResourcesForApplication(pkg), pkg) }
        }.getOrNull()

        @Suppress("DiscouragedApi") // another app's resources have no R class here
        internal fun references(res: Resources, pkg: String): List<Reference> {
            fun id(name: String, type: String) = res.getIdentifier(name, type, pkg).takeIf { it != 0 }
            val drawn = DRAWN.mapNotNull { (name, code) ->
                reference(name, code) {
                    id(name, "drawable")?.let { res.getDrawable(it, null) }?.apply { setBounds(0, 0, RENDER_PX, RENDER_PX) }?.draw(it)
                }
            }
            return drawn + RAW.flatMap { (name, codes) ->
                val svg = id(name, "raw")?.let { runCatching { small(res, it) }.getOrNull() }
                if (svg == null) emptyList() else listOfNotNull(
                    reference(name, codes.first) { MapsSvg.draw(svg, it) },
                    reference("$name$MIRRORED", codes.second) {
                        it.scale(-1f, 1f, RENDER_PX / 2f, 0f)
                        MapsSvg.draw(svg, it)
                    },
                )
            }
        }

        /** One of the raw pictures as Maps draws it, mirrored when [name] says so; null when there is none. */
        @Suppress("DiscouragedApi")
        internal fun picture(res: Resources, pkg: String, name: String): Bitmap? = runCatching {
            val id = res.getIdentifier(name.removeSuffix(MIRRORED), "raw", pkg).takeIf { it != 0 } ?: return null
            val svg = small(res, id) ?: return null
            Bitmap.createBitmap(RENDER_PX, RENDER_PX, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                if (name.endsWith(MIRRORED)) canvas.scale(-1f, 1f, RENDER_PX / 2f, 0f)
                MapsSvg.draw(svg, canvas)
            }
        }.getOrNull()

        /** Maps' own are under 1 KB; anything large is not one of them. */
        private fun small(res: Resources, id: Int): String? = res.openRawResource(id).use { file ->
            val bytes = ByteArray(MAX_SVG_BYTES + 1)
            var size = 0
            while (size < bytes.size) {
                val read = file.read(bytes, size, bytes.size - size)
                if (read < 0) break
                size += read
            }
            if (size > MAX_SVG_BYTES) null else String(bytes, 0, size)
        }

        private fun reference(name: String, code: Int, draw: (Canvas) -> Unit): Reference? = runCatching {
            val bitmap = Bitmap.createBitmap(RENDER_PX, RENDER_PX, Bitmap.Config.ARGB_8888)
            draw(Canvas(bitmap))
            shape(bitmap.argb(), RENDER_PX, RENDER_PX)?.let { Reference(name, it, code) }
        }.getOrNull()
    }
}
