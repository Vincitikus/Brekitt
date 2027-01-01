package com.vincitikus.brekitt.ui.console

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.vincitikus.brekitt.ui.components.roomForGlow
import com.vincitikus.brekitt.ui.components.systemBarHeight
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val Turn = 2 * PI.toFloat()

/**
 * A card without a card: only the [picture], which floats over its shadow. When it is selected it jumps up, swings
 * around ([round] ones, discs, spin instead), light runs over it once, and a line of light follows its own outline.
 * The system's switch for animations stops all of it. [aspect] is
 * the width to height of the room for the picture. [key] keeps neighbors from moving in step.
 * Without a [title] the picture says what it is itself.
 */
@Composable
internal fun FloatingCard(
    key: String,
    title: String?,
    aspect: Float,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    round: Boolean = false,
    picture: @Composable (selected: Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val selected by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val lift by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 260f), label = "lift")
    val push by animateFloatAsState(if (pressed) 1f else 0f, label = "push")
    val time by rememberInfiniteTransition(label = "float").animateFloat(0f, Turn, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "time")
    val phase = remember(key) { (key.hashCode() and 0xFF) / 255f * Turn }
    val swing = remember { Animatable(0f) }
    val shine = remember { Animatable(0f) }
    LaunchedEffect(selected) {
        shine.snapTo(0f)
        if (!selected) {
            swing.animateTo(0f, tween(180))
            return@LaunchedEffect
        }
        launch {
            swing.snapTo(if (round) -230f else -48f)
            swing.animateTo(0f, if (round) spring(dampingRatio = 0.8f, stiffness = 55f) else spring(dampingRatio = 0.32f, stiffness = 110f))
        }
        delay(160)
        shine.animateTo(1f, tween(750))
    }

    Column(
        modifier.zIndex(if (selected) 1f else 0f).roomForGlow(below = systemBarHeight() + HintRoom).onFocusChanged { if (it.isFocused) onFocused() }
            .combinedClickable(interactionSource = interaction, indication = null, onLongClick = onMenu, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(aspect).drawBehind {
                // The higher it floats, the wider and fainter its shadow.
                val high = lift + 0.15f * sin(time + phase)
                val width = size.width * (0.34f + 0.05f * high)
                scale(1f, 0.13f, Offset(size.width / 2, size.height)) {
                    drawCircle(
                        Brush.radialGradient(listOf(Color.Black.copy(alpha = (0.55f - 0.2f * high).coerceIn(0f, 1f)), Color.Transparent), Offset(size.width / 2, size.height), width),
                        width, Offset(size.width / 2, size.height),
                    )
                }
            }.padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 10.dp).graphicsLayer {
                val wave = sin(time + phase)
                val grow = 1f + 0.12f * lift - 0.05f * push
                scaleX = grow
                scaleY = grow
                translationY = (wave * 2.5f - 7f * lift).dp.toPx()
                cameraDistance = 9f
                if (round) rotationZ = swing.value else rotationY = swing.value
                rotationY += 9f * lift * sin(time * 2 + phase)
                rotationX = 4f * lift * cos(time + phase)
                if (!round) rotationZ = 0.9f * sin(time + phase + 1f) * (1f - lift)
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fillMaxSize().outline({ lift }, selected).light({ shine.value }, selected), contentAlignment = Alignment.Center) { picture(selected) }
        }
        if (title != null) Text(
            title, color = Neon.Text.copy(alpha = if (selected) 1f else 0.78f), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, fontWeight = if (selected) FontWeight.Bold else null,
            style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** A line of light and a soft glow around whatever shape the content has: copies of it in the theme's colors, moved a little to every side. */
@Composable
private fun Modifier.outline(strength: () -> Float, on: Boolean): Modifier {
    if (!on) return this
    val content = rememberGraphicsLayer()
    // A layer has one color and one strength, so there are two for each ring: its left half and its right half.
    val rings = Rings.map { (distance, alpha) -> Triple(distance, alpha, rememberGraphicsLayer() to rememberGraphicsLayer()) }
    val from = Neon.Accent
    val to = Neon.Highlight
    return drawWithContent {
        content.record { this@drawWithContent.drawContent() }
        val lit = strength().coerceIn(0f, 1f)
        rings.forEach { (far, alpha, halves) ->
            listOf(halves.first to from, halves.second to to).forEach { (layer, color) ->
                layer.colorFilter = ColorFilter.tint(color)
                layer.alpha = alpha * lit
                layer.record { drawLayer(content) }
            }
            val distance = far.dp.toPx() * lit
            repeat(16) { step ->
                val angle = Turn * (step + 0.5f) / 16
                translate(cos(angle) * distance, sin(angle) * distance) { drawLayer(if (cos(angle) < 0) halves.first else halves.second) }
            }
        }
        drawLayer(content)
    }
}

/** How far out each copy lies, in dp, and how strong it is: the glow, then the line. */
private val Rings = listOf(10f to 0.035f, 6f to 0.06f, 2f to 1f)

/** A band of light that runs over the content once as [progress] goes to 1, and only over the content. */
private fun Modifier.light(progress: () -> Float, on: Boolean): Modifier = if (!on) this else
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val at = progress()
        if (at <= 0f || at >= 1f) return@drawWithContent
        val band = size.width * 0.3f
        val x = -band * 2 + (size.width + size.height * 0.4f + band * 3) * at
        drawRect(
            Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent), Offset(x - band, 0f), Offset(x + band * 0.6f, band * 0.7f)),
            blendMode = BlendMode.SrcAtop,
        )
    }
