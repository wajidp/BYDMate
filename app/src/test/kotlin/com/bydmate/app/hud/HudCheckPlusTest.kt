package com.bydmate.app.hud

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.bydmate.app.data.vehicle.BatchReadItem
import com.bydmate.app.data.vehicle.HelperBootstrap
import com.bydmate.app.data.vehicle.HelperClient
import com.bydmate.app.data.vehicle.HudNaviReply
import com.bydmate.app.helper.HelperBinderProtocol
import com.bydmate.app.plus.nav.HudTestScreen
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** BYDMate+'s screens in place of the HUD check's four steps; [HudCheckTest] covers the check itself. */
@RunWith(RobolectricTestRunner::class)
class HudCheckPlusTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun clear() {
        context.getSharedPreferences(HudController.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }

    private class Setup(
        val check: HudCheck, val controller: HudController, val bridge: HudSomeIpBridge, val calls: List<String>,
    )

    /** The car at rest, HUD layout 1, no navigation; every write lands in [Setup.calls]. */
    private fun setup(guided: Boolean = false, gateway: Boolean = true, speed: () -> Int = { 0 }): Setup {
        val state = mutableMapOf(HudArming.NAVI to 4, HudArming.SCREEN to 1)
        val calls = mutableListOf<String>()
        val helper = mockk<HelperClient>(relaxed = true)
        coEvery { helper.readBatch(any()) } answers { firstArg<List<BatchReadItem>>().map { 0 to (state[it.dev to it.fid] ?: 0) } }
        coEvery { helper.writeStatus(any(), any(), any(), any()) } answers {
            calls += "set ${arg<Int>(0)}/${arg<Int>(1)}=${arg<Int>(2)}"
            state[arg<Int>(0) to arg<Int>(1)] = arg(2)
            1
        }
        coEvery { helper.writeBufferStatus(any(), any(), any()) } answers { calls += "buf ${arg<Int>(1)}"; 0 }
        coEvery { helper.hudNaviStatus(any()) } answers {
            val status = firstArg<Int>()
            if (status != HelperBinderProtocol.HUD_NAVI_PROBE) {
                calls += "sdk $status"
                state[HudArming.NAVI] = status
            }
            HudNaviReply(HelperBinderProtocol.HUD_NAVI_CALLED, 0)
        }
        val bridge = mockk<HudSomeIpBridge>(relaxed = true)
        coEvery { bridge.bind() } returns true
        every { bridge.startService(any()) } returns 0
        every { bridge.fireEvent(any(), any()) } returns 0
        val bootstrap = mockk<HelperBootstrap>()
        coEvery { bootstrap.ensureRunning() } returns true
        val controller = HudController(context, helper, bootstrap)
        val check = HudCheck(context, helper, bootstrap, controller).apply {
            bridgeFactory = { bridge }
            gatewayPresent = { gateway }
            guidanceActive = { guided }
            speedKmh = { speed() }
            log = {}
        }
        return Setup(check, controller, bridge, calls)
    }

    private val screens = listOf(HudTestScreen(111, "TEST 1", sign = byteArrayOf(1), limit = 80), HudTestScreen(222, "TEST 2", eta = "18:42"))

    @Test fun `BYDMate+ screens are sent as they are, write no CAN field and ask no question`() = runTest {
        val frames = mutableListOf<ByteArray>()
        val s = setup()
        s.controller.setMode(HudController.MODE_GLASS_ONLY)
        every { s.bridge.fireEvent(HudSomeIpBridge.TOPIC_NAVI, capture(frames)) } returns 0
        s.check.plusScreens = screens
        assertEquals(2, s.check.stepCount)
        s.check.run()
        val arrow = HudIconLoader.iconFor(2)
        val first = HudProtobufBuilder.buildFrameSafe(2, 111, "TEST 1", null, 0, 80, arrow, byteArrayOf(1))
        val second = HudProtobufBuilder.buildFrameSafe(2, 222, "TEST 2", "18:42", 0, 0, arrow, null)
        assertTrue(frames.take(67).all { it.contentEquals(first) })
        assertTrue(frames.drop(68).take(67).all { it.contentEquals(second) })
        assertEquals("a clear frame after each and one at the end", 67 + 67 + 3, frames.size)
        assertEquals(emptyList<String>(), s.calls)
        assertEquals(HudCheck.State.Done, s.check.state.value)
        assertFalse(s.check.askAnswer.value)
        assertFalse(s.controller.armingPaused)
    }

    @Test fun `a BYDMate+ screen shows its own turn for its own time`() = runTest {
        val frames = mutableListOf<ByteArray>()
        val s = setup()
        s.controller.setMode(HudController.MODE_GLASS_ONLY)
        every { s.bridge.fireEvent(HudSomeIpBridge.TOPIC_NAVI, capture(frames)) } returns 0
        s.check.plusScreens = listOf(
            HudTestScreen(101, "1 LEFT", turn = 1, picture = byteArrayOf(7), shownMs = 6_000L),
            HudTestScreen(102, "2 ROUND EXIT 2", turn = 26, shownMs = 6_000L),
        )
        s.check.run()
        val left = HudProtobufBuilder.buildFrameSafe(1, 101, "1 LEFT", null, 0, 0, byteArrayOf(7), null)
        val exit = HudProtobufBuilder.buildFrameSafe(26, 102, "2 ROUND EXIT 2", null, 0, 0, HudIconLoader.iconFor(26), null)
        assertEquals(20 + 20 + 3, frames.size)
        assertTrue(frames.take(20).all { it.contentEquals(left) })
        assertTrue(frames.drop(21).take(20).all { it.contentEquals(exit) })
    }

    @Test fun `BYDMate+ screens raise the status only as the chosen way does, and put it back`() = runTest {
        val s = setup()
        s.controller.setMode(HudController.MODE_NAVI_STATUS)
        s.check.plusScreens = screens
        s.check.run()
        assertEquals(
            listOf("sdk 2", "set 1023/1276174357=3", "set 1014/1083203624=1", "set 1014/1262485592=1",
                "sdk 4", "set 1023/1276174357=1", "set 1014/1083203624=0", "set 1014/1262485592=0"),
            s.calls,
        )
    }

    @Test fun `BYDMate+ screens are refused under a route and while moving`() = runTest {
        listOf(setup(guided = true), setup(speed = { 6 })).forEach { s ->
            s.check.plusScreens = screens
            s.check.run()
            assertTrue(s.check.state.value is HudCheck.State.Refused)
            verify(exactly = 0) { s.bridge.fireEvent(any(), any()) }
        }
    }

    @Test fun `moving off before the status is raised writes nothing to the car`() = runTest {
        var looks = 0
        val s = setup(speed = { if (looks++ == 0) 0 else 20 })
        s.controller.setMode(HudController.MODE_NAVI_STATUS)
        s.check.plusScreens = screens
        s.check.run()
        assertEquals(HudCheck.State.Refused(HudCheck.Refusal.MOVING), s.check.state.value)
        assertEquals(emptyList<String>(), s.calls)
    }

    @Test fun `moving off under a screen puts the status back`() = runTest {
        var looks = 0
        val s = setup(speed = { if (looks++ < 10) 0 else 20 })
        s.controller.setMode(HudController.MODE_NAVI_STATUS)
        s.check.plusScreens = screens
        s.check.run()
        assertEquals(HudCheck.State.Refused(HudCheck.Refusal.MOVING), s.check.state.value)
        assertEquals("sdk 2", s.calls.first())
        assertTrue("sdk 4" in s.calls)
        assertEquals("set 1014/1262485592=0", s.calls.last())
    }

    @Test fun `without the gateway it says so instead of finishing`() = runTest {
        val s = setup(gateway = false)
        s.controller.setMode(HudController.MODE_NAVI_STATUS)
        s.check.plusScreens = screens
        s.check.run()
        assertEquals(HudCheck.State.Refused(HudCheck.Refusal.NO_LINK), s.check.state.value)
        assertEquals(emptyList<String>(), s.calls)
    }
}
