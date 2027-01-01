package com.vincitikus.brekitt.ui.components

import android.graphics.Rect
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vincitikus.brekitt.ui.theme.Neon
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** The right stick, which scrolls whatever is on top. Only touched on the main thread. */
object RightStick {
    /** How far it is pushed, from -1 (up) to 1 (down), and 0 while it rests. */
    var push by mutableFloatStateOf(0f)
        private set

    /** True while the selector is moved to an item in view, which must not scroll the page back. */
    internal var settling = false

    private var device: Int? = null
    /** Pads whose stick has been seen at rest. Some report a trigger on this axis, which rests at the far end. */
    private val rested = HashSet<Int>()
    private val targets = mutableStateListOf<StickTarget>()

    fun onMotion(event: MotionEvent) {
        onValue(event.deviceId, event.getAxisValue(upDown(event.device)))
    }

    /** The up and down of the right stick is RZ on most pads. Those that name no triggers have them there, and the stick on RY. */
    private fun upDown(pad: InputDevice?): Int {
        fun has(axis: Int) = pad?.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK) != null
        if (!has(MotionEvent.AXIS_RY)) return MotionEvent.AXIS_RZ
        return if (has(MotionEvent.AXIS_RZ) && (has(MotionEvent.AXIS_RTRIGGER) || has(MotionEvent.AXIS_GAS))) MotionEvent.AXIS_RZ else MotionEvent.AXIS_RY
    }

    internal fun onValue(from: Int, value: Float) {
        val far = abs(value)
        if (far < Rest) {
            rested += from
            // Another pad lying still does not stop the one that scrolls.
            if (device == from) release()
        } else if (from in rested && (device == null || device == from)) {
            device = from
            push = sign(value) * ((far - Rest) / (1f - Rest)).coerceAtMost(1f)
        }
    }

    /** Lets go, also when the pad is gone and will never say so itself. */
    fun release() { device = null; push = 0f }

    internal fun add(target: StickTarget) { targets += target }
    internal fun remove(target: StickTarget) { targets -= target }

    /** What the stick moves now: the list with the selector in it, else the last one that can move. */
    internal fun target(): StickTarget? = targets.filter { OpenPopups.accepts(it.popup) && it.canMove() }.let { open -> open.lastOrNull { it.focused } ?: open.lastOrNull() }

    private const val Rest = 0.2f
}

internal class StickTarget(val popup: Any?, val canMove: () -> Boolean) {
    var focused by mutableStateOf(false)
}

/** Runs [move] for as long as the right stick is pushed and this is what it moves, then [after]. */
private fun Modifier.onStick(key: Any, canMove: () -> Boolean, after: suspend () -> Unit = {}, move: suspend () -> Unit): Modifier = composed {
    val popup = LocalPopup.current
    val run by rememberUpdatedState(move)
    val end by rememberUpdatedState(after)
    val can by rememberUpdatedState(canMove)
    val target = remember(key, popup) { StickTarget(popup) { can() } }
    DisposableEffect(target) {
        RightStick.add(target)
        onDispose { RightStick.remove(target) }
    }
    LaunchedEffect(target) {
        var moved = false
        snapshotFlow { RightStick.push != 0f && RightStick.target() === target }.collectLatest { mine ->
            if (mine) { moved = true; run() }
            else if (moved) { moved = false; if (OpenPopups.accepts(popup)) end() }
        }
    }
    onFocusChanged { target.focused = it.hasFocus }
}

/** Moves by pixels: [by] gets them frame by frame, more the further the stick is pushed. */
fun Modifier.stickMoves(key: Any, by: (Float) -> Unit): Modifier = composed {
    val density = LocalDensity.current.density
    onStick(key, { true }) { eachFrame(density, by) }
}

/** Takes steps of one, up (-1) or down (1), faster the further the stick is pushed. */
fun Modifier.stickSteps(key: Any, step: (Int) -> Unit): Modifier = onStick(key, { true }) {
    while (true) {
        step(if (RightStick.push < 0) -1 else 1)
        delay((SlowStep - (SlowStep - FastStep) * abs(RightStick.push)).toLong())
    }
}

private suspend fun eachFrame(density: Float, by: (Float) -> Unit) {
    var last = withFrameNanos { it }
    while (true) withFrameNanos { now ->
        val seconds = ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
        last = now
        val push = RightStick.push
        by(sign(push) * abs(push).pow(1.6f) * FullSpeed * density * seconds)
    }
}

/** Dp per second with the stick pushed all the way. */
private const val FullSpeed = 1500f
private const val SlowStep = 420f
private const val FastStep = 130f

/** Like [verticalScroll], with a bar that shows when there is more than fits, and moved by the right stick. The bar ends [barAt] past the right side. */
fun Modifier.padScroll(state: ScrollState, barAt: Dp = Dp.Unspecified): Modifier = scrolled(state, barAt) { height ->
    // A pixel or two too many, from rounding, is not more to see.
    if (state.maxValue < height * 0.02f || state.maxValue == Int.MAX_VALUE) null
    else Bar(height / (height + state.maxValue), state.value / state.maxValue.toFloat())
}.verticalScroll(state)

/** The bar and the right stick for a lazy list with this [state]. */
private fun Modifier.padScroll(state: LazyListState, barAt: Dp): Modifier = scrolled(state, barAt) { height ->
    val info = state.layoutInfo
    val shown = info.visibleItemsInfo
    if (shown.isEmpty()) return@scrolled null
    val each = shown.sumOf { it.size } / shown.size.toFloat() + info.mainAxisItemSpacing
    lazyBar(state, height, each * info.totalItemsCount + info.beforeContentPadding + info.afterContentPadding, state.firstVisibleItemIndex * each + state.firstVisibleItemScrollOffset)
}

/** The bar and the right stick for a lazy grid with this [state]. */
private fun Modifier.padScroll(state: LazyGridState): Modifier = scrolled(state, Dp.Unspecified) { height ->
    val info = state.layoutInfo
    val shown = info.visibleItemsInfo
    if (shown.isEmpty()) return@scrolled null
    val columns = shown.maxOf { it.column } + 1
    val each = shown.sumOf { it.size.height } / shown.size.toFloat() + info.mainAxisItemSpacing
    val rows = (info.totalItemsCount + columns - 1) / columns
    lazyBar(state, height, each * rows + info.beforeContentPadding + info.afterContentPadding, state.firstVisibleItemIndex / columns * each + state.firstVisibleItemScrollOffset)
}

/** A [LazyColumn] with a bar, moved by the right stick. Every list of the app is one of these. */
@Composable
fun PadColumn(
    modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top, barAt: Dp = Dp.Unspecified, content: LazyListScope.() -> Unit,
) = LazyColumn(modifier.padScroll(state, barAt), state, contentPadding, verticalArrangement = verticalArrangement, content = content)

/** A [LazyVerticalGrid] with a bar, moved by the right stick. Every grid of the app is one of these. */
@Composable
fun PadGrid(
    columns: GridCells, modifier: Modifier = Modifier, state: LazyGridState = rememberLazyGridState(), contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top, horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: LazyGridScope.() -> Unit,
) = LazyVerticalGrid(
    columns, modifier.padScroll(state), state, contentPadding, verticalArrangement = verticalArrangement, horizontalArrangement = horizontalArrangement, content = content,
)

/** How much of the whole is in view, and how far down it is, both from 0 to 1. */
internal class Bar(val part: Float, val at: Float)

/** A lazy list only knows the items it shows, so [total] is a guess: the ends are taken from what it knows for sure. */
private fun lazyBar(state: ScrollableState, height: Float, total: Float, above: Float): Bar? {
    if (!state.canScrollForward && !state.canScrollBackward) return null
    val at = if (!state.canScrollBackward) 0f else if (!state.canScrollForward) 1f else (above / (total - height).coerceAtLeast(1f)).coerceIn(0.02f, 0.98f)
    return Bar((height / total.coerceAtLeast(1f)).coerceAtMost(0.95f), at)
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.scrolled(state: ScrollableState, barAt: Dp, bar: (Float) -> Bar?): Modifier = composed {
    val density = LocalDensity.current.density
    val focus = LocalFocusManager.current
    // A popup has free room beside its rows; a page's own margin is inside what scrolls.
    val beside = if (barAt != Dp.Unspecified) barAt else if (LocalPopup.current != null) 10.dp else (-4).dp
    val window = LocalView.current
    val places = remember(window) { Places(window) }
    onStick(
        state, { state.canScrollForward || state.canScrollBackward }, after = { selectInView(focus, places) },
    ) { state.scroll(MutatePriority.UserInput) { eachFrame(density) { scrollBy(it) } } }
        .onFocusChanged { places.inside = it.hasFocus }
        .onGloballyPositioned { places.area = it }
        .drawWithContent {
            drawContent()
            val now = bar(size.height) ?: return@drawWithContent
            val wide = 4.dp.toPx()
            val left = size.width + beside.toPx() - wide
            val long = (size.height * now.part).coerceAtLeast(28.dp.toPx()).coerceAtMost(size.height)
            val round = CornerRadius(wide / 2)
            drawRoundRect(Neon.Text.copy(alpha = 0.14f), Offset(left, 0f), Size(wide, size.height), round)
            drawRoundRect(Neon.Text.copy(alpha = 0.7f), Offset(left, (size.height - long) * now.at), Size(wide, long), round)
        }
}

/** Where the scrolled area and the item with the selector are in their [window]. */
private class Places(private val window: View) {
    var area: LayoutCoordinates? = null
    var inside = false
    private val item = Rect()

    /** -1 when the selected item is above what is in view, 1 when it is below, 0 when it can be seen or there is none. */
    fun side(): Int {
        val area = area?.takeIf { it.isAttached && inside } ?: return 0
        window.getFocusedRect(item)
        val top = area.positionInRoot().y
        return if (item.exactCenterY() < top) -1 else if (item.exactCenterY() > top + area.size.height) 1 else 0
    }
}

/**
 * Brings the selector to what the stick scrolled to. Left behind, it would pull the page back to
 * where it was with the next press of the D-pad.
 */
private suspend fun selectInView(focus: FocusManager, places: Places) {
    val from = places.side()
    if (from == 0) return
    RightStick.settling = true
    try {
        for (step in 1..MostSteps) {
            if (places.side() != from || !focus.moveFocus(if (from < 0) FocusDirection.Down else FocusDirection.Up)) break
            withFrameNanos { }
        }
        // An item that is selected asks to be shown a moment later.
        withFrameNanos { }
        withFrameNanos { }
    } finally {
        RightStick.settling = false
    }
}

private const val MostSteps = 200

/** Keeps pages where they are while [selectInView] works. Goes around the whole app. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickScrolling(content: @Composable () -> Unit) {
    val usual = LocalBringIntoViewSpec.current
    val spec = remember(usual) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                if (RightStick.settling) 0f else usual.calculateScrollDistance(offset, size, containerSize)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content = content)
}
