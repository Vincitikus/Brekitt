package com.vincitikus.brekitt.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/**
 * A one-line text field for popups that leaves the keyboard closed until the field is selected:
 * the confirm button while the selector is on it, or a tap. A field that only has the focus, as
 * the first item of a popup or on the way past with the D-pad, would otherwise open the keyboard
 * over the rest of the popup.
 *
 * Moving on from a field with the keyboard open (its Next key) keeps it open in the next field.
 */
@Composable
fun PopupTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    /** False on a page that is only there to be typed in: the keyboard then opens with the focus, as usual. */
    waitForSelect: Boolean = true,
    /** For passwords. */
    hidden: Boolean = false,
) {
    var typing by remember { mutableStateOf(!waitForSelect) }
    var confirmDown by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val keyboard = LocalSoftwareKeyboardController.current
    val keyboardOpen by rememberUpdatedState(WindowInsets.ime.getBottom(LocalDensity.current) > 0)
    if (waitForSelect) {
        LaunchedEffect(interaction) {
            interaction.interactions.collect { if (it is PressInteraction.Release) typing = true }
        }
        // The field starts taking text a moment after it stops being read-only; the keyboard is asked for after that.
        LaunchedEffect(typing) {
            if (!typing) return@LaunchedEffect
            withFrameNanos { }
            keyboard?.show()
        }
    }
    OutlinedTextField(
        value, onValueChange, singleLine = true, visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None, readOnly = !typing, label = { Text(label) },
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, interactionSource = interaction,
        modifier = if (!waitForSelect) modifier.leftWithDpad() else modifier.leftWithDpad()
            .onFocusChanged {
                if (!it.hasFocus) typing = false else if (keyboardOpen) typing = true
            }
            .onPreviewKeyEvent { event ->
                if (typing || (event.key != Key.DirectionCenter && event.key != Key.Enter && event.key != Key.NumPadEnter)) return@onPreviewKeyEvent false
                // Only a press that started on the field selects it, not the release of the one that opened the popup.
                if (event.type == KeyEventType.KeyDown) confirmDown = true
                else if (event.type == KeyEventType.KeyUp && confirmDown) { confirmDown = false; typing = true }
                true
            },
    )
}
