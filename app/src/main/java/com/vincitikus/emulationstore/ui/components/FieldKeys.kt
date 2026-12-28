package com.vincitikus.emulationstore.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Lets up and down on the D-pad leave a one-line text field. A field does so by itself only for
 * controllers that say they have a D-pad; for others, the Odin's among them, it moves the text
 * cursor and the selector never gets out. Down goes to [below] when that is there.
 */
fun Modifier.leftWithDpad(below: FocusRequester? = null): Modifier = composed {
    val focus = LocalFocusManager.current
    onPreviewKeyEvent { event ->
        val way = when (event.key) {
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            else -> return@onPreviewKeyEvent false
        }
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        way == FocusDirection.Down && below != null && runCatching { below.requestFocus() }.getOrDefault(false) || focus.moveFocus(way)
    }
}
