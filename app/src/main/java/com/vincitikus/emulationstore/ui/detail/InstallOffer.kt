package com.vincitikus.emulationstore.ui.detail

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.vincitikus.emulationstore.R
import com.vincitikus.emulationstore.data.emulators.EmulatorBios
import com.vincitikus.emulationstore.data.emulators.EmulatorCatalog
import com.vincitikus.emulationstore.data.emulators.RetroArchCoreNames
import com.vincitikus.emulationstore.data.steam.Steam
import com.vincitikus.emulationstore.data.updates.Installable
import com.vincitikus.emulationstore.data.updates.InstallState
import com.vincitikus.emulationstore.ui.LocalContainer
import com.vincitikus.emulationstore.ui.components.NeonPopup
import com.vincitikus.emulationstore.ui.components.PadButton
import com.vincitikus.emulationstore.ui.components.PopupChoice
import com.vincitikus.emulationstore.ui.settings.rememberInstall
import com.vincitikus.emulationstore.ui.str
import com.vincitikus.emulationstore.ui.theme.Neon
import java.io.File

/** Whether something on this device can play [system]'s games. */
fun canPlay(context: Context, system: String): Boolean =
    if (system == Steam.System) Steam.launcher(context) != null else EmulatorCatalog.installed(context, system).isNotEmpty()

/**
 * Shown for Play when nothing on this device can start the game: offers to install [app], the
 * console's emulator. [onReady] runs once it is installed, to start the game. RetroArch cannot
 * read the games before it was opened once and asked for access, so it is opened first.
 */
@Composable
fun InstallOffer(app: Installable, system: String, systemName: String, file: File?, onReady: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val states by container.installer.states.collectAsState()
    var visits by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(app.fetched) }
    var note by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf(false) }
    val (install, installPopups) = rememberInstall()
    val noStore = str(R.string.emulators_no_store)
    val core = if (app.id == "retroarch") EmulatorCatalog.retroArchCore(system, file)?.let { RetroArchCoreNames[it] ?: it } else null

    LaunchedEffect(attempt) {
        if (!app.fetched) return@LaunchedEffect
        checking = true
        container.installer.refresh(app.id, orBeta = true)
        checking = false
    }
    // Android's installer comes in front of the app; back from it, the emulator may be there.
    LifecycleResumeEffect(Unit) {
        visits++
        onPauseOrDispose { }
    }
    // Back from RetroArch's first start.
    LaunchedEffect(visits) { if (opened) onReady() }
    val ready = remember(visits, states) { canPlay(context, system) }
    LaunchedEffect(ready) { if (ready && core == null) onReady() }

    if (ready) {
        if (core != null) NeonPopup(
            str(R.string.play_core_title), onDismiss,
            confirm = PopupChoice(PadButton.A, str(R.string.play_core_open)) {
                EmulatorCatalog.installed(context, system).firstOrNull()?.let { one ->
                    runCatching { context.startActivity(context.packageManager.getLaunchIntentForPackage(one.packageName)) }.onSuccess { opened = true }
                }
            },
            text = listOfNotNull(
                str(R.string.play_core_text),
                EmulatorBios.retroArchNeeds(system).takeIf { it.isNotEmpty() }?.let { str(R.string.bios_retroarch_needs, it.joinToString(", ")) },
            ).joinToString("\n"),
            maxWidth = 560.dp,
        )
        return
    }
    val state = states[app.id] ?: InstallState(app)
    val progress = state.progress
    val playFirst = remember(visits) { container.installer.playFirst(InstallState(app)) }
    val storeName = str(if (remember(visits) { container.installer.hasPlay() }) R.string.emulators_play else R.string.emulators_store)
    val offline = app.source != null && !checking && progress == null && (state.latest == null || state.error != null)
    NeonPopup(
        str(R.string.play_offer_title, app.name), onDismiss,
        confirm = when {
            progress != null -> null
            playFirst -> PopupChoice(PadButton.A, storeName) { if (!container.installer.openStore(app)) note = noStore }
            state.latest != null -> PopupChoice(PadButton.A, str(R.string.action_install)) { install(state) }
            checking -> null
            else -> PopupChoice(PadButton.A, str(R.string.action_retry)) { attempt++ }
        },
        extras = listOfNotNull(
            when {
                offline -> PopupChoice(PadButton.X, str(R.string.play_offer_page)) { container.installer.openPage(app) }
                playFirst && progress == null && state.latest != null -> PopupChoice(PadButton.X, str(R.string.emulators_website)) { install(state) }
                app.website != null -> PopupChoice(PadButton.X, str(R.string.emulators_website)) { container.installer.openPage(app) }
                else -> null
            },
        ),
        text = listOfNotNull(str(R.string.play_offer_text, systemName, app.name), core?.let { str(R.string.play_offer_core, it) }).joinToString("\n"),
        maxWidth = 560.dp,
    ) {
        val (line, color) = when {
            note != null -> note to Neon.Error
            !app.fetched -> null to Neon.TextDim
            progress != null -> str(R.string.play_offer_downloading, (progress * 100).toInt()) to Neon.Text
            state.error != null && !checking -> state.error to Neon.Error
            state.latest != null -> str(R.string.emulators_latest, state.latest.tag) to Neon.TextDim
            checking -> str(R.string.emulators_checking) to Neon.TextDim
            else -> str(R.string.emulators_no_release) to Neon.Error
        }
        Column(Modifier.fillMaxWidth()) {
            if (line != null) Text(
                line, color = color, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }
    installPopups()
}
