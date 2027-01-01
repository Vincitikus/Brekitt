package com.vincitikus.brekitt.data.art

import kotlin.math.abs

/** The white paper around a scanned cartridge or disc. */
internal object Paper {
    private const val White = 225
    private const val Near = 24
    /** What lies outside a disc is about a fifth of its picture. When much more looks like paper, it is the thing itself that is white. */
    private const val MostPaper = 0.4

    /** Makes the paper in [pixels] see-through, from the edges up to the thing. False, and nothing changed, when not all four corners are white. */
    fun clear(pixels: IntArray, width: Int, height: Int): Boolean {
        if (width < 16 || height < 16) return false
        val corners = listOf(2 to 2, width - 3 to 2, 2 to height - 3, width - 3 to height - 3).map { (x, y) -> pixels[y * width + x] }
        val paper = IntArray(3) { part -> corners.map { it.part(part) }.sorted().let { (it[1] + it[2]) / 2 } }
        if (paper.any { it < White } || corners.any { !it.isNear(paper) }) return false
        val found = BooleanArray(pixels.size)
        val waiting = IntArray(pixels.size)
        var count = 0
        fun look(at: Int) {
            if (found[at] || !pixels[at].isNear(paper)) return
            found[at] = true
            waiting[count++] = at
        }
        for (x in 0 until width) { look(x); look((height - 1) * width + x) }
        for (y in 0 until height) { look(y * width); look(y * width + width - 1) }
        var next = 0
        while (next < count) {
            val at = waiting[next++]
            val x = at % width
            if (x > 0) look(at - 1)
            if (x < width - 1) look(at + 1)
            if (at >= width) look(at - width)
            if (at < pixels.size - width) look(at + width)
        }
        if (count > pixels.size * MostPaper) return false
        for (i in 0 until count) pixels[waiting[i]] = 0
        return true
    }

    private fun Int.part(index: Int) = this shr (16 - index * 8) and 0xff
    private fun Int.isNear(paper: IntArray) = ushr(24) == 0xff && (0..2).all { abs(part(it) - paper[it]) <= Near }
}
