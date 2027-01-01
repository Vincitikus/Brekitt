package com.vincitikus.brekitt.ui.controllers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.controllers.PlayersQuestion
import com.vincitikus.brekitt.data.emulators.InstalledEmulator
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.onboarding.GuideActivity
import com.vincitikus.brekitt.ui.str

/** Says what stands between the players and a game in [with], with a way to settle it and a way to play without. */
@Composable
fun PlayersQuestionDialog(with: InstalledEmulator, question: PlayersQuestion, onPlay: () -> Unit, onDismiss: () -> Unit) {
    val players = LocalContainer.current.players
    val context = LocalContext.current
    fun open(page: Intent) { onDismiss(); runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    val (title, label) = when (question) {
        PlayersQuestion.Folder -> return PlayersFolder(with, onPlay)
        PlayersQuestion.Wifi -> R.string.pads_wifi to R.string.pads_wifi_settings
        PlayersQuestion.Failed -> R.string.pads_failed to R.string.action_retry
        PlayersQuestion.Setup -> R.string.pads_setup to R.string.pads_fix
    }
    NeonPopup(
        str(title), onDismiss,
        confirm = PopupChoice(PadButton.A, str(label)) {
            when (question) {
                PlayersQuestion.Wifi -> open(Intent(Settings.ACTION_WIFI_SETTINGS))
                PlayersQuestion.Setup -> open(Intent(context, GuideActivity::class.java))
                else -> { players.tryAgain(); onPlay() }
            }
        },
        extras = listOf(PopupChoice(PadButton.X, str(R.string.pads_play_anyway)) { players.skip(question, with); onPlay() }),
        text = str(R.string.pads_question_text, with.emulator.name), maxWidth = 600.dp,
    )
}

/** Said once after a question, when it works again. */
fun controllersReady(context: Context) = Toast.makeText(context, context.getString(R.string.pads_ready), Toast.LENGTH_SHORT).show()

/** Asks once for the folder in which [with] keeps its players. The game starts either way: [onDone] goes on with it. */
@Composable
private fun PlayersFolder(with: InstalledEmulator, onDone: () -> Unit) {
    val players = LocalContainer.current.players
    var wrong by remember { mutableStateOf(false) }
    fun done() { players.skip(PlayersQuestion.Folder, with); onDone() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree != null) { if (players.acceptFolder(with, tree)) done() else wrong = true }
    }
    val name = with.emulator.name
    NeonPopup(
        str(R.string.player_settings_folder_title, name), ::done,
        confirm = PopupChoice(PadButton.A, str(R.string.core_allow)) { runCatching { picker.launch(players.folderStart(with)) }.onFailure { done() } },
        backLabel = str(R.string.pads_folder_skip),
        text = str(if (wrong) R.string.player_settings_folder_wrong else R.string.pads_folder, name), maxWidth = 600.dp,
    )
}
