package com.vincitikus.brekitt.ui.console

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.art.ArtKind
import com.vincitikus.brekitt.data.library.ConsoleGames
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.LibrarySystem
import com.vincitikus.brekitt.data.settings.GameView
import com.vincitikus.brekitt.data.systems.SystemCatalog
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.card.CardMenu
import com.vincitikus.brekitt.ui.card.CardTarget
import com.vincitikus.brekitt.ui.components.ConsoleLogo
import com.vincitikus.brekitt.ui.components.ControllerHints
import com.vincitikus.brekitt.ui.components.CoverImage
import com.vincitikus.brekitt.ui.components.GameCard
import com.vincitikus.brekitt.ui.components.GameLogo
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.LoadingState
import com.vincitikus.brekitt.ui.components.MessageState
import com.vincitikus.brekitt.ui.components.NeonTopBar
import com.vincitikus.brekitt.ui.components.OpenPopups
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.ui.components.PageBackdrop
import com.vincitikus.brekitt.ui.components.Reel
import com.vincitikus.brekitt.ui.components.ShopCard
import com.vincitikus.brekitt.ui.components.ShopPicture
import com.vincitikus.brekitt.ui.components.keysInUse
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.rememberConsoleArt
import com.vincitikus.brekitt.ui.components.rememberGameArt
import com.vincitikus.brekitt.ui.components.requestPageFocus
import com.vincitikus.brekitt.ui.components.roomForGlow
import com.vincitikus.brekitt.ui.components.systemBarHeight
import com.vincitikus.brekitt.ui.home.ReelHints
import com.vincitikus.brekitt.ui.home.ViewsDialog
import com.vincitikus.brekitt.ui.home.rememberPlayer
import com.vincitikus.brekitt.ui.library.inOrder
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The key of the card that opens the shop, which no game's key can be. */
internal const val ShopKey = "shop"

private val ZoomSizes = listOf(210.dp, 176.dp, 146.dp, 122.dp, 100.dp)

/** A console, opened: the shop as the first card, then the games of it that are on this device. */
@Composable
fun ConsoleScreen(
    system: String,
    onBack: () -> Unit,
    onOpenGame: (String) -> Unit,
    onOpenShop: () -> Unit,
    onSearch: () -> Unit,
) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val library by container.library.library.collectAsState()
    val consoles by container.consoles.collectAsState()
    val badges by container.badges.collectAsState()
    val console = remember(library, system) {
        library?.systems?.firstOrNull { it.slug == system }
            ?: SystemCatalog.get(system).let { LibrarySystem(system, it?.name ?: system, 0, it) }
    }
    val sort = settings.prefs.librarySort
    val shown = consoles?.let { it[system] ?: ConsoleGames.None }
    val games = remember(shown, sort) { shown?.here.orEmpty().inOrder(sort) }
    val cards = remember(games, shown) { (if (shown?.shop == true) listOf(ShopKey) else emptyList()) + games.map { it.key } }
    // The card the selector is on. It opens on the first game rather than on the shop before it.
    var chosen by rememberSaveable { mutableStateOf("") }
    val current = if (chosen in cards) chosen else cards.firstOrNull { it != ShopKey } ?: cards.firstOrNull().orEmpty()
    val game = remember(games, current) { games.firstOrNull { it.key == current } }
    var menu by remember { mutableStateOf<CardTarget?>(null) }
    var views by remember { mutableStateOf(false) }
    val play = rememberPlayer(onOpenGame)
    fun target(key: String): CardTarget = games.firstOrNull { it.key == key }?.let(CardTarget::Game) ?: CardTarget.Console(console)
    fun open(key: String) { if (key == ShopKey) onOpenShop() else games.firstOrNull { it.key == key }?.let(play) }
    fun zoom(by: Int) { scope.launch { container.settings.updatePrefs { it.copy(gridZoom = (it.gridZoom + by).coerceIn(0, 4)) } } }

    val view = settings.gameView
    PadHandler(enabled = menu == null && !views) {
        when (it) {
            PadButton.Y -> onSearch()
            PadButton.X -> views = true
            PadButton.Select -> menu = target(current)
            PadButton.L1 -> if (view == GameView.Titles && cards.isNotEmpty()) chosen = cards[(cards.indexOf(current) - Jump).coerceAtLeast(0)]
            PadButton.R1 -> if (view == GameView.Titles && cards.isNotEmpty()) chosen = cards[(cards.indexOf(current) + Jump).coerceAtMost(cards.size - 1)]
            PadButton.L2 -> if (view != GameView.Titles) zoom(1)
            PadButton.R2 -> if (view != GameView.Titles) zoom(-1)
            else -> Unit
        }
    }
    menu?.let { CardMenu(it, onDismiss = { menu = null }, onOpenGame) }
    if (views) ViewsDialog({ views = false }, startOnGames = true)

    val background = rememberGameArt(game, ArtKind.Background)
    PageBackdrop(background ?: rememberConsoleArt(system, ArtKind.Background))

    Column(Modifier.fillMaxSize()) {
        NeonTopBar(
            // The titles have the console's logo beside them, which says it already.
            title = if (view == GameView.Titles) "" else console.name,
            subtitle = if (view == GameView.Titles) null else str(R.string.installed_count, games.size),
            onBack = onBack, selectBelow = false,
            actions = {
                IconButton(onClick = { menu = target(current) }) { Icon(Icons.Filled.Edit, str(if (game != null) R.string.edit_game else R.string.edit_console)) }
                IconButton(onClick = { views = true }) { Icon(Icons.Filled.ViewCarousel, str(R.string.views)) }
                IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, str(R.string.search)) }
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                shown == null -> LoadingState()
                cards.isEmpty() -> MessageState(str(R.string.empty_installed))
                view == GameView.Titles -> TitleReel(console, games, cards, current, { chosen = it }, ::open, onOpenGame) { menu = target(it) }
                else -> CardGrid(cards, current, ZoomSizes[settings.prefs.gridZoom.coerceIn(0, 4)]) { key, modifier ->
                    val one = remember(key, games) { games.firstOrNull { it.key == key } }
                    val onMenu = { chosen = key; menu = target(key) }
                    val onClick = { chosen = key; open(key) }
                    when {
                        one == null -> ShopCard(onClick, modifier, onLongClick = onMenu) { chosen = key }
                        view == GameView.Cartridges -> CartridgeCard(one, onClick, modifier, onMenu) { chosen = key }
                        else -> GameCard(one, badges, showSystem = false, onClick = onClick, modifier = modifier.roomForGlow(), onFocused = { chosen = key }, onLongClick = onMenu)
                    }
                }
            }
            ControllerHints(
                listOfNotNull(
                    Hint(PadButton.A, str(if (game != null) R.string.action_play else R.string.shop_open)),
                    Hint(PadButton.B, str(R.string.action_back)),
                    Hint(PadButton.Right, str(R.string.game_info)).takeIf { game != null && view == GameView.Titles },
                    Hint(PadButton.Y, str(R.string.search)),
                    Hint(PadButton.X, str(R.string.views)),
                    Hint(PadButton.L2, str(R.string.hint_zoom), PadButton.R2).takeIf { view != GameView.Titles },
                    Hint(PadButton.Select, str(if (game != null) R.string.edit_game else R.string.edit_console)),
                    Hint(PadButton.R3, str(R.string.downloads_title)),
                ),
                Modifier.align(Alignment.BottomCenter).padding(bottom = systemBarHeight() + 2.dp),
            )
        }
    }
}

/** How far L1 and R1 go in a long list of titles. */
private const val Jump = 10

/** Where the console's logo and the titles stand across the screen: the middle of its first and of its third quarter. */
private const val LogoAt = 0.125f
private const val TitlesAt = 0.625f

@Composable
private fun TitleReel(
    console: LibrarySystem, games: List<LibraryGame>, cards: List<String>, current: String,
    onSelect: (String) -> Unit, onOpen: (String) -> Unit, onInfo: (String) -> Unit, onMenu: (String) -> Unit,
) {
    val focus = remember { FocusRequester() }
    val held = holdFocus(focus)
    val below = systemBarHeight() + ReelHints
    val byKey = remember(games) { games.associateBy { it.key } }
    val shop = str(R.string.shop)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth * 0.19f
        Column(
            Modifier.padding(bottom = below).align(Alignment.CenterStart).offset(x = maxWidth * LogoAt - wide / 2).size(wide, wide * 0.4f + 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ConsoleLogo(console.slug, console.name, Modifier.size(wide, wide * 0.4f), iconSize = wide * 0.4f)
            Text(str(R.string.installed_count, games.size), color = Neon.Text, maxLines = 1, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
        val bag = (maxHeight - below) * 0.56f
        val high = (maxHeight - below) * 0.3f
        Reel(
            cards.size, cards.indexOf(current).coerceAtLeast(0), { onSelect(cards[it]) }, { onOpen(cards[it]) }, { onMenu(cards[it]) },
            focus, modifier = held, at = TitlesAt, title = { byKey[cards[it]]?.title ?: shop }, below = below, round = false,
            // The bag is taller than a title, so it gets smaller to fit above one.
            small = { if (cards[it] == ShopKey) 0.36f else 0.5f }, itemKey = { cards[it] },
            onRight = { val game = byKey[cards[it]]; if (game != null) onInfo(game.key); game != null },
        ) { index, middle ->
            val game = byKey[cards[index]]
            if (game == null) ShopPicture(middle, Modifier.size(bag * 0.72f, bag))
            else GameLogo(game, Modifier.size((maxWidth * 0.36f).coerceAtLeast(200.dp), high.coerceAtMost(220.dp)), 34.sp)
        }
    }
}

/** The cards in rows, starting on [current], which gets the focus back after a popup too. */
@Composable
private fun CardGrid(cards: List<String>, current: String, size: Dp, card: @Composable (String, Modifier) -> Unit) {
    val start = remember { current }
    val focus = remember { FocusRequester() }
    val state = rememberLazyGridState(cards.indexOf(start).coerceAtLeast(0).let { if (it <= 1) 0 else it })
    LazyVerticalGrid(
        GridCells.Adaptive(size), Modifier.fillMaxSize().then(holdFocus(focus)), state,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = systemBarHeight() + 44.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(cards, key = { it }) { key -> card(key, if (key == current) Modifier.focusRequester(focus) else Modifier) }
    }
}

/**
 * Gives the chosen item the focus, and gives it back for a short while: when the page before this one is gone, or
 * a popup closes that changed the view, the focus falls to the back arrow. The result goes on what holds the items: while one of them has the focus, nothing is moved.
 */
@Composable
private fun holdFocus(focus: FocusRequester): Modifier {
    val keys = keysInUse()
    val popup = OpenPopups.any
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(keys, popup) {
        if (popup) return@LaunchedEffect
        repeat(10) {
            if (!inside) focus.requestPageFocus()
            delay(100)
        }
    }
    return Modifier.onFocusChanged { inside = it.hasFocus }
}

/** A game as its cartridge or disc. A game without such a picture shows its cover. */
@Composable
private fun CartridgeCard(game: LibraryGame, onClick: () -> Unit, modifier: Modifier, onMenu: () -> Unit, onFocused: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val picture = rememberGameArt(game, ArtKind.Cartridge)
    Column(
        modifier.aspectRatio(0.72f).onFocusChanged { if (it.isFocused) onFocused() }.neonClickable(shape, onLongClick = onMenu, onClick = onClick)
            .background(Neon.Panel.copy(alpha = 0.72f), shape).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (picture == null) CoverImage(game.coverUrl, "", Modifier.fillMaxSize(), ContentScale.Fit)
            else SubcomposeAsyncImage(
                picture, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                error = { CoverImage(game.coverUrl, "", Modifier.fillMaxSize(), ContentScale.Fit) },
            )
        }
        Text(
            game.title, color = Neon.Text, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp),
        )
    }
}
