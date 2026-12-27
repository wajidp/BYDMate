package com.bydmate.app.plus.nav

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bydmate.app.R
import com.bydmate.app.cluster.ClusterEntryPoint
import com.bydmate.app.hud.HudCheck
import com.bydmate.app.ui.settings.SettingActionRow
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun HudTurnTestRow() =
    HudTestRow(stringResource(R.string.plus_turn_test_title), stringResource(R.string.plus_turn_test_desc), HudTurnTest::screens)

@Composable
internal fun HudEtaTestRow() =
    HudTestRow(stringResource(R.string.plus_eta_test_title), stringResource(R.string.plus_eta_test_desc)) { HudEtaTest.screens() }

/** Starts a parked test. Its progress, refusals and end are said by the HUD check's row below. */
@Composable
private fun HudTestRow(title: String, description: String, screens: (Context) -> List<HudTestScreen>) {
    val context = LocalContext.current.applicationContext
    val check = remember { EntryPointAccessors.fromApplication(context, ClusterEntryPoint::class.java).hudCheck() }
    val state by check.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    SettingActionRow(
        title = title,
        description = description,
        buttonLabel = stringResource(R.string.settings_hud_check_button),
        onClick = {
            scope.launch {
                val made = withContext(Dispatchers.Default) { runCatching { screens(context) } }
                // An empty list would start the HUD check itself.
                made.getOrNull()?.takeIf { it.isNotEmpty() }?.let(check::start)
                made.exceptionOrNull()?.let { Log.w("HudTestRow", "no screens: ${it.javaClass.simpleName}") }
            }
        },
        enabled = state !is HudCheck.State.Preparing && state !is HudCheck.State.Step && state != HudCheck.State.Restoring,
    )
}
