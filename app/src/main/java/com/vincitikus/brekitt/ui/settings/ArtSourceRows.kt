package com.vincitikus.brekitt.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.art.ArtSite
import com.vincitikus.brekitt.data.library.CoverWorker
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.SettingRow
import com.vincitikus.brekitt.ui.components.SwitchRow
import com.vincitikus.brekitt.ui.str
import kotlinx.coroutines.launch

/** Whether art is found by itself, and the places it comes from besides the user's own server. The same in setup and in Settings. */
@Composable
fun ArtSourceRows() {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val prefs = settings.prefs
    var asking by remember { mutableStateOf<ArtSite?>(null) }
    // A new source is asked about everything that is still missing.
    fun added() { asking = null; if (prefs.autoCovers) CoverWorker.schedule(context) }

    SwitchRow(Icons.Filled.Wifi, str(R.string.auto_covers), str(R.string.auto_covers_detail), prefs.autoCovers) { on ->
        if (!on) { CoverWorker.cancel(context); container.covers.cancel() }
        scope.launch { container.settings.updatePrefs { it.copy(autoCovers = on) } }
    }
    SwitchRow(Icons.Filled.PhotoLibrary, str(R.string.art_from_launchbox), str(R.string.art_launchbox_detail), prefs.launchBox) { on ->
        scope.launch { container.settings.updatePrefs { it.copy(launchBox = on) }; container.gameArt.again() }
    }
    if (container.screenScraper.available) SettingRow(
        Icons.Filled.Image, str(R.string.art_from_screenscraper), prefs.ssUser.ifBlank { str(R.string.screenscraper_hint) },
    ) { asking = ArtSite.ScreenScraper }
    SettingRow(Icons.Filled.Image, str(R.string.art_from_steamgriddb), str(if (prefs.sgdbKeySealed.isEmpty()) R.string.art_key_missing else R.string.art_key_added)) { asking = ArtSite.SteamGridDb }

    when (asking) {
        ArtSite.ScreenScraper -> ScreenScraperDialog(onSaved = ::added) { asking = null }
        ArtSite.SteamGridDb -> ArtKeyDialog(onSaved = { scope.launch { container.foundArt.askAgain() }; added() }) { asking = null }
        else -> Unit
    }
}
