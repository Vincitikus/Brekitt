package com.vincitikus.brekitt.ui.card

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vincitikus.brekitt.AppContainer
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.art.ArtKey
import com.vincitikus.brekitt.data.art.ArtKeyException
import com.vincitikus.brekitt.data.art.ScreenScraperLoginException
import com.vincitikus.brekitt.data.art.cameInCases
import com.vincitikus.brekitt.ui.settings.ScreenScraperDialog
import com.vincitikus.brekitt.data.art.ArtKind
import com.vincitikus.brekitt.data.art.ArtOffer
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.ConfirmDialog
import com.vincitikus.brekitt.ui.components.ConsoleLogo
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.rememberConsoleArt
import com.vincitikus.brekitt.ui.components.rememberGameArt
import com.vincitikus.brekitt.ui.components.rememberGridRows
import com.vincitikus.brekitt.ui.library.TabChip
import com.vincitikus.brekitt.ui.settings.ArtKeyDialog
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.launch
import java.io.IOException

/** Where a new picture comes from. */
/** Android's file browser rather than its photo picker, so that a picture can lie in any folder. It opens in the storage itself, or where the last one was. */
internal class OpenPictureFile : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent = super.createIntent(context, input)
        .putExtra(DocumentsContract.EXTRA_INITIAL_URI, last ?: DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:"))

    companion object { var last: Uri? = null }
}

private enum class From(val label: Int) {
    Romm(R.string.art_from_romm), LaunchBox(R.string.art_from_launchbox), ScreenScraper(R.string.art_from_screenscraper), Site(R.string.art_from_steamgriddb), Device(R.string.art_from_device),
}

private val ArtKind.label: Int
    get() = when (this) {
        ArtKind.Logo -> R.string.art_logo
        ArtKind.Background -> R.string.art_background
        ArtKind.Cover -> R.string.art_cover
        ArtKind.Screenshot -> R.string.art_screenshot
        ArtKind.Cartridge -> R.string.art_cartridge
        ArtKind.Case -> R.string.art_case
    }

/** Things cut out on nothing, which must not be cropped. */
private val ArtKind.whole: Boolean get() = this == ArtKind.Logo || this == ArtKind.Cartridge || this == ArtKind.Case

private val CardTarget.artKey: String get() = when (this) {
    is CardTarget.Console -> ArtKey.console(system.slug)
    is CardTarget.Game -> ArtKey.game(game.key)
}

/** Every picture of a card, each to be changed on its own, from the source chosen at the top. */
@Composable
internal fun ArtEditor(target: CardTarget, onGetArt: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val hasKey = settings.prefs.sgdbKeySealed.isNotEmpty()
    val kinds = if (target is CardTarget.Console) ArtKind.OfConsole else ArtKind.OfGame
    // A console's own pictures are on no list of LaunchBox or ScreenScraper, which know games.
    val sources = From.entries.filter { (it != From.LaunchBox && it != From.ScreenScraper || target is CardTarget.Game) && (it != From.ScreenScraper || container.screenScraper.available) }
    var from by remember { mutableStateOf(From.Romm) }
    // The picture the selector is on, or null on a button.
    var on by remember { mutableStateOf<ArtKind?>(kinds.first()) }
    var last by remember { mutableStateOf(kinds.first()) }
    var picking by remember { mutableStateOf<ArtKind?>(null) }
    var askKey by remember { mutableStateOf(false) }
    var askAccount by remember { mutableStateOf(false) }
    var afterKey by remember { mutableStateOf<() -> Unit>({}) }
    var resetting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }

    val device = rememberLauncherForActivityResult(OpenPictureFile()) { uri ->
        val kind = last
        if (uri != null) OpenPictureFile.last = uri
        if (uri != null) scope.launch {
            problem = try {
                val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Nothing to read")
                container.artPicks.set(target.artKey, kind, container.artPicks.keep(input))
                null
            } catch (e: IOException) {
                AppLog.warn("Art", "The picture could not be copied", e)
                R.string.art_unreadable
            } catch (e: SecurityException) {
                AppLog.warn("Art", "The picture could not be copied", e)
                R.string.art_unreadable
            }
        }
    }
    fun withKey(action: () -> Unit) { if (hasKey) action() else { afterKey = action; askKey = true } }
    fun change(kind: ArtKind) {
        last = kind
        problem = null
        when (from) {
            From.Romm, From.LaunchBox -> picking = kind
            From.ScreenScraper -> if (container.screenScraper.signedIn) picking = kind else askAccount = true
            From.Site -> withKey { picking = kind }
            From.Device -> if (runCatching { device.launch(arrayOf("image/*")) }.isFailure) problem = R.string.art_no_picker
        }
    }
    if (askAccount) ScreenScraperDialog(onSaved = { askAccount = false; picking = last }) { askAccount = false }
    if (askKey) ArtKeyDialog(onSaved = { askKey = false; afterKey() }) { askKey = false }
    if (resetting) ConfirmDialog(
        str(R.string.art_reset), str(if (target is CardTarget.Game) R.string.art_reset_game else R.string.art_reset_console), str(R.string.art_reset_confirm),
        onConfirm = {
            resetting = false
            scope.launch {
                val games = if (target is CardTarget.Console) container.library.library.value?.games.orEmpty().filter { it.system == target.system.slug }.map { ArtKey.game(it.key) } else emptyList()
                container.artPicks.reset(games + target.artKey)
            }
        },
        onDismiss = { resetting = false },
    )

    val pickingNow = picking
    if (pickingNow != null) {
        CardPopup(
            str(R.string.art_for, str(pickingNow.label), target.name), { picking = null },
            listOf(Hint(PadButton.A, str(R.string.art_use)), Hint(PadButton.B, str(R.string.action_back))), width = 760.dp,
        ) {
            Offers(target, pickingNow, from) { picked ->
                scope.launch { container.artPicks.set(target.artKey, pickingNow, picked) }
                picking = null
            }
        }
        return
    }
    CardPopup(
        target.name, onDismiss,
        listOf(
            Hint(PadButton.A, str(R.string.action_change)), Hint(PadButton.X, str(R.string.art_original)),
            Hint(PadButton.L1, str(R.string.hint_tabs), PadButton.R1), Hint(PadButton.B, str(R.string.action_back)),
        ),
        width = 760.dp,
    ) {
        PadHandler {
            when (it) {
                PadButton.L1 -> from = sources[(sources.indexOf(from) + sources.size - 1) % sources.size]
                PadButton.R1 -> from = sources[(sources.indexOf(from) + 1) % sources.size]
                PadButton.X -> on?.let { kind -> scope.launch { container.artPicks.set(target.artKey, kind, null) } }
                else -> Unit
            }
        }
        val focus = remember { FocusRequester() }
        PopupFocus(focus)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            sources.forEach { one -> TabChip(str(one.label), from == one) { from = one } }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Wide pictures get more room than tall ones.
            val rows = if (target is CardTarget.Console) listOf(listOf(ArtKind.Logo to 5f, ArtKind.Background to 7f))
            else listOf(listOf(ArtKind.Cover to 3f, ArtKind.Background to 9f), listOfNotNull(ArtKind.Logo to 5f, ArtKind.Screenshot to 4f, ArtKind.Cartridge to 3f, (ArtKind.Case to 3f).takeIf { target is CardTarget.Game && cameInCases(target.game.system) }))
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (kind, weight) ->
                        ArtTile(
                            target, kind,
                            Modifier.weight(weight).height(if (rows.size == 1) 130.dp else 98.dp)
                                .then(if (kind == last) Modifier.focusRequester(focus) else Modifier)
                                .onFocusChanged { if (it.isFocused) on = kind else if (on == kind) on = null },
                        ) { change(kind) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ArtButton(str(R.string.get_art), Modifier.weight(1f), onGetArt)
                ArtButton(str(R.string.art_reset), Modifier.weight(1f)) { resetting = true }
            }
            problem?.let { Text(str(it), color = Neon.Error, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun ArtButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Text(
        label, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall,
        modifier = modifier.neonClickable(shape, zoom = 1.01f, glow = false, onClick = onClick).background(Neon.PanelHigh, shape).padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

/** One of the card's pictures as it is now. */
@Composable
private fun ArtTile(target: CardTarget, kind: ArtKind, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.neonClickable(shape, zoom = 1.02f, glow = false, onClick = onClick).background(Neon.Night.copy(alpha = 0.55f), shape)) {
        when (target) {
            is CardTarget.Console ->
                if (kind == ArtKind.Logo) ConsoleLogo(target.system.slug, target.system.name, Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 30.dp), iconSize = 60.dp, writeName = false)
                else ArtPicture(rememberConsoleArt(target.system.slug, kind), kind)
            is CardTarget.Game -> ArtPicture(if (kind == ArtKind.Cover) target.game.withPick() else rememberGameArt(target.game, kind), kind)
        }
        Box(Modifier.fillMaxWidth().height(34.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Neon.Night.copy(alpha = 0.85f)))))
        Text(str(kind.label), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
    }
}

/** The cover as the library shows it now, which the menu's own copy of the game may not know yet. */
@Composable
private fun com.vincitikus.brekitt.data.library.LibraryGame.withPick(): String? =
    LocalContainer.current.library.library.collectAsState().value?.byKey?.get(key)?.coverUrl ?: coverUrl

@Composable
private fun ArtPicture(picture: String?, kind: ArtKind) {
    if (picture == null) return
    val whole = kind.whole
    AsyncImage(
        picture, null, contentScale = if (whole) ContentScale.Fit else ContentScale.Crop,
        modifier = Modifier.fillMaxSize().then(if (whole) Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 26.dp) else Modifier),
    )
}

/** What a source has to offer: null [pictures] while it is asked, [error] when that went wrong. */
private class Found(val pictures: List<ArtOffer>? = null, val error: Int? = null)

private suspend fun look(container: AppContainer, target: CardTarget, kind: ArtKind, from: From): Found = try {
    Found(
        when (from) {
            From.Site -> container.steamGridDb.offers(target.name, kind)
            From.LaunchBox -> if (target is CardTarget.Game) container.gameArt.ofLaunchBox(target.game)[kind].orEmpty().map { ArtOffer(it) } else emptyList()
            From.ScreenScraper -> if (target is CardTarget.Game) target.game.let { container.screenScraper.find(it.system, it.fileName, it.sizeBytes, it.regions) }[kind].orEmpty().map { ArtOffer(it) } else emptyList()
            else -> when (target) {
                is CardTarget.Game -> container.gameArt.ofServer(target.game)[kind].orEmpty()
                is CardTarget.Console -> if (kind == ArtKind.Background) container.gameArt.backgroundsOf(target.system.slug) else emptyList()
            }.map { ArtOffer(it) }
        },
    )
} catch (e: ArtKeyException) {
    Found(error = R.string.art_key_refused)
} catch (e: ScreenScraperLoginException) {
    Found(error = R.string.screenscraper_refused)
} catch (e: IOException) {
    AppLog.warn("Art", "No pictures could be read", e)
    Found(error = R.string.art_unreachable)
}

/** The pictures to choose from, with the one it came with first. [onPick] gets null for that one. */
@Composable
private fun Offers(target: CardTarget, kind: ArtKind, from: From, onPick: (String?) -> Unit) {
    val container = LocalContainer.current
    val focus = remember { FocusRequester() }
    val found by produceState(Found(), target, kind, from) { value = look(container, target, kind, from) }
    PopupFocus(focus)
    val shape = RoundedCornerShape(12.dp)
    val high = when (kind) { ArtKind.Cover -> 150.dp; ArtKind.Cartridge, ArtKind.Case -> 120.dp; else -> 96.dp }
    val grid = rememberLazyGridState()
    val rows = rememberGridRows(grid)
    LazyVerticalGrid(
        GridCells.Fixed(if (kind == ArtKind.Cover || kind == ArtKind.Cartridge || kind == ArtKind.Case) 6 else 4), Modifier.fillMaxWidth().heightIn(max = 250.dp).then(rows.rows()), grid,
        contentPadding = PaddingValues(4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Box(
                Modifier.focusRequester(focus).then(rows.card(0)).height(high).neonClickable(shape, zoom = 1.02f, glow = false) { onPick(null) }.background(Neon.PanelHigh, shape),
                contentAlignment = Alignment.Center,
            ) { Text(str(R.string.art_original), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth().padding(8.dp)) }
        }
        itemsIndexed(found.pictures.orEmpty()) { index, offer ->
            Box(rows.card(index + 1).height(high).neonClickable(shape, zoom = 1.02f, glow = false) { onPick(offer.url) }.background(Neon.Night.copy(alpha = 0.55f), shape)) {
                AsyncImage(
                    offer.thumb, null, contentScale = if (kind.whole) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().padding(if (kind.whole) 8.dp else 0.dp),
                )
            }
        }
    }
    val error = found.error
    when {
        error != null -> Text(str(error), color = Neon.Error, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        found.pictures == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Neon.Accent) }
        found.pictures!!.isEmpty() -> Text(str(R.string.art_none), color = Neon.TextDim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}
