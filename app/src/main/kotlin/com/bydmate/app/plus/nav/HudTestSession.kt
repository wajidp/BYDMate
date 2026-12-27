package com.bydmate.app.plus.nav

import java.util.concurrent.ConcurrentHashMap

/** One parked test the owner walks through: each screen stays on the glass until it is answered. */
internal class HudTestSession(val screens: List<HudTestScreen>) {
    enum class Answer(val letter: Char) { CORRECT('C'), WRONG('W'), NOTHING('N') }

    private val answers = ConcurrentHashMap<Int, Answer>()
    @Volatile private var stopped = false

    init {
        screens.forEachIndexed { i, screen ->
            screen.shownMs = WAIT_MS
            // One left without an answer for so long: nobody is there, the rest is not shown.
            screen.done = { stopped || answers.containsKey(i) || (i > 0 && !answers.containsKey(i - 1)) }
        }
    }

    /** The first answer counts: a double tap must not reach the next screen. */
    fun answer(index: Int, answer: Answer) {
        if (index in screens.indices) answers.putIfAbsent(index, answer)
    }

    fun stop() {
        stopped = true
    }

    /** Null when nothing was answered. */
    fun result(way: Int): HudTestResult? =
        if (answers.isEmpty()) null else HudTestResult(way, String(CharArray(screens.size) { answers[it]?.letter ?: SKIPPED }))

    companion object {
        const val WAIT_MS = 180_000L
        const val SKIPPED = '-'
    }
}

/** The HUD method it ran with and one letter for each screen. */
internal class HudTestResult(val way: Int, private val letters: String) {

    /** The numbers of the screens answered so, as in "3, 12"; "-" for none. */
    fun numbers(answer: HudTestSession.Answer): String =
        letters.indices.filter { letters[it] == answer.letter }.joinToString { "${it + 1}" }.ifEmpty { "-" }

    /** How many were answered, as in "3/24". */
    val answered: String get() = "${letters.count { it != HudTestSession.SKIPPED }}/${letters.length}"

    fun save(): String = "$way $letters"

    companion object {
        fun read(saved: String?): HudTestResult? {
            val (way, letters) = saved?.split(' ')?.takeIf { it.size == 2 } ?: return null
            return way.toIntOrNull()?.let { HudTestResult(it, letters) }
        }
    }
}
