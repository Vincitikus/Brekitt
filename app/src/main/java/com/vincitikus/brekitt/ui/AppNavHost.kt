package com.vincitikus.brekitt.ui

import com.vincitikus.brekitt.data.emulators.ClosedEarly
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.data.settings.ControllerStyle
import com.vincitikus.brekitt.ui.components.LocalControllerStyle
import com.vincitikus.brekitt.ui.components.FaceButton
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.DialogProperties
import com.vincitikus.brekitt.ui.components.PadDialog
import com.vincitikus.brekitt.ui.components.ControllerHints
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.neonClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.ViewCarousel
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PopupChoice
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import com.vincitikus.brekitt.ui.components.systemBarHeight
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.device.HomeApp
import com.vincitikus.brekitt.data.model.SourceType
import com.vincitikus.brekitt.data.settings.HomeLayout
import com.vincitikus.brekitt.ui.home.label
import com.vincitikus.brekitt.ui.home.next
import com.vincitikus.brekitt.ui.apps.AppsScreen
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.ui.console.ConsoleScreen
import com.vincitikus.brekitt.ui.controllers.ControllersDialog
import com.vincitikus.brekitt.ui.detail.GameDetailScreen
import com.vincitikus.brekitt.ui.downloads.DownloadsScreen
import com.vincitikus.brekitt.ui.home.HomeScreen
import com.vincitikus.brekitt.ui.library.LibraryScreen
import com.vincitikus.brekitt.ui.onboarding.ArtPage
import com.vincitikus.brekitt.ui.onboarding.EmulatorsPage
import com.vincitikus.brekitt.ui.onboarding.GuidedSetup
import com.vincitikus.brekitt.ui.onboarding.OnboardingScreen
import com.vincitikus.brekitt.ui.onboarding.RetroSetupScreen
import com.vincitikus.brekitt.ui.search.SearchScreen
import com.vincitikus.brekitt.ui.settings.ConsolesScreen
import com.vincitikus.brekitt.ui.settings.EmulatorsDialog
import com.vincitikus.brekitt.ui.settings.SettingsScreen
import com.vincitikus.brekitt.ui.shelves.ShelfEditScreen
import com.vincitikus.brekitt.ui.sources.SourceEditScreen
import com.vincitikus.brekitt.ui.sources.SourcesScreen
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object OnboardingRoute
@Serializable object HomeRoute
@Serializable object GuidedSetupRoute
@Serializable object RetroSetupRoute
/** An opened console with its installed games. */
@Serializable data class ConsoleRoute(val system: String)
/** The shop of [system]; null is the whole library. [tab] opens a tab other than All. */
@Serializable data class LibraryRoute(val system: String? = null, val tab: String? = null)
@Serializable data class DetailRoute(val gameKey: String)
@Serializable object DownloadsRoute
@Serializable object SearchRoute
@Serializable object SettingsRoute
@Serializable object ConsolesRoute
@Serializable object AppsRoute
@Serializable object SourcesRoute
/** [id] null adds a new source of [type]; [scan] opens the QR scanner at once. */
@Serializable data class SourceEditRoute(val id: String? = null, val type: String = "RomM", val scan: Boolean = false, val firstRun: Boolean = false)
@Serializable data class ShelfEditRoute(val id: String)

@Composable
fun AppNavHost(nav: NavHostController = rememberNavController(), homePresses: Flow<Unit> = emptyFlow()) {
    val container = LocalContainer.current
    val onboarded = remember { container.settings.current.prefs.onboarded }
    // Setup goes on at its last page after a source was added, also when the app was closed in between.
    var setupPage by rememberSaveable { mutableIntStateOf(if (container.settings.current.sources.isEmpty()) 0 else EmulatorsPage) }
    var quickMenu by remember { mutableStateOf(false) }
    var emulators by remember { mutableStateOf(false) }
    var controllers by remember { mutableStateOf(false) }
    val downloads by container.downloads.all.collectAsState()

    fun openHome() {
        nav.navigate(HomeRoute) { popUpTo(0) { inclusive = true } }
    }

    /**
     * Closes [page], if it is still the one in front. A page keeps taking touches while it fades out, so a second tap on
     * its back arrow would close the page behind it as well, and after the first page there is only the empty background.
     */
    fun goBack(page: NavBackStackEntry) {
        if (nav.currentBackStackEntry?.id == page.id && nav.previousBackStackEntry != null) nav.popBackStack()
    }

    // The guided setup, started from the settings, ends with Android closing the app: its last page is still to come.
    LaunchedEffect(Unit) { if (onboarded && container.settings.current.prefs.setupJustDone) nav.navigate(GuidedSetupRoute) { launchSingleTop = true } }

    /** Setup ends on the RetroAchievements page, once; every way out of setup comes through here. */
    fun finishSetup() {
        if (container.settings.current.prefs.raAsked) openHome() else nav.navigate(RetroSetupRoute) { popUpTo(0) { inclusive = true } }
    }

    PadHandler {
        if (it == PadButton.Start && container.settings.current.prefs.onboarded) {
            quickMenu = !quickMenu
            AppLog.info("Menu", if (quickMenu) "Quick menu opened" else "Quick menu closed with Start")
        }
        // The right stick opens the downloads from every page.
        if (it == PadButton.R3 && container.settings.current.prefs.onboarded) nav.navigate(DownloadsRoute) { launchSingleTop = true }
    }

    DisposableEffect(nav) {
        // Only the kind of page, without what it shows.
        val log = NavController.OnDestinationChangedListener { _, page, _ ->
            AppLog.info("Page", page.route.orEmpty().substringBefore('/').substringBefore('?').substringAfterLast('.'))
        }
        nav.addOnDestinationChangedListener(log)
        onDispose { nav.removeOnDestinationChangedListener(log) }
    }

    LaunchedEffect(Unit) {
        homePresses.collect {
            quickMenu = false
            nav.popBackStack(HomeRoute, inclusive = false)
        }
    }

    Column(Modifier.fillMaxSize()) {
        // A thin bar across the top of every screen while anything is downloading.
        val active = downloads.filter { it.status.isActive }
        if (active.isNotEmpty()) {
            val total = active.sumOf { it.bytesTotal }
            val done = active.sumOf { it.bytesDone }
            if (total > 0) LinearProgressIndicator(
                progress = { (done.toFloat() / total).coerceIn(0f, 1f) },
                color = Neon.Accent, trackColor = Neon.PanelHigh,
                modifier = Modifier.fillMaxWidth().height(3.dp),
            ) else LinearProgressIndicator(color = Neon.Accent, trackColor = Neon.PanelHigh, modifier = Modifier.fillMaxWidth().height(3.dp))
        }
        // Home and the game lists reach down to the bottom edge and place their button hints
        // right above the system bar themselves; every other screen simply stays above it.
        val destination = nav.currentBackStackEntryAsState().value?.destination
        val toTheEdge = destination == null || destination.hasRoute<HomeRoute>() || destination.hasRoute<LibraryRoute>() || destination.hasRoute<ConsoleRoute>()
        NavHost(
            nav, startDestination = if (onboarded) HomeRoute else OnboardingRoute,
            modifier = Modifier.weight(1f).padding(bottom = if (toTheEdge) 0.dp else systemBarHeight()),
        ) {
            composable<OnboardingRoute> {
                ExitOnBack()
                OnboardingScreen(
                    onAddSource = { type, scan -> nav.navigate(SourceEditRoute(type = type.name, scan = scan, firstRun = true)) },
                    onDone = ::finishSetup,
                    startPage = setupPage,
                )
            }
            composable<GuidedSetupRoute> { entry -> GuidedSetup(onContinue = { goBack(entry) }, onBack = { goBack(entry) }) }
            composable<RetroSetupRoute> { RetroSetupScreen(onDone = ::openHome) }
            composable<HomeRoute> {
                ExitOnBack()
                HomeScreen(
                    onOpenSystem = { nav.navigate(ConsoleRoute(it)) },
                    onOpenShop = { nav.navigate(LibraryRoute(system = it)) },
                    onOpenLibrary = { nav.navigate(LibraryRoute()) },
                    onSearch = { nav.navigate(SearchRoute) },
                    onDownloads = { nav.navigate(DownloadsRoute) },
                    onSettings = { nav.navigate(SettingsRoute) },
                    onSources = { nav.navigate(SourcesRoute) },
                    onOpenShelf = { nav.navigate(LibraryRoute(tab = it)) },
                    onEditShelf = { nav.navigate(ShelfEditRoute(it)) },
                    onOpenGame = { nav.navigate(DetailRoute(it)) },
                )
            }
            composable<ConsoleRoute> { entry ->
                val system = entry.toRoute<ConsoleRoute>().system
                ConsoleScreen(
                    system, onBack = { goBack(entry) },
                    onOpenGame = { nav.navigate(DetailRoute(it)) },
                    onOpenShop = { nav.navigate(LibraryRoute(system = system)) },
                    onSearch = { nav.navigate(SearchRoute) },
                )
            }
            composable<LibraryRoute> { entry ->
                val route = entry.toRoute<LibraryRoute>()
                LibraryScreen(
                    system = route.system,
                    initialTab = route.tab,
                    onBack = { goBack(entry) },
                    onOpenGame = { nav.navigate(DetailRoute(it)) },
                    onSearch = { nav.navigate(SearchRoute) },
                    onEditShelf = { nav.navigate(ShelfEditRoute(it)) },
                    onOpenShelf = { nav.navigate(LibraryRoute(tab = it)) },
                )
            }
            composable<DetailRoute> { entry ->
                GameDetailScreen(
                    gameKey = entry.toRoute<DetailRoute>().gameKey,
                    onBack = { goBack(entry) },
                    onOpenGame = { nav.navigate(DetailRoute(it)) },
                    onDownloads = { nav.navigate(DownloadsRoute) },
                )
            }
            composable<DownloadsRoute> { entry -> DownloadsScreen(onBack = { goBack(entry) }, onOpenGame = { nav.navigate(DetailRoute(it)) }) }
            composable<SearchRoute> { entry -> SearchScreen(onBack = { goBack(entry) }, onOpenGame = { nav.navigate(DetailRoute(it)) }) }
            composable<SettingsRoute> { entry ->
                SettingsScreen(
                    onBack = { goBack(entry) },
                    onSources = { nav.navigate(SourcesRoute) },
                    onConsoles = { nav.navigate(ConsolesRoute) },
                    onGuidedSetup = { nav.navigate(GuidedSetupRoute) },
                    onReset = { setupPage = 0; nav.navigate(OnboardingRoute) { popUpTo(0) { inclusive = true } } },
                )
            }
            composable<AppsRoute> { entry -> AppsScreen(onBack = { goBack(entry) }) }
            composable<ConsolesRoute> { entry -> ConsolesScreen(onBack = { goBack(entry) }) }
            composable<SourcesRoute> { entry ->
                SourcesScreen(
                    onBack = { goBack(entry) },
                    onAdd = { type, scan -> nav.navigate(SourceEditRoute(type = type.name, scan = scan)) },
                    onEdit = { nav.navigate(SourceEditRoute(id = it)) },
                )
            }
            composable<SourceEditRoute> { entry ->
                val route = entry.toRoute<SourceEditRoute>()
                SourceEditScreen(
                    sourceId = route.id,
                    type = runCatching { SourceType.valueOf(route.type) }.getOrDefault(SourceType.RomM),
                    startScanning = route.scan,
                    onBack = { goBack(entry) },
                    onSaved = { if (route.firstRun) { setupPage = ArtPage; nav.navigate(OnboardingRoute) { popUpTo(0) { inclusive = true } } } else goBack(entry) },
                )
            }
            composable<ShelfEditRoute> { entry ->
                ShelfEditScreen(shelfId = entry.toRoute<ShelfEditRoute>().id, onBack = { goBack(entry) })
            }
        }
    }

    val closed by container.earlyClose.closed.collectAsState()
    closed?.let { ClosedEarlyPopup(it) { container.earlyClose.seen() } }

    if (quickMenu) QuickMenu(
        onDismiss = { quickMenu = false; AppLog.info("Menu", "Quick menu closed") },
        go = { route ->
            quickMenu = false
            if (route == HomeRoute) nav.popBackStack(HomeRoute, inclusive = false) else nav.navigate(route) { launchSingleTop = true }
        },
        onEmulators = { quickMenu = false; emulators = true },
        onControllers = { quickMenu = false; controllers = true },
    )
    if (emulators) EmulatorsDialog { emulators = false }
    if (controllers) ControllersDialog { controllers = false }
}

/** Asks before Back closes the app. Put it before a root screen's content, so the screen's own back handling wins. */
@Composable
internal fun ExitOnBack() {
    var asking by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // There is nothing to go back to behind the home screen, so Back does nothing there.
    BackHandler { asking = !HomeApp.isDefault(context) }
    if (asking) ExitDialog(
        onExit = {
            asking = false
            generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()?.finish()
        },
        onDismiss = { asking = false },
    )
}

/** "Exit the App?": one press of the confirm button exits, one press of back stays. */
@Composable
internal fun ExitDialog(onExit: () -> Unit, onDismiss: () -> Unit) {
    NeonPopup(str(R.string.exit_title), onDismiss, confirm = PopupChoice(PadButton.A, str(R.string.action_exit), onClick = onExit))
}

/** An emulator closed right after a game was started in it, which looks like nothing happened at all. */
@Composable
internal fun ClosedEarlyPopup(closed: ClosedEarly, onDismiss: () -> Unit) {
    NeonPopup(
        str(R.string.closed_early_title, closed.emulator), onDismiss,
        text = listOfNotNull(
            str(R.string.closed_early_text, closed.game, closed.emulator),
            if (closed.others) str(R.string.closed_early_other, closed.systemName) else null,
        ).joinToString("\n"),
        maxWidth = 560.dp,
    )
}

/** The Start-button menu: shortcuts that work from every screen. */
@Composable
private fun QuickMenu(onDismiss: () -> Unit, go: (Any) -> Unit, onEmulators: () -> Unit, onControllers: () -> Unit) {
    PadDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Pad buttons go to the popup on top, so Start closes the menu from in here.
        PadHandler { if (it == PadButton.Start) onDismiss() }
        // Tapping outside the panel closes the menu. Not with clickable: that would take the focus, and show no selector.
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } },
            contentAlignment = Alignment.Center,
        ) { QuickMenuPanel(onDismiss, go, onEmulators, onControllers) }
    }
}

private class QuickAction(val icon: ImageVector, val label: String, val detail: String? = null, val onClick: () -> Unit)

/** The wide panel of the quick menu: every shortcut as a large tile, all on screen at once. */
@Composable
internal fun QuickMenuPanel(onDismiss: () -> Unit, go: (Any) -> Unit, onEmulators: () -> Unit, onControllers: () -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val sync by container.sync.state.collectAsState()
    val layout = settings.prefs.homeLayout
    val context = LocalContext.current
    val actions = listOf(
        QuickAction(Icons.Filled.Home, str(R.string.home)) { go(HomeRoute) },
        QuickAction(Icons.Filled.Download, str(R.string.downloads_title)) { go(DownloadsRoute) },
        QuickAction(Icons.Filled.CloudSync, str(R.string.sync_now), if (sync.running) sync.current ?: str(R.string.syncing) else null) {
            container.sync.start()
        },
        QuickAction(
            if (layout == HomeLayout.Carousel) Icons.Filled.ViewCarousel else Icons.Filled.GridView,
            str(R.string.home_layout), str(layout.label),
        ) {
            scope.launch { container.settings.updatePrefs { it.copy(homeLayout = it.homeLayout.next()) } }
        },
        QuickAction(Icons.Filled.Dns, str(R.string.sources)) { go(SourcesRoute) },
        QuickAction(Icons.Filled.Settings, str(R.string.settings)) { go(SettingsRoute) },
        QuickAction(Icons.Filled.SportsEsports, str(R.string.emulators_title), onClick = onEmulators),
        QuickAction(Icons.Filled.Gamepad, str(R.string.pads_title), onClick = onControllers),
        QuickAction(Icons.Filled.Apps, str(R.string.apps_title)) { go(AppsRoute) },
        QuickAction(Icons.Filled.Android, str(R.string.android_settings)) {
            onDismiss()
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        },
    )
    val tiles = remember { List(actions.size) { FocusRequester() } }
    PopupFocus(tiles.first())
    /** As in a grid of cards: right from the end of a row goes to the start of the next one, and left goes back. */
    fun rowToRow(at: Int) = Modifier.onKeyEvent { event ->
        val next = when {
            event.type != KeyEventType.KeyDown -> null
            event.key == Key.DirectionRight && at % QuickColumns == QuickColumns - 1 -> at + 1
            event.key == Key.DirectionLeft && at % QuickColumns == 0 -> at - 1
            else -> null
        }
        next?.let { tiles.getOrNull(it)?.requestFocus() } == true
    }
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier.fillMaxWidth(0.9f)
            // Inside the menu's own window the activity does not see the buttons, so Start closes it here.
            .onPreviewKeyEvent { event ->
                if (event.key != Key.ButtonStart && event.key != Key.Menu) false
                else { if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) onDismiss(); true }
            }
            .clip(shape)
            .background(Neon.Panel)
            .border(1.dp, Neon.Third.copy(alpha = 0.45f), shape)
            // Taps between the tiles must not fall through and close the menu.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(str(R.string.quick_menu), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            ControllerHints(listOf(Hint(PadButton.A, str(R.string.hint_select)), Hint(PadButton.B, str(R.string.action_close))))
        }
        actions.chunked(QuickColumns).forEachIndexed { row, chunk ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                chunk.forEachIndexed { column, action ->
                    val at = row * QuickColumns + column
                    QuickTile(action, Modifier.weight(1f).focusRequester(tiles[at]).then(rowToRow(at)))
                }
                repeat(QuickColumns - chunk.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

private const val QuickColumns = 5

@Composable
private fun QuickTile(action: QuickAction, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.height(116.dp).neonClickable(shape, onClick = action.onClick).clip(shape).background(Neon.PanelHigh).padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(action.icon, null, tint = Neon.Text, modifier = Modifier.size(38.dp))
        Text(
            // A long name at the largest text gets a second line.
            action.label, maxLines = if (action.detail == null) 2 else 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp),
        )
        if (action.detail != null) Text(
            action.detail, color = Neon.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
