package com.vincitikus.emulationstore.ui.detail

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import com.vincitikus.emulationstore.R
import com.vincitikus.emulationstore.data.emulators.InstalledEmulator
import com.vincitikus.emulationstore.data.emuready.PlayerReport
import com.vincitikus.emulationstore.data.emuready.ReadyEmulator
import com.vincitikus.emulationstore.data.emuready.SettingsWay
import com.vincitikus.emulationstore.data.util.AppLog
import com.vincitikus.emulationstore.ui.LocalContainer
import com.vincitikus.emulationstore.ui.components.NeonPopup
import com.vincitikus.emulationstore.ui.components.PadButton
import com.vincitikus.emulationstore.ui.components.PopupChoice
import com.vincitikus.emulationstore.ui.components.PopupFocus
import com.vincitikus.emulationstore.ui.components.PopupOption
import com.vincitikus.emulationstore.ui.str
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** Where settings go: [emulator], installed as [with] (null for Steam games). [beforePlay] when Play was pressed. */
data class PlayerSettingsAsk(val emulator: ReadyEmulator, val with: InstalledEmulator?, val beforePlay: Boolean)

/**
 * Settings other players use for a game on the same kind of device. Nothing is sent before the
 * user agreed. Opened by Play, the game simply starts when there is nothing to offer, so [onPlay]
 * is called. Where the emulator cannot be given settings, they are saved as a file or shown.
 */
@Composable
fun PlayerSettingsDialog(
    ask: PlayerSettingsAsk, title: String, system: String, onUse: suspend (PlayerReport) -> Unit, onPlay: () -> Unit, onDismiss: () -> Unit,
) {
    val container = LocalContainer.current
    val emulator = ask.emulator
    val beforePlay = ask.beforePlay
    val name = ask.with?.emulator?.name ?: emulator.label
    val applied = emulator.way == SettingsWay.Ready || emulator.way == SettingsWay.Written
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val agreed = settings.prefs.playerSettings == true
    var attempt by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<List<PlayerReport>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var using by remember { mutableStateOf(false) }
    var highlighted by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    /** The report that is open: to read its settings, or until the emulator's folder is opened for the app. */
    var chosen by remember { mutableStateOf<PlayerReport?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val saved = str(R.string.player_settings_saved, "%1\$s")
    val notSaved = str(R.string.player_settings_not_saved)

    fun answer(yes: Boolean, then: () -> Unit = {}) {
        scope.launch {
            container.settings.updatePrefs { it.copy(playerSettings = yes) }
            then()
        }
    }

    fun use(report: PlayerReport) {
        if (!applied || container.playerSettings.needsFolder(emulator, ask.with?.packageName)) {
            chosen = report
            return
        }
        using = true
        scope.launch { onUse(report) }
    }

    if (!agreed) {
        NeonPopup(
            str(R.string.player_settings_ask_title), onDismiss,
            confirm = PopupChoice(PadButton.A, str(R.string.player_settings_turn_on)) { answer(true) },
            extras = if (beforePlay) listOf(PopupChoice(PadButton.X, str(R.string.player_settings_no)) { answer(false, onPlay) }) else emptyList(),
            text = str(R.string.player_settings_ask), maxWidth = 600.dp,
        )
        return
    }
    LaunchedEffect(attempt) {
        failed = false
        found = null
        try {
            val reports = withTimeout(if (beforePlay) 8_000 else 20_000) { container.emuReady.reports(emulator, title, system) }
            if (reports.isEmpty() && beforePlay) onPlay() else found = reports.take(5)
        } catch (e: Exception) {
            if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            AppLog.warn("EmuReady", "No reports for $title", e)
            if (beforePlay) onPlay() else failed = true
        }
    }
    chosen?.let { report ->
        val close = { chosen = null; note = null }
        if (applied) SettingsFolder(ask, name, onReady = { close(); use(report) }, onDismiss = close)
        else ReportedSettings(
            report, note ?: str(if (emulator.way == SettingsWay.Saved) R.string.player_settings_file else R.string.player_settings_yourself, name),
            onSave = {
                scope.launch {
                    note = runCatching { container.playerSettings.save(report, title) }.onFailure { AppLog.warn("EmuReady", "Settings could not be saved", it) }
                        .fold({ saved.format(it.name) }, { notSaved })
                }
                Unit
            }.takeIf { emulator.way == SettingsWay.Saved && note == null },
            onDismiss = close,
        )
        return
    }
    val reports = found.orEmpty()
    NeonPopup(
        str(R.string.player_settings), onDismiss,
        confirm = when {
            failed -> PopupChoice(PadButton.A, str(R.string.action_retry)) { attempt++ }
            reports.isNotEmpty() && !using -> PopupChoice(PadButton.A, str(if (applied) R.string.player_settings_use else R.string.player_settings_view)) { use(reports[highlighted.coerceIn(reports.indices)]) }
            else -> null
        },
        extras = if (beforePlay && reports.isNotEmpty() && !using) listOf(PopupChoice(PadButton.X, str(R.string.player_settings_without), onClick = onPlay)) else emptyList(),
        text = when {
            failed -> str(R.string.player_settings_failed)
            using || found == null -> str(R.string.player_settings_looking)
            reports.isEmpty() -> str(R.string.player_settings_none)
            !applied -> str(R.string.player_settings_pick_view, name)
            emulator.way == SettingsWay.Written || emulator == ReadyEmulator.Azahar -> str(R.string.player_settings_pick_azahar, name)
            else -> str(R.string.player_settings_pick, name)
        },
        maxWidth = 640.dp,
        content = if (reports.isEmpty() || using) null else {
            {
                PopupFocus(focus, reports.size)
                Column(Modifier.verticalScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    reports.forEachIndexed { index, report ->
                        val on = if (report.sameDevice) str(R.string.player_settings_same_device) else str(R.string.player_settings_same_chip)
                        val votes = if (report.upVotes > 0) " · " + str(R.string.player_settings_votes, report.upVotes) else ""
                        val row = if (index == 0) Modifier.focusRequester(focus) else Modifier
                        PopupOption("${report.label} · ${report.device} · $on$votes", false, row.onFocusChanged { if (it.hasFocus) highlighted = index }) { use(report) }
                    }
                }
            }
        },
    )
}

/** What one player set. The rows take the focus only so that a controller can move through them. */
@Composable
private fun ReportedSettings(report: PlayerReport, text: String, onSave: (() -> Unit)?, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    val on = str(R.string.player_settings_on)
    val off = str(R.string.player_settings_off)
    NeonPopup(
        report.device, onDismiss, confirm = onSave?.let { PopupChoice(PadButton.X, str(R.string.player_settings_save), onClick = it) },
        text = text, maxWidth = 640.dp,
    ) {
        PopupFocus(focus)
        LazyColumn(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(report.values) { index, one ->
                val value = when (one.value) { "true" -> on; "false" -> off; else -> one.value }
                PopupOption("${one.label}: $value", false, if (index == 0) Modifier.focusRequester(focus) else Modifier) {}
            }
        }
    }
}

/** The user opens the emulator's folder for the app, once. */
@Composable
private fun SettingsFolder(ask: PlayerSettingsAsk, name: String, onReady: () -> Unit, onDismiss: () -> Unit) {
    val settings = LocalContainer.current.playerSettings
    val packageName = ask.with?.packageName ?: return
    var wrong by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree != null) { if (settings.acceptFolder(packageName, tree)) onReady() else wrong = true }
    }
    NeonPopup(
        str(R.string.player_settings_folder_title, name), onDismiss,
        confirm = PopupChoice(PadButton.A, str(R.string.core_allow)) { runCatching { picker.launch(settings.folderStart(packageName)) }.onFailure { wrong = true } },
        text = str(if (wrong) R.string.player_settings_folder_wrong else R.string.player_settings_folder, name), maxWidth = 600.dp,
    )
}
