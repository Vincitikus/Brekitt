package com.vincitikus.brekitt.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.library.Library
import com.vincitikus.brekitt.data.library.LibrarySystem
import com.vincitikus.brekitt.data.library.SyncState
import com.vincitikus.brekitt.data.settings.AppSettings
import com.vincitikus.brekitt.data.settings.HomeLayout
import com.vincitikus.brekitt.data.systems.SystemCatalog
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.ControllerHints
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.LoadingState
import com.vincitikus.brekitt.ui.components.MessageState
import com.vincitikus.brekitt.ui.components.NeonTopBar
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.data.art.ArtKind
import com.vincitikus.brekitt.ui.card.CardMenu
import com.vincitikus.brekitt.ui.card.CardTarget
import com.vincitikus.brekitt.ui.components.ConsoleLogo
import com.vincitikus.brekitt.ui.components.PageBackdrop
import com.vincitikus.brekitt.ui.components.rememberConsoleArt
import com.vincitikus.brekitt.ui.components.rememberGameArt
import com.vincitikus.brekitt.ui.console.ShopKey
import com.vincitikus.brekitt.ui.components.keysInUse
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.systemLook
import com.vincitikus.brekitt.ui.components.takePageFocus
import com.vincitikus.brekitt.ui.components.Pill
import com.vincitikus.brekitt.ui.components.rememberGridRows
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import com.vincitikus.brekitt.ui.components.systemBarHeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.vincitikus.brekitt.ui.components.TextInputDialog
import com.vincitikus.brekitt.ui.shelves.ShelvesDialog
import kotlinx.coroutines.launch
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon

/** The systems the home screen shows: those with games, plus known empty ones when asked. */
fun homeSystems(library: Library, settings: AppSettings): List<LibrarySystem> {
    if (settings.prefs.hideEmptySystems) return library.systems
    val have = library.systems.map { it.slug }.toSet()
    val empty = (settings.prefs.suggestedFolders.keys + settings.prefs.systems.keys)
        .filter { it !in have }
        .mapNotNull { slug -> SystemCatalog.get(slug)?.let { LibrarySystem(slug, it.name, 0, it) } }
    return library.systems + empty.sortedBy { it.name }
}

@Composable
fun HomeScreen(
    onOpenSystem: (String) -> Unit,
    onOpenLibrary: () -> Unit,
    onSearch: () -> Unit,
    onDownloads: () -> Unit,
    onSettings: () -> Unit,
    onSources: () -> Unit,
    onOpenShelf: (String) -> Unit = {},
    onEditShelf: (String) -> Unit = {},
    onOpenGame: (String) -> Unit = {},
    /** Opens a console's shop: all its games that the sources have. */
    onOpenShop: (String) -> Unit = {},
) {
    val container = LocalContainer.current
    val library by container.library.library.collectAsState()
    val settings by container.settings.settings.collectAsState()
    val sync by container.sync.state.collectAsState()
    val downloads by container.downloads.all.collectAsState()

    val shelves by container.shelves.shelves.collectAsState()
    val scope = rememberCoroutineScope()
    var shelvesOpen by remember { mutableStateOf(false) }
    var newShelf by remember { mutableStateOf(false) }
    var views by remember { mutableStateOf(false) }
    // The card the selector is on: a console, a game, or neither.
    var focused by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf<CardTarget?>(null) }
    val shown = remember(library, settings.prefs) { library?.let { homeSystems(it, settings) }.orEmpty() }
    fun target(key: String): CardTarget? = shown.firstOrNull { it.slug == key.removePrefix(ShopKey) || it.slug == key }?.let(CardTarget::Console)
        ?: library?.byKey?.get(key)?.let(CardTarget::Game)
    fun openMenu(key: String) { target(key)?.let { menu = it } }
    val on = target(focused)
    PadHandler(enabled = !shelvesOpen && !newShelf && !views && menu == null) {
        when (it) {
            PadButton.Y -> onSearch()
            PadButton.X -> views = true
            PadButton.Select -> openMenu(focused)
            PadButton.L3 -> (on as? CardTarget.Game)?.let { card -> onOpenGame(card.game.key) }
            else -> Unit
        }
    }
    if (views) ViewsDialog({ views = false }, startOnGames = false)
    menu?.let { CardMenu(it, onDismiss = { menu = null }, onOpenGame) }
    val background = when (on) {
        is CardTarget.Console -> rememberConsoleArt(on.system.slug, ArtKind.Background)
        is CardTarget.Game -> rememberGameArt(on.game, ArtKind.Background)
        null -> null
    }
    PageBackdrop(background)
    if (shelvesOpen) ShelvesDialog(
        shelves,
        onPick = { shelf -> shelvesOpen = false; onOpenShelf(shelf.id) },
        onDismiss = { shelvesOpen = false },
        emptyText = str(R.string.shelf_hint),
        onCreate = { shelvesOpen = false; newShelf = true },
    )
    if (newShelf) TextInputDialog(
        str(R.string.shelf_new), "", str(R.string.shelf_name),
        onSave = { name -> newShelf = false; scope.launch { onEditShelf(container.shelves.create(name).id) } },
        onDismiss = { newShelf = false },
        hint = str(R.string.shelf_hint),
    )

    Column(Modifier.fillMaxSize()) {
        NeonTopBar(
            // No logo or name here: settings on the left, search and downloads on the right.
            title = "",
            subtitle = syncLine(sync),
            leading = { IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, str(R.string.settings)) } },
            actions = {
                if (sync.running) CircularProgressIndicator(Modifier.size(20.dp), color = Neon.Accent, strokeWidth = 2.dp)
                else if (sync.errors.isNotEmpty()) IconButton(onClick = onSources) {
                    Icon(Icons.Filled.Warning, str(R.string.sync_problems), tint = Neon.Error)
                }
                if (on != null) IconButton(onClick = { openMenu(focused) }) {
                    Icon(Icons.Filled.Edit, str(if (on is CardTarget.Game) R.string.edit_game else R.string.edit_console))
                }
                IconButton(onClick = { views = true }) { Icon(Icons.Filled.ViewCarousel, str(R.string.views)) }
                IconButton(onClick = { shelvesOpen = true }) { Icon(Icons.Filled.Bookmarks, str(R.string.action_shelves)) }
                IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, str(R.string.search)) }
                Box {
                    IconButton(onClick = onDownloads) { Icon(Icons.Filled.Download, str(R.string.downloads_title)) }
                    // A small count at the icon's top right corner, clear of the arrow.
                    val active = downloads.count { it.status.isActive }
                    if (active > 0) Text(
                        "$active", color = Neon.Night, fontSize = 8.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = (-1).dp, y = 3.dp)
                            .defaultMinSize(minWidth = 12.dp).background(Neon.Highlight, RoundedCornerShape(50)).padding(horizontal = 3.dp, vertical = 2.dp),
                    )
                }
            },
        )
        val current = library
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                current == null -> LoadingState()
                settings.enabledSources.isEmpty() ->
                    MessageState(str(R.string.home_no_sources), str(R.string.sources), onSources)
                current.games.isEmpty() && sync.running -> LoadingState(label = sync.current ?: str(R.string.syncing))
                current.games.isEmpty() -> MessageState(
                    sync.errors.values.firstOrNull() ?: str(R.string.home_empty),
                    str(R.string.sync_now), { container.sync.start() },
                )
                else -> {
                    // Another layout says anew which card it starts on.
                    val onFocus = { key: String -> focused = key }
                    when (settings.prefs.homeLayout) {
                        HomeLayout.ConsoleList, HomeLayout.Carousel ->
                            HomeConsoleList(shown, onOpenSystem, onOpenLibrary, onFocus, ::openMenu, carousel = settings.prefs.homeLayout == HomeLayout.Carousel)
                        HomeLayout.Grid -> SystemGrid(shown, current.games.size, onOpenSystem, onOpenLibrary, onFocus, ::openMenu)
                        HomeLayout.Continue -> HomeContinue(current, shown, onOpenGame, onOpenSystem, onOpenLibrary, onFocus, ::openMenu)
                        HomeLayout.SideList -> HomeSideList(current, shown, onOpenGame, onOpenSystem, onOpenLibrary, onOpenShop, onFocus, ::openMenu)
                    }
                }
            }
            ControllerHints(
                listOfNotNull(
                    Hint(PadButton.A, str(if (on is CardTarget.Game) R.string.action_play else R.string.hint_open)),
                    Hint(PadButton.Y, str(R.string.search)),
                    Hint(PadButton.X, str(R.string.views)),
                    on?.let { Hint(PadButton.Select, str(if (it is CardTarget.Game) R.string.edit_game else R.string.edit_console)) },
                    Hint(PadButton.L3, str(R.string.game_info)).takeIf { on is CardTarget.Game },
                    Hint(PadButton.R3, str(R.string.downloads_title)),
                    Hint(PadButton.Start, str(R.string.hint_menu)),
                ),
                Modifier.align(Alignment.BottomCenter).padding(bottom = systemBarHeight() + 2.dp),
            )
        }
    }
}

@Composable
private fun syncLine(sync: SyncState): String? = when {
    sync.running -> sync.current?.let { str(R.string.syncing_what, it) } ?: str(R.string.syncing)
    sync.errors.isNotEmpty() -> str(R.string.sync_problems)
    else -> null
}

@Composable
internal fun gamesCount(count: Int): String = pluralStringResource(R.plurals.games_count, count, count)

/** "12 Installed": what a console's page shows, next to its shop. */
@Composable
internal fun installedCount(system: String): String =
    str(R.string.installed_count, LocalContainer.current.consoles.collectAsState().value?.get(system)?.here?.size ?: 0)

@Composable
private fun SystemGrid(
    systems: List<LibrarySystem>, total: Int, onOpenSystem: (String) -> Unit, onOpenLibrary: () -> Unit,
    onFocus: (String) -> Unit, onMenu: (String) -> Unit,
) {
    val state = rememberLazyGridState()
    // The card the selector starts on: the one opened last, so coming back from a console finds it again.
    var place by rememberSaveable { mutableStateOf(LibraryKey) }
    val first = remember { FocusRequester() }
    val keys = keysInUse()
    LaunchedEffect(keys) {
        place = placeInView(place, state.layoutInfo.visibleItemsInfo.map { it.key })
        first.takePageFocus()
    }
    fun start(key: String) = if (key == place) Modifier.focusRequester(first) else Modifier
    val rows = rememberGridRows(state)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = rows.rows(),
        state = state,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = systemBarHeight() + 44.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = LibraryKey) {
            Tile(str(R.string.library), gamesCount(total), Neon.Highlight, { place = LibraryKey; onOpenLibrary() }, start(LibraryKey).then(rows.card(0)), { onFocus(LibraryKey) }) { GameShelf(Modifier.size(TileArt * 1.5f, TileArt)) }
        }
        itemsIndexed(systems, key = { _, system -> system.slug }) { index, system ->
            val look = systemLook(system.slug, system.name)
            Tile(
                system.name, installedCount(system.slug), look.color, { place = system.slug; onOpenSystem(system.slug) }, start(system.slug).then(rows.card(index + 1)),
                { onFocus(system.slug) }, { onMenu(system.slug) },
            ) { ConsoleLogo(system.slug, system.name, Modifier.fillMaxWidth().height(TileArt), iconSize = TileArt, writeName = false) }
        }
    }
}

/** The key of the card for all games, which no console's name can be. */
internal const val LibraryKey = "library"

/** [wanted] while it is among the items on the screen, else the first of those: only an item that is there can be selected. */
internal fun placeInView(wanted: String, visible: List<Any>): String =
    if (visible.isEmpty() || wanted in visible) wanted else visible.first().toString()

private val TileArt = 54.dp

/** One card of the grid, coloured like the same console's card in the carousel but without a glow. */
@Composable
private fun Tile(title: String, detail: String, color: Color, onClick: () -> Unit, modifier: Modifier, onFocused: () -> Unit, onMenu: () -> Unit = {}, art: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) onFocused() }.neonClickable(shape, glow = false, color = color, onLongClick = onMenu, onClick = onClick)
            .background(Neon.Panel.copy(alpha = 0.72f)).background(Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), Color.Transparent)))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Every card gives its picture the same room, so all cards come out the same size.
        Box(Modifier.fillMaxWidth().height(TileArt), contentAlignment = Alignment.Center) { art() }
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        Pill(detail, color, Modifier.padding(top = 6.dp))
    }
}
