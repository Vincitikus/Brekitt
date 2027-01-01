package com.vincitikus.brekitt.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.vincitikus.brekitt.R
import com.vincitikus.brekitt.ui.str
import com.vincitikus.brekitt.ui.theme.Neon
import kotlinx.coroutines.delay

// The bag is part of the logo, so it looks the same in every theme.
private val BagYellow = Color(0xFFFFC933)
private val BagRim = Color(0xFFE3A90E)
private val BagInk = Color(0xFF1B1F3B)
private val BagLight = Color(0xFFF7F4E9)

private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

private val Handle = path("M106,124 V98 a44,44 0 0 1 88,0 V124")
private val Bag = path("M62,116 H238 L252,302 a16,16 0 0 1 -16,18 H64 a16,16 0 0 1 -16,-18Z")
private val Rim = path("M62,116 H238 L240,138 H60Z")
private val LeftBracket = path("M312,277H177V747H312")
private val RightBracket = path("M712,277H847V747H712")

/** The first card among a console's games: it opens the shop with everything the user's sources have for that console. */
@Composable
fun ShopCard(onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, onFocused: () -> Unit = {}) {
    var focused by remember { mutableStateOf(false) }
    ShopPicture(
        focused,
        modifier.aspectRatio(0.72f).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .neonClickable(RoundedCornerShape(14.dpValue), onLongClick = onLongClick, onClick = onClick),
    )
}

private val Int.dpValue get() = Dp(toFloat())

/** A shopping bag with the app's face, which winks once each time the card gets [selected]. */
@Composable
fun ShopPicture(selected: Boolean, modifier: Modifier = Modifier) {
    val wink = rememberWink(selected)
    BoxWithConstraints(modifier.background(Neon.PanelHigh.copy(alpha = 0.85f), RoundedCornerShape(14.dpValue))) {
        val unit = minOf(maxWidth / 300f, maxHeight / 432f)
        val density = LocalDensity.current
        Canvas(Modifier.fillMaxSize()) {
            val scale = unit.toPx()
            withTransform({
                translate((size.width - 300 * scale) / 2, (size.height - 432 * scale) / 2 - 30 * scale)
                scale(scale, scale, Offset.Zero)
            }) { bag(wink()) }
        }
        Column(Modifier.fillMaxWidth().align(Alignment.Center).offset(y = unit * 134), horizontalAlignment = Alignment.CenterHorizontally) {
            // Sized with the card, not with the text size setting: they are part of the picture.
            Text(str(R.string.shop), color = Neon.Text, fontSize = with(density) { (unit * 46).toSp() }, lineHeight = with(density) { (unit * 50).toSp() }, fontWeight = FontWeight.Black, maxLines = 1)
            Text(
                str(R.string.shop_detail), color = Neon.Text, fontSize = with(density) { (unit * 26).toSp() }, lineHeight = with(density) { (unit * 32).toSp() },
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            )
        }
    }
}

/** 0 with both eyes open, 1 with one closed: once each time something gets [selected]. */
@Composable
private fun rememberWink(selected: Boolean): () -> Float {
    val wink = remember { Animatable(0f) }
    LaunchedEffect(selected) {
        wink.snapTo(0f)
        if (!selected) return@LaunchedEffect
        delay(200)
        wink.animateTo(1f, tween(180))
        delay(570)
        wink.animateTo(0f, tween(200))
    }
    return { wink.value }
}

/** Only the bag, as large as it fits. It winks as [ShopPicture] does. */
@Composable
fun ShopBag(selected: Boolean, modifier: Modifier = Modifier) {
    val wink = rememberWink(selected)
    Canvas(modifier) {
        val scale = minOf(size.height / 280f, size.width / 214f)
        withTransform({
            translate(size.width / 2 - 150 * scale, size.height / 2 - 186 * scale)
            scale(scale, scale, Offset.Zero)
        }) { bag(wink()) }
    }
}

/** Only the bag, for the top of the shop. */
@Composable
fun ShopIcon(modifier: Modifier = Modifier) = Canvas(modifier) {
    val scale = size.height / 280f
    withTransform({
        translate(size.width / 2 - 150 * scale, -46 * scale)
        scale(scale, scale, Offset.Zero)
    }) { bag(0f) }
}

/** Drawn on a 300 by 432 sheet. */
private fun DrawScope.bag(wink: Float) {
    drawPath(Handle, BagLight, style = Stroke(13f, cap = StrokeCap.Round))
    drawPath(Bag, BagYellow)
    drawPath(Rim, BagRim)
    drawCircle(BagInk, 6f, Offset(106f, 127f))
    drawCircle(BagInk, 6f, Offset(194f, 127f))
    val s = 140f / 762f
    withTransform({
        translate(150 - 512 * s, 228 - 512 * s)
        scale(s, s, Offset.Zero)
        rotate(4 * wink, Offset(512f, 512f))
    }) { face(wink) }
}

/** The face from the logo: brackets, a D-pad and a button for eyes. [wink] 1 has the button closed. */
private fun DrawScope.face(wink: Float) {
    val thick = Stroke(92f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val line = Stroke(40f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(LeftBracket, BagInk, style = thick)
    drawPath(RightBracket, BagInk, style = thick)
    drawRoundRect(BagInk, Offset(375f, 387f), Size(50f, 136f), CornerRadius(8f))
    drawRoundRect(BagInk, Offset(332f, 430f), Size(136f, 50f), CornerRadius(8f))
    if (wink < 0.5f) {
        val shut = wink / 0.5f
        withTransform({ scale(1 + 0.12f * shut, 1 - 0.8f * shut, Offset(624f, 455f)) }) {
            drawCircle(BagInk, 60f, Offset(624f, 455f))
            drawCircle(Color.White.copy(alpha = 1 - shut), 17f, Offset(645f, 434f))
        }
    } else {
        val arc = (wink - 0.5f) / 0.5f
        drawPath(Path().apply { moveTo(564f, 455 + 20 * arc); quadraticTo(624f, 455 - 58 * arc, 684f, 455 + 20 * arc) }, BagInk, style = line)
    }
    val half = 82 + 8 * wink
    val y = 610 - 4 * wink
    drawPath(Path().apply { moveTo(512 - half, y); quadraticTo(512f, 690 + 26 * wink, 512 + half, y) }, BagInk, style = line)
}
