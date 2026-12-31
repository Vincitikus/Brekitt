package com.vincitikus.brekitt.ui.home

import com.vincitikus.brekitt.ui.components.keysInUse
import com.vincitikus.brekitt.ui.components.requestPageFocus
import com.vincitikus.brekitt.ui.components.takePageFocus
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.AppContainer
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.ui.detail.canPlay
import com.vincitikus.brekitt.ui.detail.CoreOffer
import com.vincitikus.brekitt.ui.detail.InstallOffer
import com.vincitikus.brekitt.ui.detail.MissingCore
import com.vincitikus.brekitt.ui.detail.missingCore
import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.emulators.AndroidGames
import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import com.vincitikus.brekitt.data.emulators.InstalledEmulator
import com.vincitikus.brekitt.data.library.Library
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.LibrarySystem
import com.vincitikus.brekitt.data.library.Played
import com.vincitikus.brekitt.data.settings.HomeLayout
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.CoverImage
import com.vincitikus.brekitt.ui.components.GameCard
import com.vincitikus.brekitt.ui.components.Pill
import com.vincitikus.brekitt.ui.components.SectionTitle
import com.vincitikus.brekitt.ui.components.SystemIcon
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.LogosWithoutName
import com.vincitikus.brekitt.ui.components.rememberSystemLogo
import com.vincitikus.brekitt.ui.components.systemBarHeight
import com.vincitikus.brekitt.ui.components.systemLook
import com.vincitikus.brekitt.ui.detail.playedFor
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** The layout after [this] in the order the setting steps through. */
fun HomeLayout.next(): HomeLayout = HomeLayout.entries[(ordinal + 1) % HomeLayout.entries.size]

val HomeLayout.label: Int
    get() = when (this) {
        HomeLayout.Carousel -> R.string.layout_carousel
        HomeLayout.Grid -> R.string.layout_grid
        HomeLayout.Continue -> R.string.layout_continue
        HomeLayout.SideList -> R.string.layout_side_list
    }

/** The games to go on with: the last played first, newest sitting first. Games no source lists any more are left out. */
fun continueGames(library: Library, played: Map<String, Played>, limit: Int = 4): List<LibraryGame> =
    played.entries.filter { it.value.lastPlayedAt > 0 }.sortedByDescending { it.value.lastPlayedAt }
        .mapNotNull { library.byKey[it.key] }.take(limit)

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
    if (container.missingCore(with, game.system, file) != null) return false
    return runCatching { with.start(context, file, game.system) }
        .onFailure { AppLog.warn("Play", "${with.emulator.name} did not start ${game.fileName}", it) }
        .onSuccess {
            AppLog.info("Play", "Started ${game.fileName} in ${with.emulator.name} (${with.packageName}) from the home screen")
            container.playTimes.started(game.key)
            container.earlyClose.started(with, game.title, game.systemName, EmulatorCatalog.installed(context, game.system).size > 1)
        }.isSuccess
}

/** The console's chosen emulator when it is still installed, else the only one there is. */
private fun emulatorOf(container: AppContainer, context: Context, game: LibraryGame): InstalledEmulator? {
    val found = EmulatorCatalog.installed(context, game.system)
    val chosen = container.settings.current.prefs.emulators[game.system]
    return found.firstOrNull { it.emulator.id == chosen } ?: found.singleOrNull()
}

/** Whether [game] can be started without downloading it first. */
private suspend fun isHere(container: AppContainer, game: LibraryGame): Boolean =
    game.system == com.vincitikus.brekitt.data.steam.Steam.System ||
        withContext(Dispatchers.IO) { game.fileHere(container.settings.current) != null }

/** A console as a card with only its logo. */
@Composable
private fun LogoCard(system: LibrarySystem?, modifier: Modifier, selected: Boolean = true, onFocused: () -> Unit = {}, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val look = system?.let { systemLook(it.slug, it.name) }
    val color = look?.color ?: Neon.Highlight
    Box(
        modifier.onFocusChanged { if (it.hasFocus) onFocused() }.neonClickable(shape, glow = false, color = color, onClick = onClick)
            .background(Neon.Panel).background(Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), Color.Transparent))).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (system == null || look == null) {
            Text(str(R.string.library), maxLines = 1, style = MaterialTheme.typography.titleSmall, modifier = Modifier.alpha(if (selected) 1f else 0.6f))
        } else {
            val logo = rememberSystemLogo(look, system.slug)
            if (logo != 0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painterResource(logo), system.name, colorFilter = ColorFilter.tint(Color.White.copy(alpha = if (selected) 0.94f else 0.55f)),
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().weight(1f),
                )
                if (system.slug in LogosWithoutName) Text(system.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
            } else SystemIcon(look, system.slug, 30.dp)
        }
    }
}

/** Layout "Continue": the last played game large and ready to start, a few more beside it, and the consoles in a row below. */
@Composable
fun HomeContinue(
    library: Library, systems: List<LibrarySystem>,
    onOpenGame: (String) -> Unit, onOpenSystem: (String) -> Unit, onOpenLibrary: () -> Unit,
) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val played by container.playTimes.played.collectAsState()
    val recent = remember(library, played) { continueGames(library, played) }
    val first = remember { FocusRequester() }
    val keys = keysInUse()
    LaunchedEffect(recent.isEmpty(), keys) { first.takePageFocus() }
    var offer by remember { mutableStateOf<Pair<LibraryGame, com.vincitikus.brekitt.data.updates.Installable>?>(null) }
    var core by remember { mutableStateOf<Pair<LibraryGame, MissingCore>?>(null) }
    fun play(game: LibraryGame) {
        scope.launch {
            if (startNow(container, context, game)) return@launch
            val here = isHere(container, game)
            if (here) emulatorOf(container, context, game)?.let { container.missingCore(it, game.system, java.io.File(game.fileName)) }?.let { core = game to it; return@launch }
            val app = com.vincitikus.brekitt.data.updates.AppInstaller.forSystem(game.system)
            // Only an emulator is missing: it can be got right here. Anything else is settled on the game's page.
            if (app != null && !canPlay(context, game.system) && here) offer = game to app else onOpenGame(game.key)
        }
    }
    core?.let { (game, missing) ->
        CoreOffer(missing, onReady = { core = null; play(game) }, onDismiss = { core = null })
    }
    offer?.let { (game, app) ->
        InstallOffer(app, game.system, game.systemName, java.io.File(game.fileName), onReady = { offer = null; play(game) }, onDismiss = { offer = null })
    }

    Column(Modifier.fillMaxSize().padding(top = 4.dp, bottom = systemBarHeight() + 34.dp)) {
        recent.firstOrNull()?.let { game ->
            Row(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                val shape = RoundedCornerShape(14.dp)
                CoverImage(
                    game.coverUrl, game.title,
                    Modifier.fillMaxHeight().aspectRatio(0.72f).focusRequester(first)
                        .neonClickable(shape) { play(game) }
                        .clip(shape).background(Neon.Panel),
                )
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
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
                Row(Modifier.fillMaxHeight(0.7f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    recent.drop(1).forEach { other ->
                        CoverImage(
                            other.coverUrl, other.title,
                            Modifier.fillMaxHeight().aspectRatio(0.72f).neonClickable(RoundedCornerShape(10.dp)) { onOpenGame(other.key) }
                                .clip(RoundedCornerShape(10.dp)).background(Neon.Panel),
                        )
                    }
                }
            }
        }
        SectionTitle(str(R.string.consoles), Modifier.padding(start = 24.dp, bottom = 4.dp))
        val cards: @Composable (Modifier) -> Unit = { size ->
            LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item(key = LibraryKey) { LogoCard(null, if (recent.isEmpty()) size.focusRequester(first) else size, onClick = onOpenLibrary) }
                items(systems, key = { it.slug }) { system -> LogoCard(system, size) { onOpenSystem(system.slug) } }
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
    onOpenGame: (String) -> Unit, onOpenSystem: (String) -> Unit, onOpenLibrary: () -> Unit,
) {
    val container = LocalContainer.current
    val badges by container.badges.collectAsState()
    // An empty name stands for all games.
    var selected by rememberSaveable { mutableStateOf(systems.firstOrNull()?.slug.orEmpty()) }
    val current = systems.firstOrNull { it.slug == selected }
    val games = remember(library, selected) { if (selected.isEmpty()) library.games else library.games.filter { it.system == selected } }
    val first = remember { FocusRequester() }
    val state = rememberLazyListState()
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
        LazyColumn(
            Modifier.width(170.dp).focusProperties {
                onEnter = { if (requestedFocusDirection in ArrowKeys) chosen.requestPageFocus() }
            }.focusGroup(), state, verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(top = 2.dp, bottom = systemBarHeight() + 40.dp, start = 2.dp, end = 2.dp),
        ) {
            items(systems, key = { it.slug }) { system ->
                LogoCard(
                    system, Modifier.fillMaxWidth().height(50.dp).then(start(system.slug)),
                    selected = system.slug == selected, onFocused = { selected = system.slug },
                ) { onOpenSystem(system.slug) }
            }
            item(key = LibraryKey) {
                LogoCard(null, Modifier.fillMaxWidth().height(50.dp).then(start(LibraryKey)), selected = selected.isEmpty(), onFocused = { selected = "" }, onClick = onOpenLibrary)
            }
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(end = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    current?.name ?: str(R.string.library), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                Pill(gamesCount(games.size), current?.let { systemLook(it.slug, it.name).color } ?: Neon.Highlight)
            }
            if (games.isEmpty()) Text(
                str(R.string.empty_games), color = Neon.TextDim, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().padding(top = 40.dp, end = 20.dp),
            ) else LazyVerticalGrid(
                GridCells.Fixed(5), contentPadding = PaddingValues(start = 2.dp, top = 2.dp, end = 20.dp, bottom = systemBarHeight() + 44.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(games, key = { it.key }) { game -> GameCard(game, badges, showSystem = selected.isEmpty(), onClick = { onOpenGame(game.key) }) }
            }
        }
    }
}
