package com.vincitikus.brekitt.ui.card

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.LibrarySystem
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.ConsoleLogo
import com.vincitikus.brekitt.ui.components.ControllerHints
import com.vincitikus.brekitt.ui.components.CoverImage
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadDialog
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.PopupOption
import com.vincitikus.brekitt.ui.components.TextInputDialog
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.settings.ConsoleSettingsDialog
import com.vincitikus.brekitt.ui.shelves.ShelvesDialog
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.launch

/** What a card stands for: a console or a game. */
sealed interface CardTarget {
    val name: String

    data class Console(val system: LibrarySystem) : CardTarget { override val name get() = system.name }
    data class Game(val game: LibraryGame) : CardTarget { override val name get() = game.title }
}

private enum class Page { Menu, Art, GetArt, Settings, Shelves, NewShelf }

/** The Select button's menu for one card, the same in every layout: its pictures, its settings and what else can be done with it. */
@Composable
fun CardMenu(target: CardTarget, onDismiss: () -> Unit, onOpenGame: (String) -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var page by remember(target) { mutableStateOf(Page.Menu) }
    when (page) {
        Page.Menu -> CardPopup(target.name, onDismiss, listOf(Hint(PadButton.A, str(R.string.hint_select)), Hint(PadButton.B, str(R.string.action_close)))) {
            PadHandler { if (it == PadButton.Select) onDismiss() }
            CardMenuRows(target, { page = it }, onDismiss, onOpenGame)
        }
        Page.Art -> ArtEditor(target, onGetArt = { page = Page.GetArt }) { page = Page.Menu }
        Page.GetArt -> GetArtPage(target) { page = Page.Menu }
        Page.Settings -> when (target) {
            is CardTarget.Console -> ConsoleSettingsDialog(target.system) { page = Page.Menu }
            is CardTarget.Game -> GameSettingsDialog(target.game) { page = Page.Menu }
        }
        Page.Shelves -> if (target is CardTarget.Game) {
            val shelves by container.shelves.shelves.collectAsState()
            val library by container.library.library.collectAsState()
            ShelvesDialog(
                shelves,
                onPick = { shelf -> library?.let { scope.launch { container.shelves.toggle(shelf.id, target.game.key, it) } } },
                onDismiss = { page = Page.Menu },
                checked = library?.let { all -> shelves.filter { it.contains(target.game, all) }.map { it.id }.toSet() }.orEmpty(),
                emptyText = str(R.string.shelf_hint),
                onCreate = { page = Page.NewShelf },
            )
        }
        Page.NewShelf -> if (target is CardTarget.Game) TextInputDialog(
            str(R.string.shelf_new), "", str(R.string.shelf_name),
            onSave = { name ->
                if (name.isNotBlank()) scope.launch {
                    val shelf = container.shelves.create(name)
                    container.library.library.value?.let { container.shelves.toggle(shelf.id, target.game.key, it) }
                    page = Page.Shelves
                }
            },
            onDismiss = { page = Page.Shelves },
        )
    }
}

@Composable
private fun CardMenuRows(target: CardTarget, go: (Page) -> Unit, onDismiss: () -> Unit, onOpenGame: (String) -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    PopupFocus(first)
    val top = Modifier.focusRequester(first)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(3.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (target) {
            is CardTarget.Console -> {
                MenuRow(str(R.string.edit_art), str(R.string.edit_art_console), top, picture = {
                    ConsoleLogo(target.system.slug, target.system.name, Modifier.fillMaxSize().padding(8.dp), iconSize = 38.dp, writeName = false)
                }) { go(Page.Art) }
                MenuRow(str(R.string.get_art), str(R.string.get_art_detail_console)) { go(Page.GetArt) }
                MenuRow(str(R.string.console_settings), str(R.string.console_settings_detail)) { go(Page.Settings) }
                MenuRow(str(R.string.refresh_console), str(R.string.refresh_console_detail), Modifier.padding(top = 8.dp)) {
                    container.sync.start(onlySystem = target.system.slug)
                    onDismiss()
                }
            }
            is CardTarget.Game -> {
                val game = target.game
                val context = LocalContext.current
                val favorites by container.library.favorites.collectAsState()
                val emulators = remember(game.system) { EmulatorCatalog.installed(context, game.system) }
                MenuRow(str(R.string.edit_art), str(R.string.edit_art_game), top, picture = {
                    CoverImage(game.coverUrl, "", Modifier.fillMaxSize())
                }) { go(Page.Art) }
                MenuRow(str(R.string.get_art), str(R.string.get_art_detail)) { go(Page.GetArt) }
                // Android and Steam games start by themselves: there is no emulator to choose.
                if (emulators.isNotEmpty()) MenuRow(str(R.string.game_settings), str(R.string.game_settings_detail)) { go(Page.Settings) }
                MenuRow(str(if (game.key in favorites) R.string.favorite_remove else R.string.favorite_add), null, Modifier.padding(top = 8.dp)) {
                    scope.launch { container.library.toggleFavorite(game.key) }
                }
                MenuRow(str(R.string.add_to_shelf), null) { go(Page.Shelves) }
                MenuRow(str(R.string.game_info), null, Modifier.padding(top = 8.dp)) { onDismiss(); onOpenGame(game.key) }
            }
        }
    }
}

@Composable
internal fun MenuRow(title: String, detail: String?, modifier: Modifier = Modifier, picture: (@Composable () -> Unit)? = null, checked: Boolean? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.fillMaxWidth().neonClickable(shape, zoom = 1.01f, glow = false, onClick = onClick).background(Neon.PanelHigh, shape)
            .padding(horizontal = 14.dp, vertical = if (picture != null) 9.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picture != null) Box(
            Modifier.padding(end = 14.dp).size(84.dp, 50.dp).clip(RoundedCornerShape(9.dp)).background(Neon.Night.copy(alpha = 0.45f)), contentAlignment = Alignment.Center,
        ) { picture() }
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = if (picture != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall)
            if (detail != null) Text(detail, color = Neon.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        if (checked != null) Switch(checked = checked, onCheckedChange = null)
    }
}

/** The frame of the card's menu and the pages behind it: the title with the buttons beside it, like the quick menu. */
@Composable
internal fun CardPopup(title: String, onDismiss: () -> Unit, hints: List<Hint>, width: Dp = 520.dp, content: @Composable ColumnScope.() -> Unit) {
    PadDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } }, contentAlignment = Alignment.Center) {
            val shape = RoundedCornerShape(22.dp)
            Column(
                Modifier.padding(12.dp).widthIn(max = width).fillMaxWidth().clip(shape).background(Neon.Panel).border(1.dp, Neon.Third.copy(alpha = 0.45f), shape)
                    // Taps between the rows must not fall through and close the menu.
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 4.dp, end = 10.dp))
                    ControllerHints(hints)
                }
                content()
            }
        }
    }
}

/** A game's own emulator, for a game that runs better in another one than its console's, and where the game is. */
@Composable
private fun GameSettingsDialog(game: LibraryGame, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val emulators = remember(game.system) { EmulatorCatalog.installed(context, game.system) }
    val own = settings.prefs.gameEmulators[game.key]
    val focus = remember { FocusRequester() }
    val folder by androidx.compose.runtime.produceState<String?>(null, game.key) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { game.fileHere(container.settings.current)?.path }
    }
    fun pick(id: String?) {
        scope.launch { container.settings.updatePrefs { it.copy(gameEmulators = if (id == null) it.gameEmulators - game.key else it.gameEmulators + (game.key to id)) } }
        onDismiss()
    }
    NeonPopup(game.title, onDismiss, confirm = PopupChoice(PadButton.A, str(R.string.action_select)), text = folder, maxWidth = 560.dp) {
        PopupFocus(focus)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val usual = emulators.firstOrNull { it.emulator.id == settings.prefs.emulators[game.system] } ?: emulators.singleOrNull()
            val same = str(R.string.game_emulator_same)
            PopupOption(usual?.let { "$same (${it.emulator.name})" } ?: same, own == null, if (own == null) Modifier.focusRequester(focus) else Modifier) { pick(null) }
            emulators.forEach { one ->
                PopupOption(one.emulator.name, one.emulator.id == own, if (one.emulator.id == own) Modifier.focusRequester(focus) else Modifier) { pick(one.emulator.id) }
            }
        }
    }
}
