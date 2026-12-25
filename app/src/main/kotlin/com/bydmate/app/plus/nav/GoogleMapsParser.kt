package com.bydmate.app.plus.nav

import com.bydmate.app.navdata.NavGuidance
import com.bydmate.app.navdata.NavManeuverCodes

/** Google Maps' English navigation notification to one [NavPost]. Its layout is not documented and
 *  has changed before, so the distance and the instruction are looked for in both lines. In 25.16
 *  the title is the distance, the text mostly just the street, and the turn only in the picture:
 *  the words give an arrow when they name the turn plainly and the picture does not contradict. Pure. */
object GoogleMapsParser {
    private const val DISTANCE = """\d+(?:[.,]\d+)*\s*(?:km|mi|yd|ft|m)\b"""
    private val DISTANCE_RE = Regex(DISTANCE, RegexOption.IGNORE_CASE)
    private val STEP_RE = Regex("""^($DISTANCE)(?:\s+[-–—·•]\s+(.+))?$""", RegexOption.IGNORE_CASE)
    private val SEPARATOR_RE = Regex("""\s+[-–—·•]\s+""")
    private val THOUSANDS_RE = Regex("""(\d),(\d{3})(?!\d)""")
    private val DURATION_RE = Regex("""\d+\s*(?:h|hr|hrs|min|mins)\b""", RegexOption.IGNORE_CASE)
    private val ETA_RE = Regex("""\bETA\b|\b\d{1,2}[:.]\d{2}\b|\b\d{1,2}\s*[ap]\.?m\b""", RegexOption.IGNORE_CASE)
    /** "In 200 m, turn left" and "Turn left in 200 m". */
    private val DISTANCE_FIRST_RE = Regex("""^in\s+($DISTANCE),?\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val DISTANCE_LAST_RE = Regex("""^(.+?),?\s+in\s+($DISTANCE)$""", RegexOption.IGNORE_CASE)
    /** How an instruction starts; "Bear Creek Rd" or "Exit Rd" is a street. */
    private val INSTRUCTION_RE = Regex(
        """^(?:(?:turn|continue|arrive(?!\s+(?:(?:at|by|in)\s+)?\d)|at\s+the)\b|(?:keep|bear)\s+(?:left|right|straight)\b|make\s+a\b|""" +
            """take\s+(?:the|exit|a)\b|merge\s+(?:onto|left|right|toward)|(?:exit|enter)\s+the\b|""" +
            """use\s+(?:the|any)\b|(?:slight|sharp)\s+(?:left|right)\b|""" +
            """head\s+(?:north|south|east|west|toward|straight)|u-turn\b)""",
        RegexOption.IGNORE_CASE,
    )
    /** The lane's side says nothing about the turn's. */
    private val LANES_RE = Regex("""^use\s.*?\blanes?\s+to\s+""", RegexOption.IGNORE_CASE)
    /** Where the turn ends and a name, a place or the step after it begins. */
    private val TURN_END_RE = Regex(
        """,?\s(?:then|to|into|before|after|onto|on(?!\s+the\s+(?:left|right)\b)|towards?|at|for|in|and)\s""",
        RegexOption.IGNORE_CASE,
    )
    private val NAME_RE = Regex("""\s(?:onto|on|towards?)\s""", RegexOption.IGNORE_CASE)
    private val ROUNDABOUT_RE = Regex("""^(?:at\s+the|enter\s+the|take\s+the\s.*\bexit\s+at\s+the)\s+roundabout\b""", RegexOption.IGNORE_CASE)
    /** "At the end of the ramp, ...": where the turn is, not what it is. */
    private val PLACE_RE = Regex("""^at\s+the\s[^,]*,\s+""", RegexOption.IGNORE_CASE)
    /** A step after the name, or a road that is itself a way off. */
    private val NEXT_STEP_RE = Regex(
        """(?:,|\s(?:then|and))\s.*\b(?:turn|take|exit|keep)\b|\bonto\s+the\s+(?:ramp|exit)\b""", RegexOption.IGNORE_CASE)
    /** Words that take a "continue" off the road. */
    private val LEAVES_RE = Regex("""\b(?:left|right|turn|exit|ramp|fork)\b""", RegexOption.IGNORE_CASE)
    private val TOWARD_RE = Regex("""^towards?\s+""", RegexOption.IGNORE_CASE)
    private const val LEFT = -1
    private const val RIGHT = -2
    private const val UTURN = -3
    private const val ROUNDABOUT = -4
    private val ROUNDABOUT_EXITS = NavManeuverCodes.GAODE_ROUNDABOUT_EXIT..NavManeuverCodes.GAODE_ROUNDABOUT_EXIT + 10
    private val WAITING = listOf("rerouting", "recalculating", "starting navigation", "searching for gps", "gps signal", "waiting for",
        "data connection lost")
    private val ARRIVED = listOf("arrived", "you have arrived", "you've arrived", "you’ve arrived")

    /** [picture]: [GoogleManeuvers.code], 0 also for one it does not know; null = the post has none. */
    fun parse(title: String?, text: String?, subText: String?, picture: Int? = null): NavPost {
        val line = distanceFirst(clean(text))
        // Rerouting and the end of the route come with no title, the words in the text.
        val head = distanceFirst(clean(title)).ifEmpty { line }
        return when {
            head.isEmpty() -> NavPost.Unreadable
            WAITING.any { head.startsWith(it, ignoreCase = true) } -> NavPost.Blank
            ARRIVED.any { head.startsWith(it, ignoreCase = true) } -> NavPost.Ended
            else -> step(head, line, subText, picture)
        }
    }

    private fun distanceFirst(line: String): String {
        val first = DISTANCE_FIRST_RE.find(line)?.destructured?.let { (distance, words) -> distance to words }
        val last = DISTANCE_LAST_RE.find(line)?.destructured?.let { (words, distance) -> distance to words }
        val (distance, words) = first ?: last ?: return line
        return if (INSTRUCTION_RE.containsMatchIn(words)) "$distance - $words" else line
    }

    private fun step(head: String, line: String, subText: String?, picture: Int?): NavPost {
        val step = stepDistance(head)
        val rest = if (step == null) head else step.groupValues[2]
        val instruction = listOf(rest, line).firstOrNull(INSTRUCTION_RE::containsMatchIn)
        if (step == null && instruction != rest) return NavPost.Unreadable
        // Without a distance the glass would show the turn at its smallest, 11 m.
        val distance = (step ?: stepDistance(line))?.groupValues?.get(1) ?: return NavPost.Blank
        val name = listOf(rest, line).firstOrNull { it.isNotEmpty() && it != instruction && !DISTANCE_RE.containsMatchIn(it) && !ETA_RE.containsMatchIn(it) }
        val (seconds, metres) = remaining(subText)
        return NavPost.Guiding(NavGuidance(
            maneuverGaode = together(instruction?.let(::code) ?: 0, picture),
            distanceMeters = VelaText.remaining(" · $distance").second,
            road = instruction?.let(VelaText::street).orEmpty().ifEmpty { name.orEmpty().replace(TOWARD_RE, "") },
            etaSeconds = seconds,
            totalDistMeters = metres,
            maneuverRaw = "words=" + (if (instruction == null) "none" else "turn side=${VelaText.side(turn(instruction))}") +
                " picture=${picture ?: "none"}",
        ))
    }

    /** A line that starts with the distance to the turn; "3.4 km · 12 min" is the rest of the trip. */
    private fun stepDistance(line: String): MatchResult? =
        STEP_RE.find(line)?.takeIf { !DURATION_RE.containsMatchIn(it.groupValues[2]) && !ETA_RE.containsMatchIn(it.groupValues[2]) }

    /** The picture is exact about the turn, the words about a roundabout's exit; 0 when they
     *  contradict each other. "Continue" is said of a fork too, so a picture must confirm it. */
    private fun together(words: Int, picture: Int?): Int = when {
        picture == null || picture == 0 && words != NavManeuverCodes.GAODE_STRAIGHT -> words
        words == 0 || words == NavManeuverCodes.GAODE_STRAIGHT -> picture
        group(words) != group(picture) -> 0
        group(words) == ROUNDABOUT -> words
        else -> picture
    }

    private fun group(code: Int): Int = when (code) {
        NavManeuverCodes.GAODE_LEFT, NavManeuverCodes.GAODE_SLIGHT_LEFT, NavManeuverCodes.GAODE_HARD_LEFT -> LEFT
        NavManeuverCodes.GAODE_RIGHT, NavManeuverCodes.GAODE_SLIGHT_RIGHT, NavManeuverCodes.GAODE_HARD_RIGHT -> RIGHT
        NavManeuverCodes.GAODE_UTURN, NavManeuverCodes.GAODE_UTURN_RIGHT -> UTURN
        NavManeuverCodes.GAODE_ROUNDABOUT_ENTER, in ROUNDABOUT_EXITS -> ROUNDABOUT
        else -> code
    }

    /** 0 when the words do not name one plain turn. */
    private fun code(instruction: String): Int {
        val own = instruction.replace(LANES_RE, "")
        if (ROUNDABOUT_RE.containsMatchIn(own)) return VelaText.roundaboutCode(own.split(NAME_RE, limit = 2)[0])
        val turn = turn(instruction)
        if (turn.startsWith("use", ignoreCase = true) || "roundabout" in turn.lowercase()) return 0
        val code = VelaText.turnCode(turn)
        val leaves = LEAVES_RE.containsMatchIn(own.split(NAME_RE, limit = 2)[0]) || NEXT_STEP_RE.containsMatchIn(own)
        return if (code == NavManeuverCodes.GAODE_STRAIGHT && leaves) 0 else code
    }

    /** The first turn alone, without lane advice, names and later steps. */
    private fun turn(instruction: String): String =
        instruction.replace(LANES_RE, "").replace(PLACE_RE, "").split(TURN_END_RE, limit = 2)[0]

    /** Remaining seconds and metres in whatever order Google puts them; 0 = unknown. */
    private fun remaining(raw: String?): Pair<Int, Int> {
        val parts = clean(raw).split(SEPARATOR_RE)
        val time = parts.firstOrNull(DURATION_RE::containsMatchIn).orEmpty()
        val distance = parts.firstOrNull { DISTANCE_RE.containsMatchIn(it) }.orEmpty()
        return VelaText.remaining("$time · $distance")
    }

    /** Plain spaces, and no separator inside a number's thousands. */
    private fun clean(raw: String?): String =
        raw.orEmpty().replace('\u00a0', ' ').replace('\u202f', ' ').replace(THOUSANDS_RE, "$1$2").trim()
}
