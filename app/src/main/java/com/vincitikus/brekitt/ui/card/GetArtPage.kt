package com.vincitikus.brekitt.ui.card

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.art.ArtSite
import com.vincitikus.brekitt.data.art.MissingArt
import com.vincitikus.brekitt.data.settings.StorageAccess
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.library.TabChip
import com.vincitikus.brekitt.ui.settings.ArtKeyDialog
import com.vincitikus.brekitt.ui.settings.ScreenScraperDialog
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import java.io.File

/** Gets the art of one game or of its whole console from the source that is pressed. */
@Composable
internal fun GetArtPage(target: CardTarget, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val progress by container.missingArt.progress.collectAsState()
    var whole by remember { mutableStateOf(target is CardTarget.Console) }
    var replace by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<ArtSite?>(null) }
    DisposableEffect(Unit) { onDispose { container.missingArt.seen() } }

    fun start(site: ArtSite, folder: File? = null) {
        val system = when (target) { is CardTarget.Console -> target.system.slug; is CardTarget.Game -> target.game.system }
        val here = container.consoles.value?.get(system)?.here.orEmpty().mapTo(HashSet()) { it.key }
        if (target is CardTarget.Game && !whole) container.missingArt.start(listOf(target.game), site, replace, folder)
        else container.missingArt.start(container.library.library.value?.games.orEmpty().filter { it.system == system }, site, replace, folder) { it.key in here }
    }
    val folders = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(StorageAccess::treeUriToFile)?.let { start(ArtSite.Folder, it) }
    }

    when (asking) {
        ArtSite.SteamGridDb -> ArtKeyDialog(onSaved = { asking = null; start(ArtSite.SteamGridDb) }) { asking = null }
        ArtSite.ScreenScraper -> ScreenScraperDialog(onSaved = { asking = null; start(ArtSite.ScreenScraper) }) { asking = null }
        else -> Unit
    }
    CardPopup(
        str(R.string.get_art), onDismiss,
        listOfNotNull(
            Hint(PadButton.A, str(R.string.hint_select)), Hint(PadButton.L1, str(R.string.hint_tabs), PadButton.R1).takeIf { target is CardTarget.Game },
            Hint(PadButton.B, str(R.string.action_back)),
        ),
        width = 600.dp,
    ) {
        val focus = remember { FocusRequester() }
        // The rows make way for the stop button and come back after it, and the focus with them.
        PopupFocus(focus, progress?.running == true)
        if (target is CardTarget.Game) {
            PadHandler { if (it == PadButton.L1 || it == PadButton.R1) whole = !whole }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                TabChip(str(R.string.get_art_this_game), !whole) { whole = false }
                TabChip(str(R.string.get_art_console, target.game.systemName), whole) { whole = true }
            }
        } else Text(target.name, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Column(Modifier.verticalScroll(rememberScrollState()).padding(3.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val now = progress
            if (now?.running == true) {
                MenuRow(str(R.string.art_stop), said(now), Modifier.focusRequester(focus)) { container.missingArt.stop() }
                return@Column
            }
            now?.let { Text(said(it), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) }
            MenuRow(str(R.string.art_from_launchbox), str(R.string.art_launchbox_detail), Modifier.focusRequester(focus)) { start(ArtSite.LaunchBox) }
            if (container.screenScraper.available) MenuRow(str(R.string.art_from_screenscraper), str(R.string.art_screenscraper_detail)) {
                if (container.screenScraper.signedIn) start(ArtSite.ScreenScraper) else asking = ArtSite.ScreenScraper
            }
            MenuRow(str(R.string.art_from_steamgriddb), str(R.string.art_steamgriddb_detail)) {
                if (container.steamGridDb.signedIn) start(ArtSite.SteamGridDb) else asking = ArtSite.SteamGridDb
            }
            MenuRow(str(R.string.art_folder), str(R.string.art_folder_detail)) { runCatching { folders.launch(null) } }
            MenuRow(str(R.string.art_replace), str(R.string.art_replace_detail), Modifier.padding(top = 8.dp), checked = replace) { replace = !replace }
        }
    }
}

@Composable
private fun said(progress: MissingArt.Progress): String = when {
    progress.running -> str(R.string.art_missing_running, progress.done, progress.total)
    progress.stopped -> str(R.string.art_stopped, progress.found)
    progress.failed -> str(R.string.art_missing_failed, progress.found)
    else -> str(R.string.art_missing_done, progress.found)
}
