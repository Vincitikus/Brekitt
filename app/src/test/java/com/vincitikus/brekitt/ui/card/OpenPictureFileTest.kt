package com.vincitikus.brekitt.ui.card

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class OpenPictureFileTest {
    /** The file browser, not the photo picker: it starts in the storage, then in the folder of the last picture. */
    @Test fun opensTheFileBrowser() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun start() = OpenPictureFile().createIntent(context, arrayOf("image/*"))
        fun place() = start().getParcelableExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri::class.java).toString()
        OpenPictureFile.last = null
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, start().action)
        assertEquals("content://com.android.externalstorage.documents/document/primary%3A", place())
        OpenPictureFile.last = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AArt%2Fcover.png")
        assertEquals(OpenPictureFile.last.toString(), place())
        OpenPictureFile.last = null
    }
}
