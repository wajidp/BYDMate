package com.bydmate.app.plus.nav

import com.bydmate.app.navdata.NavManeuverCodes
import kotlin.math.roundToInt

/** The side an instruction names; NONE also when it names both. */
enum class TurnSide { LEFT, RIGHT, NONE }

/** What Vela's notification title says. */
sealed interface VelaTitle {
    /** The next step; [distanceMeters] 0 = the title gives none. */
    data class Step(val distanceMeters: Int, val instruction: String) : VelaTitle

    /** A route is on but there is no turn to show: rerouting, no signal, just started. */
    data object Blank : VelaTitle
    data object Arrived : VelaTitle
}

/** Reads the English texts of Vela's navigation notification. Pure. */
object VelaText {
    private const val SEPARATOR = " · "
    private const val DISTANCE = """(\d+(?:[.,]\d+)?)\s*(km|mi|yd|ft|m)\b"""
    private val DISTANCE_RE = Regex(DISTANCE, RegexOption.IGNORE_CASE)
    private val STEP_RE = Regex("""^In\s+$DISTANCE$SEPARATOR(.+)$""", RegexOption.IGNORE_CASE)
    private val HOURS_RE = Regex("""(\d+)\s*h""", RegexOption.IGNORE_CASE)
    private val MINUTES_RE = Regex("""(\d+)\s*min""", RegexOption.IGNORE_CASE)
    private val ROAD_RE = Regex("""\b(?:onto|on(?!\s+the\s+(?:left|right)\b)|toward|arrive at)\s+(.+?)(?:\s+toward\s.*|,\s+the\s+\S+\s+exit)?$""", RegexOption.IGNORE_CASE)
    /** Where the turn words end and names begin. */
    private val NAME_START_RE = Regex("""\s(?:onto|on(?!\s+the\s+(?:left|right)\b)|toward|at)\s""", RegexOption.IGNORE_CASE)
    private val LEFT_RE = Regex("""\bleft\b""")
    private val RIGHT_RE = Regex("""\bright\b""")
    private val LEAVES_RE = Regex("""\b(?:left|right|turn|exit|ramp|fork|keep)\b""")
    private val EXIT_RE = Regex("""\b(\d+(?:st|nd|rd|th)|[a-z]+)\s+exit\b""", RegexOption.IGNORE_CASE)
    private val EXIT_WORDS = listOf(
        "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth",
    )
    private val GENTLE = listOf("slight", "keep", "bear", "fork", "ramp", "exit", "merge")

    /** Null for an empty title. */
    fun title(raw: String?): VelaTitle? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        if (s.equals("Arrived", ignoreCase = true)) return VelaTitle.Arrived
        if (s.equals("Navigating", ignoreCase = true) || s.startsWith("Rerouting", ignoreCase = true) ||
            s.startsWith("No signal", ignoreCase = true)
        ) return VelaTitle.Blank
        val step = STEP_RE.find(s) ?: return VelaTitle.Step(0, s)
        val (number, unit, instruction) = step.destructured
        return VelaTitle.Step(metres(number, unit), instruction.trim())
    }

    /** Remaining seconds and metres; 0 = unknown. Later parts may hold a stop's name. */
    fun remaining(raw: String?): Pair<Int, Int> {
        val parts = raw.orEmpty().split(SEPARATOR)
        val time = parts[0]
        val seconds = number(HOURS_RE, time) * 3600 + number(MINUTES_RE, time) * 60
        val distance = parts.getOrNull(1)?.let { DISTANCE_RE.find(it) }
        return seconds to (distance?.let { metres(it.groupValues[1], it.groupValues[2]) } ?: 0)
    }

    /** The road or place a step leads to; "" when it names none. */
    fun street(instruction: String): String =
        ROAD_RE.find(instruction)?.groupValues?.get(1)?.trim().orEmpty()

    fun side(instruction: String): TurnSide {
        val words = turnWords(instruction)
        val left = LEFT_RE.containsMatchIn(words)
        val right = RIGHT_RE.containsMatchIn(words)
        return when {
            left == right -> TurnSide.NONE
            left -> TurnSide.LEFT
            else -> TurnSide.RIGHT
        }
    }

    /** The ordinal exit, 1..10; a motorway's "exit 12" is not one. */
    fun roundaboutExit(instruction: String): Int? {
        val word = EXIT_RE.find(instruction)?.groupValues?.get(1)?.lowercase() ?: return null
        val n = word.takeWhile { it.isDigit() }.toIntOrNull() ?: (EXIT_WORDS.indexOf(word) + 1)
        return n.takeIf { it in 1..EXIT_WORDS.size }
    }

    /** The hub's maneuver code from the words alone; 0 = not recognised. */
    fun turnCode(instruction: String): Int {
        val all = instruction.lowercase()
        val words = turnWords(instruction)
        val side = side(instruction)
        val namesSide = LEFT_RE.containsMatchIn(words) || RIGHT_RE.containsMatchIn(words)
        return when {
            "roundabout" in all -> roundaboutCode(instruction)
            "u-turn" in words -> NavManeuverCodes.GAODE_UTURN
            side != TurnSide.NONE -> sideCode(words, side == TurnSide.LEFT)
            namesSide -> 0
            words.startsWith("arrive") -> NavManeuverCodes.GAODE_ARRIVE
            words.startsWith("continue") || words.startsWith("head") || "straight" in words ->
                NavManeuverCodes.GAODE_STRAIGHT
            else -> 0
        }
    }

    /** The words name a side, a turn or a way off the road: anything but driving straight on. */
    fun leavesRoad(instruction: String): Boolean = LEAVES_RE.containsMatchIn(turnWords(instruction))

    fun roundaboutCode(instruction: String): Int =
        roundaboutExit(instruction)?.let { NavManeuverCodes.GAODE_ROUNDABOUT_EXIT + it }
            ?: NavManeuverCodes.GAODE_ROUNDABOUT_ENTER

    private fun sideCode(words: String, left: Boolean): Int = when {
        "sharp" in words -> if (left) NavManeuverCodes.GAODE_HARD_LEFT else NavManeuverCodes.GAODE_HARD_RIGHT
        GENTLE.any { it in words } -> if (left) NavManeuverCodes.GAODE_SLIGHT_LEFT else NavManeuverCodes.GAODE_SLIGHT_RIGHT
        "turn" in words -> if (left) NavManeuverCodes.GAODE_LEFT else NavManeuverCodes.GAODE_RIGHT
        else -> 0
    }

    /** The instruction up to the first name, lowercased. */
    private fun turnWords(instruction: String): String =
        instruction.split(NAME_START_RE, limit = 2)[0].lowercase()

}

private fun number(re: Regex, s: String): Int = re.find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0

private fun metres(number: String, unit: String): Int {
    val n = number.replace(',', '.').toDoubleOrNull() ?: return 0
    val perUnit = when (unit.lowercase()) {
        "km" -> 1000.0
        "mi" -> 1609.344
        "yd" -> 0.9144
        "ft" -> 0.3048
        else -> 1.0
    }
    return (n * perUnit).roundToInt()
}
