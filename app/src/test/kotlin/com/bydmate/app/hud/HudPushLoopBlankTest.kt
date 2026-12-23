package com.bydmate.app.hud

import com.bydmate.app.navdata.NavGuidance
import com.bydmate.app.navdata.NavGuidanceHub
import com.bydmate.app.navdata.NavGuidanceHub.Owner.VELA
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A navigator that is rerouting has no turn: the glass must not show the 11 m floor (BYDMate+). */
@RunWith(RobolectricTestRunner::class)
class HudPushLoopBlankTest {

    private class FakeSink : HudEventSink {
        val frames = mutableListOf<ByteArray>()
        override fun fireEvent(topic: Long, payload: ByteArray): Int {
            frames.add(payload)
            return 0
        }
    }

    private val sink = FakeSink()
    private val loop = HudPushLoop(sink, nowMsProvider = { NOW })

    @Before fun reset() = NavGuidanceHub.reset()

    private fun guide() = NavGuidanceHub.updateFromNavigator(
        VELA, NavGuidance(maneuverGaode = 2, distanceMeters = 300, road = "Main St"), nowMs = NOW)

    private fun blank() = NavGuidanceHub.updateFromNavigator(VELA, NavGuidance(), blank = true, nowMs = NOW)

    @Test fun `a blank route sends one clear frame, not 11 m`() {
        guide()
        assertTrue(loop.tick(wasActive = false))
        blank()
        repeat(3) { assertTrue(loop.tick(wasActive = true)) }
        assertEquals(2, sink.frames.size)
        assertArrayEquals(HudProtobufBuilder.buildClearFrame(0), sink.frames[1])
    }

    @Test fun `guidance after a blank draws again, and the next blank clears again`() {
        guide()
        loop.tick(wasActive = false)
        blank()
        loop.tick(wasActive = true)
        guide()
        loop.tick(wasActive = true)
        assertEquals(3, sink.frames.size)
        assertArrayEquals(sink.frames[0], sink.frames[2])
        blank()
        loop.tick(wasActive = true)
        assertArrayEquals(HudProtobufBuilder.buildClearFrame(1), sink.frames[3])
    }

    @Test fun `a route that ends while blank stops the loop, and the next one starts drawn`() {
        blank()
        loop.tick(wasActive = false)
        NavGuidanceHub.endFromNavigator(VELA, NOW)
        assertFalse(loop.tick(wasActive = true))
        val before = sink.frames.size
        blank()
        assertTrue(loop.tick(wasActive = false))
        assertEquals(before + 1, sink.frames.size)
        assertArrayEquals(HudProtobufBuilder.buildClearFrame(2), sink.frames.last())
    }

    private companion object {
        const val NOW = 1_000L
    }
}
