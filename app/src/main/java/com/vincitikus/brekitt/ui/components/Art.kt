package com.vincitikus.brekitt.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.vincitikus.brekitt.data.art.ArtKind
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.theme.Neon

/** The picture of [kind] to show for [game]: the user's own, else the first its sources have. Null while looking and when there is none. */
@Composable
fun rememberGameArt(game: LibraryGame?, kind: ArtKind): String? {
    val container = LocalContainer.current
    val choices by container.artPicks.choices.collectAsState()
    val own = game?.let { choices.game(it.key, kind) }
    val found by produceState<Pair<String, String?>?>(null, game?.key, kind) {
        value = game?.let { it.key to container.gameArt.candidates(it)[kind]?.firstOrNull() }
    }
    // What was found for the game before this one is not this game's.
    return own ?: found?.takeIf { it.first == game?.key }?.second
}

/** The picture the user chose as a console's logo or background, or null. */
@Composable
fun rememberConsoleArt(system: String?, kind: ArtKind): String? {
    val choices by LocalContainer.current.artPicks.choices.collectAsState()
    return system?.let { choices.console(it, kind) }
}

/** A console's logo in white, or the picture the user put in its place. Its name is written out where the logo does not say it. */
@Composable
fun ConsoleLogo(slug: String, name: String, modifier: Modifier = Modifier, alpha: Float = 0.94f, iconSize: Dp, nameSize: TextUnit = 11.sp, writeName: Boolean = true) {
    val look = systemLook(slug, name)
    val own = rememberConsoleArt(slug, ArtKind.Logo)
    val logo = rememberSystemLogo(look, slug)
    @Composable
    fun original() {
        if (logo != 0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painterResource(logo), name, colorFilter = ColorFilter.tint(Color.White.copy(alpha = alpha)),
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().weight(1f),
            )
            if (writeName && slug in LogosWithoutName) Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = nameSize, style = MaterialTheme.typography.labelSmall)
        } else SystemIcon(look, slug, iconSize)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (own == null) original()
        else SubcomposeAsyncImage(own, name, contentScale = ContentScale.Fit, alpha = alpha, modifier = Modifier.fillMaxSize(), error = { original() })
    }
}

/** A game's logo, or its title in heavy letters where there is no logo. */
@Composable
fun GameLogo(game: LibraryGame, modifier: Modifier = Modifier, size: TextUnit) {
    val logo = rememberGameArt(game, ArtKind.Logo)
    Box(modifier, contentAlignment = Alignment.Center) {
        if (logo == null) GameTitle(game.title, size)
        else SubcomposeAsyncImage(
            logo, game.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
            loading = { GameTitle(game.title, size) }, error = { GameTitle(game.title, size) },
        )
    }
}

@Composable
private fun GameTitle(title: String, size: TextUnit) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Text(
        title, color = Neon.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        style = LocalTextStyle.current.copy(
            fontSize = size, lineHeight = 1.05.em, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, letterSpacing = (-0.02).em,
            shadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 24f),
        ),
    )
}
