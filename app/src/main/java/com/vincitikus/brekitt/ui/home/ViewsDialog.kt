package com.vincitikus.brekitt.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.settings.GameView
import com.vincitikus.brekitt.data.settings.HomeLayout
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.card.CardPopup
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.PopupOption
import com.vincitikus.brekitt.ui.components.SectionTitle
import com.vincitikus.brekitt.ui.str
import kotlinx.coroutines.launch

val GameView.label: Int
    get() = when (this) {
        GameView.Titles -> R.string.view_titles
        GameView.Covers -> R.string.view_covers
        GameView.Cartridges -> R.string.view_cartridges
    }

/** How the consoles are shown on the home screen, and the games of a console. A pick shows at once behind the popup. */
@Composable
fun ViewsDialog(onDismiss: () -> Unit, startOnGames: Boolean) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val focus = remember { FocusRequester() }
    CardPopup(str(R.string.views), onDismiss, listOf(Hint(PadButton.A, str(R.string.hint_select)), Hint(PadButton.B, str(R.string.action_close)))) {
        PadHandler { if (it == PadButton.X) onDismiss() }
        PopupFocus(focus)
        Row(Modifier.verticalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionTitle(str(R.string.consoles), Modifier.fillMaxWidth())
                HomeLayout.entries.forEach { one ->
                    val on = settings.prefs.homeLayout == one
                    PopupOption(str(one.label), on, if (on && !startOnGames) Modifier.focusRequester(focus) else Modifier, 8.dp) {
                        scope.launch { container.settings.updatePrefs { it.copy(homeLayout = one) } }
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionTitle(str(R.string.view_games), Modifier.fillMaxWidth())
                GameView.entries.forEach { one ->
                    val on = settings.gameView == one
                    PopupOption(str(one.label), on, if (on && startOnGames) Modifier.focusRequester(focus) else Modifier, 8.dp) {
                        scope.launch { container.settings.updatePrefs { it.copy(gameView = one) } }
                    }
                }
            }
        }
    }
}
