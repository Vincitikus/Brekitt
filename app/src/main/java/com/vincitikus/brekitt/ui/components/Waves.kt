package com.vincitikus.brekitt.ui.components

import android.graphics.Bitmap
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.vincitikus.brekitt.ui.theme.Neon
import com.vincitikus.brekitt.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What a page wants behind it: a picture over the waves, and how dark the waves are. Pages with a lot to read keep them faint. */
object Backdrop {
    var picture by mutableStateOf<String?>(null)
        private set
    var shade by mutableStateOf(PageShade)
        private set

    /** How much darker the whole screen is, picture included, when cards and their names lie all over it. */
    var dim by mutableStateOf(0f)
        private set

    private var owner: Any? = null

    internal fun show(by: Any, picture: String?, shade: Float, dim: Float) {
        owner = by
        this.picture = picture
        this.shade = shade
        this.dim = dim
    }

    /** Only the page that is showing its picture can take it away, not one that is still fading out. */
    internal fun leave(by: Any) {
        if (owner !== by) return
        owner = null
        picture = null
        shade = PageShade
        dim = 0f
    }

    const val PageShade = 0.62f
    const val HomeShade = 0.12f
}

/** Puts [picture] behind the page for as long as it is shown. */
@Composable
fun PageBackdrop(picture: String?, shade: Float = Backdrop.HomeShade, dim: Float = 0f) {
    val me = remember { Any() }
    LaunchedEffect(picture, shade, dim) {
        // Someone running through a list sees the pictures of where they stop, not of everything on the way.
        if (Backdrop.picture != null && picture != null) delay(180)
        Backdrop.show(me, picture, shade, dim)
    }
    DisposableEffect(me) { onDispose { Backdrop.leave(me) } }
}

/** What is behind every page: the theme's moving waves, and the picture a page put in front of them. */
@Composable
fun AppBackdrop(modifier: Modifier = Modifier) {
    val shade by animateFloatAsState(Backdrop.shade, tween(500), label = "shade")
    val dim by animateFloatAsState(Backdrop.dim, tween(350), label = "dim")
    Box(modifier.fillMaxSize().background(Neon.Night)) {
        Waves(Modifier.fillMaxSize().drawWithContent { drawContent(); drawRect(Neon.Night.copy(alpha = shade)) })
        Crossfade(Backdrop.picture, animationSpec = tween(350), label = "backdrop") { url ->
            if (url != null) AsyncImage(
                url, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                    drawContent()
                    // Gone at the left, where the console's name is, and darker at the bottom, under the button hints.
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.12f to Color.Transparent, 0.62f to Color.Black), blendMode = BlendMode.DstIn)
                    drawRect(Brush.verticalGradient(0f to Neon.Night.copy(alpha = 0.35f), 0.2f to Color.Transparent, 0.72f to Color.Transparent, 1f to Neon.Night.copy(alpha = 0.8f)), blendMode = BlendMode.SrcAtop)
                },
            )
        }
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Neon.Night.copy(alpha = dim)) })
    }
}

/** The theme's colours drifting in soft waves. They stand still in battery saver and when animations are turned off. */
@Composable
private fun Waves(modifier: Modifier) {
    val palette = Neon.palette
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val painter = remember { WavePainter() }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(palette) {
        // The first picture is there at once, so the page never opens on plain black.
        if (frame == null) frame = painter.paint(palette, jump = true)
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val power = context.getSystemService(PowerManager::class.java)
            val still = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            while (true) {
                delay(FrameMs)
                if (still || power?.isPowerSaveMode == true) {
                    frame = withContext(Dispatchers.Default) { painter.paint(palette, jump = true) }
                    delay(StillMs)
                    continue
                }
                frame = withContext(Dispatchers.Default) { painter.step(FrameMs / 1000f); painter.paint(palette) }
            }
        }
    }
    Canvas(modifier) {
        val picture = frame ?: return@Canvas
        drawImage(
            picture, IntOffset.Zero, IntSize(picture.width, picture.height), IntOffset.Zero,
            IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.High,
        )
    }
}

private const val FrameMs = 42L
private const val StillMs = 5_000L

/**
 * Draws the waves small, and the screen stretches them: they are soft anyway, and this way a frame
 * takes a few milliseconds of one core on any device. Colours are mixed as light, not as numbers,
 * which keeps the places where they meet from turning grey.
 */
internal class WavePainter(private val width: Int = 160, private val height: Int = 90) {
    private class Layer(i: Int) {
        private val seed = i + 1
        private fun r(n: Int): Float { val x = sin(seed * 12.9898 + n * 78.233) * 43758.5453; return (x - kotlin.math.floor(x)).toFloat() }
        val y = -0.12f + i / 6f * 1.05f
        val a = 1.6f + 1.2f * r(1)
        val b = 3.4f + 1.6f * r(2)
        val p = 6.3f * r(3)
        val q = 6.3f * r(4)
        /** How soft its upper edge is, and how far its light reaches down. */
        val edge = 0.03f + 0.03f * r(5)
        val reach = 0.12f + 0.09f * r(6)
        val m = 1.1f + r(7)
        val n = 6.3f * r(8)
        val o = 1.5f + 1.5f * r(9)
        val u = 6.3f * r(10)
        val drift = (if (i % 2 == 1) 1 else -1) * (0.10f + 0.07f * r(11))
    }

    private val layers = List(7, ::Layer)
    private val pixels = IntArray(width * height)
    /** The ground and the four colours as they are now; they move to a new theme's bit by bit. */
    private val mix = FloatArray(15)
    private var time = 20f

    fun step(seconds: Float) { time += seconds * 2.2f }

    /** [jump] goes to the palette's colours at once. */
    fun paint(palette: Palette, jump: Boolean = false): ImageBitmap {
        val colors = listOf(palette.night to 1f) + palette.waves
        colors.forEachIndexed { i, (color, strength) ->
            listOf(color.red, color.green, color.blue).forEachIndexed { j, c ->
                val wanted = c * c * strength
                val at = i * 3 + j
                mix[at] = if (jump) wanted else mix[at] + (wanted - mix[at]) * 0.1f
            }
        }
        val slope = 0.16f * sin(time * 0.05f)
        val red = FloatArray(height); val green = FloatArray(height); val blue = FloatArray(height)
        for (x in 0 until width) {
            val at = x / width.toFloat() * 1.78f
            red.fill(mix[0] * Ground); green.fill(mix[1] * Ground); blue.fill(mix[2] * Ground)
            for (w in layers) {
                val center = w.y + slope * (at - 0.9f) + 0.13f * sin(at * w.a + w.p + time * w.drift) + 0.05f * sin(at * w.b + w.q - time * w.drift * 1.4f)
                val h = 0.5f + 0.5f * sin(at * w.m + w.n + time * w.drift * 0.8f)
                val g = (0.5f + 0.5f * sin(at * w.m * 0.7f + w.u - time * w.drift * 0.5f)) * 0.55f
                val e = max(0f, sin(at * w.o + w.p * 2 + time * w.drift * 0.9f) - 0.55f) * 0.8f
                val light = 0.55f + 0.45f * sin(at * w.o + w.u + time * w.drift)
                val r0 = color(0, h, g, e); val g0 = color(1, h, g, e); val b0 = color(2, h, g, e)
                for (y in 0 until height) {
                    val d = y / height.toFloat() - center
                    if (d < -5.5f * w.edge) continue
                    val cover = if (d > 5.5f * w.edge) 0.93f else 0.93f / (1f + exp(-d / w.edge))
                    val glow = 0.07f + if (d > 5.5f * w.reach) 0f else 0.6f * exp(-max(0f, d) / w.reach) * light
                    red[y] = red[y] * (1 - cover) + (r0 * glow + mix[0] * Ground) * cover
                    green[y] = green[y] * (1 - cover) + (g0 * glow + mix[1] * Ground) * cover
                    blue[y] = blue[y] * (1 - cover) + (b0 * glow + mix[2] * Ground) * cover
                }
            }
            for (y in 0 until height) pixels[y * width + x] = -0x1000000 or (byte(red[y]) shl 16) or (byte(green[y]) shl 8) or byte(blue[y])
        }
        // A new picture each time: the one before may still be on its way to the screen.
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    private fun color(j: Int, h: Float, g: Float, e: Float): Float {
        val base = mix[3 + j] * h + mix[6 + j] * (1 - h)
        val two = base * (1 - g) + mix[9 + j] * g
        return two * (1 - e) + mix[12 + j] * e
    }

    private fun byte(light: Float): Int = (sqrt(light.coerceIn(0f, 1f)) * 255f + 0.5f).toInt()

    private companion object { const val Ground = 0.7f }
}
