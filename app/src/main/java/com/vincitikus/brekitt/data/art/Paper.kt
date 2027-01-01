package com.vincitikus.brekitt.data.art

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * What lies around a scanned cartridge or disc. Scans come as pictures with four full corners, in which the table or
 * the white paper shows. Here they are cut to the shape of the thing itself.
 */
internal object Paper {
    /** What a picture is cut to. The [mark] goes at the end of a picture's address, for [ArtStore]. It is never sent.
     * The number in it goes up when pictures have to be cut anew. Those the user picked earlier still have the mark without one. */
    enum class Shape(val mark: String, val aspect: Float = 0f, val slack: Float = 0f) {
        /** Nothing is known about the outline: what has a corner's color goes, as far as the thing's edge. */
        Any("#cut2"),
        /** The game cards of the Switch and Switch 2. */
        Card("#cut2-card", 0.6724f, 0.045f),
        Disc("#cut2-disc", 1f, 0.045f),
        /** The PSP's discs, in their shell: round above, nearly square below. */
        Umd("#cut2-umd", 0.986f, 0.07f);

        companion object {
            fun of(address: String): Shape? = address.substringAfterLast('#', "").let { end -> entries.firstOrNull { it.mark == "#$end" || it.mark.replace("2", "") == "#$end" } }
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
        val edge = edgeIn(pixels, width, area, shape)
        val corner = if (shape == Shape.Card) cornerOf(pixels, width, edge) else 0f
        if (shape == Shape.Card) clearCorners(pixels, width, edge)
        for (y in 0 until height) for (x in 0 until width) {
            val at = y * width + x
            val inX = x - edge.left
            val inY = y - edge.top
            val outside = if (inX < 0 || inY < 0 || inX >= edge.width || inY >= edge.height) 1f else outside(shape, inX + 0.5f, inY + 0.5f, edge.width.toFloat(), edge.height.toFloat(), corner)
            val seen = ((0.5f - outside).coerceIn(0f, 1f) * 255).toInt()
            pixels[at] = if (seen == 0 || pixels[at] == 0) 0 else seen shl 24 or (pixels[at] and 0xffffff)
        }
        return edge
    }

    /**
     * The thing without the light rim around it. A scan is blurred, and often cut a little wide, so its outer pixels are
     * part paper. From the middle of each side this goes inwards until nothing of the paper's color is left.
     */
    private fun edgeIn(pixels: IntArray, width: Int, area: Area, shape: Shape): Area {
        // Round things touch the side of the picture only in its middle.
        val span = if (shape == Shape.Card) 0.3f else 0.05f
        val deep = (min(area.width, area.height) * Rim).toInt().coerceAtLeast(3)
        val right = area.left + area.width - 1
        val bottom = area.top + area.height - 1
        val paper = paperIn(pixels, width, area)
        fun rim(length: Int, pixel: (along: Int, into: Int) -> Int): Int {
            val from = (length * (0.5f - span)).toInt()
            val depths = (from..length - 1 - from).mapNotNull { along -> rim(pixels, paper, deep) { pixel(along, it) } }.sorted()
            // Where the thing is as light as the paper nothing is known. A few stray lines decide nothing either.
            return if (depths.size < (length - 2 * from) * 0.4f) 0 else depths[(depths.size * 0.8f).toInt().coerceAtMost(depths.size - 1)]
        }
        val inLeft = rim(area.height) { along, into -> (area.top + along) * width + area.left + into }
        val inRight = rim(area.height) { along, into -> (area.top + along) * width + right - into }
        val inTop = rim(area.width) { along, into -> (area.top + into) * width + area.left + along }
        val inBottom = rim(area.width) { along, into -> (bottom - into) * width + area.left + along }
        return Area(area.left + inLeft, area.top + inTop, area.width - inLeft - inRight, area.height - inTop - inBottom)
    }

    /** How round a card's corners are, in parts of its width: the paper in them shows that. */
    private fun cornerOf(pixels: IntArray, width: Int, area: Area): Float {
        val paper = paperIn(pixels, width, area)
        val deep = (area.width * Roundest * InCorner).toInt().coerceAtLeast(3)
        val right = area.left + area.width - 1
        val bottom = area.top + area.height - 1
        val rims = listOfNotNull(
            rim(pixels, paper, deep) { (area.top + it) * width + area.left + it }, rim(pixels, paper, deep) { (area.top + it) * width + right - it },
            rim(pixels, paper, deep) { (bottom - it) * width + area.left + it }, rim(pixels, paper, deep) { (bottom - it) * width + right - it },
        )
        return (rims.maxOrNull() ?: 0).let { it / InCorner / area.width }.coerceIn(Corner, Roundest)
    }

    /** Not every card is as round as the others, and some lie askew. Takes what paper is left in the corners, from the very corner on. */
    private fun clearCorners(pixels: IntArray, width: Int, area: Area) {
        val paper = paperIn(pixels, width, area)
        val size = (area.width * Roundest).toInt()
        val right = area.left + area.width - 1
        val bottom = area.top + area.height - 1
        for ((startX, stepX) in listOf(area.left to 1, right to -1)) for ((startY, stepY) in listOf(area.top to 1, bottom to -1)) {
            fun at(x: Int, y: Int) = (startY + y * stepY) * width + startX + x * stepX
            val side = (area.height * 0.3f).toInt()
            val own = IntArray(3) { part -> (side until 2 * side).map { pixels[at((area.width * Rim).toInt(), it)].part(part) }.sorted()[side / 2] }
            val apart = IntArray(3) { paper[it] - own[it] }
            if (apart.maxOf(::abs) < Contrast) continue
            val length = apart.sumOf { it * it }
            // Each row from the corner's side on, no deeper than the roundest corner goes.
            for (y in 0 until size) {
                val inwards = (size - y).toFloat()
                val most = (size - sqrt(size * size - inwards * inwards)).toInt() + 2
                var x = 0
                while (x < most && (0..2).sumOf { (pixels[at(x, y)].part(it) - own[it]) * apart[it] } > length * 0.15f) x++
                if (x == 0) break
                for (n in 0..x) pixels[at(n, y)] = 0
            }
        }
    }

    /** The color in the corners of [area], which none of the known shapes fill. */
    private fun paperIn(pixels: IntArray, width: Int, area: Area): IntArray {
        val right = area.left + area.width - 1
        val bottom = area.top + area.height - 1
        val at = listOf(area.top * width + area.left, area.top * width + right, bottom * width + area.left, bottom * width + right)
        return IntArray(3) { part -> at.map { pixels[it].part(part) }.sorted().let { (it[1] + it[2]) / 2 } }
    }

    /** How many pixels from the edge still have something of the [paper] in them. Null when the thing itself is about as light. */
    private inline fun rim(pixels: IntArray, paper: IntArray, deep: Int, pixel: (Int) -> Int): Int? {
        val own = IntArray(3) { part -> (deep..deep + 2).map { pixels[pixel(it)].part(part) }.sorted()[1] }
        val apart = IntArray(3) { paper[it] - own[it] }
        val length = apart.sumOf { it * it }
        if (apart.maxOf(::abs) < Contrast) return null
        for (into in 0 until deep) {
            val color = pixels[pixel(into)]
            val share = (0..2).sumOf { (color.part(it) - own[it]) * apart[it] }.toFloat() / length
            if (share < 0.15f) return into
        }
        return null
    }

    /** No rim is wider than this part of the picture. */
    private const val Rim = 0.045f
    /** The corner of a game card, in parts of its width, and the roundest that a worn or badly scanned one gets. */
    private const val Corner = 0.075f
    private const val Roundest = 0.18f
    /** How far the corner of a square is from a circle in it, along each side, in parts of its radius. */
    private const val InCorner = 0.293f

    /** How many pixels a point is outside of [shape]. Below 0 it is inside. */
    private fun outside(shape: Shape, x: Float, y: Float, width: Float, height: Float, corner: Float): Float {
        val side = min(x, width - x)
        return when (shape) {
            Shape.Any -> -1f
            Shape.Card -> round(side, min(y, height - y), width * corner)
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
