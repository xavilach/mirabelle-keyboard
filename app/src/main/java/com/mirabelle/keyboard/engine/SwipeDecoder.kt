package com.mirabelle.keyboard.engine

import kotlin.math.hypot

/**
 * Deterministic swipe (gesture) decoding: candidates are words whose first and last letters are on
 * keys near where the finger started and ended. Each candidate's ideal path (key centre to key
 * centre, doubled letters collapsed) is resampled like the gesture and compared point by point.
 * Cost = mean distance in key widths + start/end key distance − a small frequency bonus.
 */
internal object SwipeDecoder {

    /** A word and its cost for the path (lower is better). */
    data class Match(val word: String, val cost: Double)

    /** Words kept per swipe. */
    const val LIMIT = 5

    private const val SAMPLES = 32

    /** Cost taken off per Zipf unit of a word's frequency. */
    const val FREQ_WEIGHT = 0.15
    private const val END_WEIGHT = 0.5
    private const val END_RADIUS_KEYS = 1.3f

    fun key(first: Char, last: Char): Int = (first - 'a') * 32 + (last - 'a')

    fun decode(
        points: List<Pair<Float, Float>>,
        keyCenters: KeyCenters,
        keyWidth: Float,
        limit: Int,
        buckets: (Int) -> Sequence<Pair<WordEntry, String>>
    ): List<Match> {
        if (points.size < 2 || keyCenters.isEmpty() || keyWidth <= 0f) return emptyList()
        val radius = keyWidth * END_RADIUS_KEYS
        val startKeys = keysNear(points.first(), keyCenters, radius)
        val endKeys = keysNear(points.last(), keyCenters, radius)
        val gesture = resample(points, SAMPLES)
        val gestureLength = pathLength(points)
        val best = HashMap<String, Double>()
        for (a in startKeys) {
            for (b in endKeys) {
                for ((entry, letters) in buckets(key(a, b))) {
                    val ideal = ArrayList<Pair<Float, Float>>(letters.length)
                    var prev = ' '
                    var ok = true
                    for (c in letters) {
                        if (c == prev) continue
                        val centre = keyCenters[c]
                        if (centre == null) {
                            ok = false
                            break
                        }
                        ideal.add(centre)
                        prev = c
                    }
                    if (!ok || ideal.size < 2) continue
                    val idealLength = pathLength(ideal)
                    if (idealLength > gestureLength * 2.5f + keyWidth || idealLength * 2.5f + keyWidth < gestureLength) continue
                    val path = resample(ideal, SAMPLES)
                    var d = 0.0
                    for (i in 0 until SAMPLES) {
                        d += hypot(gesture[i].first - path[i].first, gesture[i].second - path[i].second)
                    }
                    val ends = hypot(points.first().first - ideal.first().first, points.first().second - ideal.first().second) +
                        hypot(points.last().first - ideal.last().first, points.last().second - ideal.last().second)
                    val cost = d / SAMPLES / keyWidth + END_WEIGHT * ends / keyWidth - FREQ_WEIGHT * entry.frequency / 1000.0
                    val prevCost = best[entry.word]
                    if (prevCost == null || cost < prevCost) best[entry.word] = cost
                }
            }
        }
        return best.map { Match(it.key, it.value) }.sortedWith(compareBy<Match> { it.cost }.thenBy { it.word }).take(limit)
    }

    private fun keysNear(p: Pair<Float, Float>, centers: KeyCenters, radius: Float): List<Char> {
        val letters = centers.entries.filter { it.key in 'a'..'z' }
        val near = letters
            .map { it.key to hypot(p.first - it.value.first, p.second - it.value.second) }
            .filter { it.second <= radius }
            .sortedBy { it.second }
            .take(3)
            .map { it.first }
        return near.ifEmpty { listOfNotNull(letters.minByOrNull { hypot(p.first - it.value.first, p.second - it.value.second) }?.key) }
    }

    private fun pathLength(p: List<Pair<Float, Float>>): Float {
        var l = 0f
        for (i in 1 until p.size) l += hypot(p[i].first - p[i - 1].first, p[i].second - p[i - 1].second)
        return l
    }

    private fun resample(p: List<Pair<Float, Float>>, n: Int): List<Pair<Float, Float>> {
        val total = pathLength(p)
        if (total == 0f) return List(n) { p.first() }
        val step = total / (n - 1)
        val out = ArrayList<Pair<Float, Float>>(n)
        out.add(p.first())
        var carried = 0f
        var i = 1
        var prev = p.first()
        while (i < p.size && out.size < n) {
            val cur = p[i]
            val seg = hypot(cur.first - prev.first, cur.second - prev.second)
            if (carried + seg >= step && seg > 0f) {
                val t = (step - carried) / seg
                val q = (prev.first + t * (cur.first - prev.first)) to (prev.second + t * (cur.second - prev.second))
                out.add(q)
                prev = q
                carried = 0f
            } else {
                carried += seg
                prev = cur
                i++
            }
        }
        while (out.size < n) out.add(p.last())
        return out
    }
}
