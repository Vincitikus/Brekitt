package com.vincitikus.brekitt.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.library.LibrarySystem
import com.vincitikus.brekitt.ui.components.ConsoleLogo
import com.vincitikus.brekitt.ui.components.Reel
import com.vincitikus.brekitt.ui.components.keysInUse
import com.vincitikus.brekitt.ui.components.systemBarHeight
import com.vincitikus.brekitt.ui.components.takePageFocus
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon

/** Room at the bottom for the button hints. */
internal val ReelHints = 30.dp

/** Where the logos stand across the screen: the middle of its second quarter. */
private const val ListAt = 0.375f

/** How far the logos beside the middle one are from it in the carousel, as a part of the screen's width. */
private const val CarouselApart = 0.37f

/**
 * Layouts "Console List" and "Carousel": one console's logo in front of the moving background, with the one before
 * and after it small above and below, or left and right in the [carousel].
 */
@Composable
internal fun HomeConsoleList(
    systems: List<LibrarySystem>, onOpenSystem: (String) -> Unit, onOpenLibrary: () -> Unit,
    onFocus: (String) -> Unit, onMenu: (String) -> Unit, carousel: Boolean = false,
) {
    // All Games comes after the last console.
    val slugs = systems.map { it.slug } + LibraryKey
    var chosen by rememberSaveable { mutableStateOf(slugs.first()) }
    val selected = slugs.indexOf(chosen).coerceAtLeast(0)
    val focus = remember { FocusRequester() }
    val keys = keysInUse()
    LaunchedEffect(keys, carousel) { focus.takePageFocus() }
    LaunchedEffect(slugs[selected]) { onFocus(slugs[selected]) }
    val all = str(R.string.library)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = (maxWidth * if (carousel) 0.36f else 0.27f).coerceAtMost(maxHeight * if (carousel) 0.8f else 0.6f).coerceAtLeast(200.dp)
        val high = wide * 0.39f
        Reel(
            slugs.size, selected, { chosen = slugs[it] },
            onOpen = { if (slugs[it] == LibraryKey) onOpenLibrary() else onOpenSystem(slugs[it]) },
            onMenu = { onMenu(slugs[it]) },
            focus = focus, at = if (carousel) 0.5f else ListAt, title = { systems.getOrNull(it)?.name ?: all },
            below = systemBarHeight() + ReelHints, itemKey = { slugs[it] }, sideways = carousel,
            // On a narrow screen the logos beside the middle one stand partly outside it, rather than on top of it.
            apart = if (carousel) (maxWidth * CarouselApart).coerceAtLeast(wide * 0.82f) else Dp.Unspecified,
        ) { index, middle ->
            val system = systems.getOrNull(index)
            Box(contentAlignment = Alignment.Center) {
                if (system != null) ConsoleLogo(system.slug, system.name, Modifier.size(wide, high), iconSize = high, nameSize = 15.sp)
                else Box(Modifier.size(wide, high), contentAlignment = Alignment.Center) { BigName(all) }
                val made = system?.let { listOfNotNull(it.info?.maker, it.info?.year?.toString()).joinToString(" · ") }.orEmpty()
                if (middle && made.isNotEmpty()) Text(made, color = Neon.Text, maxLines = 1, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.offset(y = high / 2 + 20.dp))
            }
        }
    }
}

/** A name where the others have a logo. */
@Composable
internal fun BigName(name: String) = Text(
    name, color = Neon.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 20f)),
)
