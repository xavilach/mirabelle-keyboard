package com.mirabelle.keyboard.engine

/**
 * A held letter's accent row (K-6): [items] (the letter first, then its accents) in cells
 * [cell] wide and [height] tall, one key-height above the key whose top is [keyTop] (or as
 * high as fits). The letter's cell sits under the finger at [cx]; the accents follow to the
 * right, or to the left when the [width] x … keyboard has no room on the right.
 */
class AccentRow(
    private val items: List<String>,
    cx: Float,
    keyTop: Float,
    private val cell: Float,
    val height: Float,
    width: Float
) {
    /** Accents to the left of the letter (the letter is then the last cell). */
    private val leftward = cx + cell * (items.size - 0.5f) > width

    val left: Float = (if (leftward) cx + cell / 2 - cell * items.size else cx - cell / 2)
        .coerceIn(0f, maxOf(0f, width - cell * items.size))
    val right: Float = left + cell * items.size
    val top: Float = maxOf(0f, keyTop - height)

    /** Labels in screen order, left to right. */
    val labels: List<String> = if (leftward) items.reversed() else items

    /** Index in [labels] of the highlighted cell, or null. */
    var highlighted: Int? = labels.indexOf(items.first())
        private set

    /** Follows the finger: the cell under it, sideways only; nothing a key-height above or below the row. */
    fun move(x: Float, y: Float) {
        highlighted = if (y < top - height || y > top + 2 * height) {
            null
        } else {
            ((x - left) / cell).toInt().coerceIn(0, labels.size - 1)
        }
    }

    /** The accent to type, or null for the letter itself or nothing. */
    fun release(): String? {
        val label = labels.getOrNull(highlighted ?: return null) ?: return null
        return label.takeIf { it != items.first() }
    }
}
