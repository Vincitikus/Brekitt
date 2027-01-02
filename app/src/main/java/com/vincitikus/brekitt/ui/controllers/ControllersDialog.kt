package com.vincitikus.brekitt.ui.controllers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.controllers.Pad
import com.vincitikus.brekitt.data.controllers.PadLink
import com.vincitikus.brekitt.data.controllers.Pads
import com.vincitikus.brekitt.data.controllers.PadsState
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.PopupOption
import com.vincitikus.brekitt.ui.components.TextInputDialog
import com.vincitikus.brekitt.ui.components.evenGlow
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.padScroll
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private enum class Page { Players, Consoles, More, Rename }

/** Every connected controller and which player it is, from the quick menu. */
@Composable
fun ControllersDialog(pads: Pads = LocalContainer.current.pads, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val state by pads.state.collectAsState()
    val settings by container.settings.settings.collectAsState()
    val names = settings.prefs.padNames
    var page by remember { mutableStateOf(Page.Players) }
    // Who the cursor is on, and who is being moved.
    var chosen by remember { mutableStateOf<String?>(null) }
    var held by remember { mutableStateOf<String?>(null) }
    var pressed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pads) {
        pads.pressed.collectLatest { device ->
            pressed = pads.state.value.pads.firstOrNull { it.deviceId == device }?.id
            delay(LitMs)
            pressed = null
        }
    }
    LaunchedEffect(pads) { while (true) { pads.refresh(); delay(BatteryMs) } }
    // One that turns off while it is moved is gone.
    if (held != null && state.pad(held) == null) held = null
    val pad = state.pad(chosen)
    // Where the cursor begins: at who is moved, or at whoever it was on before another page was open.
    val start = remember(page, held) { (held ?: chosen)?.let { state.lineup.players.indexOf(it) }?.coerceAtLeast(0) ?: 0 }
    when {
        page == Page.Consoles -> ConsolesThatFollow { page = Page.Players }
        page == Page.More && pad != null -> MoreForController(
            pad, names, state, onDismiss = { page = Page.Players }, onRename = { page = Page.Rename },
            onBench = { page = Page.Players; pads.toggle(state, pad) }, onConsoles = { page = Page.Consoles },
        )
        page == Page.More -> ConsolesThatFollow { page = Page.Players }
        page == Page.Rename && pad != null -> TextInputDialog(
            str(R.string.pads_rename_title), names[pad.id].orEmpty(), str(R.string.pads_name), { pads.rename(pad, it); page = Page.Players }, { page = Page.Players },
            hint = str(R.string.pads_rename_hint),
        )
        else -> PlayersPage(
            state, names, pressed, held, start = start, onDismiss = { if (held != null) held = null else onDismiss() },
            onChosen = { chosen = it }, onHold = { held = it }, onPlace = { player -> held?.let { if (player == 0) pads.bench(it) else pads.move(it, player) }; held = null },
            onBench = { pads.toggle(state, it) }, onPage = { page = it },
        )
    }
}

private const val LitMs = 900L
private const val BatteryMs = 30_000L

private fun Pads.toggle(state: PadsState, pad: Pad) = if (pad.id in state.lineup.bench) playAgain(pad.id) else bench(pad.id)

private fun nameOf(pad: Pad, names: Map<String, String>, short: Boolean = true) = names[pad.id] ?: if (short) pad.shortName else pad.name

/** [held] is being moved, and the cursor chooses the place for it; 0 is Not Playing. */
@Composable
private fun PlayersPage(
    state: PadsState, names: Map<String, String>, pressed: String?, held: String?, start: Int, onDismiss: () -> Unit,
    onChosen: (String?) -> Unit, onHold: (String) -> Unit, onPlace: (Int) -> Unit, onBench: (Pad) -> Unit, onPage: (Page) -> Unit,
) {
    val lineup = state.lineup
    // Where the cursor is: a player from 1, or the bench with who is under it.
    var place by remember { mutableIntStateOf(start + 1) }
    var benchedId by remember { mutableStateOf<String?>(null) }
    val current = state.pad(if (place == 0) benchedId else lineup.players[place - 1])
    LaunchedEffect(current?.id) { onChosen(current?.id) }
    // Upright there is no room for every label, and a tap on a card moves it anyway.
    val wideScreen = LocalConfiguration.current.screenWidthDp > 600
    val allButtons = LocalConfiguration.current.screenWidthDp > 760
    val first = remember { FocusRequester() }
    val moving = state.pad(held)
    val benched = current != null && current.id in lineup.bench
    val canBench = current != null && (if (benched) null in lineup.players else lineup.players.count { it != null } > 1)

    NeonPopup(
        str(R.string.pads_title), onDismiss, fillScreen = true,
        backLabel = str(if (moving != null) R.string.action_cancel else R.string.action_back),
        confirm = when {
            moving != null -> PopupChoice(
                PadButton.A,
                if (place == 0) str(R.string.pads_not_playing) else str(if (lineup.players[place - 1] == held) R.string.pads_stay else R.string.pads_make, place),
            )
            current != null && wideScreen -> PopupChoice(PadButton.A, str(R.string.pads_change))
            else -> null
        },
        extras = when {
            moving != null || !wideScreen && current == null -> emptyList()
            !allButtons -> listOf(PopupChoice(PadButton.Y, str(R.string.pads_more)) { onPage(Page.More) })
            else -> listOfNotNull(
                PopupChoice(PadButton.Y, str(R.string.consoles)) { onPage(Page.Consoles) },
                current?.let { PopupChoice(PadButton.Select, str(R.string.pads_rename)) { onPage(Page.Rename) } },
                current?.takeIf { canBench }?.let { PopupChoice(PadButton.X, str(if (benched) R.string.pads_play_again else R.string.pads_not_playing)) { onBench(it) } },
            )
        },
    ) {
        PopupFocus(first, held)
        Text(
            if (moving != null) str(R.string.pads_choose, nameOf(moving, names, short = false)) else str(if (state.pads.isEmpty()) R.string.pads_none else R.string.pads_intro),
            color = if (moving != null) Neon.Accent else Neon.TextDim, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        )
        BoxWithConstraints(Modifier.weight(1f)) {
            val wide = maxWidth > 520.dp
            val bench = if (maxWidth > 640.dp) 150.dp else 116.dp
            val columns = if (wide) 4 else 2
            val card = maxOf(88.dp, if (wide) (maxHeight - 22.dp) / 2 else 88.dp)
            fun press(player: Int, pad: Pad?) { if (moving != null) onPlace(player) else pad?.let { onHold(it.id) } }
            @Composable fun Grid(modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                lineup.players.withIndex().chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (index, id) ->
                            PlayerCard(
                                index + 1, state.pad(id), names, card, lit = id != null && id == pressed, lifted = id != null && id == held,
                                Modifier.weight(1f).then(if (index == start) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) place = index + 1 },
                            ) { press(index + 1, state.pad(id)) }
                        }
                    }
                }
            }
            @Composable fun Bench(modifier: Modifier) = Column(
                modifier.clip(RoundedCornerShape(16.dp)).background(Neon.Night.copy(alpha = 0.45f)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(str(R.string.pads_not_playing), color = Neon.Highlight, style = MaterialTheme.typography.labelLarge, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                lineup.bench.mapNotNull(state::pad).forEach { pad ->
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) { benchedId = pad.id; place = 0 } }.neonClickable(shape, zoom = 1.02f) { press(0, pad) }
                            .background(Neon.PanelHigh, shape).border(2.dp, if (pad.id == pressed) Neon.Success else if (pad.id == held) Neon.Accent else Color.Transparent, shape)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) { PadName(pad, names) }
                }
                if (lineup.bench.isEmpty()) {
                    val shape = RoundedCornerShape(12.dp)
                    // A place to put someone, while there is someone to put down.
                    val target = if (moving != null && lineup.players.count { it != null } > 1)
                        Modifier.onFocusChanged { if (it.isFocused) { benchedId = null; place = 0 } }.neonClickable(shape, zoom = 1.02f) { onPlace(0) }.background(Neon.PanelHigh.copy(alpha = 0.35f), shape) else Modifier
                    Text(
                        str(R.string.pads_nobody), color = Neon.TextDim, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().then(target).padding(vertical = 10.dp),
                    )
                }
            }
            Box(Modifier.padScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp)) {
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Grid(Modifier.weight(1f)); Bench(Modifier.width(bench).height(card * 2 + 10.dp)) }
                else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Grid(Modifier)
                    Bench(Modifier.fillMaxWidth())
                    if (moving == null) PopupOption(str(R.string.pads_consoles), false) { onPage(Page.Consoles) }
                }
            }
        }
    }
}

@Composable
private fun linkOf(pad: Pad) = str(
    when (pad.link) {
        PadLink.BuiltIn -> R.string.pads_built_in
        PadLink.Bluetooth -> R.string.pads_bluetooth
        PadLink.Wired -> R.string.pads_wired
    },
)

@Composable
private fun PadName(pad: Pad, names: Map<String, String>) {
    Text(nameOf(pad, names), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
    Text(
        listOfNotNull(linkOf(pad), pad.battery?.let { "$it%" }).joinToString(" · "),
        color = Neon.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
    )
}

/** One of the eight players. [lit] while a button on its controller is pressed, [lifted] while it is being moved. */
@Composable
private fun PlayerCard(player: Int, pad: Pad?, names: Map<String, String>, height: Dp, lit: Boolean, lifted: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val rest = if (lit) Neon.Success else if (lifted) Neon.Accent else Color.Transparent
    val roomy = LocalConfiguration.current.screenWidthDp.let { it > 760 || it < 600 }
    Column(
        modifier.height(height).neonClickable(shape, zoom = 1.02f, onClick = onClick)
            .evenGlow(listOf(Neon.Success), shape, if (lit) 10.dp else 0.dp, alpha = 0.5f)
            .background(if (pad == null) Neon.PanelHigh.copy(alpha = 0.35f) else Neon.PanelHigh, shape)
            .border(2.dp, rest, shape)
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).background(if (pad != null) Neon.Accent else Neon.PanelHigh, CircleShape), contentAlignment = Alignment.Center) {
                Text("$player", color = if (pad != null) Neon.Night else Neon.TextDim, style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.weight(1f))
            if (pad != null) {
                if (roomy) when (pad.link) {
                    PadLink.Bluetooth -> Icon(Icons.Filled.Bluetooth, null, tint = Neon.TextDim, modifier = Modifier.size(16.dp))
                    PadLink.Wired -> Icon(Icons.Filled.Usb, null, tint = Neon.TextDim, modifier = Modifier.size(16.dp))
                    PadLink.BuiltIn -> Unit
                }
                Icon(
                    if (pad.link == PadLink.BuiltIn) Icons.Filled.VideogameAsset else Icons.Filled.SportsEsports, null, tint = Neon.Text,
                    modifier = Modifier.padding(start = 4.dp).size(30.dp),
                )
            }
        }
        Spacer(Modifier.weight(1f))
        if (pad != null) Column { PadName(pad, names) }
        else Text(str(R.string.pads_free), color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
    }
}

private class Follower(val consoles: String, val emulator: String)

/** Emulators that take the players from the app before or while a game starts, on every version of Android. */
private val Direct = listOf(
    Follower("PlayStation 3", "ARMSX3"), Follower("Switch", "Eden"), Follower("Switch 2", "Dufolium"), Follower("Wii U", "Cemu"), Follower("GameCube, Wii", "Dolphin"),
)

/** Emulators that only know the controllers Android shows them. */
private val ThroughBridge = listOf(
    Follower("PlayStation 2", "ARMSX2"), Follower("Xbox", "HakuX"), Follower("Xbox 360", "Xendroid+"), Follower("Dreamcast, NAOMI", "Flycast"), Follower("Nintendo 64", "M64Plus FZ"),
)

/** The consoles with more than one player. */
@Composable
internal fun ConsolesThatFollow(everywhere: Boolean = LocalContainer.current.bridge.supported, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    // RetroArch goes by who presses first, up to and including version 1.22.2.
    val right = ThroughBridge + Follower(str(R.string.pads_retroarch), "RetroArch")
    val wideScreen = LocalConfiguration.current.screenWidthDp > 600

    @Composable fun Group(rows: List<Follower>, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.forEachIndexed { index, row ->
            val shape = RoundedCornerShape(9.dp)
            Row(
                Modifier.fillMaxWidth().then(if (index == 0 && rows === Direct) Modifier.focusRequester(first) else Modifier).neonClickable(shape, zoom = 1.01f, glow = false) {}
                    .background(Neon.PanelHigh, shape).padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(row.consoles, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(end = 8.dp))
                Text(row.emulator, color = Neon.TextDim, maxLines = 1, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    NeonPopup(str(R.string.pads_all_of_these), onDismiss, fillScreen = true) {
        PopupFocus(first)
        Column(Modifier.padScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!everywhere) {
                Group(Direct, Modifier.fillMaxWidth())
                Text(str(R.string.pads_android_17), color = Neon.TextDim, style = MaterialTheme.typography.bodyMedium)
            } else if (wideScreen) Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Group(Direct, Modifier.weight(1f))
                Group(right, Modifier.weight(1f))
            } else Group(left + right, Modifier.fillMaxWidth())
        }
    }
}

/** What can be done with [pad], on screens too small for a button each. */
@Composable
private fun MoreForController(
    pad: Pad, names: Map<String, String>, state: PadsState, onDismiss: () -> Unit, onRename: () -> Unit, onBench: () -> Unit, onConsoles: () -> Unit,
) {
    val first = remember { FocusRequester() }
    val benched = pad.id in state.lineup.bench
    NeonPopup(nameOf(pad, names), onDismiss, confirm = PopupChoice(PadButton.A, str(R.string.hint_select))) {
        PopupFocus(first)
        Column(Modifier.padScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PopupOption(str(R.string.pads_rename), false, Modifier.focusRequester(first), onRename)
            if (if (benched) null in state.lineup.players else state.lineup.players.count { it != null } > 1)
                PopupOption(str(if (benched) R.string.pads_play_again else R.string.pads_not_playing), false, onClick = onBench)
            PopupOption(str(R.string.pads_consoles), false, onClick = onConsoles)
        }
    }
}
