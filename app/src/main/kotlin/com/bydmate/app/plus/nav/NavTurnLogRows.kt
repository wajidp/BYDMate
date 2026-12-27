package com.bydmate.app.plus.nav

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bydmate.app.R
import com.bydmate.app.keypage.AndroidCarLanAddressSource
import com.bydmate.app.keypage.LogDownloadEndReason
import com.bydmate.app.keypage.LogDownloadServer
import com.bydmate.app.ui.components.AppAlertDialog
import com.bydmate.app.ui.components.QrCode
import com.bydmate.app.ui.settings.SettingActionRow
import com.bydmate.app.ui.theme.BydTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** BYDMate+ row in the HUD settings: the turn log, its download by QR code and its deletion. */
@Composable
internal fun NavTurnLogRows() {
    val context = LocalContext.current.applicationContext
    val log = remember { NavTurnLog.get(context) }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableIntStateOf(0) }
    var download by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { rows = withContext(Dispatchers.IO) { log.count() } }
    if (rows == 0) return
    SettingActionRow(
        title = stringResource(R.string.plus_nav_log_title),
        description = stringResource(R.string.plus_nav_log_desc, rows),
        buttonLabel = stringResource(R.string.settings_log_qr_button),
        onClick = { download = true },
    )
    TextButton(onClick = {
        scope.launch {
            withContext(Dispatchers.IO) { log.clear() }
            rows = 0
        }
    }) {
        Text(stringResource(R.string.plus_nav_log_delete), color = BydTheme.colors.accentOrange)
    }
    if (download) NavTurnLogDownload(context, log) { download = false }
}

/** Serves the page to one phone on the same Wi-Fi while the dialog is open. */
@Composable
private fun NavTurnLogDownload(context: Context, log: NavTurnLog, onDismiss: () -> Unit) {
    var url by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableIntStateOf(R.string.settings_hu_loading) }
    val session = remember {
        NavTurnLogSession(log, address = { AndroidCarLanAddressSource(context).current() }) { shown, text ->
            message = text
            url = shown
        }
    }
    LaunchedEffect(session) { withContext(Dispatchers.IO) { session.start() } }
    DisposableEffect(session) { onDispose { session.close() } }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BydTheme.colors.cardSurface,
        title = { Text(stringResource(R.string.plus_nav_log_title), color = BydTheme.colors.textPrimary) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(message, NavTurnLog.PAGE), color = BydTheme.colors.textSecondary)
                url?.let {
                    QrCode(it, Modifier.size(220.dp))
                    Text(it, color = BydTheme.colors.textPrimary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.donate_close_button), color = BydTheme.colors.accentGreen)
            }
        },
    )
}

/** One download of the page. [show] gets the address, null when there is none, and what to say. */
internal class NavTurnLogSession(
    private val log: NavTurnLog, private val address: () -> String?, private val show: (String?, Int) -> Unit,
) {
    private var server: LogDownloadServer? = null
    private var closed = false

    /** Blocks on the disk and the network. */
    fun start() {
        val ip = address()?.trim().orEmpty()
        if (ip.isEmpty()) return show(null, R.string.settings_log_qr_no_wifi)
        val page = runCatching { log.export() }.getOrNull() ?: return show(null, R.string.settings_log_qr_file_missing)
        val mine = LogDownloadServer(file = page, onEnded = ::ended, bindHost = ip)
        val port = runCatching { mine.start() }.getOrNull() ?: return show(null, R.string.settings_log_qr_start_failed)
        val kept = synchronized(this) { server = mine; !closed }
        if (kept) show(mine.buildUrl(ip, port), R.string.settings_log_qr_hint) else mine.stop()
    }

    fun close() {
        synchronized(this) { closed = true; server }?.stop()
    }

    private fun ended(reason: LogDownloadEndReason) {
        if (synchronized(this) { closed }) return
        show(null, when (reason) {
            LogDownloadEndReason.DOWNLOADED -> R.string.settings_log_qr_downloaded
            LogDownloadEndReason.TOO_MANY_WRONG -> R.string.settings_log_qr_blocked
            else -> R.string.settings_log_qr_timeout
        })
    }
}
