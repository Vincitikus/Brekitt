package com.vincitikus.brekitt.ui.apps

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.device.DeviceApp
import com.vincitikus.brekitt.data.device.DeviceApps
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.ControllerHints
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.LoadingState
import com.vincitikus.brekitt.ui.components.MessageState
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.NeonTopBar
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.PopupOption
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.components.rememberGridRows
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The other apps on the device, so nothing is out of reach while this app is the home screen.
 * Select, or holding a finger on an app, opens a menu to hide it and to see the hidden ones.
 */
@Composable
fun AppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState()
    val hidden = settings.prefs.hiddenApps
    var apps by remember { mutableStateOf<List<DeviceApp>?>(null) }
    var visits by remember { mutableIntStateOf(0) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var focused by remember { mutableStateOf<DeviceApp?>(null) }
    var menu by remember { mutableStateOf<AppMenu?>(null) }
    // The place that takes the focus when the list changes under it.
    var target by remember { mutableIntStateOf(0) }
    val targetFocus = remember { FocusRequester() }
    // Read again whenever the app is back in front: something may have been installed or removed.
    LifecycleResumeEffect(Unit) {
        visits++
        onPauseOrDispose { }
    }
    LaunchedEffect(visits) { apps = withContext(Dispatchers.IO) { DeviceApps.list(context) } }

    val list = apps?.filter { (it.id in hidden) == showHidden }
    val hiddenCount = apps.orEmpty().count { it.id in hidden }
    fun view(hiddenOnes: Boolean) {
        showHidden = hiddenOnes
        target = 0
    }
    BackHandler(enabled = showHidden) { view(false) }
    PadHandler(enabled = menu == null && apps != null) { if (it == PadButton.Select) menu = AppMenu(focused) }

    Column(Modifier.fillMaxSize()) {
        NeonTopBar(title = str(if (showHidden) R.string.apps_hidden_title else R.string.apps_title), onBack = { if (showHidden) view(false) else onBack() })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (list == null) LoadingState()
            else if (showHidden && list.isEmpty()) MessageState(str(R.string.apps_hidden_none))
            else key(showHidden) {
                PopupFocus(targetFocus, list.size)
                val grid = rememberLazyGridState()
                val rows = rememberGridRows(grid)
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp), modifier = rows.rows(), state = grid,
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 44.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(list, key = { _, app -> app.id }) { index, app ->
                        AppTile(
                            app,
                            (if (index == target) Modifier.focusRequester(targetFocus) else Modifier).then(rows.card(index))
                                .onFocusChanged { if (it.isFocused) focused = app else if (focused == app) focused = null },
                            onLongClick = { menu = AppMenu(app) },
                        ) {
                            AppLog.info("Apps", "Opening ${app.component.packageName}")
                            runCatching { context.startActivity(DeviceApps.intent(app)) }
                                .onFailure { AppLog.warn("Apps", "${app.component.packageName} did not open", it) }
                        }
                    }
                }
            }
            ControllerHints(
                listOf(Hint(PadButton.A, str(R.string.hint_open)), Hint(PadButton.Select, str(R.string.hint_menu)), Hint(PadButton.B, str(R.string.action_back))),
                Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            )
        }
    }

    menu?.let { (app) ->
        AppMenuDialog(
            app, showHidden, hiddenCount,
            onToggle = {
                menu = null
                if (app != null) {
                    val place = list.orEmpty().indexOf(app)
                    target = place.coerceIn(0, (list.orEmpty().size - 2).coerceAtLeast(0))
                    if (showHidden && list.orEmpty().size == 1) view(false)
                    scope.launch { container.settings.updatePrefs { it.copy(hiddenApps = if (app.id in it.hiddenApps) it.hiddenApps - app.id else it.hiddenApps + app.id) } }
                }
            },
            onView = { menu = null; view(!showHidden) },
            onDismiss = { menu = null },
        )
    }
}

/** The open menu, and the app it was opened on when there was one. */
private data class AppMenu(val app: DeviceApp?)

private val DeviceApp.id: String get() = component.flattenToString()

/** What can be done with [app], and the way between the shown and the hidden apps. */
@Composable
private fun AppMenuDialog(app: DeviceApp?, showHidden: Boolean, hiddenCount: Int, onToggle: () -> Unit, onView: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    NeonPopup(app?.name ?: str(R.string.apps_title), onDismiss, confirm = PopupChoice(PadButton.A, str(R.string.action_select))) {
        PopupFocus(first)
        Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (app != null) PopupOption(str(if (showHidden) R.string.apps_unhide else R.string.apps_hide), false, Modifier.focusRequester(first), onToggle)
            PopupOption(
                if (showHidden) str(R.string.apps_view_all) else str(R.string.apps_view_hidden, hiddenCount), false,
                if (app == null) Modifier.focusRequester(first) else Modifier, onView,
            )
        }
    }
}

@Composable
private fun AppTile(app: DeviceApp, modifier: Modifier, onLongClick: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.fillMaxWidth().neonClickable(shape, onLongClick = onLongClick, onClick = onClick).clip(shape).background(Neon.Panel).padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (app.icon != null) Image(remember(app) { app.icon.asImageBitmap() }, null, Modifier.fillMaxSize())
            else Icon(Icons.Filled.Android, null, tint = Color.White, modifier = Modifier.fillMaxSize())
        }
        Text(
            app.name, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp),
        )
    }
}
