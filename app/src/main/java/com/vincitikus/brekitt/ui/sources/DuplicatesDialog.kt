package com.vincitikus.brekitt.ui.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.library.DuplicateGroup
import com.vincitikus.brekitt.ui.LocalContainer
import com.vincitikus.brekitt.ui.components.LoadingState
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadColumn
import com.vincitikus.brekitt.ui.components.Pill
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.launch

/**
 * The games that more than one source has. A press on a game moves its pick to the next source
 * that has it, and after the last one back to "by order", where the list of sources decides.
 */
@Composable
fun DuplicatesDialog(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<DuplicateGroup>?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { groups = container.library.duplicates() }

    fun next(group: DuplicateGroup) {
        val ids = listOf<String?>(null) + group.sources.map { it.id }
        val winner = ids[(ids.indexOf(group.winner) + 1) % ids.size]
        groups = groups?.map { if (it.id == group.id) it.copy(winner = winner) else it }
        scope.launch { container.library.setDuplicateWinner(group.id, winner) }
    }

    val found = groups
    NeonPopup(
        str(R.string.find_duplicates), onDismiss,
        confirm = if (found.isNullOrEmpty()) null else PopupChoice(PadButton.A, str(R.string.duplicates_change)),
        text = when {
            found == null -> null
            found.isEmpty() -> str(R.string.duplicates_none)
            else -> str(R.string.duplicates_hint, found.size)
        },
        fillScreen = !found.isNullOrEmpty(),
    ) {
        when {
            found == null -> LoadingState()
            found.isNotEmpty() -> {
                PopupFocus(focus, found.size)
                PadColumn(Modifier.fillMaxWidth().focusRequester(focus), contentPadding = PaddingValues(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(found, key = { _, group -> group.id }) { _, group ->
                        val shape = RoundedCornerShape(10.dp)
                        Row(
                            Modifier.fillMaxWidth().neonClickable(shape, zoom = 1.01f) { next(group) }.background(Neon.PanelHigh, shape).padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(group.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    group.systemName + " · " + group.sources.joinToString(", ") { it.name },
                                    color = Neon.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            val winner = group.sources.firstOrNull { it.id == group.winner }
                            if (winner != null) Pill(winner.name, Neon.Accent)
                            else Text(
                                str(R.string.duplicates_by_order, group.sources.first().name), color = Neon.TextDim,
                                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
