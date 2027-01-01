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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.art.ScreenScraperLoginException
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

/** Signs in to the user's own free ScreenScraper account. It is tried out before it is saved. */
@Composable
fun ScreenScraperDialog(onSaved: () -> Unit = {}, onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(container.settings.current.prefs.ssUser) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val first = remember { FocusRequester() }
    val second = remember { FocusRequester() }
    fun save() {
        if (user.isBlank() || password.isEmpty() || busy) return
        busy = true
        scope.launch {
            try {
                container.screenScraper.signIn(user, password)
                container.foundArt.askAgain()
                onSaved()
            } catch (e: IOException) {
                AppLog.warn("Art", "The ScreenScraper account could not be added", e)
                error = if (e is ScreenScraperLoginException) R.string.screenscraper_refused else R.string.art_unreachable
            } finally {
                busy = false
            }
        }
    }
    NeonPopup(
        str(R.string.art_from_screenscraper), onDismiss,
        confirm = PopupChoice(PadButton.Start, str(if (busy) R.string.retro_checking else R.string.action_save), onClick = ::save),
        extras = if (!container.screenScraper.signedIn) emptyList() else listOf(
            PopupChoice(PadButton.Y, str(R.string.screenscraper_sign_out), Neon.Error) { scope.launch { container.screenScraper.signOut(); onDismiss() } },
        ),
        backLabel = str(R.string.action_cancel), maxWidth = 520.dp,
    ) {
        PopupFocus(first)
        Column {
            PopupTextField(
                user, { user = it; error = null }, str(R.string.screenscraper_user),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { runCatching { second.requestFocus() } }),
                modifier = Modifier.fillMaxWidth().focusRequester(first),
            )
            PopupTextField(
                password, { password = it; error = null }, str(R.string.screenscraper_password), hidden = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(second),
            )
            Text(
                str(error ?: R.string.screenscraper_hint), color = if (error != null) Neon.Error else Neon.TextDim,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
