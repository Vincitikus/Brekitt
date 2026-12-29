package com.vincitikus.emulationstore.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincitikus.emulationstore.R
import com.vincitikus.emulationstore.data.emulators.EmulatorCatalog
import com.vincitikus.emulationstore.data.library.SyncState
import com.vincitikus.emulationstore.data.steam.Steam
import com.vincitikus.emulationstore.data.updates.EmulatorChoice
import com.vincitikus.emulationstore.data.updates.EmulatorPlan
import com.vincitikus.emulationstore.data.updates.InstallQueueState
import com.vincitikus.emulationstore.data.updates.InstallStep
import com.vincitikus.emulationstore.data.updates.PlannedConsole
import com.vincitikus.emulationstore.data.updates.QueuedInstall
import com.vincitikus.emulationstore.ui.LocalContainer
import com.vincitikus.emulationstore.ui.components.NeonPopup
import com.vincitikus.emulationstore.ui.components.PadButton
import com.vincitikus.emulationstore.ui.components.Pill
import com.vincitikus.emulationstore.ui.components.PopupChoice
import com.vincitikus.emulationstore.ui.components.PopupFocus
import com.vincitikus.emulationstore.ui.components.PopupOption
import com.vincitikus.emulationstore.ui.components.SectionTitle
import com.vincitikus.emulationstore.ui.components.SystemIcon
import com.vincitikus.emulationstore.ui.components.neonClickable
import com.vincitikus.emulationstore.ui.components.systemLook
import com.vincitikus.emulationstore.ui.str
import com.vincitikus.emulationstore.ui.theme.Neon

/** The consoles that have games, as the sync finds them. */
@Composable
internal fun rememberFoundConsoles(): List<PlannedConsole> {
    val library by LocalContainer.current.library.library.collectAsState()
    return remember(library) { library?.systems.orEmpty().filter { it.count > 0 }.map { PlannedConsole(it.slug, it.name) } }
}

/** The emulators for [consoles] and all others, read again whenever something is installed. */
@Composable
internal fun rememberEmulatorChoices(consoles: List<PlannedConsole>): List<EmulatorChoice> {
    val container = LocalContainer.current
    val context = LocalContext.current
    val states by container.installer.states.collectAsState()
    val queue by container.installQueue.state.collectAsState()
    val settings by container.settings.settings.collectAsState()
    return remember(consoles, states, queue?.installed, settings.prefs.addedApps, settings.prefs.addedPackages) {
        EmulatorPlan.of(consoles, container.installer.local()) { console ->
            if (console.slug == Steam.System) return@of Steam.launcher(context) != null
            val first = EmulatorCatalog.preferred(console.slug)?.id
            // RetroArch counts only for the consoles that have no emulator of their own.
            EmulatorCatalog.installed(context, console.slug).any { it.emulator.id != "retroarch" || first == "retroarch" }
        }
    }
}

/** What the first sync is reading, and the consoles it has found so far. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FindingConsoles(sync: SyncState, consoles: List<PlannedConsole>) {
    Text(str(R.string.setup_finding_text), color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium)
    if (sync.running) {
        LinearProgressIndicator(color = Neon.Cyan, trackColor = Neon.PanelHigh, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp))
        Text(sync.current?.let { str(R.string.syncing_what, it) } ?: str(R.string.syncing), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    }
    sync.errors.values.distinct().forEach { Text(it, color = Neon.Error, style = MaterialTheme.typography.bodyMedium) }
    FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        consoles.forEach { console ->
            Row(Modifier.background(Neon.Panel, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                SystemIcon(systemLook(console.slug, console.name), console.slug, 24.dp)
                Text(console.name, maxLines = 1, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Every emulator as a row to tick, those for the consoles that were found first. Right leads from any row to [done], without a walk down the whole list. */
@Composable
internal fun EmulatorList(choices: List<EmulatorChoice>, ticked: Set<String>, modifier: Modifier, done: FocusRequester, onToggle: (EmulatorChoice) -> Unit) {
    val container = LocalContainer.current
    val storeName = str(if (remember { container.installer.hasPlay() }) R.string.emulators_play else R.string.emulators_store)
    val found = choices.filter { it.consoles.isNotEmpty() }
    Column(modifier) {
        Text(str(if (found.isEmpty()) R.string.setup_emulators_none else R.string.setup_emulators_text), color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium)
        LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp), contentPadding = PaddingValues(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(found, key = { it.state.app.id }) { EmulatorRow(it, it.state.app.id in ticked, storeName, done) { onToggle(it) } }
            if (found.isNotEmpty()) item(key = "more") { SectionTitle(str(R.string.setup_emulators_more)) }
            items(choices - found.toSet(), key = { it.state.app.id }) { EmulatorRow(it, it.state.app.id in ticked, storeName, done) { onToggle(it) } }
        }
    }
}

@Composable
private fun EmulatorRow(choice: EmulatorChoice, ticked: Boolean, storeName: String, done: FocusRequester, onClick: () -> Unit) {
    val container = LocalContainer.current
    val shape = RoundedCornerShape(10.dp)
    val here = choice.state.installed != null
    Row(
        Modifier.fillMaxWidth().focusProperties { right = done }.neonClickable(shape, zoom = 1.01f, onClick = onClick).background(Neon.PanelHigh, shape).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when { here -> Icons.Filled.CheckCircle; ticked -> Icons.Filled.CheckBox; else -> Icons.Filled.CheckBoxOutlineBlank },
            null, tint = if (here) Neon.Success else Neon.Text, modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(choice.state.app.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            val consoles = choice.consoles.map { it.name }.ifEmpty { EmulatorCatalog.all.firstOrNull { it.id == choice.state.app.id }?.systems.orEmpty().mapNotNull { com.vincitikus.emulationstore.data.systems.SystemCatalog.get(it)?.name } }
            if (consoles.isNotEmpty()) Text(consoles.joinToString(", "), color = Neon.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        when {
            here -> Pill(str(R.string.tab_installed), Neon.Success)
            container.installer.playFirst(choice.state) -> Pill(storeName, Neon.Text)
            else -> Pill(str(if (choice.state.app.fetched) R.string.action_download else R.string.emulators_website), Neon.Text)
        }
    }
}

/**
 * Shows how far the installs are and what the person has to do for the current one. The queue goes
 * on by itself; the buttons are for when something does not go as planned. [onDone] is called when
 * the person goes on from the summary; Back leads to the list.
 */
@Composable
internal fun InstallQueuePopup(state: InstallQueueState, onDone: () -> Unit) {
    val container = LocalContainer.current
    val queue = container.installQueue
    val installs by container.installer.states.collectAsState()
    if (state.finished) {
        NeonPopup(
            str(if (state.missing == 0) R.string.queue_ready else R.string.queue_partly), queue::close,
            confirm = PopupChoice(PadButton.A, str(R.string.action_next), onClick = onDone),
            extras = if (state.missing == 0) emptyList() else listOf(PopupChoice(PadButton.X, str(R.string.action_retry), onClick = queue::retry)),
            maxWidth = 620.dp,
        ) { QueueRows(state) }
        return
    }
    val item = state.current ?: return
    val website = PopupChoice(PadButton.Y, str(R.string.emulators_website), onClick = queue::useWebsite)
    val confirm = when (item.step) {
        InstallStep.Store -> PopupChoice(PadButton.A, str(if (remember { container.installer.hasPlay() }) R.string.emulators_play else R.string.emulators_store), onClick = queue::openAgain)
        InstallStep.Page -> PopupChoice(PadButton.A, str(R.string.emulators_website), onClick = queue::openAgain)
        InstallStep.Allow -> PopupChoice(PadButton.A, str(R.string.queue_allow_open), onClick = queue::openAgain)
        InstallStep.Confirm -> PopupChoice(PadButton.A, str(R.string.action_retry), onClick = queue::askAgain)
        else -> null
    }
    NeonPopup(
        str(R.string.queue_title, state.index + 1, state.items.size), queue::close, confirm = confirm,
        extras = listOfNotNull(website.takeIf { item.step == InstallStep.Store && item.hasBackup }, PopupChoice(PadButton.X, str(R.string.action_skip), onClick = queue::skip)),
        backLabel = str(R.string.queue_stop), maxWidth = 620.dp,
    ) {
        Text(item.app.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text(
            when (item.step) {
                InstallStep.Choose -> str(R.string.emulators_pick_file)
                InstallStep.Allow -> str(R.string.queue_allow)
                InstallStep.Confirm -> str(R.string.queue_confirm)
                InstallStep.Store -> str(R.string.queue_store)
                InstallStep.Page -> str(R.string.queue_page)
                else -> str(R.string.queue_fetching)
            },
            color = Neon.TextDim, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
        )
        if (item.step == InstallStep.Choose) {
            val focus = remember { FocusRequester() }
            PopupFocus(focus, item.app.id)
            Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item.choices.forEachIndexed { index, file -> PopupOption(file.name, false, if (index == 0) Modifier.focusRequester(focus) else Modifier) { queue.pick(file) } }
            }
        } else {
            val bar = Modifier.fillMaxWidth().height(4.dp)
            val progress = installs[item.app.id]?.progress?.takeIf { item.step == InstallStep.Fetching }
            // Moving without an end while something else has to happen: the person or Android is at work.
            if (progress != null) LinearProgressIndicator(progress = { progress }, color = Neon.Cyan, trackColor = Neon.PanelHigh, modifier = bar)
            else LinearProgressIndicator(color = Neon.Cyan, trackColor = Neon.PanelHigh, modifier = bar)
        }
    }
}

/** Every app of a finished queue and what became of it. */
@Composable
private fun QueueRows(state: InstallQueueState) {
    Column(Modifier.heightIn(max = 210.dp).verticalScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // What is missing comes first, where it is seen without scrolling.
        state.items.sortedBy { it.step == InstallStep.Installed }.forEach { QueueRow(it) }
    }
}

@Composable
private fun QueueRow(item: QueuedInstall) {
    Row(Modifier.fillMaxWidth().background(Neon.PanelHigh, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(item.app.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(end = 12.dp))
        if (item.step == InstallStep.Installed) Pill(str(R.string.tab_installed), Neon.Success)
        else Text(item.problem ?: str(R.string.queue_skipped), color = if (item.step == InstallStep.Failed) Neon.Error else Neon.TextDim, maxLines = 2, textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}
