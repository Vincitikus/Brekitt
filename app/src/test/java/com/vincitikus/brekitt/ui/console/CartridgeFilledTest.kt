package com.vincitikus.brekitt.ui.console

import android.graphics.Bitmap
import android.graphics.Color
import coil3.asImage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures in graphics memory, as they are on a device, can't be made here: those need a look on a device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class CartridgeFilledTest {
    private val half = Bitmap.createBitmap(200, 240, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until 120) for (x in 0 until 200) setPixel(x, y, Color.RED)
    }

    @Test fun seeThroughPartsAreNotCounted() = assertEquals(0.5f, half.asImage().filled(), 0.03f)

    @Test fun pictureWithoutSeeThroughPartsIsFull() =
        assertEquals(1f, Bitmap.createBitmap(200, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.asImage().filled(), 0f)
}
