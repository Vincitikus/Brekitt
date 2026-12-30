package com.vincitikus.brekitt.ui.detail

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.db.DownloadStatus
import com.vincitikus.brekitt.data.download.formatBytes
import com.vincitikus.brekitt.data.emulators.Armsx3
import com.vincitikus.brekitt.data.extras.ExtraFile
import com.vincitikus.brekitt.data.extras.ExtraKind
import com.vincitikus.brekitt.data.extras.ExtraState
import com.vincitikus.brekitt.data.extras.ExtraStatus
import com.vincitikus.brekitt.data.extras.ExtraStorage
import com.vincitikus.brekitt.data.settings.AppSettings
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon

/** The emulator that finds updates and DLC by itself once the console's games folder is added to it, by console. */
private fun scanningEmulator(system: String): String? = when (system) {
    "switch", "switch-2" -> "Eden"
    "wiiu" -> "Cemu"
    else -> null
}

/**
 * A game's updates or its DLC, each file with a tick box. A press ticks a file that is not on
 * this device yet; X downloads the ticked ones, or all of them when none is ticked. The popup
 * stays open so the states can be watched changing.
 *
 * For PS3, and only when the user turned the untested Install buttons on, Y hands the files that
 * are on this device to ARMSX3.
 */
@Composable
fun ExtrasDialog(kind: ExtraKind, all: List<ExtraStatus>, settings: AppSettings, onDownload: (List<ExtraFile>) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val files = all.filter { it.file.kind == kind }
    val system = files.firstOrNull()?.file?.system.orEmpty()
    val missing = files.filter { it.state == ExtraState.Missing }.map { it.file }
    // An update older than the one that is here stays in the list, but only a tick downloads it.
    val offered = files.filter { it.state == ExtraState.Missing && it.newer == null }.map { it.file }
    var ticked by remember { mutableStateOf(emptySet<String>()) }
    var note by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val picked = missing.filter { it.downloadKey in ticked }
    val first = remember { FocusRequester() }
    val folder = files.firstOrNull { it.file.pieces.isEmpty() }?.let { ExtraStorage.systemDir(settings, it.file.system) }
    val place = remember(folder, kind) { files.firstOrNull { it.file.pieces.isEmpty() }?.let { ExtraStorage.target(settings, it.file).parentFile } }
    // Files that the user keeps elsewhere are named where they are, as long as nothing would go into the app's own folder.
    val elsewhere = if (folder == null || offered.isNotEmpty()) null
        else files.mapNotNull { (it.here ?: it.newer)?.parentFile }.firstOrNull { !it.startsWith(folder) }

    val armsx3 = remember(system) { if (system == "ps3" && settings.prefs.installButtons) Armsx3.installed(context) else null }
    val installNone = str(R.string.extras_install_none)
    val installDone = str(R.string.extras_install_done, Armsx3.Name)
    val installFailed = str(R.string.extras_install_failed, Armsx3.Name)
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val (installed, words) = Armsx3.answer(result.data)
        AppLog.info("Extras", "ARMSX3 answered: installed=$installed, ${words ?: "no message"}")
        note = (words ?: if (installed) installDone else installFailed) to !installed
    }
    fun install(packageName: String) {
        // Every file of the game that is on this device goes along: a DLC's license sits beside it.
        val ready = Armsx3.ordered(all.filter { it.state == ExtraState.Installed }.mapNotNull { one -> one.here?.let { one.file.kind to it } })
        if (ready.isEmpty()) { note = installNone to true; return }
        runCatching<Intent> { Armsx3.request(context, packageName, ready) }.mapCatching { installer.launch(it) }
            .onFailure { AppLog.warn("Extras", "The files could not be handed to ARMSX3", it); note = installFailed to true }
    }

    NeonPopup(
        str(if (kind == ExtraKind.Update) R.string.extras_updates else R.string.extras_dlc), onDismiss,
        confirm = if (missing.isEmpty()) null else PopupChoice(PadButton.A, str(R.string.action_select)),
        extras = listOfNotNull(
            if (picked.isEmpty() && offered.isEmpty()) null
            else PopupChoice(PadButton.X, if (picked.isEmpty()) str(R.string.download_all) else str(R.string.select_download)) {
                onDownload(picked.ifEmpty { offered })
                ticked = emptySet()
            },
            armsx3?.let { name -> PopupChoice(PadButton.Y, str(R.string.extras_install)) { install(name) } },
        ),
        maxWidth = 600.dp,
    ) {
        PopupFocus(first, files.size)
        // Leaves room for the two lines about the folder below.
        Column(Modifier.heightIn(max = 165.dp).verticalScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            files.forEachIndexed { index, status ->
                val isTicked = status.file.downloadKey in ticked
                val shape = RoundedCornerShape(10.dp)
                val failure = status.download?.takeIf { it.status == DownloadStatus.Failed }?.error
                val (icon, tint, label) = when (status.state) {
                    ExtraState.Installed -> Triple(Icons.Filled.CheckCircle, Neon.Success, str(R.string.badge_downloaded))
                    ExtraState.Downloading -> Triple(
                        Icons.Filled.Downloading, Neon.Text,
                        if (status.download?.status == DownloadStatus.Queued) str(R.string.status_queued)
                        else str(R.string.status_downloading) + " " + ((status.download?.progress ?: 0f) * 100).toInt() + "%",
                    )
                    ExtraState.Missing -> Triple(if (isTicked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, Neon.Text, failure ?: status.newer?.let { str(R.string.extras_newer_here) })
                }
                Row(
                    (if (index == 0) Modifier.focusRequester(first) else Modifier).fillMaxWidth()
                        .neonClickable(shape, zoom = 1.01f) {
                            if (status.state == ExtraState.Missing) ticked = if (isTicked) ticked - status.file.downloadKey else ticked + status.file.downloadKey
                        }
                        .background(Neon.Text.copy(alpha = 0.07f), shape).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(status.file.name, color = Neon.Text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(status.file.sizeBytes.takeIf { it > 0 }?.let(::formatBytes), label).joinToString(" · "),
                            color = if (failure != null && status.state == ExtraState.Missing) Neon.Error else if (status.state != ExtraState.Missing) tint else if (status.newer != null) Neon.Success else Neon.TextDim,
                            style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (folder != null) {
            val emulator = scanningEmulator(system).takeIf { elsewhere == null }
            Text(
                when {
                    emulator == null -> str(R.string.extras_saved_in, (elsewhere ?: place ?: folder).path)
                    // Eden is handed them with the game; only other launchers leave it to find them alone.
                    emulator == "Eden" && settings.options(system).extrasFolder.isNullOrBlank() -> str(R.string.extras_handed_over, emulator, folder.path)
                    else -> str(R.string.extras_add_folder, emulator, folder.path)
                },
                color = Neon.TextDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp, start = 6.dp, end = 6.dp),
            )
        }
        note?.let { (text, bad) ->
            Text(text, color = if (bad) Neon.Error else Neon.Success, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, start = 6.dp, end = 6.dp))
        }
    }
}
