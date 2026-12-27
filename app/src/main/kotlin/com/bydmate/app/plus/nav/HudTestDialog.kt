package com.bydmate.app.plus.nav

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.bydmate.app.R
import com.bydmate.app.hud.HudIconLoader
import com.bydmate.app.ui.components.AppAlertDialog
import com.bydmate.app.ui.theme.BydTheme
import kotlinx.coroutines.delay

/** The buttons wait this long: the glass needs a moment for a new screen. */
private const val LOOK_MS = 1_000L

/** What the glass should show now, and the three answers. */
@Composable
internal fun HudTestDialog(title: String, session: HudTestSession, index: Int) {
    val screen = session.screens.getOrNull(index) ?: return
    AppAlertDialog(
        onDismissRequest = session::stop,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("$title: ${index + 1} / ${session.screens.size}") },
        text = { HudTestQuestion(screen, index) { session.answer(index, it) } },
        confirmButton = {
            TextButton(onClick = session::stop) {
                Text(stringResource(R.string.plus_hud_test_stop), color = BydTheme.colors.textSecondary)
            }
        },
    )
}

@Composable
internal fun HudTestQuestion(screen: HudTestScreen, index: Int, onAnswer: (HudTestSession.Answer) -> Unit) {
    val colors = BydTheme.colors
    var ready by remember(index) { mutableStateOf(false) }
    LaunchedEffect(index) {
        delay(LOOK_MS)
        ready = true
    }
    val picture = remember(index) {
        val png = screen.sign ?: screen.eta?.let { HudEtaTest.text(it) } ?: screen.picture ?: HudIconLoader.iconFor(screen.turn)
        png?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.plus_hud_test_question), color = colors.textSecondary, fontSize = 15.sp)
        Box(
            Modifier.fillMaxWidth().height(120.dp).background(Color.Black, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) { picture?.let { Image(it, contentDescription = screen.road, modifier = Modifier.size(240.dp, 96.dp)) } }
        Text(screen.road, color = colors.textPrimary, fontSize = 20.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((answer, label, color) in listOf(
                Triple(HudTestSession.Answer.CORRECT, R.string.plus_hud_test_correct, colors.accentGreen),
                Triple(HudTestSession.Answer.WRONG, R.string.plus_hud_test_wrong, colors.accentOrange),
                Triple(HudTestSession.Answer.NOTHING, R.string.plus_hud_test_nothing, colors.textSecondary),
            )) Button(
                onClick = {
                    ready = false
                    onAnswer(answer)
                },
                enabled = ready,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = colors.onAccent),
            ) { Text(stringResource(label), fontSize = 16.sp, maxLines = 1) }
        }
    }
}
