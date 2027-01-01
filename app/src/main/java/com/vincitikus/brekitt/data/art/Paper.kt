package com.vincitikus.brekitt.data.art

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * What lies around a scanned cartridge or disc. Scans come as pictures with four full corners, in which the table or
 * the white paper shows. Here they are cut to the shape of the thing itself.
 */
internal object Paper {
    /** What a picture is cut to. The [mark] goes at the end of a picture's address, for [ArtStore]. It is never sent. */
    enum class Shape(val mark: String, val aspect: Float = 0f, val slack: Float = 0f) {
        /** Nothing is known about the outline: what has a corner's color goes, as far as the thing's edge. */
        Any("#cut"),
        /** The game cards of the Switch and Switch 2. */
        Card("#cut-card", 0.6724f, 0.045f),
        Disc("#cut-disc", 1f, 0.045f),
        /** The PSP's discs, in their shell: round above, nearly square below. */
        Umd("#cut-umd", 0.986f, 0.07f);

        companion object {
            fun of(address: String): Shape? = address.substringAfterLast('#', "").let { end -> entries.firstOrNull { it.mark == "#$end" } }
        }
    }

    /** The part of the picture that is left. */
    data class Area(val left: Int, val top: Int, val width: Int, val height: Int)

    /** Makes everything around the thing in [pixels] see-through. Null, and nothing changed, when it is not clear where the thing ends. */
    fun clear(pixels: IntArray, width: Int, height: Int, shape: Shape): Area? {
        if (width < 16 || height < 16 || pixels.any { it ushr 24 != 0xff }) return null
        return (if (shape == Shape.Any) null else toShape(pixels, width, height, shape)) ?: if (shape == Shape.Umd) null else corners(pixels, width, height)
    }

    // The outline is known.

    private fun toShape(pixels: IntArray, width: Int, height: Int, shape: Shape): Area? {
        fun off(area: Area) = abs(area.width.toFloat() / area.height / shape.aspect - 1)
        val whole = Area(0, 0, width, height)
        val area = withoutMargin(pixels, width, height).let { if (off(it) < off(whole) - 0.005f) it else whole }
        if (off(area) > shape.slack) return null
        for (y in 0 until height) for (x in 0 until width) {
            val at = y * width + x
            val inX = x - area.left
            val inY = y - area.top
            val outside = if (inX < 0 || inY < 0 || inX >= area.width || inY >= area.height) 1f else outside(shape, inX + 0.5f, inY + 0.5f, area.width.toFloat(), area.height.toFloat())
            val seen = ((0.5f - outside).coerceIn(0f, 1f) * 255).toInt()
            pixels[at] = if (seen == 0) 0 else seen shl 24 or (pixels[at] and 0xffffff)
        }
        return area
    }

    /** How many pixels a point is outside of [shape]. Below 0 it is inside. */
    private fun outside(shape: Shape, x: Float, y: Float, width: Float, height: Float): Float {
        val side = min(x, width - x)
        return when (shape) {
            Shape.Any -> -1f
            Shape.Card -> round(side, min(y, height - y), width * 0.075f)
            Shape.Disc -> {
                val from = hypot(x / width * 2 - 1, y / height * 2 - 1)
                max(from - 0.985f, 0.118f - from) * min(width, height) / 2
            }
            Shape.Umd -> if (y < height / 2) (hypot(x / width * 2 - 1, y / height * 2 - 1) - 1) * min(width, height) / 2 else {
                val bottom = height * (1 - 0.13f * (x / width * 2 - 1).pow(2))
                max(y - bottom, round(side, bottom - y, width * 0.06f))
            }
        }
    }

    private fun round(side: Float, end: Float, radius: Float): Float =
        if (side < radius && end < radius) hypot(radius - side, radius - end) - radius else -1f

    /** Without the rows and columns at the edges that are all of the corners' color. */
    private fun withoutMargin(pixels: IntArray, width: Int, height: Int): Area {
        val at = corners(width, height)
        val paper = IntArray(3) { part -> at.map { pixels[it].part(part) }.sorted().let { (it[1] + it[2]) / 2 } }
        fun empty(count: Int, pixel: (Int) -> Int) = (0 until count).count { pixels[pixel(it)].farFrom(paper) <= Loose } > count * 0.96f
        var (top, bottom, left, right) = listOf(0, height, 0, width)
        while (bottom - top > height * 0.4f && empty(right - left) { top * width + left + it }) top++
        while (bottom - top > height * 0.4f && empty(right - left) { (bottom - 1) * width + left + it }) bottom--
        while (right - left > width * 0.4f && empty(bottom - top) { (top + it) * width + left }) left++
        while (right - left > width * 0.4f && empty(bottom - top) { (top + it) * width + right - 1 }) right--
        return Area(left, top, right - left, bottom - top)
    }

    // The outline is not known.

    private const val Tight = 22
    private const val Loose = 36
    /** So much of the picture at most is taken for one corner's background. */
    private const val MostPaper = 0.3f
    /** How different the thing must be from what is around it. A gray cartridge on a gray table stays as it is. */
    private const val Contrast = 55

    private fun corners(width: Int, height: Int) = listOf(width + 1, 2 * width - 2, (height - 2) * width + 1, (height - 1) * width - 2)

    /**
     * Goes from each corner over everything of its color. That is only believed when it ends at a clear edge: a little
     * more tolerance must not find much more, what comes next must look different, and it must stay near the edges.
     */
    private fun corners(pixels: IntArray, width: Int, height: Int): Area? {
        val step = (max(width, height) / 400f).toInt().coerceAtLeast(1)
        val deep = min(width, height) * 0.14f
        val gone = BooleanArray(pixels.size)
        for (start in corners(width, height)) {
            val around = listOf(-width - 1, -width, -width + 1, -1, 0, 1, width - 1, width, width + 1).map { pixels[start + it] }
            val color = IntArray(3) { part -> around.map { it.part(part) }.sorted()[4] }
            val tight = Region(pixels, width, color, Tight, start).count
            if (tight < 4) continue
            val region = Region(pixels, width, color, Loose, start)
            if (region.count > pixels.size * MostPaper || region.count > tight * 1.5f + pixels.size * 0.004f) continue
            val inside = (0 until region.count).count { val at = region.found[it]; minOf(at % width, width - 1 - at % width, minOf(at / width, height - 1 - at / width)) > deep }
            if (inside > region.count * 0.02f) continue
            // A scan is blurred at the edge, so the first pixels of the thing still have some of the color around it.
            repeat(step) { region.grow() }
            val end = region.count
            repeat(2 * step) { region.grow() }
            val next = (end until region.count).map { pixels[region.found[it]].farFrom(color) }.sorted()
            if (next.isEmpty() || next[next.size / 2] < Contrast) continue
            for (i in 0 until end) gone[region.found[i]] = true
        }
        if (gone.none { it }) return null
        for (at in pixels.indices) {
            if (gone[at]) { pixels[at] = 0; continue }
            // Softens the steps of the cut.
            var open = 0
            if (at % width > 0 && gone[at - 1]) open++
            if (at % width < width - 1 && gone[at + 1]) open++
            if (at >= width && gone[at - width]) open++
            if (at < pixels.size - width && gone[at + width]) open++
            if (open > 0) pixels[at] = (if (open == 1) 0xb0 else 0x70) shl 24 or (pixels[at] and 0xffffff)
        }
        return Area(0, 0, width, height)
    }

    /** All pixels of about one [color] that hang together with [start], in the first [count] places of [found]. */
    private class Region(pixels: IntArray, private val width: Int, color: IntArray, near: Int, start: Int) {
        val found = IntArray(pixels.size)
        var count = 0
            private set
        private val seen = BooleanArray(pixels.size)
        private var edge = 0

        init {
            add(start) { pixels[it].farFrom(color) <= near }
            var next = 0
            while (next < count) beside(found[next++]) { pixels[it].farFrom(color) <= near }
        }

        /** Adds the pixels around it, whatever their color. */
        fun grow() {
            val all = count
            for (i in edge until all) beside(found[i]) { true }
            edge = all
        }

        private inline fun beside(at: Int, wanted: (Int) -> Boolean) {
            val x = at % width
            if (x > 0) add(at - 1, wanted)
            if (x < width - 1) add(at + 1, wanted)
            if (at >= width) add(at - width, wanted)
            if (at < seen.size - width) add(at + width, wanted)
        }

        private inline fun add(at: Int, wanted: (Int) -> Boolean) {
            if (seen[at] || !wanted(at)) return
            seen[at] = true
            found[count++] = at
        }
    }

    private fun Int.part(index: Int) = this shr (16 - index * 8) and 0xff
    private fun Int.farFrom(color: IntArray) = maxOf(abs(part(0) - color[0]), abs(part(1) - color[1]), abs(part(2) - color[2]))
}
