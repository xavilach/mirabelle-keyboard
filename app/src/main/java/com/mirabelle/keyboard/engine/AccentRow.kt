package com.mirabelle.keyboard.engine

/**
 * A row of keys over the keyboard, opened by holding a key, in cells [cell] wide and [height]
 * tall, one key-height above the key whose top is [keyTop] (or as high as fits), kept inside
 * the [width] x … keyboard.
 *
 * A held letter's accent row (K-6): [items] are the letter, then its accents; the letter's cell
 * sits under the finger at [cx] and the accents follow to the right, or to the left when there
 * is no room on the right. With [anchor] (Enter's language row, K-1) the [items] keep their
 * order on screen and the cell at [anchor], the one in use, is highlighted, under the finger
 * when the row fits there; the highlight follows the finger once it leaves the cell it started in.
 */
class AccentRow(
    private val items: List<String>,
    cx: Float,
    keyTop: Float,
    private val cell: Float,
    val height: Float,
    width: Float,
    anchor: Int? = null
) {
    /** The item that lifting on keeps as it is: the letter, or the one in use. */
    private val kept = items[anchor ?: 0]

    /** Accents to the left of the letter (the letter is then the last cell). */
    private val leftward = anchor == null && cx + cell * (items.size - 0.5f) > width

    val left: Float = when {
        anchor != null -> cx - cell / 2 - cell * anchor
        leftward -> cx + cell / 2 - cell * items.size
        else -> cx - cell / 2
    }.coerceIn(0f, maxOf(0f, width - cell * items.size))
    val right: Float = left + cell * items.size
    val top: Float = maxOf(0f, keyTop - height)

    /** Labels in screen order, left to right. */
    val labels: List<String> = if (leftward) items.reversed() else items

    /** Index in [labels] of the highlighted cell, or null. */
    var highlighted: Int? = labels.indexOf(kept)
        private set

    /** With an [anchor]: the cell the finger started in, until it leaves it. */
    private var startCell: Int? = anchor?.let { cellAt(cx) }

    private fun cellAt(x: Float): Int = ((x - left) / cell).toInt().coerceIn(0, labels.size - 1)

    /** Follows the finger: the cell under it, sideways only; nothing a key-height above or below the row. */
    fun move(x: Float, y: Float) {
        val inRow = y >= top - height && y <= top + 2 * height
        val c = cellAt(x)
        if (startCell != null) {
            if (inRow && c == startCell) return
            startCell = null
        }
        highlighted = if (inRow) c else null
    }

    /** The item picked, or null for the kept one (the letter, or the one in use) or nothing. */
    fun release(): String? {
        val label = labels.getOrNull(highlighted ?: return null) ?: return null
        return label.takeIf { it != kept }
    }
}
