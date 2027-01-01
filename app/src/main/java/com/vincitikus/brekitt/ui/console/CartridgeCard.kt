package com.vincitikus.brekitt.ui.console

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.BitmapImage
import coil3.compose.AsyncImagePainter
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.toBitmap
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.art.ArtKind
import com.vincitikus.brekitt.data.art.cameInCases
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.CoverImage
import com.vincitikus.brekitt.ui.components.ShopBag
import com.vincitikus.brekitt.ui.components.rememberGameArt
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.delay

/** Width to height of the room for what the games of a console came on: as wide as the column, unless that gets very tall. */
private fun roomFor(system: String): Float = when {
    cameInCases(system) -> 1f
    else -> Cartridge.of(system)?.let { it.real?.aspect ?: it.aspect }?.coerceIn(0.8f, 1.5f) ?: 0.8f
}

/** What is known of a game's cartridge or disc: nothing yet, or what was found, which can be nothing too. */
private data class Held(val key: String, val pictures: List<String>, val case: String?)

/**
 * A game as its own cartridge, card, tape or disc. A disc lies in the game's case and slides out when it is selected.
 * The picture the user chose for the game wins. Without any, the console's drawn cartridge shows, with the game's art
 * on its label, and where there is no drawing either, the cover.
 */
@Composable
internal fun CartridgeCard(game: LibraryGame, onClick: () -> Unit, modifier: Modifier, onMenu: () -> Unit, onFocused: () -> Unit) {
    val container = LocalContainer.current
    val choices by container.artPicks.choices.collectAsState()
    val own = choices.game(game.key, ArtKind.Cartridge)
    val found by produceState<Held?>(null, game.key) {
        value = Held(game.key, container.gameArt.candidates(game)[ArtKind.Cartridge].orEmpty(), container.gameArt.picture(game, ArtKind.Case).takeIf { cameInCases(game.system) })
    }
    val held = found?.takeIf { it.key == game.key }
    val drawn = Cartridge.of(game.system, game.regions)
    val stand: @Composable (Painter?) -> Unit = { sticker ->
        if (drawn != null) CartridgePicture(drawn, game, sticker = sticker)
        else SubcomposeAsyncImage(game.coverUrl, null, contentScale = ContentScale.Fit, modifier = Modifier.clip(RoundedCornerShape(8.dp)), error = { CoverImage(null, "", Modifier.fillMaxSize()) })
    }
    val thing: @Composable () -> Unit = { ThingPicture(game.system, listOfNotNull(own) + held?.pictures.orEmpty(), chosen = own != null, known = own != null || held != null, stand) }
    val case = choices.game(game.key, ArtKind.Case)?.takeIf { cameInCases(game.system) } ?: held?.case
    FloatingCard(game.key, game.title, roomFor(game.system), onClick, onMenu, onFocused, modifier, round = case == null && drawn?.disc == true && !upright(game.system)) { selected ->
        if (case == null) thing() else CasedDisc(game, case, selected, thing)
    }
}

/** A UMD sits in a shell with a top and a bottom, so it never turns. */
private fun upright(system: String) = system == "psp"

/**
 * The first of the [pictures] that shows the thing itself. One of only the sticker goes on the drawn cartridge, by [stand],
 * which also shows when there is no picture. What the user has [chosen] is never passed over. While a picture is
 * downloaded [stand] fills in too, but not for the blink a saved one takes.
 */
@Composable
private fun ThingPicture(system: String, pictures: List<String>, chosen: Boolean, known: Boolean, stand: @Composable (Painter?) -> Unit) {
    val middle: @Composable (Painter?) -> Unit = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { stand(it) } }
    val url = pictures.firstOrNull() ?: return if (known) middle(null) else Unit
    SubcomposeAsyncImage(
        url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, error = { middle(null) },
        loading = {
            var late by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(500); late = true }
            if (late) middle(null)
        },
        success = { loaded ->
            val image = loaded.result.image
            val shows = remember(image, system) { CartridgeCheck.of(system, image.width.toFloat() / image.height.coerceAtLeast(1)) { image.filled() } }
            when {
                shows == Shows.Sticker -> middle(loaded.painter)
                shows == Shows.Other && !chosen -> ThingPicture(system, pictures.drop(1), chosen = false, known = true, stand)
                else -> SubcomposeAsyncImageContent()
            }
        },
    )
}

/**
 * The part of a picture that is not see-through, looked up in a small copy of it. On a device pictures lie in graphics memory,
 * which can't be read from here, so those are copied out of it first.
 */
internal fun coil3.Image.filled(): Float {
    val whole = (this as? BitmapImage)?.bitmap ?: toBitmap(width, height, Bitmap.Config.ARGB_8888)
    val readable = if (whole.config == Bitmap.Config.HARDWARE) whole.copy(Bitmap.Config.ARGB_8888, false) ?: return 1f else whole
    val small = Bitmap.createScaledBitmap(readable, Filled, Filled, true)
    val pixels = IntArray(Filled * Filled)
    small.getPixels(pixels, 0, Filled, 0, 0, Filled, Filled)
    return pixels.count { it ushr 24 > 200 }.toFloat() / pixels.size
}

private const val Filled = 64

/** The [case] with the [disc] behind it, which slides out to the right and turns when it is [selected]. Without a picture of the case the disc is alone. */
@Composable
private fun CasedDisc(game: LibraryGame, case: String, selected: Boolean, disc: @Composable () -> Unit) {
    val painter = rememberAsyncImagePainter(case)
    val state by painter.state.collectAsState()
    val loaded = state as? AsyncImagePainter.State.Success
    if (state is AsyncImagePainter.State.Error) return disc()
    val out by animateFloatAsState(if (selected && loaded != null) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 90f), label = "disc")
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // The picture asks for its size here, before it is drawn.
        val size = loaded?.painter?.intrinsicSize?.takeIf { it.isSpecified && it.height > 0 } ?: Size(3f, 4f)
        val aspect = size.width / size.height
        val width = minOf(maxWidth * 0.68f, maxHeight * aspect)
        val height = width / aspect
        val across = height * discIn(game.system, aspect)
        val peek = across * 0.55f
        if (loaded != null) {
            Box(
                Modifier.size(across).graphicsLayer {
                    val hidden = (width - across).toPx() / 2 * 0.6f
                    translationX = hidden + ((width / 2 + peek - across / 2).toPx() - hidden) * out - (peek / 2).toPx() * out
                    if (!upright(game.system)) rotationZ = 300f * out
                    alpha = if (out > 0.01f) 1f else 0f
                },
            ) { disc() }
        }
        Image(painter, null, Modifier.size(width, height).graphicsLayer { translationX = -(peek / 2).toPx() * out }, contentScale = ContentScale.Fit)
    }
}

/** How big a disc is next to its case, in parts of the case's height: tall cases are 19 cm high, square ones hardly higher than the disc. */
private fun discIn(system: String, aspect: Float): Float = when {
    aspect > 0.9f -> 0.9f
    system == "ngc" -> 0.42f
    system == "psp" -> 0.38f
    else -> 0.63f
}

/** The shop as one of the things that float: the bag without a card. */
@Composable
internal fun FloatingShop(system: String, onClick: () -> Unit, modifier: Modifier, onMenu: () -> Unit, onFocused: () -> Unit) =
    FloatingCard("shop", str(R.string.shop) + "\n" + str(R.string.shop_detail), roomFor(system), onClick, onMenu, onFocused, modifier) {
        ShopBag(it, Modifier.fillMaxSize())
    }

/**
 * The console's [cartridge] with its own [sticker] where the label is, or [game]'s art when there is no picture of that.
 * It is a picture of a real one, and the drawing while that can't be had.
 */
@Composable
internal fun CartridgePicture(cartridge: Cartridge, game: LibraryGame, modifier: Modifier = Modifier, sticker: Painter? = null) {
    val real = cartridge.real.takeIf { rememberLaunchBox() } ?: return DrawnCartridge(cartridge, game, modifier, sticker)
    val context = LocalContext.current
    // Not larger than it ever shows: fine grain would flicker while the card moves.
    val picture = rememberAsyncImagePainter(remember(real) { ImageRequest.Builder(context).data(real.url).size(720).build() })
    val state by picture.state.collectAsState()
    var late by remember(real) { mutableStateOf(false) }
    LaunchedEffect(real) { delay(500); late = true }
    when {
        state is AsyncImagePainter.State.Success -> {
            val label = remember(real) { real.labelOutline() }
            val outline = remember(real) { real.outline() }
            Labelled(
                real.aspect, real.label, label ?: if (cartridge.disc) Ring(real.hole) else null, real.corner, modifier, sticker,
                thing = { Image(picture, null, Modifier.fillMaxSize().then(if (outline != null) Modifier.clip(outline) else Modifier), contentScale = ContentScale.FillBounds) },
            ) { wide -> LabelArt(game, wide, above = if (cartridge == Cartridge.Tape) 0.36f else 1f) }
        }
        // A saved picture is there in a blink, and the drawing would only flash up before it.
        state is AsyncImagePainter.State.Error || late -> DrawnCartridge(cartridge, game, modifier, sticker)
        else -> Box(modifier.aspectRatio(real.aspect))
    }
}

/** Whether pictures may come from LaunchBox, which the user can turn off. */
@Composable
private fun rememberLaunchBox(): Boolean {
    val settings by LocalContainer.current.settings.settings.collectAsState()
    return settings.prefs.launchBox
}

@Composable
private fun DrawnCartridge(cartridge: Cartridge, game: LibraryGame, modifier: Modifier, sticker: Painter?) = Labelled(
    cartridge.aspect, cartridge.label, if (cartridge.disc) Ring(cartridge.hole) else null, cartridge.corner, modifier, sticker,
    thing = { Image(painterResource(cartridge.picture), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) },
    over = { cartridge.over?.let { Image(painterResource(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) } },
) { wide -> LabelArt(game, wide, above = if (cartridge == Cartridge.Tape) 0.36f else 1f) }

/** A [thing] with the [sticker], or else [art], on its [label]. That has the [shape], or is a rectangle with the [corner]s rounded. */
@Composable
private fun Labelled(
    aspect: Float, label: Rect, shape: Shape?, corner: Float, modifier: Modifier, sticker: Painter?,
    thing: @Composable () -> Unit, over: @Composable () -> Unit = {}, art: @Composable (wide: Boolean) -> Unit,
) {
    BoxWithConstraints(modifier.aspectRatio(aspect)) {
        val width = maxWidth
        val height = maxHeight
        thing()
        Box(
            Modifier.offset(width * label.left, height * label.top).size(width * label.width, height * label.height)
                .clip(shape ?: RoundedCornerShape(width * corner))
                .background(Cream)
                .drawWithContent {
                    drawContent()
                    // A little light from above, so that the art looks printed on the thing and not laid over it.
                    drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Black.copy(alpha = 0.18f)), Offset.Zero, Offset(size.width, size.height)))
                },
        ) {
            if (sticker != null) Image(sticker, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            else art(label.width * aspect > label.height * 1.3f)
        }
        over()
    }
}

/** An empty label. */
private val Cream = Color(0xFFFFF2D9)

/** A cover is tall. On a [wide] label only a strip of it would show, so that has the game's background with its logo or name on it, in the
 * part of the label's height that is [above] a tape's window. */
@Composable
private fun LabelArt(game: LibraryGame, wide: Boolean, above: Float = 1f) {
    if (!wide) return CoverImage(game.coverUrl, game.title, Modifier.fillMaxSize())
    val background = rememberGameArt(game, ArtKind.Background)
    val logo = rememberGameArt(game, ArtKind.Logo)
    val name: @Composable () -> Unit = {
        // Some labels are only a strip, so the name gets as small as it must to be read whole.
        BasicText(
            game.title, maxLines = if (above < 1f) 1 else 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = TextUnit.Unspecified),
            autoSize = TextAutoSize.StepBased(5.sp, MaterialTheme.typography.labelMedium.fontSize, 0.5.sp),
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SubcomposeAsyncImage(
            background ?: game.coverUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.3f),
            loading = { NoArt() }, error = { NoArt() },
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(above).padding(horizontal = 8.dp, vertical = 2.dp), contentAlignment = Alignment.Center) {
            if (logo == null) name()
            else SubcomposeAsyncImage(logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, error = { Box(contentAlignment = Alignment.Center) { name() } })
        }
    }
}

@Composable
private fun NoArt() = Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Neon.PanelHigh, Neon.Panel))))

/** The printed part of a disc: round, with the middle left out. */
private class Ring(private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val hole = size.width * radius
        return Outline.Generic(Path().apply {
            fillType = PathFillType.EvenOdd
            addOval(Rect(Offset.Zero, size))
            addOval(Rect(Offset(size.width / 2, size.height / 2), hole))
        })
    }
}
