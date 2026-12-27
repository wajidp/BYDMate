package com.bydmate.app.plus.nav

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bydmate.app.R
import com.bydmate.app.navdata.NavGuidanceHub
import com.bydmate.app.ui.settings.SettingHint
import com.bydmate.app.ui.settings.SettingToggleRow
import com.bydmate.app.ui.theme.BydTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** BYDMate+ rows in the HUD settings: Vela and Google Maps as sources, the cluster card trial, and
 *  the notification sample recorder. */
@Composable
internal fun NavSourcesCard() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(NavigatorFeed.PREFS, Context.MODE_PRIVATE) }
    val recorder = remember { NavSampleRecorder.get(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var vela by remember { mutableStateOf(prefs.getBoolean(NavigatorFeed.KEY_VELA, true)) }
    var google by remember { mutableStateOf(prefs.getBoolean(NavigatorFeed.KEY_GOOGLE, true)) }
    var turnOn by remember { mutableStateOf(prefs.getBoolean(NavigatorFeed.KEY_TURN_ON, false)) }
    var recording by remember { mutableStateOf(recorder.recording) }
    var samples by remember { mutableIntStateOf(0) }
    // The recorder stops by itself and samples arrive while the screen is open.
    LaunchedEffect(Unit) {
        while (true) {
            recording = recorder.recording
            samples = withContext(Dispatchers.IO) { recorder.count() }
            delay(2_000)
        }
    }

    SettingToggleRow(
        title = stringResource(R.string.plus_nav_vela_title),
        traceId = "plus_nav_vela",
        description = stringResource(R.string.plus_nav_vela_desc),
        checked = vela,
        onCheckedChange = { on ->
            vela = on
            prefs.edit().putBoolean(NavigatorFeed.KEY_VELA, on).apply()
            if (!on) NavGuidanceHub.endFromNavigator(NavGuidanceHub.Owner.VELA)
        },
    )
    SettingToggleRow(
        title = stringResource(R.string.plus_nav_google_title),
        traceId = "plus_nav_google",
        description = stringResource(R.string.plus_nav_google_desc),
        checked = google,
        onCheckedChange = { on ->
            google = on
            prefs.edit().putBoolean(NavigatorFeed.KEY_GOOGLE, on).apply()
            if (!on) NavGuidanceHub.endFromNavigator(NavGuidanceHub.Owner.GOOGLE_MAPS)
        },
    )
    SettingToggleRow(
        title = stringResource(R.string.plus_nav_turn_on_title),
        traceId = "plus_nav_turn_on",
        description = stringResource(R.string.plus_nav_turn_on_desc),
        checked = turnOn,
        onCheckedChange = { on ->
            turnOn = on
            prefs.edit().putBoolean(NavigatorFeed.KEY_TURN_ON, on).apply()
        },
    )
    SettingToggleRow(
        title = stringResource(R.string.plus_nav_record_title),
        traceId = "plus_nav_record",
        description = stringResource(R.string.plus_nav_record_desc),
        checked = recording,
        onCheckedChange = { on ->
            recording = on
            if (on) recorder.start() else recorder.stop()
        },
    )
    if (samples > 0) {
        SettingHint(text = stringResource(R.string.plus_nav_samples, samples))
        TextButton(onClick = {
            scope.launch {
                withContext(Dispatchers.IO) { recorder.clear() }
                samples = 0
            }
        }) {
            Text(stringResource(R.string.plus_nav_samples_delete), color = BydTheme.colors.accentOrange)
        }
    }
    NavTurnLogRows()
    HudTurnTestRow()
    HudEtaTestRow()
}
