package com.vincitikus.brekitt.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SourceType
import com.vincitikus.brekitt.data.romm.friendlyMessage
import com.vincitikus.brekitt.data.settings.ControllerStyle
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.SettingRow
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.padScroll
import com.vincitikus.brekitt.ui.settings.ArtSourceRows
import com.vincitikus.brekitt.ui.settings.BiosFolderRow
import com.vincitikus.brekitt.ui.settings.FileAccess
import com.vincitikus.brekitt.ui.settings.RomFolderRow
import com.vincitikus.brekitt.ui.settings.controllerStyleLabel
import com.vincitikus.brekitt.ui.settings.rememberFileAccess
import com.vincitikus.brekitt.ui.settings.rememberInstallAccess
import com.vincitikus.brekitt.ui.sources.SourceTypeRows
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Number of pages in the first-run wizard. */
const val OnboardingPages = 7

/** Where art comes from. The first sync runs behind it already, and finding art with it. */
const val ArtPage = 5

/** The last page: the first sync finds the consoles, then their emulators are installed. */
const val EmulatorsPage = 6

/**
 * First run, one page per step: what Android has to allow, controller buttons, the ROM folder, the BIOS folder,
 * where games come from, where their art comes from, and the emulators for the consoles found there. [startPage] is zero-based.
 */
@Composable
fun OnboardingScreen(onAddSource: (SourceType, scan: Boolean) -> Unit, onDone: () -> Unit, startPage: Int = 0) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableIntStateOf(startPage.coerceIn(0, OnboardingPages - 1)) }
    var error by remember { mutableStateOf<String?>(null) }
    val thisDevice = str(R.string.source_this_device)

    val sync by container.sync.state.collectAsState()
    val queue by container.installQueue.state.collectAsState()
    val consoles = rememberFoundConsoles()
    val choices = rememberEmulatorChoices(consoles)
    // The first sync is watched until it ends well or the person goes on without it.
    var finding by rememberSaveable { mutableStateOf(true) }
    // What the person ticked or cleared; every other emulator follows the consoles that are found.
    var chosen by rememberSaveable { mutableStateOf(emptyMap<String, Boolean>()) }
    val ticked = choices.filter { it.state.installed == null && (chosen[it.state.app.id] ?: it.recommended) }
    LaunchedEffect(page, sync.running, sync.errors) {
        if (page != EmulatorsPage || !finding || sync.running || sync.errors.isNotEmpty()) return@LaunchedEffect
        // Long enough to see what was found.
        if (consoles.isNotEmpty()) delay(900)
        finding = false
    }
    // Android closes the app when it is allowed to install others: go on where it was.
    LaunchedEffect(page) {
        val left = container.settings.current.prefs.installQueue
        if (page == EmulatorsPage && left.isNotEmpty() && container.installQueue.state.value == null) {
            finding = false
            container.installQueue.start(container.installer.apps().filter { it.id in left }.sortedBy { left.indexOf(it.id) })
        }
    }

    /** Ends setup. */
    fun complete() {
        container.installQueue.close()
        scope.launch {
            container.settings.updatePrefs { it.copy(onboarded = true) }
            onDone()
        }
    }

    /** Starts the first sync and goes on. With no source yet (or when asked), the ROM folder itself becomes one. */
    fun findConsoles(addLocal: Boolean) {
        scope.launch {
            if (addLocal || container.settings.current.sources.isEmpty()) {
                container.settings.saveSource(Source(UUID.randomUUID().toString(), thisDevice, SourceType.Local, path = container.settings.current.romRoot.path))
            }
            container.sync.start()
            finding = true
            page = ArtPage
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val json = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
                container.backup.import(json)
            }.onSuccess {
                container.sync.start()
                finding = true
                page = ArtPage
            }.onFailure { error = context.getString(R.string.import_failed, it.friendlyMessage(context)) }
        }
    }

    var oneByOne by rememberSaveable { mutableStateOf(!container.bridge.supported) }
    if (page == 0 && !oneByOne) {
        GuidedSetup(onContinue = { page = 1 }, onOneByOne = { oneByOne = true })
        return
    }
    BackHandler(enabled = page == 0 && container.bridge.supported) { oneByOne = false }

    // B (and the system back gesture) returns to the previous page; on the first page it is left alone.
    BackHandler(enabled = page > 0) { page-- }

    val nextFocus = remember { FocusRequester() }
    LaunchedEffect(page, finding, queue == null) { if (page > 0) runCatching { nextFocus.requestFocus() } }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(top = if (page == 0) 12.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.app_logo), null, Modifier.size(if (page == 0) 48.dp else 26.dp).clip(RoundedCornerShape(if (page == 0) 12.dp else 7.dp)))
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(str(R.string.welcome_title), style = if (page == 0) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall)
                    if (page == 0) Text(str(R.string.welcome_text), color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium)
                }
                StepIndicator(page)
            }

            val title = when (page) {
                0 -> R.string.setup_permissions
                1 -> R.string.controller_buttons
                2 -> R.string.setup_games_saved
                3 -> R.string.setup_bios_saved
                4 -> R.string.setup_sources
                ArtPage -> R.string.setup_art
                else -> if (finding) R.string.setup_finding else R.string.setup_emulators
            }
            Text(
                str(title), color = Neon.Highlight, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
            )

            key(page) {
                // The controller page sizes its drawing to the room there is; the other pages scroll when they are long.
                val body = Modifier.weight(1f).fillMaxWidth()
                val list = page == EmulatorsPage && !finding
                Column(if (page == 1 || list) body else body.padScroll(rememberScrollState(), barAt = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (page) {
                        0 -> PermissionsPage(nextFocus)
                        1 -> ControllerPage()
                        2 -> {
                            Text(str(R.string.setup_games_saved_text), color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium)
                            RomFolderRow()
                            FolderLayout(str(R.string.setup_roms_layout_text), "roms", str(R.string.setup_layout_games))
                        }
                        3 -> BiosPage()
                        ArtPage -> {
                            Text(str(R.string.setup_art_text), color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium)
                            ArtSourceRows()
                        }
                        EmulatorsPage -> if (finding) FindingConsoles(sync, consoles) else EmulatorList(choices, ticked.map { it.state.app.id }.toSet(), Modifier.weight(1f), nextFocus) {
                            if (it.state.installed == null) chosen = chosen + (it.state.app.id to (it !in ticked))
                        }
                        else -> {
                            SourceTypeRows(onAddSource)
                            SettingRow(Icons.Filled.PhoneAndroid, str(R.string.add_local_only), str(R.string.add_local_only_detail)) { findConsoles(addLocal = true) }
                            SettingRow(Icons.Filled.FileOpen, str(R.string.import_config), str(R.string.import_config_detail)) {
                                runCatching { importPicker.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
                            }
                            error?.let { Text(it, color = Neon.Error, modifier = Modifier.padding(top = 8.dp)) }
                        }
                    }
                    if (page != 1 && !list) Spacer(Modifier.size(4.dp))
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (page > 0) WizardButton(str(R.string.action_back), primary = false) { page-- }
                Spacer(Modifier.weight(1f))
                val focused = Modifier.focusRequester(nextFocus)
                when {
                    page < ArtPage - 1 || page == ArtPage -> WizardButton(str(R.string.action_next), primary = true, modifier = focused) { page++ }
                    page < EmulatorsPage -> WizardButton(str(R.string.action_next), primary = true, modifier = focused) { findConsoles(addLocal = false) }
                    finding -> {
                        if (!sync.running && sync.errors.isNotEmpty()) {
                            WizardButton(str(R.string.action_retry), primary = false) { container.sync.start() }
                            Spacer(Modifier.width(10.dp))
                        }
                        // Consoles found later are still added to the next page.
                        WizardButton(str(if (sync.running) R.string.action_skip else R.string.action_next), primary = !sync.running, modifier = focused) { finding = false }
                    }
                    ticked.isEmpty() -> WizardButton(str(R.string.action_complete), primary = true, modifier = focused, onClick = ::complete)
                    else -> {
                        WizardButton(str(R.string.action_skip), primary = false, onClick = ::complete)
                        Spacer(Modifier.width(10.dp))
                        WizardButton(pluralStringResource(R.plurals.queue_install, ticked.size, ticked.size), primary = true, modifier = focused) {
                            container.installQueue.start(ticked.map { it.state.app })
                        }
                    }
                }
            }
        }
    }
    queue?.let { InstallQueuePopup(it, onDone = ::complete) }
}

/** Dots for every step and "2 / 5" beside them. */
@Composable
private fun StepIndicator(page: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(OnboardingPages) { index ->
            Box(Modifier.size(if (index == page) 10.dp else 8.dp).background(if (index <= page) Neon.Accent else Neon.PanelHigh, CircleShape))
        }
        Text("${page + 1} / $OnboardingPages", color = Neon.TextDim, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun WizardButton(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .neonClickable(shape, onClick = onClick)
            .background(if (primary) Neon.Accent else Neon.PanelHigh, shape)
            .padding(horizontal = 26.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (primary) Neon.Night else Neon.Text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

/** What Android has to allow, why, and whether it did. The first one still missing has the focus; [next] gets it once all are there. */
@Composable
private fun PermissionsPage(next: FocusRequester) {
    val files = rememberFileAccess()
    val installs = rememberInstallAccess()
    val missing = remember { FocusRequester() }
    LaunchedEffect(files.granted, installs.granted) {
        runCatching { (if (files.granted && installs.granted) next else missing).requestFocus() }
    }
    @Composable
    fun fileCard(modifier: Modifier) = PermissionCard(
        str(R.string.setup_file_access), str(R.string.setup_file_access_text), Icons.Filled.FolderOpen, files, modifier, Modifier.focusRequester(missing),
    )
    @Composable
    fun installCard(modifier: Modifier) = PermissionCard(
        str(R.string.setup_install_access), str(R.string.setup_install_access_text), Icons.Filled.InstallMobile, installs, modifier,
        if (files.granted) Modifier.focusRequester(missing) else Modifier,
    )
    if (LocalConfiguration.current.screenWidthDp < 600) {
        fileCard(Modifier.fillMaxWidth())
        installCard(Modifier.fillMaxWidth())
    } else Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        fileCard(Modifier.weight(1f))
        installCard(Modifier.weight(1f))
    }
}

/** Why a permission is needed, and one big button to allow it, or that it is allowed. */
@Composable
private fun PermissionCard(title: String, text: String, icon: ImageVector, access: FileAccess, modifier: Modifier, button: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.background(Neon.Panel, RoundedCornerShape(18.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = Neon.Text)
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        }
        if (access.granted) {
            Row(
                Modifier.fillMaxWidth().background(Neon.Success.copy(alpha = 0.12f), shape).border(1.dp, Neon.Success.copy(alpha = 0.6f), shape).padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.CheckCircle, null, tint = Neon.Success)
                Text(str(R.string.setup_access_allowed), color = Neon.Success, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp))
            }
        } else {
            Row(
                button.fillMaxWidth().neonClickable(shape, zoom = 1.02f, onClick = access.request).background(Neon.Accent, shape).padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(str(R.string.setup_allow_access), color = Neon.Night, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
        }
        Text(text, color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The three layouts stacked on the left, and on the right a controller that shows what each button does. */
@Composable
private fun ControllerPage() {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val chosen = settings.prefs.controllerStyle
    // The layout under the focus is previewed on the controller until the focus moves on.
    var preview by remember { mutableStateOf<ControllerStyle?>(null) }
    var mode by rememberSaveable { mutableStateOf(PadDiagramMode.MainMenu) }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.width(IntrinsicSize.Max).widthIn(min = 168.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(str(R.string.controller_pick), color = Neon.TextDim, style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.padding(bottom = 2.dp))
            ControllerStyle.entries.forEach { style ->
                LayoutChoice(
                    style, selected = chosen == style,
                    onFocus = { focused -> if (focused) preview = style else if (preview == style) preview = null },
                ) { scope.launch { container.settings.updatePrefs { it.copy(controllerStyle = style) } } }
            }
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.background(Neon.Panel, RoundedCornerShape(50)).padding(2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ModeOption(str(R.string.pad_main_menu), mode == PadDiagramMode.MainMenu) { mode = PadDiagramMode.MainMenu }
                ModeOption(str(R.string.pad_consoles_menu), mode == PadDiagramMode.ConsolesMenu) { mode = PadDiagramMode.ConsolesMenu }
            }
            // The drawing is as large as the room left under the switch allows, on any screen.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                val scale = minOf(maxHeight.value / DiagramH, (maxWidth.value - 2 * DiagramLabelRoom) / DiagramBodyW).coerceIn(0.5f, 1.7f)
                ControllerDiagram(preview ?: chosen, mode, scale = scale)
            }
        }
    }
}

/** One controller layout to pick. All three are the same size. */
@Composable
private fun LayoutChoice(style: ControllerStyle, selected: Boolean, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .onFocusChanged { onFocus(it.isFocused) }
            .neonClickable(shape, zoom = 1.03f, onClick = onClick)
            .background(if (selected) Neon.Accent.copy(alpha = 0.14f) else Neon.PanelHigh, shape)
            .border(1.5.dp, if (selected) Neon.Accent else Neon.PanelHigh, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            controllerStyleLabel(style), color = if (selected) Neon.Accent else Neon.Text, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.weight(1f),
        )
    }
}

/** One side of the Main Menu / Consoles Menu switch above the controller. */
@Composable
private fun ModeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        label, color = if (selected) Neon.Night else Neon.Text, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1,
        modifier = Modifier
            .neonClickable(shape, zoom = 1.03f, onClick = onClick)
            .background(if (selected) Neon.Accent else Neon.PanelHigh, shape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** The BIOS folder, and where folder-based sources are expected to keep BIOS files. */
@Composable
private fun BiosPage() {
    Text(str(R.string.setup_bios_text), color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium)
    BiosFolderRow()
    FolderLayout(str(R.string.setup_bios_layout_text), "bios", str(R.string.setup_layout_bios_files))
}

/**
 * How folder-based sources are expected to be laid out, as one line of steps from the root
 * folder down to the files: Root Folder > roms > Console > Games.
 */
@Composable
private fun FolderLayout(text: String, folder: String, files: String) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, color = Neon.TextDim, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            val steps = listOf(str(R.string.setup_layout_root), folder, str(R.string.setup_layout_console), files)
            steps.forEachIndexed { index, step ->
                if (index > 0) Text("›", color = Neon.TextDim, style = MaterialTheme.typography.titleMedium)
                // The folder that has to carry exactly this name stands out.
                val fixed = index == 1
                Text(
                    step, color = if (fixed) Neon.Accent else Neon.Text, maxLines = 1,
                    fontFamily = if (fixed) FontFamily.Monospace else null, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.background(if (fixed) Neon.Accent.copy(alpha = 0.14f) else Neon.Panel, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}
