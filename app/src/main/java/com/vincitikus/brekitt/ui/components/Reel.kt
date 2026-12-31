package com.vincitikus.brekitt.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shows one item large and the ones before and after it small and faded above and below, never more than three.
 * With [sideways] they stand left and right of it instead.
 * It is one focus stop: up and down (or left and right) move through the items, confirm opens the middle one, and it can be
 * swiped and tapped too. With three items or more it goes round.
 *
 * [at] is where the items stand across the width, from 0 to 1. [below] stays free at the bottom.
 */
@Composable
fun Reel(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    onOpen: (Int) -> Unit,
    onMenu: (Int) -> Unit,
    focus: FocusRequester,
    at: Float,
    title: (Int) -> String,
    modifier: Modifier = Modifier,
    below: Dp = 0.dp,
    round: Boolean = true,
    sideways: Boolean = false,
    /** How far the items beside the middle are from it. */
    apart: Dp = Dp.Unspecified,
    /** How large an item is beside the middle, as a part of its full size. */
    small: (Int) -> Float = { 0.52f },
    /** What makes an item itself, so its picture stays when others come or go. */
    itemKey: (Int) -> Any = { it },
    /** What right does in a reel that goes up and down. False leaves the key to move the selector. */
    onRight: (Int) -> Boolean = { false },
    item: @Composable (index: Int, middle: Boolean) -> Unit,
) {
    if (count == 0) return
    val endless = round && count >= 3
    // Counts on past the ends, so going round moves in the same direction as any other step.
    var place by remember { mutableIntStateOf(selected) }
    if (place.mod(count) != selected.coerceIn(0, count - 1)) place = selected.coerceIn(0, count - 1)
    var drag by remember { mutableFloatStateOf(0f) }
    val moving by animateFloatAsState(place.toFloat(), spring(dampingRatio = 1f, stiffness = 320f), label = "reel")
    val select by rememberUpdatedState(onSelect)
    val open by rememberUpdatedState(onOpen)
    val menu by rememberUpdatedState(onMenu)
    fun step(by: Int) {
        val next = if (endless) place + by else (place + by).coerceIn(0, count - 1)
        if (next == place) return
        place = next
        select(next.mod(count))
    }
    val stepNow by rememberUpdatedState(::step)
    val back = if (sideways) Key.DirectionLeft else Key.DirectionUp
    val on = if (sideways) Key.DirectionRight else Key.DirectionDown
    var confirmDown by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier.fillMaxSize().focusRequester(focus)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = title(place.mod(count))
                onClick { open(place.mod(count)); true }
            }
            .onKeyEvent { event ->
                val down = event.type == KeyEventType.KeyDown
                when (event.key) {
                    back -> { if (down) step(-1); true }
                    on -> { if (down) step(1); true }
                    // Held down it still counts once.
                    Key.DirectionRight -> down && (event.nativeKeyEvent.repeatCount > 0 || onRight(place.mod(count)))
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        // Only a press that started here counts, not the end of one from another screen.
                        if (down) confirmDown = true
                        else if (confirmDown) { confirmDown = false; onOpen(place.mod(count)) }
                        true
                    }
                    else -> false
                }
            }
            .focusable()
            .pointerInput(sideways) {
                detectTapGestures(
                    onLongPress = { menu(place.mod(count)) },
                    onTap = {
                        runCatching { focus.requestFocus() }
                        val where = if (sideways) it.x / size.width else it.y / size.height
                        if (where < 0.3f) stepNow(-1) else if (where > 0.7f) stepNow(1) else open(place.mod(count))
                    },
                )
            }
            .pointerInput(sideways) {
                val stride = if (sideways) size.width * 0.18f else size.height * 0.22f
                fun moved(by: Float) {
                    drag += by
                    while (abs(drag) > stride) { stepNow(if (drag > 0) -1 else 1); drag -= if (drag > 0) stride else -stride }
                }
                val end = { drag = 0f }
                if (sideways) detectHorizontalDragGestures(onDragEnd = end, onDragCancel = end) { change, by -> change.consume(); moved(by) }
                else detectVerticalDragGestures(onDragEnd = end, onDragCancel = end) { change, by -> change.consume(); moved(by) }
            },
    ) {
        val free = maxHeight - below
        val across = maxWidth
        val down = maxHeight
        // Far enough apart for the neighbours to sit at the edges of the free part.
        val stride = if (apart != Dp.Unspecified) apart else free * 0.405f
        val near = moving.roundToInt()
        for (at3 in near - 2..near + 2) {
            if (!endless && at3 !in 0 until count) continue
            val index = at3.mod(count)
            // In a short list that goes round, one item can be on both sides at once.
            key(if (count > 4) itemKey(index) else at3) {
                Box(
                    Modifier.fillMaxSize().offset {
                        val away = (at3 - moving) * stride.toPx()
                        val middle = (free.toPx() - down.toPx()) / 2
                        if (sideways) IntOffset(away.roundToInt(), middle.roundToInt()) else IntOffset(0, (away + middle).roundToInt())
                    }.wrapContentSize(Alignment.Center, unbounded = true),
                ) {
                    Box(
                        Modifier.offset { IntOffset((across.toPx() * (at - 0.5f)).roundToInt(), 0) }.graphicsLayer {
                            val away = abs(at3 - moving)
                            val scale = lerp(1f, small(index), away.coerceAtMost(1f))
                            scaleX = scale
                            scaleY = scale
                            alpha = if (away <= 1f) lerp(1f, 0.55f, away) else lerp(0.55f, 0f, ((away - 1f) * 2f).coerceAtMost(1f))
                        },
                        contentAlignment = Alignment.Center,
                    ) { item(index, at3 == place) }
                }
            }
        }
    }
}
