package com.vincitikus.emulationstore.ui.detail

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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

/**
 * Where settings go: [emulator], installed as [with] (null for Steam games). [beforePlay] when Play
 * was pressed. [tried] are reports that did not work a moment ago, which are not offered again;
 * [restored] when the user's old settings are back in place meanwhile.
 */
data class PlayerSettingsAsk(
    val emulator: ReadyEmulator, val with: InstalledEmulator?, val beforePlay: Boolean, val tried: Set<String> = emptySet(), val restored: Boolean = false,
)

/**
 * Settings other players use for a game on the same kind of device. Nothing is sent before the
 * user agreed. Opened by Play, the game simply starts when there is nothing to offer, so [onPlay]
 * is called. [onUndo] puts the user's old settings back and says whether that worked; null when there are none.
 */
@Composable
fun PlayerSettingsDialog(
    ask: PlayerSettingsAsk, title: String, system: String, onUse: suspend (PlayerReport) -> Unit, onPlay: () -> Unit, onDismiss: () -> Unit,
    onUndo: (suspend () -> Boolean)? = null,
) {
    val container = LocalContainer.current
    val emulator = ask.emulator
    val beforePlay = ask.beforePlay
    val name = ask.with?.emulator?.name ?: emulator.label
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val agreed = settings.prefs.playerSettings == true
    var attempt by remember { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<List<PlayerReport>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var using by remember { mutableStateOf(false) }
    var highlighted by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    /** The report that was picked, until the emulator's folder is opened for the app. */
    var chosen by remember { mutableStateOf<PlayerReport?>(null) }

    fun answer(yes: Boolean, then: () -> Unit = {}) {
        scope.launch {
            container.settings.updatePrefs { it.copy(playerSettings = yes) }
            then()
        }
    }

    /** What became of an undo: true when the old settings are back. */
    var undone by remember { mutableStateOf<Boolean?>(null) }
    // The callback goes once there is nothing left to undo, but the popup still has to say how it went.
    val undo = onUndo?.takeIf { !beforePlay && !using && undone != true }?.let { undo ->
        PopupChoice(PadButton.X, str(R.string.player_settings_undo)) { scope.launch { undone = undo() } }
    }
    undone?.let {
        UndoResult(it, onDismiss)
        return
    }

    fun use(report: PlayerReport) {
        if (container.playerSettings.needsFolder(emulator, ask.with?.packageName)) {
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
            extras = if (beforePlay) listOf(PopupChoice(PadButton.X, str(R.string.player_settings_no)) { answer(false, onPlay) }) else listOfNotNull(undo),
            text = str(R.string.player_settings_ask), maxWidth = 600.dp,
        )
        return
    }
    LaunchedEffect(attempt) {
        failed = false
        found = null
        try {
            val reports = withTimeout(if (beforePlay) 8_000 else 20_000) { container.emuReady.reports(emulator, title, system) }
            if (reports.isEmpty() && beforePlay) onPlay() else found = reports.filter { it.id !in ask.tried }.take(5)
        } catch (e: Exception) {
            if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            AppLog.warn("EmuReady", "No reports for $title", e)
            if (beforePlay) onPlay() else failed = true
        }
    }
    chosen?.let { report ->
        SettingsFolder(ask, name, onReady = { chosen = null; use(report) }, onDismiss = { chosen = null })
        return
    }
    val reports = found.orEmpty()
    val back = if (ask.restored) str(R.string.player_settings_undone) + " " else ""
    NeonPopup(
        str(R.string.player_settings), onDismiss,
        confirm = when {
            failed -> PopupChoice(PadButton.A, str(R.string.action_retry)) { attempt++ }
            reports.isNotEmpty() && !using -> PopupChoice(PadButton.A, str(R.string.player_settings_use)) { use(reports[highlighted.coerceIn(reports.indices)]) }
            else -> null
        },
        extras = if (beforePlay && reports.isNotEmpty() && !using) listOf(PopupChoice(PadButton.X, str(R.string.player_settings_without), onClick = onPlay)) else listOfNotNull(undo),
        text = when {
            failed -> str(R.string.player_settings_failed)
            using || found == null -> str(R.string.player_settings_looking)
            reports.isEmpty() -> back + str(if (ask.tried.isEmpty()) R.string.player_settings_none else R.string.player_settings_none_other)
            emulator.changes != null || emulator == ReadyEmulator.Azahar -> back + str(R.string.player_settings_pick_azahar, name)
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

@Composable
private fun UndoResult(worked: Boolean, onDismiss: () -> Unit) = NeonPopup(
    str(R.string.player_settings), onDismiss,
    text = str(if (worked) R.string.player_settings_undone else R.string.player_settings_undo_failed), maxWidth = 600.dp,
)

/**
 * The user was back quickly from the first start with new settings: offers another player's, and
 * the old ones when the app can put them back ([onUndo]). Closing it keeps the new ones.
 */
@Composable
fun SettingsTrialDialog(name: String, onUndo: (suspend () -> Boolean)?, onAnother: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var undone by remember { mutableStateOf<Boolean?>(null) }
    undone?.let {
        UndoResult(it, onDismiss)
        return
    }
    NeonPopup(
        str(R.string.player_settings_trial_title), onDismiss,
        confirm = PopupChoice(PadButton.A, str(R.string.player_settings_another)) { if (!busy) onAnother() },
        extras = if (onUndo == null) emptyList() else listOf(
            PopupChoice(PadButton.X, str(R.string.player_settings_old)) { if (!busy) { busy = true; scope.launch { undone = onUndo() } } },
        ),
        backLabel = str(R.string.player_settings_keep),
        text = str(if (onUndo == null) R.string.player_settings_trial_only_other else R.string.player_settings_trial, name), maxWidth = 640.dp,
    )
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
