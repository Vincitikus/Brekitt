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
import com.vincitikus.emulationstore.ui.components.CoverImage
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
            (sittings.filter { it.startedAt in start until end }.sumOf { it.durationMs } / 60_000).toInt(),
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
                    val first = week.firstOrNull { calendar.timeInMillis = it.start; calendar.get(Calendar.DAY_OF_MONTH) == 1 } ?: week.first().takeIf { index == 0 }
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

@Composable
private fun Total(icon: ImageVector, text: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 5.dp))
    }
}
