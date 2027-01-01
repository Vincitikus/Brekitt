package com.vincitikus.brekitt.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.vincitikus.brekitt.data.emulators.InstalledEmulator
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.updates.AppInstaller
import com.vincitikus.brekitt.data.updates.Installable
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.detail.CoreOffer
import com.vincitikus.brekitt.ui.detail.InstallOffer
import com.vincitikus.brekitt.ui.detail.MissingCore
import com.vincitikus.brekitt.ui.detail.canPlay
import com.vincitikus.brekitt.data.controllers.PlayersQuestion
import com.vincitikus.brekitt.ui.controllers.PlayersQuestionDialog
import com.vincitikus.brekitt.ui.detail.missingCore
import kotlinx.coroutines.launch
import java.io.File

/**
 * Starts games right from their cards. What is missing to play one is offered on the spot; where there is
 * a choice to make, or the game is not on this device, its page opens through [onOpenGame].
 */
@Composable
fun rememberPlayer(onOpenGame: (String) -> Unit): (LibraryGame) -> Unit {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var offer by remember { mutableStateOf<Pair<LibraryGame, Installable>?>(null) }
    var core by remember { mutableStateOf<Pair<LibraryGame, MissingCore>?>(null) }
    var question by remember { mutableStateOf<Triple<LibraryGame, InstalledEmulator, PlayersQuestion>?>(null) }
    var starting by remember { mutableStateOf(false) }
    fun play(game: LibraryGame) {
        // A second press while the first is still being worked out would start the game twice.
        if (starting) return
        starting = true
        scope.launch {
            try {
                if (startNow(container, context, game)) return@launch
                val here = isHere(container, game)
                if (here) emulatorOf(container, context, game)?.let { container.missingCore(it, game.system, File(game.fileName)) }?.let { core = game to it; return@launch }
                if (here) emulatorOf(container, context, game)?.let { with -> container.players.question(with)?.let { question = Triple(game, with, it); return@launch } }
                val app = AppInstaller.forSystem(game.system)
                // Only an emulator is missing: it can be got right here. Anything else is settled on the game's page.
                if (app != null && !canPlay(context, game.system) && here) offer = game to app else onOpenGame(game.key)
            } finally {
                starting = false
            }
        }
    }
    core?.let { (game, missing) ->
        CoreOffer(missing, onReady = { core = null; play(game) }, onDismiss = { core = null })
    }
    question?.let { (game, with, what) ->
        PlayersQuestionDialog(with, what, onPlay = { question = null; play(game) }, onDismiss = { question = null })
    }
    offer?.let { (game, app) ->
        InstallOffer(app, game.system, game.systemName, File(game.fileName), onReady = { offer = null; play(game) }, onDismiss = { offer = null })
    }
    return ::play
}
