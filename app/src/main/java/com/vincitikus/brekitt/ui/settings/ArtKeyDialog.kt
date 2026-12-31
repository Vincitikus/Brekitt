package com.vincitikus.brekitt.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.art.ArtKeyException
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.PopupTextField
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.launch
import java.io.IOException

/** The user's own free key for pictures from SteamGridDB. It is tried out before it is saved. */
@Composable
fun ArtKeyDialog(onSaved: () -> Unit = {}, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val focus = remember { FocusRequester() }
    fun save() {
        if (key.isBlank() || busy) return
        busy = true
        scope.launch {
            try {
                container.steamGridDb.signIn(key)
                onSaved()
            } catch (e: IOException) {
                AppLog.warn("Art", "The SteamGridDB key could not be added", e)
                error = if (e is ArtKeyException) R.string.art_key_refused else R.string.art_unreachable
            } finally {
                busy = false
            }
        }
    }
    NeonPopup(
        "SteamGridDB", onDismiss,
        confirm = PopupChoice(PadButton.Start, str(if (busy) R.string.retro_checking else R.string.action_save), onClick = ::save),
        extras = if (!container.steamGridDb.signedIn) emptyList() else listOf(
            PopupChoice(PadButton.Y, str(R.string.action_remove), Neon.Error) { scope.launch { container.steamGridDb.signIn(""); onDismiss() } },
        ),
        backLabel = str(R.string.action_cancel), maxWidth = 520.dp,
    ) {
        PopupFocus(focus)
        Column {
            PopupTextField(
                key, { key = it.trim(); error = null }, str(R.string.retro_key),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Text(
                str(error ?: R.string.art_key_hint), color = if (error != null) Neon.Error else Neon.TextDim,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
