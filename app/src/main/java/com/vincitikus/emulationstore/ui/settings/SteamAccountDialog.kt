package com.vincitikus.emulationstore.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.vincitikus.emulationstore.R
import com.vincitikus.emulationstore.data.steam.SteamAccountException
import com.vincitikus.emulationstore.data.util.AppLog
import com.vincitikus.emulationstore.ui.LocalContainer
import com.vincitikus.emulationstore.ui.components.NeonPopup
import com.vincitikus.emulationstore.ui.components.PadButton
import com.vincitikus.emulationstore.ui.components.PopupChoice
import com.vincitikus.emulationstore.ui.components.PopupFocus
import com.vincitikus.emulationstore.ui.str
import com.vincitikus.emulationstore.ui.theme.Neon
import kotlinx.coroutines.launch

/** The Steam account whose games are shown: its id or profile name, and the player's own web API key. */
@Composable
fun SteamAccountDialog(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val current = container.settings.current.prefs.steamId
    var account by remember { mutableStateOf(current) }
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val first = remember { FocusRequester() }
    val second = remember { FocusRequester() }
    val save = {
        if (account.isNotBlank() && key.isNotBlank() && !busy) {
            busy = true
            scope.launch {
                runCatching { container.steam.signIn(account, key) }
                    .onSuccess { onDismiss() }
                    .onFailure {
                        AppLog.warn("Steam", "The Steam account could not be added", it)
                        error = if (it is SteamAccountException) R.string.steam_refused else R.string.steam_unreachable
                    }
                busy = false
            }
        }
    }
    NeonPopup(
        str(R.string.steam_title), onDismiss,
        confirm = PopupChoice(PadButton.Start, str(if (busy) R.string.retro_checking else R.string.action_save), onClick = save),
        extras = if (current.isBlank()) emptyList() else listOf(
            PopupChoice(PadButton.Y, str(R.string.action_remove), Neon.Error) { scope.launch { container.steam.signOut(); onDismiss() } },
        ),
        backLabel = str(R.string.action_cancel),
        maxWidth = 520.dp,
    ) {
        PopupFocus(first)
        Column {
            OutlinedTextField(
                account, { account = it; error = null }, singleLine = true, label = { Text(str(R.string.steam_account)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { runCatching { second.requestFocus() } }),
                modifier = Modifier.fillMaxWidth().focusRequester(first),
            )
            OutlinedTextField(
                key, { key = it.trim(); error = null }, singleLine = true, label = { Text(str(R.string.retro_key)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(second),
            )
            Text(
                str(error ?: R.string.steam_key_hint),
                color = if (error != null) Neon.Error else Neon.TextDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
