package com.vincitikus.brekitt.ui.home

import com.vincitikus.brekitt.ui.controllers.controllersReady
import com.vincitikus.brekitt.ui.components.PadGrid
import com.vincitikus.brekitt.ui.components.PadColumn
import com.vincitikus.brekitt.ui.components.keysInUse
import com.vincitikus.brekitt.ui.components.requestPageFocus
import com.vincitikus.brekitt.ui.components.takePageFocus
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.AppContainer
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.ui.detail.missingCore
import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.emulators.AndroidGames
import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import com.vincitikus.brekitt.data.emulators.InstalledEmulator
import com.vincitikus.brekitt.data.emulators.RetroArchGames
import com.vincitikus.brekitt.data.library.Library
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.LibrarySystem
import com.vincitikus.brekitt.data.library.Played
import com.vincitikus.brekitt.data.settings.HomeLayout
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.ConsoleLogo
import com.vincitikus.brekitt.ui.components.CoverImage
import com.vincitikus.brekitt.ui.components.ShopCard
import com.vincitikus.brekitt.ui.console.ShopKey
import com.vincitikus.brekitt.ui.components.GameCard
import com.vincitikus.brekitt.ui.components.Pill
import com.vincitikus.brekitt.ui.components.SectionTitle
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.rememberGridRows
import com.vincitikus.brekitt.ui.components.systemBarHeight
import com.vincitikus.brekitt.ui.components.systemLook
import com.vincitikus.brekitt.ui.detail.playedFor
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** The layout after [this] in the order the setting steps through. */
fun HomeLayout.next(): HomeLayout = HomeLayout.entries[(ordinal + 1) % HomeLayout.entries.size]

val HomeLayout.label: Int
    get() = when (this) {
        HomeLayout.ConsoleList -> R.string.layout_console_list
        HomeLayout.Carousel -> R.string.layout_carousel
        HomeLayout.Grid -> R.string.layout_grid
        HomeLayout.Continue -> R.string.layout_continue
        HomeLayout.SideList -> R.string.layout_side_list
    }

/** The games to go on with: the last played first, newest sitting first. Games no source lists any more are left out. */
fun continueGames(library: Library, played: Map<String, Played>, limit: Int = 12): List<LibraryGame> =
    played.entries.filter { it.value.lastPlayedAt > 0 }.sortedByDescending { it.value.lastPlayedAt }
        .mapNotNull { library.byKey[it.key] }.take(limit)

/** What stands beside the last played game: the ones played before it, then games on this device that were not played yet. */
fun nextGames(played: List<LibraryGame>, here: List<LibraryGame>, limit: Int = 12): List<LibraryGame> =
    (played.drop(1) + (here - played.toSet()).sortedBy { it.title.lowercase() }).distinctBy { it.key }.take(limit)

/**
 * Starts [game] at once when it is on this device and there is no doubt about its emulator.
 * False means the game's page should open instead, where the choice can be made.
 */
suspend fun startNow(container: AppContainer, context: Context, game: LibraryGame): Boolean {
    if (game.system == com.vincitikus.brekitt.data.steam.Steam.System) return com.vincitikus.brekitt.data.steam.Steam.start(context, container.playTimes, game.key)
    if (game.system == AndroidGames.System) {
        val state = withContext(Dispatchers.IO) { game.fileHere(container.settings.current)?.let { AndroidGames.read(context, it) } }
        if (state?.installed != true || !AndroidGames.start(context, state.packageName)) return false
        container.playTimes.started(game.key)
        return true
    }
    val with = emulatorOf(container, context, game) ?: return false
    val file = withContext(Dispatchers.IO) {
        game.fileHere(container.settings.current)?.let { EmulatorCatalog.playFile(it, game.system) }
    } ?: return false
    val retroArch = with.emulator.id == "retroarch"
    if (retroArch) withContext(Dispatchers.IO) { RetroArchGames.placeBios(container.settings.current, game.system) }
    if (container.missingCore(with, game.system, file) != null) return false
    if (container.players.question(with) != null || !container.players.prepare(with, game.system, file)) return false
    if (container.players.worksAgain()) controllersReady(context)
    // A setup left half way is not what the person wants now.
    container.guide.stop()
    val given = if (retroArch) withContext(Dispatchers.IO) { RetroArchGames.prepare(game.system, file) } else file
    return runCatching { with.start(context, given, game.system, container.players.sentAlong(with)) }
        .onFailure { AppLog.warn("Play", "${with.emulator.name} did not start ${game.fileName}", it) }
        .onSuccess {
            AppLog.info("Play", "Started ${game.fileName} in ${with.emulator.name} (${with.packageName}) from the home screen")
            container.playTimes.started(game.key)
            container.earlyClose.started(with, game.title, game.systemName, EmulatorCatalog.installed(context, game.system).size > 1)
        }.isSuccess
}

/** The console's chosen emulator when it is still installed, else the only one there is. */
internal fun emulatorOf(container: AppContainer, context: Context, game: LibraryGame): InstalledEmulator? {
    val found = EmulatorCatalog.installed(context, game.system)
    val chosen = container.settings.current.emulatorFor(game.key, game.system)
    return found.firstOrNull { it.emulator.id == chosen } ?: found.singleOrNull()
}

/** Whether [game] can be started without downloading it first. */
internal suspend fun isHere(container: AppContainer, game: LibraryGame): Boolean =
    game.system == com.vincitikus.brekitt.data.steam.Steam.System ||
        withContext(Dispatchers.IO) { game.fileHere(container.settings.current) != null }

/** A console as a card with only its logo. */
@Composable
private fun LogoCard(system: LibrarySystem?, modifier: Modifier, selected: Boolean = true, onFocused: () -> Unit = {}, onMenu: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val color = system?.let { systemLook(it.slug, it.name).color } ?: Neon.Highlight
    Box(
        modifier.onFocusChanged { if (it.hasFocus) onFocused() }.neonClickable(shape, glow = false, color = color, onLongClick = onMenu, onClick = onClick)
            .background(Neon.Panel.copy(alpha = 0.72f)).background(Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), Color.Transparent))).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (system == null) Text(str(R.string.library), maxLines = 1, style = MaterialTheme.typography.titleSmall, modifier = Modifier.alpha(if (selected) 1f else 0.6f))
        else ConsoleLogo(system.slug, system.name, Modifier.fillMaxSize(), alpha = if (selected) 0.94f else 0.55f, iconSize = 30.dp)
    }
}

/** Layout "Continue": the last played game large and ready to start, a few more beside it, and the consoles in a row below. */
@Composable
fun HomeContinue(
    library: Library, systems: List<LibrarySystem>,
    onOpenGame: (String) -> Unit, onOpenSystem: (String) -> Unit, onOpenLibrary: () -> Unit,
    onFocus: (String) -> Unit, onMenu: (String) -> Unit,
) {
    val container = LocalContainer.current
    val played by container.playTimes.played.collectAsState()
    val consoles by container.consoles.collectAsState()
    val recent = remember(library, played) { continueGames(library, played) }
    val next = remember(recent, consoles) { nextGames(recent, consoles.orEmpty().values.flatMap { it.here }) }
    val first = remember { FocusRequester() }
    // The game after the large one. On a narrow screen it stands below it, and right goes there all the same.
    val second = remember { FocusRequester() }
    val keys = keysInUse()
    LaunchedEffect(recent.isEmpty(), keys) { first.takePageFocus() }
    val play = rememberPlayer(onOpenGame)

    Column(Modifier.fillMaxSize().padding(top = 4.dp, bottom = systemBarHeight() + 34.dp)) {
        recent.firstOrNull()?.let { game ->
            val large: @Composable () -> Unit = {
                val shape = RoundedCornerShape(14.dp)
                CoverImage(
                    game.coverUrl, game.title,
                    Modifier.fillMaxHeight().aspectRatio(0.72f, matchHeightConstraintsFirst = true).focusRequester(first)
                        .focusProperties { if (next.isNotEmpty()) right = second }
                        .onFocusChanged { if (it.hasFocus) onFocus(game.key) }
                        .neonClickable(shape, onLongClick = { onMenu(game.key) }) { play(game) }
                        .clip(shape).background(Neon.Panel),
                )
            }
            val about: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier.padding(horizontal = 16.dp)) {
                    SectionTitle(str(R.string.layout_continue), Modifier.padding(top = 0.dp))
                    Text(game.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall)
                    val times = played[game.key]
                    Text(
                        listOfNotNull(
                            game.systemName,
                            times?.let { str(R.string.played_line, playedFor(it.totalMs), DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it.lastPlayedAt))) },
                        ).joinToString(" · "),
                        color = Neon.TextDim, maxLines = 2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            val others: @Composable (Modifier, PaddingValues) -> Unit = { modifier, edges ->
                LazyRow(modifier, contentPadding = edges, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    items(next, key = { it.key }) { other ->
                        CoverImage(
                            other.coverUrl, other.title,
                            Modifier.fillMaxHeight().aspectRatio(0.72f, matchHeightConstraintsFirst = true)
                                .then(if (other === next.first()) Modifier.focusRequester(second).focusProperties { left = first } else Modifier)
                                .onFocusChanged { if (it.hasFocus) onFocus(other.key) }.neonClickable(RoundedCornerShape(10.dp), onLongClick = { onMenu(other.key) }) { play(other) }
                                .clip(RoundedCornerShape(10.dp)).background(Neon.Panel),
                        )
                    }
                }
            }
            // Left and right stay among the games: at either end the selector must not jump to a button at the top.
            BoxWithConstraints(
                Modifier.fillMaxWidth().weight(1f).focusProperties {
                    onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
                }.focusGroup(),
            ) {
                val room = maxHeight
                if (maxWidth < 600.dp) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    Row(Modifier.fillMaxWidth().height(minOf(room * 0.55f, 250.dp)).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                        large()
                        about(Modifier.weight(1f))
                    }
                    if (next.isNotEmpty()) others(Modifier.fillMaxWidth().height(minOf(room * 0.45f, 210.dp)).padding(top = 14.dp, bottom = 8.dp), PaddingValues(horizontal = 24.dp, vertical = 3.dp))
                } else Row(Modifier.fillMaxSize().padding(start = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    large()
                    about(Modifier.weight(1f))
                    if (next.isNotEmpty()) others(Modifier.weight(1.6f).fillMaxHeight(0.7f), PaddingValues(start = 4.dp, end = 24.dp, top = 3.dp, bottom = 3.dp))
                }
            }
        }
        SectionTitle(str(R.string.consoles), Modifier.padding(start = 24.dp, bottom = 4.dp))
        val cards: @Composable (Modifier) -> Unit = { size ->
            LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item(key = LibraryKey) { LogoCard(null, if (recent.isEmpty()) size.focusRequester(first) else size, onFocused = { onFocus(LibraryKey) }, onMenu = {}, onClick = onOpenLibrary) }
                items(systems, key = { it.slug }) { system -> LogoCard(system, size, onFocused = { onFocus(system.slug) }, onMenu = { onMenu(system.slug) }) { onOpenSystem(system.slug) } }
            }
        }
        cards(Modifier.size(width = 128.dp, height = 92.dp))
        // With nothing played yet there is only the row of consoles, so it sits in the middle.
        if (recent.isEmpty()) Box(Modifier.weight(1f))
    }
}

/** The ways the pad moves the selector. A page that gives an item the focus itself has another direction. */
private val ArrowKeys = setOf(FocusDirection.Left, FocusDirection.Right, FocusDirection.Up, FocusDirection.Down)

/** Layout "Side List": the consoles down the left, and the games of the one in focus beside them. */
@Composable
fun HomeSideList(
    library: Library, systems: List<LibrarySystem>,
    onOpenGame: (String) -> Unit, onOpenSystem: (String) -> Unit, onOpenLibrary: () -> Unit, onOpenShop: (String) -> Unit,
    onFocus: (String) -> Unit, onMenu: (String) -> Unit,
) {
    val container = LocalContainer.current
    val badges by container.badges.collectAsState()
    val consoles by container.consoles.collectAsState()
    val play = rememberPlayer(onOpenGame)
    // An empty name stands for all games.
    var selected by rememberSaveable { mutableStateOf(systems.firstOrNull()?.slug.orEmpty()) }
    val current = systems.firstOrNull { it.slug == selected }
    // All Games shows everything there is; a console what can be played right now, after the card of its shop.
    val games = if (selected.isEmpty()) library.games else consoles?.get(selected)?.here.orEmpty()
    val shop = selected.isNotEmpty() && consoles?.get(selected)?.shop == true
    val firstGame = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    val state = rememberLazyListState()
    val grid = rememberLazyGridState()
    val rows = rememberGridRows(grid)
    val keys = keysInUse()
    // The console the selector starts on: the chosen one, so coming back from its games finds it again.
    var place by remember { mutableStateOf(selected.ifEmpty { LibraryKey }) }
    LaunchedEffect(keys) {
        place = placeInView(selected.ifEmpty { LibraryKey }, state.layoutInfo.visibleItemsInfo.map { it.key })
        first.takePageFocus()
    }
    // The chosen console. Moving from the games into the list goes to it, not to the console level with the game.
    val chosen = remember { FocusRequester() }
    fun start(key: String) = (if (key == place) Modifier.focusRequester(first) else Modifier)
        .then(if (key == selected.ifEmpty { LibraryKey }) Modifier.focusRequester(chosen) else Modifier)

    Row(Modifier.fillMaxSize().padding(start = 14.dp, top = 4.dp)) {
        PadColumn(
            Modifier.width(170.dp).focusProperties {
                onEnter = { if (requestedFocusDirection in ArrowKeys) chosen.requestPageFocus() }
            }.focusGroup(), state, verticalArrangement = Arrangement.spacedBy(6.dp), barAt = 9.dp,
            contentPadding = PaddingValues(top = 2.dp, bottom = systemBarHeight() + 40.dp, start = 2.dp, end = 2.dp),
        ) {
            items(systems, key = { it.slug }) { system ->
                LogoCard(
                    system, Modifier.fillMaxWidth().height(50.dp).then(start(system.slug)),
                    selected = system.slug == selected, onFocused = { selected = system.slug; onFocus(system.slug) }, onMenu = { onMenu(system.slug) },
                ) { onOpenSystem(system.slug) }
            }
            item(key = LibraryKey) {
                LogoCard(null, Modifier.fillMaxWidth().height(50.dp).then(start(LibraryKey)), selected = selected.isEmpty(), onFocused = { selected = ""; onFocus(LibraryKey) }, onMenu = {}, onClick = onOpenLibrary)
            }
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(end = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    current?.name ?: str(R.string.library), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                Pill(if (selected.isEmpty()) gamesCount(games.size) else str(R.string.installed_count, games.size), current?.let { systemLook(it.slug, it.name).color } ?: Neon.Highlight)
            }
            if (games.isEmpty() && !shop) Text(
                str(if (selected.isEmpty()) R.string.empty_games else R.string.empty_installed), color = Neon.TextDim, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().padding(top = 40.dp, end = 20.dp),
            ) else PadGrid(
                GridCells.Fixed(5),
                // Coming from the consoles, the selector starts on the first game rather than on the shop before it.
                Modifier.focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Right) firstGame.requestPageFocus() } }.focusGroup().then(rows.rows(leaveLeft = true)), grid,
                contentPadding = PaddingValues(start = 2.dp, top = 2.dp, end = 20.dp, bottom = systemBarHeight() + 44.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (shop) item(key = ShopKey) {
                    ShopCard({ onOpenShop(selected) }, (if (games.isEmpty()) Modifier.focusRequester(firstGame) else Modifier).then(rows.card(0)), onLongClick = { onMenu(selected) }) { onFocus(ShopKey + selected) }
                }
                itemsIndexed(games, key = { _, game -> game.key }) { index, game ->
                    GameCard(
                        game, badges, showSystem = selected.isEmpty(), onClick = { play(game) },
                        modifier = (if (game === games.first()) Modifier.focusRequester(firstGame) else Modifier).then(rows.card(if (shop) index + 1 else index)),
                        onFocused = { onFocus(game.key) }, onLongClick = { onMenu(game.key) },
                    )
                }
            }
        }
    }
}
