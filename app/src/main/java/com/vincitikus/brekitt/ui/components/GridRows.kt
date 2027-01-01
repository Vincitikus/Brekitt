package com.vincitikus.brekitt.ui.components

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Reads a grid of cards like text: right from the last card of a row goes to the first one of the next row, left from the
 * first card to the last one of the row before. At the very ends the selector stays. Without this it would go to
 * whatever else lies in that direction, such as the buttons at the top of the page.
 *
 * The grid gets [rows], each card [card] with its place in the grid, where other items count too.
 */
class GridRows(private val state: LazyGridState, private val scope: CoroutineScope) {
    private val cards = HashMap<Int, FocusRequester>()
    private var at = -1
    private var scrolling: Job? = null

    fun card(index: Int): Modifier = Modifier.focusRequester(cards.getOrPut(index) { FocusRequester() }).onFocusChanged { if (it.hasFocus) at = index }

    /** With [leaveLeft] left from the first card of a row leaves the grid, for what is beside it. */
    fun rows(leaveLeft: Boolean = false): Modifier = Modifier.onKeyEvent { event ->
        val step = when (event.key) {
            Key.DirectionRight -> 1
            Key.DirectionLeft -> -1
            else -> 0
        }
        event.type == KeyEventType.KeyDown && step != 0 && toOtherRow(step, leaveLeft)
    }

    /** False when the next card is in the same row, which needs no help. */
    private fun toOtherRow(step: Int, leaveLeft: Boolean): Boolean {
        if (scrolling?.isActive == true) return true
        val info = state.layoutInfo
        val here = info.visibleItemsInfo.firstOrNull { it.index == at } ?: return false
        val next = at + step
        if (info.visibleItemsInfo.any { it.index == next && it.row == here.row } || step < 0 && leaveLeft) return false
        if (next !in 0 until info.totalItemsCount) return true
        if (!select(next)) scrolling = scope.launch {
            state.animateScrollBy(step * (here.size.height + info.mainAxisItemSpacing).toFloat())
            if (!select(next)) { state.scrollToItem(next); select(next) }
        }
        return true
    }

    private fun select(index: Int) = state.layoutInfo.visibleItemsInfo.any { it.index == index } && cards[index]?.let { card -> runCatching { card.requestFocus() }.getOrDefault(false) } == true
}

@Composable
fun rememberGridRows(state: LazyGridState): GridRows {
    val scope = rememberCoroutineScope()
    return remember(state, scope) { GridRows(state, scope) }
}
