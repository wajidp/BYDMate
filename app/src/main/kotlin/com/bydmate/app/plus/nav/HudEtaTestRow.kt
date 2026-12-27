package com.bydmate.app.plus.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bydmate.app.R
import com.bydmate.app.cluster.ClusterEntryPoint
import com.bydmate.app.hud.HudCheck
import com.bydmate.app.ui.settings.SettingActionRow
import dagger.hilt.android.EntryPointAccessors

/** Starts the ETA test. Its progress, refusals and end are said by the HUD check's row below. */
@Composable
internal fun HudEtaTestRow() {
    val context = LocalContext.current.applicationContext
    val check = remember { EntryPointAccessors.fromApplication(context, ClusterEntryPoint::class.java).hudCheck() }
    val state by check.state.collectAsStateWithLifecycle()
    SettingActionRow(
        title = stringResource(R.string.plus_eta_test_title),
        description = stringResource(R.string.plus_eta_test_desc),
        buttonLabel = stringResource(R.string.settings_hud_check_button),
        onClick = { check.start(HudEtaTest.screens()) },
        enabled = state !is HudCheck.State.Preparing && state !is HudCheck.State.Step && state != HudCheck.State.Restoring,
    )
}
