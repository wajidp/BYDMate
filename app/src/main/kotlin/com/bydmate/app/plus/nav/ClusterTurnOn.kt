package com.bydmate.app.plus.nav

import android.content.Context
import android.util.Log
import com.bydmate.app.data.vehicle.HelperClient
import com.bydmate.app.data.vehicle.HudSdkCall
import com.bydmate.app.diagnostics.Trace
import com.bydmate.app.diagnostics.TraceArea
import com.bydmate.app.helper.HelperBinderProtocol
import com.bydmate.app.hud.HudArming
import kotlinx.coroutines.CancellationException

/**
 * BYDMate+ trial, off by default: the instrument SDK's own turnOnNavi(), once per raised
 * status (a route) and only while [HudArming] holds the navigation status up (HUD methods 2 and 3). It may be what makes
 * the cluster's navigation card show turns. Not every firmware has the method. HudArming's disarm
 * closes the status (4) and puts the layout back at the route's end; there is no other undo.
 */
class ClusterTurnOn(
    private val helper: HelperClient,
    private val ready: suspend () -> Boolean,
    private val enabled: () -> Boolean,
) {
    internal var log: (String) -> Unit = { Log.i("ClusterTurnOn", it) }
    private var done = false

    /** Runs after every arm and re-check of a route; waits until [ready], then tries once. */
    suspend fun step() {
        if (done || !enabled()) return
        val result = try {
            if (!ready()) return
            done = true
            val reply = helper.hudSdk(HudSdkCall.TurnOnNavi)
            when (reply?.outcome) {
                null -> "no-answer"
                HelperBinderProtocol.HUD_NAVI_CALLED -> "called ret=${reply.sdkReturn}"
                HelperBinderProtocol.HUD_NAVI_ABSENT -> "absent"
                else -> "threw"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            "failed ${e.javaClass.simpleName}"
        }
        log("turnOnNavi $result")
        Trace.event(TraceArea.HUD, "turn-on-navi", "result" to result)
    }

    /** The route is over: the next one may call again. */
    fun reset() {
        done = false
    }
}

/** The one [arm]'s product session uses, switched in the HUD settings. */
internal fun clusterTurnOn(context: Context, helper: HelperClient, arm: HudArming): ClusterTurnOn {
    val prefs = context.getSharedPreferences(NavigatorFeed.PREFS, Context.MODE_PRIVATE)
    return ClusterTurnOn(helper, { mayTurnOn(arm.readStatus(), arm.asFound) }) { prefs.getBoolean(NavigatorFeed.KEY_TURN_ON, false) }
}

/** The car reads the navigation status as up, the cluster is not fullscreen (rear camera), and the
 *  layout found before the route is known: the call may move it, and only a known one is put back. */
internal fun mayTurnOn(s: HudArming.Status, asFound: Int?): Boolean =
    s.navi.value in HudArming.NAVI_HELD && asFound != null &&
        s.cluster.value.let { it != null && it != HudArming.CLUSTER_FULLSCREEN }
