package com.vincitikus.emulationstore.ui.detail

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vincitikus.emulationstore.AppContainer
import com.vincitikus.emulationstore.R
import com.vincitikus.emulationstore.data.emulators.CoreInstaller.CoreState
import com.vincitikus.emulationstore.data.emulators.EmulatorBios
import com.vincitikus.emulationstore.data.emulators.EmulatorCatalog
import com.vincitikus.emulationstore.data.emulators.InstalledEmulator
import com.vincitikus.emulationstore.data.emulators.RetroArchCoreNames
import com.vincitikus.emulationstore.data.util.AppLog
import com.vincitikus.emulationstore.ui.LocalContainer
import com.vincitikus.emulationstore.ui.components.NeonPopup
import com.vincitikus.emulationstore.ui.components.PadButton
import com.vincitikus.emulationstore.ui.components.PopupChoice
import com.vincitikus.emulationstore.ui.str
import com.vincitikus.emulationstore.ui.theme.Neon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/** A core [emulator], a RetroArch, needs for a game of [system]. [canInstall] is false until the user opened its folder for the app. */
data class MissingCore(val emulator: InstalledEmulator, val system: String, val core: String, val canInstall: Boolean)

/** What has to be settled about [with]'s core before it can start [file], or null when it can start now. */
suspend fun AppContainer.missingCore(with: InstalledEmulator, system: String, file: File?): MissingCore? {
    if (with.emulator.id != "retroarch") return null
    val core = EmulatorCatalog.retroArchCore(system, file) ?: return null
    return when (cores.state(with.packageName, core)) {
        CoreState.Ready -> null
        CoreState.Missing -> MissingCore(with, system, core, canInstall = true)
        CoreState.Unknown -> if (core in settings.current.prefs.trustedCores) null else MissingCore(with, system, core, canInstall = false)
    }
}

/**
 * Gets a missing RetroArch core. The first time, the user opens RetroArch's folder for the app;
 * after that the core is downloaded and put in place without a question. [onReady] is called
 * once the game can start.
 */
@Composable
fun CoreOffer(missing: MissingCore, onReady: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var installing by remember { mutableStateOf(missing.canInstall) }
    var opened by remember { mutableStateOf(missing.canInstall) }
    var attempt by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    val failed = str(R.string.core_failed)
    val wrongFolder = str(R.string.core_wrong_folder)
    val packageName = missing.emulator.packageName
    val name = RetroArchCoreNames[missing.core] ?: missing.core

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        when {
            tree == null -> Unit
            container.cores.accept(packageName, tree) -> { error = null; opened = true; installing = true; attempt++ }
            else -> error = wrongFolder
        }
    }
    LaunchedEffect(attempt) {
        if (!installing) return@LaunchedEffect
        progress = 0f
        try {
            // The user may have had the core all along; the app could just not see it before.
            if (container.cores.state(packageName, missing.core) != CoreState.Ready) container.cores.install(packageName, missing.core) { progress = it }
            onReady()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("Cores", "${missing.core} could not be installed", e)
            error = failed
            installing = false
        }
    }

    val playAnyway = PopupChoice(PadButton.X, str(R.string.core_play_anyway)) {
        scope.launch {
            container.settings.updatePrefs { it.copy(trustedCores = it.trustedCores + missing.core) }
            container.settings.settings.first { missing.core in it.prefs.trustedCores }
            onReady()
        }
    }
    val retry = opened && error != null
    NeonPopup(
        str(if (opened) R.string.core_installing else R.string.core_title), onDismiss,
        confirm = when {
            installing -> null
            retry -> PopupChoice(PadButton.A, str(R.string.action_retry)) { error = null; installing = true; attempt++ }
            else -> PopupChoice(PadButton.A, str(R.string.core_allow)) { runCatching { picker.launch(container.cores.start(packageName)) }.onFailure { error = failed } }
        },
        // Once the app can see that the core is missing, starting without it would lead nowhere.
        extras = if (opened) emptyList() else listOf(playAnyway),
        text = listOfNotNull(
            if (opened) name else str(R.string.core_text, name),
            EmulatorBios.retroArchNeeds(missing.system).takeIf { it.isNotEmpty() }?.let { str(R.string.bios_retroarch_needs, it.joinToString(", ")) },
        ).joinToString("\n"),
        maxWidth = 600.dp,
    ) {
        val line = error ?: if (installing) str(R.string.play_offer_downloading, (progress * 100).toInt()) else null
        if (line != null) Text(
            line, color = if (error != null) Neon.Error else Neon.Text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        )
    }
}
