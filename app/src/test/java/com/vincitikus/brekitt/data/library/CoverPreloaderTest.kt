package com.vincitikus.brekitt.data.library

import android.graphics.Bitmap
import androidx.work.NetworkType
import com.vincitikus.brekitt.data.art.ArtStore
import com.vincitikus.brekitt.data.download.ThermalGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList

/** Fetching the covers of a whole library ahead of time. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverPreloaderTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    @Volatile private var status = 200
    @Volatile private var onAsked: (String) -> Unit = {}
    private val scope = CoroutineScope(Dispatchers.Default + Job())
    private val picture by lazy {
        val bitmap = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Before fun setUp() {
        val body = picture
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.url.encodedPath
                onAsked(request.url.encodedPath)
                return if (status == 200) MockResponse.Builder().body(Buffer().write(body)).build() else MockResponse(code = status)
            }
        }
        server.start()
    }

    @After fun tearDown() = server.close()

    private fun url(name: Any) = server.url("/$name.png").toString()
    private fun store(maxBytes: Long = 10_000_000) = ArtStore(OkHttpClient(), folder.root.resolve("art"), { emptyList() }, scope, maxBytes, Dispatchers.Unconfined)

    @Test fun fetchesEveryCoverOnce() = runBlocking {
        val art = store()
        val covers = CoverPreloader({ (1..20).map(::url).map(::Wanted) }, { art }, scope)
        covers.fill()
        assertEquals(CoverProgress(running = false, done = 20, total = 20), covers.progress.value)
        covers.fill()
        assertEquals(20, asked.size)
    }

    /** Android would stop it, and let it wait for long. */
    @Test fun aWarmDeviceIsLeftToCool() = runBlocking {
        val art = store()
        var status = ThermalGuard.Moderate
        val heat = ThermalGuard({ status }) { false }
        val covers = CoverPreloader({ (1..5).map(::url).map(::Wanted) }, { art }, scope, heat::restForArt)
        val filling = launch(Dispatchers.Default) { covers.fill() }
        delay(300)
        assertEquals(0, asked.size)
        status = 0
        withTimeout(20_000) { filling.join() }
        assertEquals(5, asked.size)
    }

    @Test fun gamesThatArriveMeanwhileAreFetchedToo() = runBlocking {
        val art = store()
        val library = CopyOnWriteArrayList(listOf(url(1), url(2)))
        onAsked = { if (it == "/2.png") library.addIfAbsent(url(3)) }
        CoverPreloader({ library.map(::Wanted) }, { art }, scope).fill()
        assertEquals(setOf("/1.png", "/2.png", "/3.png"), asked.toSet())
    }

    @Test fun givesUpSoonWhenTheServerIsNotThere() = runBlocking {
        status = 503
        val art = store()
        val covers = CoverPreloader({ (1..500).map(::url).map(::Wanted) }, { art }, scope)
        covers.fill()
        assertTrue("asked ${asked.size} times", asked.size < 40)
        assertFalse(covers.progress.value.running)
    }

    @Test fun coversTheServerDoesNotHaveDoNotStopTheRest() = runBlocking {
        status = 404
        val art = store()
        onAsked = { if (it == "/60.png") status = 200 }
        CoverPreloader({ (1..80).map(::url).map(::Wanted) }, { art }, scope).fill()
        assertEquals(80, asked.size)
    }

    /** Going on would throw out the first ones for the last, and fetch them all again next time. */
    @Test fun stopsWhenTheRoomIsUsedUp() = runBlocking {
        val art = store(maxBytes = picture.size * 20L)
        CoverPreloader({ (1..200).map(::url).map(::Wanted) }, { art }, scope).fill()
        assertTrue("asked ${asked.size} times", asked.size in 5..30)
    }

    @Test fun automaticFetchingWaitsForWifi() {
        val constraints = CoverWorker.request().workSpec.constraints
        assertEquals(NetworkType.UNMETERED, constraints.requiredNetworkType)
        assertTrue(constraints.requiresStorageNotLow())
    }
}
