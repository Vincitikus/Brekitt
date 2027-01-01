package com.vincitikus.brekitt.ui.settings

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.ui.components.NeonPopup
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadColumn
import com.vincitikus.brekitt.ui.components.Pill
import com.vincitikus.brekitt.ui.components.PopupChoice
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.SectionTitle
import com.vincitikus.brekitt.ui.components.neonClickable
import com.vincitikus.brekitt.ui.theme.Neon

/** A row of the drivers pages: a name, what is known about it, and its marks. A [section] different from the row before gets its name above it. */
internal class DriverRow(val name: String, val detail: String, val marks: List<Pair<String, Boolean>> = emptyList(), val section: String? = null)

/** A page of rows to pick from. [note] says how the last pick went, and whether that is bad news. */
@Composable
internal fun DriverRows(title: String, text: String, action: String, rows: List<DriverRow>, onDismiss: () -> Unit, note: Pair<String, Boolean>? = null, onPick: (Int) -> Unit) {
    val focus = remember { FocusRequester() }
    NeonPopup(title, onDismiss, confirm = PopupChoice(PadButton.A, action), fillScreen = true) {
        PopupFocus(focus, rows.size)
        Text(text, color = Neon.TextDim, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp))
        PadColumn(Modifier.fillMaxWidth().weight(1f, fill = false).focusRequester(focus), contentPadding = PaddingValues(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(rows) { index, row ->
                Column {
                    if (row.section != null && row.section != rows.getOrNull(index - 1)?.section) SectionTitle(row.section, Modifier.padding(bottom = 4.dp))
                    val shape = RoundedCornerShape(10.dp)
                    Row(
                        Modifier.fillMaxWidth().neonClickable(shape, zoom = 1.01f) { onPick(index) }.background(Neon.PanelHigh, shape).padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 4.dp)) {
                            Text(row.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            Text(row.detail, color = Neon.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                        row.marks.forEach { (mark, inUse) -> Pill(mark, if (inUse) Neon.Success else Neon.Highlight) }
                    }
                }
            }
        }
        note?.let { (said, bad) ->
            Text(said, color = if (bad) Neon.Error else Neon.Success, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}
