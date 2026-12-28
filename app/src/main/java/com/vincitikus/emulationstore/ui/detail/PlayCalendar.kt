package com.vincitikus.emulationstore.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.vincitikus.emulationstore.data.library.PlaySession
import com.vincitikus.emulationstore.data.ra.Achievement
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.vincitikus.emulationstore.R
import com.vincitikus.emulationstore.ui.components.CoverImage
import com.vincitikus.emulationstore.ui.components.NeonPopup
import com.vincitikus.emulationstore.ui.components.PadButton
import com.vincitikus.emulationstore.ui.components.PopupChoice
import com.vincitikus.emulationstore.ui.components.PopupFocus
import com.vincitikus.emulationstore.ui.components.neonClickable
import com.vincitikus.emulationstore.ui.str
import com.vincitikus.emulationstore.ui.theme.Neon
import java.text.DateFormat
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/** One day of the calendar: when it begins, the minutes played on it and the achievements earned on it. */
data class PlayDay(val start: Long, val minutes: Int, val achievements: List<Achievement> = emptyList()) {
    val active: Boolean get() = minutes > 0 || achievements.isNotEmpty()
}

/** The minutes of [sittings] together; less than one still counts as played. */
private fun minutesOf(sittings: List<PlaySession>): Int = sittings.sumOf { it.durationMs }.let { maxOf(it / 60_000, if (it > 0) 1 else 0).toInt() }

/** Each of the last days, oldest first, in whole weeks that end with the week of [now]. */
fun playDays(
    sittings: List<PlaySession>, now: Long, weeks: Int, zone: TimeZone = TimeZone.getDefault(), earned: List<Achievement> = emptyList(),
): List<PlayDay> {
    val day = Calendar.getInstance(zone).apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        // Back to the first day of this week, then to the first week shown.
        add(Calendar.DAY_OF_YEAR, -((get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7))
        add(Calendar.WEEK_OF_YEAR, -(weeks - 1))
    }
    return List(weeks * 7) {
        val start = day.timeInMillis
        day.add(Calendar.DAY_OF_YEAR, 1)
        val end = day.timeInMillis
        PlayDay(
            start,
            // A sitting counts for the day it was started on.
            minutesOf(sittings.filter { it.startedAt in start until end }),
            earned.filter { (it.earnedAt ?: 0) in start until end },
        )
    }
}

private val Gold = Color(0xFFFFC533)
private val Cell = 13.dp
private val Gap = 3.dp

/**
 * The last weeks as a calendar: one square a day, brighter the longer the game was played, with
 * a gold dot on a day an achievement was earned. Beside it, the totals and the latest days.
 */
@Composable
fun PlayCalendar(
    sittings: List<PlaySession>, modifier: Modifier = Modifier, earned: List<Achievement> = emptyList(),
    now: Long = System.currentTimeMillis(), weeks: Int = 16,
) {
    val days = remember(sittings, earned, now / 3_600_000) { playDays(sittings, now, weeks, earned = earned) }
    val symbols = remember { DateFormatSymbols.getInstance() }
    val calendar = remember { Calendar.getInstance() }
    Row(modifier, verticalAlignment = Alignment.Top) {
        // The weekdays' names, on every other row.
        Column(Modifier.padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(Gap)) {
            Box(Modifier.size(Cell))
            days.take(7).forEachIndexed { index, day ->
                Box(Modifier.size(width = 22.dp, height = Cell), contentAlignment = Alignment.CenterStart) {
                    if (index % 2 == 0) {
                        calendar.timeInMillis = day.start
                        Text(symbols.shortWeekdays[calendar.get(Calendar.DAY_OF_WEEK)].take(3), color = Neon.TextDim, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Gap)) {
            days.chunked(7).forEachIndexed { index, week ->
                Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
                    // The month's name stands over the week it begins in.
                    val first = week.firstOrNull { calendar.timeInMillis = it.start; calendar.get(Calendar.DAY_OF_MONTH) == 1 && it.start <= now } ?: week.first().takeIf { index == 0 }
                    Box(Modifier.size(Cell)) {
                        if (first != null) {
                            calendar.timeInMillis = first.start
                            Text(
                                symbols.shortMonths[calendar.get(Calendar.MONTH)], color = Neon.TextDim, style = MaterialTheme.typography.labelSmall,
                                maxLines = 1, softWrap = false, modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
                            )
                        }
                    }
                    week.forEach { day ->
                        val color = when {
                            day.start > now -> Color.Transparent
                            day.minutes <= 0 -> Neon.PanelHigh
                            day.minutes < 30 -> Neon.Cyan.copy(alpha = 0.35f)
                            day.minutes < 120 -> Neon.Cyan.copy(alpha = 0.65f)
                            else -> Neon.Cyan
                        }
                        Box(Modifier.size(Cell).background(color, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) {
                            if (day.achievements.isNotEmpty()) Box(Modifier.size(5.dp).background(Gold, CircleShape))
                        }
                    }
                }
            }
        }
        val active = days.filter { it.active }
        Column(Modifier.padding(start = 20.dp, top = Cell + Gap), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Total(Icons.Filled.Today, active.count { it.minutes > 0 }.toString(), Color.White)
                Total(Icons.Filled.Schedule, playedFor(active.sumOf { it.minutes } * 60_000L), Color.White)
                val trophies = active.sumOf { it.achievements.size }
                if (trophies > 0) Total(Icons.Filled.EmojiEvents, trophies.toString(), Gold)
            }
            val date = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
            active.takeLast(3).reversed().forEach { day ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(date.format(Date(day.start)), color = Neon.TextDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(96.dp))
                    if (day.minutes > 0) Text(playedFor(day.minutes * 60_000L), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(end = 10.dp))
                    day.achievements.take(5).forEach { one ->
                        CoverImage(one.badgeUrl, one.title, Modifier.padding(end = 4.dp).size(18.dp).clip(RoundedCornerShape(4.dp)))
                    }
                }
            }
        }
    }
}

/** The days of one month, with empty places before the first so that weekdays line up in columns. */
fun monthDays(
    year: Int, month: Int, sittings: List<PlaySession>, earned: List<Achievement>, zone: TimeZone = TimeZone.getDefault(),
): List<PlayDay?> {
    val day = Calendar.getInstance(zone).apply { clear(); set(year, month, 1) }
    val lead = (day.get(Calendar.DAY_OF_WEEK) - day.firstDayOfWeek + 7) % 7
    val count = day.getActualMaximum(Calendar.DAY_OF_MONTH)
    return List<PlayDay?>(lead) { null } + List(count) {
        val start = day.timeInMillis
        day.add(Calendar.DAY_OF_YEAR, 1)
        val end = day.timeInMillis
        PlayDay(start, minutesOf(sittings.filter { it.startedAt in start until end }), earned.filter { (it.earnedAt ?: 0) in start until end })
    }
}

/**
 * The play calendar over the whole screen, a month at a time. The pad moves between days, a
 * press picks one, and the picked day's sittings and achievements are listed beside the month.
 */
@Composable
fun PlayCalendarDialog(sittings: List<PlaySession>, earned: List<Achievement>, onDismiss: () -> Unit, now: Long = System.currentTimeMillis()) {
    val today = remember(now) { Calendar.getInstance().apply { timeInMillis = now } }
    // Months counted from year 0, so that stepping needs no care at the turn of a year.
    val thisMonth = today.get(Calendar.YEAR) * 12 + today.get(Calendar.MONTH)
    var month by remember { mutableIntStateOf(thisMonth) }
    val days = remember(month, sittings, earned) { monthDays(month / 12, month % 12, sittings, earned) }
    var picked by remember { mutableStateOf<Long?>(null) }
    val shown = days.firstOrNull { it?.start == picked } ?: days.lastOrNull { it != null && it.active && it.start <= now } ?: days.lastOrNull { it != null && it.start <= now }
    val symbols = remember { DateFormatSymbols.getInstance() }
    val first = remember { FocusRequester() }
    val weekdays = remember {
        val calendar = Calendar.getInstance()
        List(7) { symbols.shortWeekdays[(calendar.firstDayOfWeek - 1 + it) % 7 + 1].take(3) }
    }
    NeonPopup(
        str(R.string.detail_play_calendar) + " · " + symbols.months[month % 12] + " " + month / 12, onDismiss,
        confirm = PopupChoice(PadButton.A, str(R.string.hint_select)) {},
        extras = listOfNotNull(
            PopupChoice(PadButton.X, str(R.string.calendar_earlier)) { month -= 1; picked = null },
            PopupChoice(PadButton.Y, str(R.string.calendar_later)) { month += 1; picked = null }.takeIf { month < thisMonth },
        ),
        fillScreen = true,
    ) {
        PopupFocus(first, month)
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.width(330.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    weekdays.forEach { Text(it, color = Neon.TextDim, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
                }
                days.chunked(7).forEach { week ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        (week + List(7 - week.size) { null }).forEach { day ->
                            if (day == null) Box(Modifier.weight(1f)) else {
                                val shape = RoundedCornerShape(7.dp)
                                val color = when {
                                    day.start > now -> Color.Transparent
                                    day.minutes <= 0 -> Neon.PanelHigh
                                    day.minutes < 30 -> Neon.Cyan.copy(alpha = 0.3f)
                                    day.minutes < 120 -> Neon.Cyan.copy(alpha = 0.55f)
                                    else -> Neon.Cyan.copy(alpha = 0.85f)
                                }
                                Box(
                                    Modifier.weight(1f).fillMaxHeight()
                                        .then(if (day.start == shown?.start) Modifier.focusRequester(first) else Modifier)
                                        .then(if (day.start <= now) Modifier.neonClickable(shape, zoom = 1.04f) { picked = day.start } else Modifier)
                                        .background(color, shape)
                                        .then(if (day.start == shown?.start) Modifier.border(1.5.dp, Color.White, shape) else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val number = remember(day.start) { Calendar.getInstance().apply { timeInMillis = day.start }.get(Calendar.DAY_OF_MONTH) }
                                    Text("$number", color = if (day.start > now) Neon.TextDim.copy(alpha = 0.4f) else Neon.Text, style = MaterialTheme.typography.labelMedium)
                                    if (day.achievements.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(6.dp).background(Gold, CircleShape))
                                }
                            }
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).padding(start = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val active = days.filterNotNull().filter { it.active }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Total(Icons.Filled.Today, active.count { it.minutes > 0 }.toString(), Color.White)
                    Total(Icons.Filled.Schedule, playedFor(active.sumOf { it.minutes } * 60_000L), Color.White)
                    val trophies = active.sumOf { it.achievements.size }
                    if (trophies > 0) Total(Icons.Filled.EmojiEvents, trophies.toString(), Gold)
                }
                if (shown != null) {
                    Text(
                        remember { DateFormat.getDateInstance(DateFormat.FULL) }.format(Date(shown.start)),
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp),
                    )
                    val time = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
                    val end = shown.start + 24 * 60 * 60 * 1000L
                    val those = sittings.filter { it.startedAt in shown.start until end }
                    if (!shown.active) Text(str(R.string.calendar_nothing), color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                    those.take(3).forEach { one ->
                        Row {
                            Text(time.format(Date(one.startedAt)), color = Neon.TextDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(96.dp))
                            Text(playedFor(one.durationMs), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (those.size > 3) Text("+${those.size - 3}", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                    val room = if (those.isEmpty()) 5 else 3
                    shown.achievements.take(room).forEach { one ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CoverImage(one.badgeUrl, "", Modifier.size(22.dp).clip(RoundedCornerShape(5.dp)))
                            Text(one.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                            Text("${one.points}", color = Gold, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (shown.achievements.size > room) Text("+${shown.achievements.size - room}", color = Neon.TextDim, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun Total(icon: ImageVector, text: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 5.dp))
    }
}
