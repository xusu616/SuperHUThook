package dev.xvsu.hutwatch

/** Positions are fractions of the space left after placing the card in the visible window. */
internal data class BalanceCardLayout(
    val x: Float = .5f,
    val y: Float = .9f,
    val widthDp: Float = 340f,
    val heightDp: Float = 180f,
    val collapsed: Boolean = false
) {
    fun isValid(): Boolean = x.isFinite() && x in 0f..1f && y.isFinite() && y in 0f..1f &&
        widthDp.isFinite() && widthDp in 200f..1200f &&
        heightDp.isFinite() && heightDp in 120f..1200f

    fun place(availableWidth: Int, availableHeight: Int, density: Float, bubbleWidth: Int, bubbleHeight: Int): CardBounds {
        val width = if (collapsed) minOf(bubbleWidth, availableWidth) else minOf((widthDp * density).toInt(), availableWidth)
        val height = if (collapsed) minOf(bubbleHeight, availableHeight) else minOf((heightDp * density).toInt(), availableHeight)
        return CardBounds(((availableWidth - width) * x).toInt(), ((availableHeight - height) * y).toInt(),
            width, height)
    }
}

internal data class CardBounds(val x: Int, val y: Int, val width: Int, val height: Int)
