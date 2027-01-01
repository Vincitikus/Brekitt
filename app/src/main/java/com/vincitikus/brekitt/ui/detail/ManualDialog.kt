package com.vincitikus.brekitt.ui.detail

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.DialogProperties
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.data.extras.ManualPages
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.ui.components.ControllerHints
import com.vincitikus.brekitt.ui.components.Hint
import com.vincitikus.brekitt.ui.components.LoadingState
import com.vincitikus.brekitt.ui.components.MessageState
import com.vincitikus.brekitt.ui.components.PadButton
import com.vincitikus.brekitt.ui.components.PadDialog
import com.vincitikus.brekitt.ui.components.PadHandler
import com.vincitikus.brekitt.ui.components.PopupFocus
import com.vincitikus.brekitt.ui.components.stickMoves
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Where a page lies on the screen. [at] is the point of the page that is in the top left corner of
 * the screen, in pixels of the page as large as it is shown. A page smaller than the screen sits
 * in its middle.
 */
data class PageView(val screen: Size, val shape: Float, val zoom: Float = 1f, val at: Offset = Offset.Zero) {
    /** How large the page is shown. At zoom 1 all of it fits. */
    val page: Size = min(screen.height, screen.width / shape).let { Size(it * shape * zoom, it * zoom) }
    private val room = Offset((page.width - screen.width).coerceAtLeast(0f), (page.height - screen.height).coerceAtLeast(0f))
    val corner: Offset
        get() = Offset(
            if (room.x > 0) -at.x else (screen.width - page.width) / 2,
            if (room.y > 0) -at.y else (screen.height - page.height) / 2,
        )
    val wide: Boolean get() = room.x > 1f

    private fun inside() = copy(at = Offset(at.x.coerceIn(0f, room.x), at.y.coerceIn(0f, room.y)))
    fun moved(by: Offset) = copy(at = at + by).inside()

    /** Zoomed to [next] times, with the point under [around] staying where it is. */
    fun zoomed(next: Float, around: Offset = Offset(screen.width / 2, screen.height / 2)): PageView {
        val to = next.coerceIn(1f, LargestZoom)
        val point = (around - corner) / zoom
        return copy(zoom = to, at = point * to - around).inside()
    }

    /** Another page of [shape] with the same zoom, seen from its top or its [bottom]. */
    fun turned(shape: Float, bottom: Boolean) = copy(shape = shape, at = Offset(at.x, if (bottom) Float.MAX_VALUE else 0f)).inside()

    companion object {
        const val LargestZoom = 4f
    }
}

/**
 * A game's manual over the whole screen, a page at a time. The shoulder buttons turn pages, the
 * triggers zoom and the D-pad moves over a zoomed page, on to the next one at its end. On a touch
 * screen the page is pinched and dragged, and a tap at the left or right side turns it.
 */
@Composable
fun ManualDialog(title: String, load: suspend () -> ManualPages, onDismiss: () -> Unit) {
    var pages by remember { mutableStateOf<ManualPages?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        failed = false
        pages = null
        try {
            pages = load()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            AppLog.warn("Manual", "The manual of $title could not be opened", e)
            failed = true
        }
    }
    DisposableEffect(pages) {
        // Held on to here: by the time this is left, [pages] is already the next one.
        val open = pages
        // Closing waits for a page that is being drawn, which the screen should not.
        onDispose { open?.let { CoroutineScope(Dispatchers.IO).launch { it.close() } } }
    }
    PadDialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Neon.Night).systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            val open = pages
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    failed -> {
                        val retry = remember { FocusRequester() }
                        PopupFocus(retry)
                        MessageState(str(R.string.manual_failed), str(R.string.action_retry), { attempt++ }, Modifier.focusRequester(retry))
                    }
                    open == null -> LoadingState(label = title)
                    else -> Manual(open) { failed = true }
                }
            }
            // Under the page rather than on it: the hints cannot be read on white paper.
            ControllerHints(
                if (open == null || failed) listOf(Hint(PadButton.B, str(R.string.action_back))) else listOf(
                    Hint(PadButton.L1, str(R.string.hint_pages), PadButton.R1),
                    Hint(PadButton.L2, str(R.string.hint_zoom), PadButton.R2),
                    Hint(PadButton.B, str(R.string.action_back)),
                ),
                Modifier.padding(vertical = 3.dp),
            )
        }
    }
}

private class Drawn(val page: Int, val picture: Bitmap)

@Composable
private fun Manual(pages: ManualPages, onFailed: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var screen by remember { mutableStateOf(IntSize.Zero) }
    var view by remember { mutableStateOf<PageView?>(null) }
    var drawn by remember { mutableStateOf<Drawn?>(null) }
    // Set by a step up from the top of a page, which goes on at the end of the one before.
    var fromBelow by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val failed by rememberUpdatedState(onFailed)

    fun turn(by: Int, bottom: Boolean = false) {
        val next = (page + by).coerceIn(0, pages.count - 1)
        if (next == page) return
        fromBelow = bottom
        page = next
    }
    fun zoomTo(next: PageView) { view = next; zoom = next.zoom }

    LaunchedEffect(page, screen) {
        if (screen == IntSize.Zero) return@LaunchedEffect
        try {
            val shape = withContext(Dispatchers.IO) { pages.shape(page) }
            view = (view?.copy(screen = screen.toSize()) ?: PageView(screen.toSize(), shape, zoom)).turned(shape, fromBelow)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            AppLog.warn("Manual", "Page ${page + 1} could not be read", e)
            failed()
        }
    }
    // Drawn as sharp as it is shown. While the zoom changes, the picture there is gets stretched.
    LaunchedEffect(page, view?.shape, view?.zoom, screen) {
        val size = view?.page ?: return@LaunchedEffect
        if (drawn?.page == page) delay(150)
        val fit = min(1f, sqrt(MostPixels / (size.width * size.height)))
        try {
            drawn = Drawn(page, withContext(Dispatchers.IO) { pages.draw(page, (size.width * fit).roundToInt(), (size.height * fit).roundToInt()) })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            AppLog.warn("Manual", "Page ${page + 1} could not be drawn", e)
            failed()
        }
    }

    PadHandler {
        when (it) {
            PadButton.L1 -> turn(-1)
            PadButton.R1 -> turn(1)
            PadButton.L2 -> view?.let { now -> zoomTo(now.zoomed(now.zoom / ZoomStep)) }
            PadButton.R2 -> view?.let { now -> zoomTo(now.zoomed(now.zoom * ZoomStep)) }
            else -> Unit
        }
    }
    PopupFocus(focus)
    Column(
        Modifier.fillMaxSize().onKeyEvent { event ->
            val way = when (event.key) {
                Key.DirectionUp -> Offset(0f, -1f)
                Key.DirectionDown -> Offset(0f, 1f)
                Key.DirectionLeft -> Offset(-1f, 0f)
                Key.DirectionRight -> Offset(1f, 0f)
                else -> return@onKeyEvent false
            }
            val now = view
            if (event.type != KeyEventType.KeyDown || now == null) return@onKeyEvent true
            val held = event.nativeKeyEvent.repeatCount > 0
            val next = now.moved(way * (now.screen.height * if (held) 0.08f else 0.25f))
            when {
                next.at != now.at -> view = next
                // A held button stops at the end of the page rather than racing through the manual.
                held || way.x != 0f && now.wide -> Unit
                else -> (way.x + way.y).toInt().let { turn(it, bottom = way.y < 0) }
            }
            true
        }.focusRequester(focus).stickMoves(pages) { by -> view = view?.moved(Offset(0f, by)) }.focusable(),
    ) {
        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { screen = it }
                .pointerInput(pages) {
                    detectTransformGestures { around, pan, by, _ ->
                        view?.let { now -> zoomTo((if (by == 1f) now else now.zoomed(now.zoom * by, around)).moved(-pan)) }
                    }
                }
                .pointerInput(pages) {
                    detectTapGestures { at -> if (at.x < size.width / 3) turn(-1) else if (at.x > size.width * 2 / 3) turn(1) }
                },
        ) {
            val now = view
            val sheet = drawn
            if (now != null && sheet != null && sheet.page == page) {
                val picture = remember(sheet) { sheet.picture.asImageBitmap() }
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(
                        picture, dstOffset = IntOffset(now.corner.x.roundToInt(), now.corner.y.roundToInt()),
                        dstSize = IntSize(now.page.width.roundToInt(), now.page.height.roundToInt()),
                    )
                }
            } else CircularProgressIndicator(Modifier.align(Alignment.Center), color = Neon.Accent)
            Text(
                "${page + 1} / ${pages.count}", color = Neon.Text, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).background(Neon.Night.copy(alpha = 0.7f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

private const val ZoomStep = 1.4f

/** A page is drawn with at most this many pixels, about 48 MB. */
private const val MostPixels = 12_000_000f
