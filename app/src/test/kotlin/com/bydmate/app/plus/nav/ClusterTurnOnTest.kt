package com.bydmate.app.plus.nav

import com.bydmate.app.data.vehicle.HelperClient
import com.bydmate.app.data.vehicle.HudNaviReply
import com.bydmate.app.data.vehicle.HudSdkCall
import com.bydmate.app.helper.HelperBinderProtocol
import com.bydmate.app.hud.HudArming
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClusterTurnOnTest {

    private val helper: HelperClient = mockk()
    private var on = true
    private var ready = true
    private val lines = mutableListOf<String>()
    private val turnOn = ClusterTurnOn(helper, { ready }, { on }).apply { log = { lines += it } }

    private fun answers(reply: HudNaviReply?) = coEvery { helper.hudSdk(HudSdkCall.TurnOnNavi) } returns reply

    @Test fun `once per route, and nothing else is sent`() = runTest {
        answers(HudNaviReply(HelperBinderProtocol.HUD_NAVI_CALLED, 0))
        repeat(3) { turnOn.step() }
        coVerify(exactly = 1) { helper.hudSdk(HudSdkCall.TurnOnNavi) }
        turnOn.reset()
        turnOn.step()
        coVerify(exactly = 2) { helper.hudSdk(HudSdkCall.TurnOnNavi) }
        confirmVerified(helper)
        assertEquals("turnOnNavi called ret=0", lines.first())
    }

    @Test fun `off sends nothing, switched on mid-route it does`() = runTest {
        answers(HudNaviReply(HelperBinderProtocol.HUD_NAVI_CALLED, 0))
        on = false
        turnOn.step()
        confirmVerified(helper)
        on = true
        turnOn.step()
        coVerify(exactly = 1) { helper.hudSdk(any()) }
    }

    @Test fun `waits until ready without using up its try`() = runTest {
        answers(HudNaviReply(HelperBinderProtocol.HUD_NAVI_CALLED, 0))
        ready = false
        turnOn.step()
        confirmVerified(helper)
        ready = true
        turnOn.step()
        coVerify(exactly = 1) { helper.hudSdk(any()) }
    }

    @Test fun `ready only with the status up, a free cluster and a layout to put back`() {
        fun status(navi: Int?, cluster: Int?) = HudArming.Status(read(navi), HudArming.FidRead(0, 3), read(cluster))
        assertTrue(mayTurnOn(status(2, 0), 1))
        assertTrue(mayTurnOn(status(621, 0), 1))
        assertFalse("refused", mayTurnOn(status(4, 0), 1))
        assertFalse(mayTurnOn(status(null, 0), 1))
        assertFalse(mayTurnOn(status(2, HudArming.CLUSTER_FULLSCREEN), 1))
        assertFalse(mayTurnOn(status(2, null), 1))
        assertFalse(mayTurnOn(status(2, 0), null))
    }

    private fun read(v: Int?) = if (v == null) HudArming.FidRead(null) else HudArming.FidRead(0, v)

    @Test fun `a firmware without it, a dead daemon and a throw are said once and never escape`() = runTest {
        listOf<Pair<HudNaviReply?, String>>(
            HudNaviReply(HelperBinderProtocol.HUD_NAVI_ABSENT, 0) to "turnOnNavi absent",
            HudNaviReply(HelperBinderProtocol.HUD_NAVI_THREW, 0) to "turnOnNavi threw",
            null to "turnOnNavi no-answer",
        ).forEach { (reply, line) ->
            answers(reply)
            turnOn.reset()
            lines.clear()
            repeat(2) { turnOn.step() }
            assertEquals(listOf(line), lines)
        }
        coEvery { helper.hudSdk(any()) } throws IllegalStateException("x")
        turnOn.reset()
        lines.clear()
        repeat(2) { turnOn.step() }
        assertEquals(listOf("turnOnNavi failed IllegalStateException"), lines)
    }
}
