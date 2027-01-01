package com.vincitikus.brekitt.data.art

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Makes a picture as small as it can be without looking worse on a handheld's screen. Servers
 * hand out box art as large PNG files; as WebP, which every supported Android version reads and
 * writes, it takes about a tenth of the room.
 */
internal object ArtShrinker {
    /** Below this a picture is kept as it came. Small ones are often pixel art, which would blur. */
    private const val LightBytes = 48 * 1024
    private const val LongSide = 1080
    /** Wide pictures can fill the whole screen. */
    private const val WideLongSide = 1920
    private const val Quality = 80

    /** Null when [bytes] are not a picture. With [cutOut] everything around a scanned cartridge or disc is taken away. */
    fun shrink(bytes: ByteArray, cutOut: Paper.Shape? = null): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null
        if (cutOut != null) runCatching { cutOut(bytes, width, height, cutOut) }.getOrNull()?.let { return it }
        if (bytes.size <= LightBytes) return bytes
        val limit = if (width >= height * 1.5) WideLongSide else LongSide
        val shrink = max(width, height).toDouble() / limit
        val smaller = try {
            encode(bytes, width, height, shrink)
        } catch (_: OutOfMemoryError) {
            null
        }
        return smaller?.takeIf { it.size < bytes.size } ?: bytes
    }

    /** Cuts off an empty edge, so that a logo or a cartridge is as large as the others whatever its maker left around it. */
    private fun withoutMargin(picture: Bitmap): Bitmap {
        if (!picture.hasAlpha()) return picture
        val width = picture.width
        val height = picture.height
        val row = IntArray(width)
        var left = width
        var right = -1
        var top = height
        var bottom = -1
        for (y in 0 until height) {
            picture.getPixels(row, 0, width, 0, y, width, 1)
            val first = row.indexOfFirst(::shows)
            if (first < 0) continue
            left = minOf(left, first)
            right = maxOf(right, row.indexOfLast(::shows))
            top = minOf(top, y)
            bottom = y
        }
        if (right < left || (right - left + 1 == width && bottom - top + 1 == height)) return picture
        return Bitmap.createBitmap(picture, left, top, right - left + 1, bottom - top + 1)
    }

    private fun shows(color: Int) = color ushr 24 > 12

    /** Null when it is not clear where the thing ends: then the picture stays as it came. */
    private fun cutOut(bytes: ByteArray, width: Int, height: Int, shape: Paper.Shape): ByteArray? {
        val shrink = (max(width, height).toDouble() / LongSide).coerceAtLeast(1.0)
        val read = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit(shrink.toInt()) }) ?: return null
        val wide = (width / shrink).roundToInt().coerceAtLeast(1)
        val high = (height / shrink).roundToInt().coerceAtLeast(1)
        val sized = if (read.width == wide && read.height == high) read else read.scale(wide, high).also { read.recycle() }
        val pixels = IntArray(wide * high)
        sized.getPixels(pixels, 0, wide, 0, 0, wide, high)
        sized.recycle()
        val area = Paper.clear(pixels, wide, high, shape) ?: return null
        val picture = Bitmap.createBitmap(pixels, area.top * wide + area.left, wide, area.width, area.height, Bitmap.Config.ARGB_8888)
        val trimmed = withoutMargin(picture)
        return webp(trimmed).also { if (trimmed !== picture) picture.recycle(); trimmed.recycle() }
    }

    private fun encode(bytes: ByteArray, width: Int, height: Int, shrink: Double): ByteArray? {
        // Reading in at half or a quarter of the size saves memory; it never goes below the wanted size.
        val sample = Integer.highestOneBit(shrink.toInt().coerceAtLeast(1))
        val whole = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val read = withoutMargin(whole)
        if (read !== whole) whole.recycle()
        val sized = if (shrink <= 1) read else read.scale((width / shrink).roundToInt().coerceAtLeast(1), (height / shrink).roundToInt().coerceAtLeast(1))
        val done = webp(sized)
        if (sized !== read) read.recycle()
        sized.recycle()
        return done
    }

    private fun webp(picture: Bitmap): ByteArray? {
        val out = ByteArrayOutputStream()
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        return if (picture.compress(format, Quality, out)) out.toByteArray() else null
    }
}
