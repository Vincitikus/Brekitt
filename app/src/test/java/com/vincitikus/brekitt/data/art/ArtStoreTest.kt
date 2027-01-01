package com.vincitikus.brekitt.data.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SourceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import kotlin.math.hypot
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList

/** Pictures kept on the device, against a server that behaves like RomM's: files with an ETag, addresses with a scan date. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<RecordedRequest>()
    @Volatile private var picture = ByteArray(0)
    @Volatile private var tag = "\"one\""
    @Volatile private var status = 200
    private var now = 1_000_000_000_000L
    private val background = CoroutineScope(Dispatchers.Default + Job())

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request
                return when {
                    status != 200 -> MockResponse(code = status)
                    request.headers["If-None-Match"] == tag -> MockResponse(code = 304)
                    else -> MockResponse.Builder().code(200).setHeader("ETag", tag).setHeader("Content-Type", "image/png").body(Buffer().write(picture)).build()
                }
            }
        }
        server.start()
    }

    @After fun tearDown() = server.close()

    /** Noise over a gradient: heavy as a PNG, the way scanned box art is. */
    private fun art(width: Int, height: Int, clear: Boolean = false): ByteArray {
        val random = Random(7)
        val pixels = IntArray(width * height) { i ->
            val x = i % width; val y = i / width
            if (clear && x < width / 4) Color.TRANSPARENT
            else Color.rgb(x * 200 / width + random.nextInt(12), y * 200 / height + random.nextInt(12), 90 + random.nextInt(12))
        }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun store(vararg endpoints: String = arrayOf(base()), dir: File = folder.root.resolve("art"), maxBytes: Long = 50_000_000): ArtStore {
        val source = Source("home", "Home", SourceType.RomM, endpoints = endpoints.toList())
        // Pictures are drawn on the test's own thread, see ScreenshotTest.
        return ArtStore(OkHttpClient(), dir, { listOf(source) }, background, maxBytes, Dispatchers.Unconfined) { now }
    }

    private fun base(host: String = server.hostName) = "http://$host:${server.port}"
    private fun cover(base: String = base(), scanned: String = "2026-07-05 12:22:06") = "$base/assets/romm/resources/roms/1/2/cover/big.png?ts=$scanned"
    private fun settle() = runBlocking { background.coroutineContext.job.children.forEach { it.join() } }
    private fun size(bytes: ByteArray) = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }

    @Test fun heavyCoverIsKeptSmallAndSharpEnough() = runBlocking {
        picture = art(1500, 2000)
        val kept = store().load(cover())
        val bounds = size(kept)
        assertEquals("image/webp", bounds.outMimeType)
        assertEquals(1080, bounds.outHeight)
        assertEquals(810, bounds.outWidth)
        assertTrue("${kept.size} of ${picture.size}", kept.size < picture.size / 5)
    }

    @Test fun widePictureKeepsAFullScreensWidth() = runBlocking {
        picture = art(2560, 1440)
        assertEquals(1920, size(store().load(cover())).outWidth)
    }

    @Test fun seeThroughPartsStaySeeThrough() = runBlocking {
        val random = Random(2)
        val disc = Bitmap.createBitmap(500, 500, Bitmap.Config.ARGB_8888)
        // A disc: its corners and the hole in the middle are clear.
        for (x in 0 until 500) for (y in 0 until 500) if (Math.hypot(x - 250.0, y - 250.0) in 60.0..250.0) disc.setPixel(x, y, random.nextInt() or 0xFF000000.toInt())
        picture = ByteArrayOutputStream().also { disc.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val kept = store().load(cover())
        val bitmap = BitmapFactory.decodeByteArray(kept, 0, kept.size)
        assertEquals(0, Color.alpha(bitmap.getPixel(5, 5)))
        assertEquals(0, Color.alpha(bitmap.getPixel(250, 250)))
        assertEquals(255, Color.alpha(bitmap.getPixel(250, 100)))
    }

    /** Makers of cut-out pictures leave all kinds of room around them. */
    @Test fun anEmptyEdgeIsCutOff() {
        val noise = Random(1)
        val bitmap = Bitmap.createBitmap(600, 500, Bitmap.Config.ARGB_8888)
        for (x in 100 until 400) for (y in 50 until 250) bitmap.setPixel(x, y, noise.nextInt() or 0xFF000000.toInt())
        val raw = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val small = ArtShrinker.shrink(raw)!!
        val size = android.graphics.BitmapFactory.decodeByteArray(small, 0, small.size)
        assertEquals(300 to 200, size.width to size.height)
    }

    private fun scan(width: Int, height: Int, paint: (Int, Int) -> Int) = IntArray(width * height) { paint(it % width, it / width) or (0xff shl 24) }

    @Test fun discIsCutRoundWithItsHole() {
        val disc = scan(140, 100) { x, y -> if (hypot(x - 69.5, y - 49.5) < 50) 0x303080 else 0xfafafa }
        assertEquals(Paper.Area(20, 0, 100, 100), Paper.clear(disc, 140, 100, Paper.Shape.Disc))
        assertEquals(0, disc[20])
        assertEquals(0, disc[50 * 140 + 70])
        assertEquals(0xff303080.toInt(), disc[30 * 140 + 70])
    }

    /** As the scans of Switch games are: cut to the card, with gray paper left in the corners. */
    @Test fun gameCardLosesItsCorners() {
        val card = scan(134, 200) { _, _ -> 0x505050 }
        assertEquals(Paper.Area(0, 0, 134, 200), Paper.clear(card, 134, 200, Paper.Shape.Card))
        for (corner in listOf(0, 133, 199 * 134, 200 * 134 - 1)) assertEquals(0, card[corner])
        assertEquals(0xff505050.toInt(), card[100 * 134])
    }

    /** Small scans are blurred: the card's edge fades into the paper. Little Nightmares had a white rim from that. */
    @Test fun blurredGameCardHasNoLightRim() {
        val card = scan(253, 375) { x, y ->
            val inX = minOf(x, 252 - x) - 3f
            val inY = minOf(y, 374 - y) - 3f
            val out = if (inX < 40 && inY < 40) kotlin.math.hypot(40 - inX, 40 - inY) - 40 else -minOf(inX, inY)
            val gray = (0x30 + (out + 2).coerceIn(0f, 4f) / 4 * (0xe0 - 0x30)).toInt()
            gray * 0x10101
        }
        val area = Paper.clear(card, 253, 375, Paper.Shape.Card)!!
        assertEquals(247f / 369, area.width.toFloat() / area.height, 0.01f)
        val light = card.count { it ushr 24 > 200 && it and 0xff > 0x60 }
        assertTrue("$light light pixels are left", light < 10)
        assertEquals(0xff303030.toInt(), card[187 * 253 + 126])
    }

    @Test fun cartridgeIsCutWhereItsEdgeIsClear() {
        // A step at the lower left, as on a Famicom cartridge.
        val cartridge = scan(200, 120) { x, y -> if (x < 20 && y > 100) 0xf0f0f0 else 0xa02020 }
        assertEquals(Paper.Area(0, 0, 200, 120), Paper.clear(cartridge, 200, 120, Paper.Shape.Any))
        assertEquals(0, cartridge[110 * 200 + 5])
        assertEquals(0xffa02020.toInt(), cartridge[60 * 200 + 5])
        assertEquals(0xffa02020.toInt(), cartridge[0])
    }

    @Test fun pictureStaysWhenItsEdgeIsNotClear() {
        val gray = scan(200, 120) { x, y -> if (x < 20 && y > 100) 0xb0b0b0 else 0xa0a0a0 }
        val wide = scan(200, 120) { _, y -> if (y < 60) 0x101010 else 0x303080 }
        for (picture in listOf(gray, wide)) {
            val before = picture.copyOf()
            for (shape in Paper.Shape.entries) assertNull(Paper.clear(picture, 200, 120, shape))
            assertArrayEquals(before, picture)
        }
    }

    @Test fun addressSaysHowAPictureIsCut() {
        for (shape in Paper.Shape.entries) assertEquals(shape, Paper.Shape.of("https://host/a.jpg" + shape.mark))
        assertEquals(Paper.Shape.Card, Paper.Shape.of("https://host/a.jpg#cut-card"))
        assertNull(Paper.Shape.of("https://host/a.jpg"))
    }

    /** Only for looking at: cuts the pictures in the folder CUT_IN, named <shape>-<anything>.jpg, and puts them next to it. */
    @Test fun realScans() {
        val files = System.getenv("CUT_IN")?.let { java.io.File(it).listFiles() }.orEmpty().filter { it.extension == "jpg" }
        for (file in files) ArtShrinker.shrink(file.readBytes(), Paper.Shape.entries.first { it.name.lowercase() == file.name.substringBefore('-') })
            ?.let { java.io.File(file.path.removeSuffix("jpg") + "webp").writeBytes(it) }
    }

    @Test fun smallPictureIsKeptAsItCame() = runBlocking {
        picture = art(60, 60)
        assertArrayEquals(picture, store().load(cover()))
    }

    @Test fun reopenedAppShowsArtWithTheServerOff() = runBlocking {
        picture = art(900, 1200)
        val dir = folder.root.resolve("art")
        val first = store(dir = dir)
        val kept = first.load(cover())
        first.close()
        status = 500
        assertArrayEquals(kept, store(dir = dir).load(cover()))
        assertEquals(1, asked.size)
    }

    @Test fun otherAddressOfTheSameServerUsesTheSamePicture() = runBlocking {
        picture = art(900, 1200)
        val store = store(base("localhost"), base("127.0.0.1"))
        store.load(cover(base("localhost")))
        store.load(cover(base("127.0.0.1")))
        assertEquals(1, asked.size)
    }

    @Test fun rescanOfAnUnchangedPictureDownloadsNothing() = runBlocking {
        picture = art(900, 1200)
        val store = store()
        val kept = store.load(cover(scanned = "1"))
        assertArrayEquals(kept, store.load(cover(scanned = "2")))
        settle()
        assertEquals(2, asked.size)
        assertEquals("\"one\"", asked[1].headers["If-None-Match"])
        // The new date is noted, so it is not asked about again.
        store.load(cover(scanned = "2"))
        settle()
        assertEquals(2, asked.size)
    }

    @Test fun newPictureReplacesTheOldOne() = runBlocking {
        picture = art(900, 1200)
        val store = store()
        val changed = CopyOnWriteArrayList<String>()
        store.onChanged = { changed += it }
        val old = store.load(cover(scanned = "1"))
        picture = art(700, 700)
        tag = "\"two\""
        assertArrayEquals(old, store.load(cover(scanned = "2")))
        settle()
        assertEquals(700, size(store.load(cover(scanned = "2"))).outWidth)
        assertEquals(listOf(store.keyOf(cover())), changed.toList())
    }

    @Test fun missingPictureIsNotAskedForAgainThatWeek() = runBlocking {
        status = 404
        val store = store()
        assertNull(runCatching { store.load(cover()) }.getOrNull())
        assertNull(runCatching { store.load(cover()) }.getOrNull())
        assertEquals(1, asked.size)
        now += 8 * 24 * 3600_000L
        status = 200
        picture = art(60, 60)
        assertNotNull(store.load(cover()))
    }

    @Test fun signInPageIsNotKeptAsAPicture() = runBlocking {
        picture = "<html>Sign in</html>".toByteArray()
        val store = store()
        assertTrue(runCatching { store.load(cover()) }.isFailure)
        picture = art(60, 60)
        assertArrayEquals(picture, store.load(cover()))
    }

    @Test fun keepFetchesOnlyWhatIsNotThere() = runBlocking {
        picture = art(60, 60)
        val store = store()
        assertEquals(ArtStore.Kept.Saved, store.keep(cover()))
        assertEquals(ArtStore.Kept.Saved, store.keep(cover()))
        assertEquals(1, asked.size)
        status = 500
        assertEquals(ArtStore.Kept.Failed, store.keep(base() + "/other.png"))
    }

    @Test fun oldestPicturesGoWhenTheRoomIsUsedUp() = runBlocking {
        picture = art(60, 60)
        val store = store(maxBytes = picture.size * 5L)
        repeat(12) { store.load(base() + "/$it.png") }
        // The oldest go in the background.
        repeat(50) { if (store.sizeBytes > picture.size * 5L) Thread.sleep(20) }
        assertTrue(store.sizeBytes in 1..picture.size * 5L)
    }

    @Test fun clearGivesTheRoomBackAndKeepsWorking() = runBlocking {
        picture = art(900, 1200)
        val store = store()
        store.load(cover())
        assertTrue(store.sizeBytes > 0)
        store.clear()
        assertEquals(0, store.sizeBytes)
        store.load(cover())
        assertEquals(2, asked.size)
    }

    @Test fun limitIsFiveGigabytesAndLessOnASmallDevice() {
        val gb = 1024L * 1024 * 1024
        assertEquals(5 * gb, ArtStore.limitOf(1000 * gb))
        assertEquals(5 * gb, ArtStore.limitOf(100 * gb))
        assertEquals(2 * gb, ArtStore.limitOf(40 * gb))
        assertEquals(gb / 4, ArtStore.limitOf(0))
    }

    @Test fun picturesOfOtherSitesKeepTheirWholeAddress() {
        val store = store()
        assertEquals("https://x.example/a.png?ts=1", store.keyOf("https://x.example/a.png?ts=1"))
        assertEquals("home/assets/romm/resources/roms/1/2/cover/big.png", store.keyOf(cover()))
    }

    @Test fun keepBringsInANewPictureItself() = runBlocking {
        picture = art(60, 60)
        val store = store()
        store.keep(cover(scanned = "1"))
        picture = art(70, 70)
        tag = "\"two\""
        assertEquals(ArtStore.Kept.Saved, store.keep(cover(scanned = "2")))
        assertArrayEquals(picture, store.load(cover(scanned = "2")))
    }

    /** The way a screen asks for a picture: through the app's image loader. */
    @Test fun screensGetTheirPicturesFromHere() = runBlocking {
        picture = art(900, 1200)
        val store = store(base("localhost"), base("127.0.0.1"))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loader = ImageLoader.Builder(context).artFrom { store }.coroutineContext(Dispatchers.Unconfined).build()
        store.onChanged = loader::forgetArt
        suspend fun show(url: String) = loader.execute(ImageRequest.Builder(context).data(url).size(300, 400).build()) as SuccessResult

        val first = show(cover(base("localhost"), "1"))
        assertEquals(DataSource.DISK, first.dataSource)
        assertEquals(400, first.image.height)
        assertEquals(DataSource.MEMORY_CACHE, show(cover(base("127.0.0.1"), "1")).dataSource)
        assertEquals(1, asked.size)

        // Changed on the server, and found out: what is in memory must go as well.
        picture = art(700, 1400)
        tag = "\"two\""
        store.keep(cover(scanned = "2"))
        assertEquals(200, show(cover(base("localhost"), "2")).image.width)
    }
}
