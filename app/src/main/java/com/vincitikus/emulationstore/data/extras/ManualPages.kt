package com.vincitikus.emulationstore.data.extras

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import java.io.IOException

/** The pages of a game's manual. All of it may be called from any thread, and takes a moment. */
interface ManualPages : Closeable {
    val count: Int

    /** How wide [page] is for its height. */
    fun shape(page: Int): Float

    fun draw(page: Int, width: Int, height: Int): Bitmap
}

/** Reads the PDF [file] with what Android brings along for it, which works on one page at a time. */
class PdfManual(file: File) : ManualPages {
    private val renderer = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).let { input ->
        try {
            PdfRenderer(input)
        } catch (e: Exception) {
            input.close()
            // Android answers a locked PDF with a SecurityException.
            throw IOException("${file.name} is not a PDF that can be shown", e)
        }
    }
    private var closed = false

    override val count = renderer.pageCount

    @Synchronized
    override fun shape(page: Int): Float = open(page).use { it.width.toFloat() / it.height.coerceAtLeast(1) }

    @Synchronized
    override fun draw(page: Int, width: Int, height: Int): Bitmap = open(page).use { sheet ->
        val picture = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        picture.eraseColor(Color.WHITE)
        sheet.render(picture, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        picture
    }

    private fun open(page: Int): PdfRenderer.Page {
        if (closed) throw IOException("The manual is closed")
        return renderer.openPage(page)
    }

    @Synchronized
    override fun close() {
        if (!closed) renderer.close()
        closed = true
    }
}
