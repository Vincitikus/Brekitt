package com.vincitikus.brekitt.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import com.vincitikus.brekitt.ui.theme.Neon

/** A game: where it stands on its shelf, how big it is, its colour and how far it leans. */
private class ShelfGame(val x: Float, val width: Float, val height: Float, val color: Color, val lean: Float = 0f)

// The games look the same in every theme.
private val ShelfCyan = Color(0xFF22E5FF)
private val ShelfPink = Color(0xFFFF2BD6)
private val ShelfViolet = Color(0xFF8B5CF6)
private val ShelfGold = Color(0xFFFFC857)

private val TopShelf = listOf(
    ShelfGame(0.07f, 0.07f, 0.80f, ShelfCyan), ShelfGame(0.15f, 0.09f, 0.92f, ShelfPink), ShelfGame(0.25f, 0.06f, 0.72f, ShelfViolet),
    ShelfGame(0.32f, 0.08f, 0.86f, ShelfGold), ShelfGame(0.41f, 0.07f, 0.78f, ShelfCyan), ShelfGame(0.52f, 0.08f, 0.84f, ShelfPink, lean = 14f),
    ShelfGame(0.66f, 0.09f, 0.90f, ShelfViolet), ShelfGame(0.76f, 0.07f, 0.74f, ShelfCyan), ShelfGame(0.84f, 0.08f, 0.88f, ShelfPink),
)
private val BottomShelf = listOf(
    ShelfGame(0.07f, 0.09f, 0.88f, ShelfPink), ShelfGame(0.17f, 0.07f, 0.76f, ShelfCyan), ShelfGame(0.25f, 0.08f, 0.92f, ShelfViolet),
    ShelfGame(0.37f, 0.08f, 0.82f, ShelfCyan, lean = -12f), ShelfGame(0.49f, 0.07f, 0.74f, ShelfGold), ShelfGame(0.57f, 0.09f, 0.90f, ShelfPink),
    ShelfGame(0.67f, 0.06f, 0.70f, ShelfCyan), ShelfGame(0.74f, 0.08f, 0.86f, ShelfViolet), ShelfGame(0.83f, 0.09f, 0.80f, ShelfGold),
)

/** The picture on the All Games card: two shelves full of game cases. */
@Composable
internal fun GameShelf(modifier: Modifier) {
    Canvas(modifier) {
        val board = size.height * 0.045f
        val rowHeight = size.height / 2
        listOf(TopShelf, BottomShelf).forEachIndexed { row, games ->
            val floor = rowHeight * (row + 1) - board
            games.forEach { game ->
                val w = game.width * size.width
                val h = game.height * (rowHeight - board * 1.6f)
                val left = game.x * size.width
                rotate(game.lean, pivot = Offset(left + w / 2, floor)) {
                    drawRoundRect(game.color.copy(alpha = 0.9f), Offset(left, floor - h), Size(w, h), CornerRadius(w * 0.18f))
                    // The label band across each spine.
                    drawRoundRect(Color.White.copy(alpha = 0.55f), Offset(left + w * 0.22f, floor - h * 0.82f), Size(w * 0.56f, h * 0.2f), CornerRadius(w * 0.1f))
                }
            }
            drawRoundRect(Neon.Text.copy(alpha = 0.85f), Offset(0f, floor), Size(size.width, board), CornerRadius(board / 2))
        }
    }
}
