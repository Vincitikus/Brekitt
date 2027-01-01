package com.vincitikus.brekitt.ui.controllers

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.emulators.InstalledEmulator
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.str

/** Asks once for the folder in which [with] keeps its players. The game starts either way: [onDone] goes on with it. */
@Composable
fun PlayersFolder(with: InstalledEmulator, onDone: () -> Unit) {
    val players = LocalContainer.current.players
    var wrong by remember { mutableStateOf(false) }
    fun done() { players.askedForFolder(with); onDone() }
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
