package com.bydmate.app.plus.nav

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bydmate.app.R
import com.bydmate.app.cluster.ClusterEntryPoint
import com.bydmate.app.hud.HudCheck
import com.bydmate.app.hud.HudController
import com.bydmate.app.ui.settings.SettingActionRow
import com.bydmate.app.ui.settings.SettingHint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREFS = "plus_hud_tests"

@Composable
internal fun HudTurnTestRow() = HudTestRow(
    "turns", stringResource(R.string.plus_turn_test_title), stringResource(R.string.plus_turn_test_desc), HudTurnTest::screens,
)

@Composable
internal fun HudEtaTestRow() = HudTestRow(
    "eta", stringResource(R.string.plus_eta_test_title), stringResource(R.string.plus_eta_test_desc),
) { HudEtaTest.screens() }

/** Starts a parked test and asks about each screen; the last result stays under the row. Refusals and
 *  the end are said by the HUD check's row below. Leaving the settings stops the test. */
@Composable
private fun HudTestRow(key: String, title: String, description: String, screens: (Context) -> List<HudTestScreen>) {
    val context = LocalContext.current.applicationContext
    val check = remember { EntryPointAccessors.fromApplication(context, ClusterEntryPoint::class.java).hudCheck() }
    val state by check.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf<HudTestSession?>(null) }
    var result by remember { mutableStateOf(HudTestResult.read(prefs(context).getString(key, null))) }
    SettingActionRow(
        title = title,
        description = description,
        buttonLabel = stringResource(R.string.settings_hud_check_button),
        onClick = {
            preparing = true
            scope.launch {
                val made = withContext(Dispatchers.Default) { runCatching { screens(context) } }
                made.exceptionOrNull()?.let { Log.w("HudTestRow", "no screens: ${it.javaClass.simpleName}") }
                // An empty list would start the HUD check itself.
                made.getOrNull()?.takeIf { it.isNotEmpty() }?.let { list ->
                    val mine = HudTestSession(list)
                    session = mine
                    val kept = walk(context, check, mine, key)
                    session = null
                    if (kept != null) result = kept
                }
                preparing = false
            }
        },
        enabled = !preparing && state !is HudCheck.State.Preparing && state !is HudCheck.State.Step &&
            state != HudCheck.State.Restoring,
    )
    result?.let { SettingHint(text = resultText(it)) }
    val step = state as? HudCheck.State.Step
    session?.let { mine -> if (step != null) HudTestDialog(title, mine, step.number - 1) }
}

@Composable
internal fun resultText(result: HudTestResult): String = stringResource(
    R.string.plus_hud_test_result, result.way, result.numbers(HudTestSession.Answer.CORRECT),
    result.numbers(HudTestSession.Answer.WRONG), result.numbers(HudTestSession.Answer.NOTHING),
    result.answered,
)

/** Until the test is over or the settings are left; what was answered by then is kept. */
private suspend fun walk(context: Context, check: HudCheck, session: HudTestSession, key: String): HudTestResult? {
    val way = context.getSharedPreferences(HudController.PREFS_NAME, Context.MODE_PRIVATE)
        .getInt(HudController.KEY_MODE, HudController.MODE_GLASS_ONLY)
    try {
        check.start(session.screens)
        check.joinPlus(session.screens)
    } finally {
        session.stop()
        session.result(way)?.let { kept ->
            prefs(context).edit().putString(key, kept.save()).apply()
            withContext(NonCancellable + Dispatchers.IO) { runCatching { NavTurnLog.get(context).note("Parked test: $key", kept) } }
        }
    }
    return session.result(way)
}

private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
