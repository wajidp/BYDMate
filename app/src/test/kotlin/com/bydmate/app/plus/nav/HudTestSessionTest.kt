package com.bydmate.app.plus.nav

import com.bydmate.app.plus.nav.HudTestSession.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HudTestSessionTest {
    private val session = HudTestSession(List(4) { HudTestScreen(101 + it, "$it") })
    private fun done(i: Int) = session.screens[i].done()

    @Test fun `each screen waits for its own answer, and the first one counts`() {
        assertFalse(done(0))
        session.answer(0, Answer.CORRECT)
        session.answer(0, Answer.WRONG)
        assertTrue(done(0))
        assertFalse(done(1))
        assertEquals("1", session.result(1)!!.numbers(Answer.CORRECT))
        assertEquals("-", session.result(1)!!.numbers(Answer.WRONG))
    }

    @Test fun `after a screen nobody answered the rest is not shown`() {
        session.answer(0, Answer.CORRECT)
        assertTrue(done(2))
        assertTrue(done(3))
    }

    @Test fun `stopped it keeps what was answered, and nothing when nothing was`() {
        assertNull(session.result(1))
        session.answer(0, Answer.WRONG)
        session.answer(1, Answer.NOTHING)
        session.stop()
        assertTrue((0..3).all(::done))
        val kept = HudTestResult.read(session.result(3)!!.save())!!
        assertEquals(3, kept.way)
        assertEquals("2/4", kept.answered)
        assertEquals("1", kept.numbers(Answer.WRONG))
        assertEquals("2", kept.numbers(Answer.NOTHING))
    }

    @Test fun `a damaged result is none`() {
        for (saved in listOf(null, "", "x CC", "1")) assertNull(HudTestResult.read(saved))
    }
}
