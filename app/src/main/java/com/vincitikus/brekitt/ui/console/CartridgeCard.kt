package com.vincitikus.brekitt.ui.console

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.vincitikus.brekitt.data.art.ArtKind
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.CoverImage
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.rememberGameArt
import com.vincitikus.brekitt.ui.theme.Neon

/** Width to height of the cards of a console whose games came on [cartridge], with room for the title below it. */
internal fun cardShape(cartridge: Cartridge?): Float =
    if (cartridge == null) 0.72f else (1f / (1f / cartridge.aspect + 0.3f)).coerceIn(0.66f, 1.15f)

/**
 * A game as the cartridge, card or disc of its console, with its own art on the label. The picture the user chose for
 * the game wins. A console whose games came on nothing of the kind shows the cover.
 */
@Composable
internal fun CartridgeCard(game: LibraryGame, onClick: () -> Unit, modifier: Modifier, onMenu: () -> Unit, onFocused: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val choices by LocalContainer.current.artPicks.choices.collectAsState()
    val own = choices.game(game.key, ArtKind.Cartridge)
    val cartridge = Cartridge.of(game.system)
    Column(
        modifier.aspectRatio(cardShape(cartridge)).onFocusChanged { if (it.isFocused) onFocused() }.neonClickable(shape, onLongClick = onMenu, onClick = onClick)
            .background(Neon.Panel.copy(alpha = 0.72f), shape).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val builtIn: @Composable () -> Unit = {
                if (cartridge != null) CartridgePicture(cartridge, game)
                else CoverImage(game.coverUrl, "", Modifier.fillMaxSize(), ContentScale.Fit)
            }
            if (own == null) builtIn()
            else SubcomposeAsyncImage(own, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(), error = { builtIn() })
        }
        Text(
            game.title, color = Neon.Text, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** The photo of [cartridge] with [game]'s art where its label is. */
@Composable
internal fun CartridgePicture(cartridge: Cartridge, game: LibraryGame, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.aspectRatio(cartridge.aspect)) {
        val width = maxWidth
        val height = maxHeight
        Image(painterResource(cartridge.picture), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        val label = cartridge.label
        val labelWidth = width * label.width
        val labelHeight = height * label.height
        Box(
            Modifier.offset(width * label.left, height * label.top).size(labelWidth, labelHeight)
                .clip(if (cartridge.disc) Ring else RoundedCornerShape(width * cartridge.corner))
                .drawWithContent {
                    drawContent()
                    // A little light from above, so that the art looks printed on the thing and not laid over it.
                    drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Black.copy(alpha = 0.18f)), Offset.Zero, Offset(size.width, size.height)))
                },
        ) { LabelArt(game, wide = label.width * cartridge.aspect > label.height * 1.3f) }
    }
}

/** A cover is tall. On a [wide] label only a strip of it would show, so that has the game's background with its logo or name on it. */
@Composable
private fun LabelArt(game: LibraryGame, wide: Boolean) {
    if (!wide) return CoverImage(game.coverUrl, game.title, Modifier.fillMaxSize())
    val background = rememberGameArt(game, ArtKind.Background)
    val logo = rememberGameArt(game, ArtKind.Logo)
    val name: @Composable () -> Unit = {
        Text(
            game.title, color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium,
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SubcomposeAsyncImage(
            background ?: game.coverUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.3f),
            loading = { NoArt() }, error = { NoArt() },
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        Box(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            if (logo == null) name()
            else SubcomposeAsyncImage(logo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, error = { Box(contentAlignment = Alignment.Center) { name() } })
        }
    }
}

@Composable
private fun NoArt() = Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Neon.PanelHigh, Neon.Panel))))

/** The printed part of a disc: round, with the middle left out. */
private object Ring : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val hole = size.width * 0.19f
        return Outline.Generic(Path().apply {
            fillType = PathFillType.EvenOdd
            addOval(Rect(Offset.Zero, size))
            addOval(Rect(Offset(size.width / 2, size.height / 2), hole))
        })
    }
}
