package com.vincitikus.brekitt.data.art

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.brekitt.AppContainer
import com.vincitikus.brekitt.data.db.GameDetail
import com.vincitikus.brekitt.data.db.GameEntity
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.LibraryRepository
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SourceType
import com.vincitikus.brekitt.data.settings.SecretCodec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList

/** Which place a game's art comes from, with a stand-in for the user's server and for ScreenScraper. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtSitesTest {
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<HttpUrl>()
    @Volatile private var closed = false
    private lateinit var container: AppContainer

    private object Reversed : SecretCodec {
        override fun encrypt(plain: String) = plain.reversed()
        override fun decrypt(encoded: String): String? = encoded.reversed()
    }

    private val picture by lazy {
        ByteArrayOutputStream().also { Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Before fun setUp() = runBlocking {
        val body = picture
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.url
                asked += url
                fun media(type: String, region: String) =
                    """{"type":"$type","parent":"jeu","region":"$region","url":"${server.url("/api2/mediaJeu.php")}?devid=dev&devpassword=devpass&softname=Brekitt&ssid=vera&sspassword=secret&media=$type($region)"}"""
                val account = url.queryParameter("devid") == "dev" && url.queryParameter("devpassword") == "devpass" && url.queryParameter("ssid") == "vera" && url.queryParameter("sspassword") == "secret"
                return when {
                    !url.encodedPath.startsWith("/api2/") -> if ("missing" in url.encodedPath) MockResponse(code = 404) else MockResponse.Builder().body(Buffer().write(body)).build()
                    !account -> MockResponse(code = 403)
                    closed -> MockResponse(code = 430)
                    url.encodedPath.endsWith("ssuserInfos.php") -> MockResponse.Builder().body("""{"response":{"ssuser":{"id":"vera","maxthreads":"1"}}}""").build()
                    url.encodedPath.endsWith("mediaJeu.php") -> MockResponse.Builder().body(Buffer().write(body)).build()
                    url.queryParameter("romnom")!!.startsWith("Homebrew") && url.queryParameter("systemeid") == "4" -> MockResponse.Builder().body(
                        """{"response":{"jeu":{"id":"1","medias":[${media("wheel", "eu")},${media("wheel-hd", "jp")},${media("wheel", "us")},${media("support-2D", "us")},${media("box-2D", "us")},
                            {"type":"fanart","parent":"company","url":"http://x/"}]}}}""",
                    ).build()
                    else -> MockResponse(code = 404)
                }
            }
        }
        server.start()
        container = AppContainer(
            ApplicationProvider.getApplicationContext(), Reversed,
            screenScraperSite = server.url("/").toString(), screenScraperKey = ScreenScraper.Developer("dev", "devpass"),
        )
        container.artPicks.clear(); container.foundArt.clear(); container.art.clear()
        container.settings.updateSources { listOf(Source("romm", "Server", SourceType.RomM, endpoints = listOf(server.url("/").toString()))) }
        container.settings.setScreenScraper("", "")
        container.settings.updatePrefs { it.copy(launchBox = true, sgdbKeySealed = "") }
        fun game(file: String, cover: String?, art: Map<ArtKind, List<String>> = emptyMap()) = GameEntity(
            sourceId = "romm", remoteKey = file, system = "snes", systemName = "Super Nintendo", fileName = file, title = file.substringBefore(" ("), gameKey = GameEntity.keyOf("snes", file),
            sizeBytes = 10, isFolder = false, cover = cover, regions = "USA", languages = "", releaseDate = null, detailJson = LibraryRepository.encodeDetail(GameDetail(art = art)),
        )
        container.database.games().replaceSystem(
            "romm", "snes", listOf(
                game("Super Metroid (USA).sfc", server.url("/cover.png").toString(), mapOf(ArtKind.Cartridge to listOf(server.url("/cartridge.png").toString()))),
                game("Homebrew (USA).sfc", LibraryRepository.Stopgap + server.url("/shot.png")),
            ),
        )
        withTimeout(10_000) { container.library.library.first { it?.games?.size == 2 && it.games.all { game -> game.coverUrl != null } } }
        Unit
    }

    @After fun tearDown() = server.close()

    private val metroid get() = game("Super Metroid (USA).sfc")
    private val homebrew get() = game("Homebrew (USA).sfc")
    private fun game(file: String): LibraryGame = container.library.library.value!!.byKey.getValue(GameEntity.keyOf("snes", file))
    private suspend fun signIn() { container.screenScraper.signIn("vera", "secret"); withTimeout(10_000) { container.settings.settings.first { it.prefs.ssUser == "vera" } } }

    @Test fun theUsersOwnServerComesFirst() = runBlocking {
        val art = container.gameArt.candidates(metroid)
        assertEquals(server.url("/cartridge.png").toString(), art[ArtKind.Cartridge]!!.first())
        assertEquals(server.url("/cover.png").toString(), art[ArtKind.Cover]!!.first())
        assertTrue("LaunchBox has what the server lacks", "launchbox" in art[ArtKind.Logo]!!.first())
        val site = "https://site.example/a.png"
        container.foundArt.put(metroid.key, mapOf(ArtKind.Logo to site, ArtKind.Cartridge to site))
        container.gameArt.again()
        val more = container.gameArt.candidates(metroid)
        assertTrue("the other sites come after LaunchBox", "launchbox" in more[ArtKind.Logo]!!.first() && site in more[ArtKind.Logo]!!)
        assertEquals(server.url("/cartridge.png").toString(), more[ArtKind.Cartridge]!!.first())
        container.settings.updatePrefs { it.copy(launchBox = false) }
        withTimeout(10_000) { container.settings.settings.first { !it.prefs.launchBox } }
        container.gameArt.again()
        assertFalse("switched off", container.gameArt.candidates(metroid).values.flatten().any { "launchbox" in it })
    }

    @Test fun aWrongAccountIsRefusedAndNothingIsSaved() = runBlocking {
        assertThrows(ScreenScraperLoginException::class.java) { runBlocking { container.screenScraper.signIn("vera", "wrong") } }
        assertFalse(container.screenScraper.signedIn)
        signIn()
        assertTrue(container.screenScraper.signedIn)
        assertFalse("the password is sealed", "secret" == container.settings.current.prefs.ssPasswordSealed)
    }

    /** What is kept is the address without the account; loading it adds the account again. */
    @Test fun screenScraperPictures() = runBlocking {
        signIn()
        val art = container.screenScraper.find("snes", "Homebrew (USA).sfc", 10, emptyList())
        assertEquals(setOf(ArtKind.Logo, ArtKind.Cartridge, ArtKind.Cover), art.keys)
        val logo = art[ArtKind.Logo]!!.first()
        assertTrue(logo, "wheel(us)" in logo || "wheel%28us%29" in logo)
        assertFalse(art.values.flatten().any { url -> listOf("vera", "secret", "dev").any { it in url } })
        assertEquals(ArtStore.Kept.Saved, container.art.keep(logo))
        assertEquals(emptyMap<ArtKind, List<String>>(), container.screenScraper.find("snes", "Other.sfc", 10, emptyList()))
    }

    /** The job in the background: a site is only asked about what nobody else has, and once. */
    @Test fun gapsAreFilledOnce() = runBlocking {
        signIn()
        asked.clear()
        val finder = ArtFinder(container.gameArt, container.artPicks, container.foundArt, container.screenScraper, container.steamGridDb)
        val wanted = finder.wanted(listOf(homebrew), setOf(homebrew.key)).associateBy { it.id.substringAfterLast('/') }
        assertEquals("no case for a cartridge", setOf("Cover", "Logo", "Background", "Cartridge"), wanted.keys)
        assertEquals(ArtStore.Kept.Saved, wanted.getValue("Cartridge").fetch(container.art))
        assertEquals(ArtStore.Kept.Missing, wanted.getValue("Background").fetch(container.art))
        assertEquals(1, asked.count { it.encodedPath.endsWith("jeuInfos.php") })
        assertTrue("support" in container.gameArt.candidates(homebrew)[ArtKind.Cartridge]!!.first())
        // The library shows the cover that was found, in place of the screenshot.
        val cover = withTimeout(10_000) { container.library.library.first { "box-2D" in it!!.byKey.getValue(homebrew.key).coverUrl!! } }
        assertFalse(cover!!.byKey.getValue(homebrew.key).coverKnown)
        finder.save()
        assertEquals(container.foundArt.notes.value, FoundArt(java.io.File(container.context.filesDir, "found-art.json")).notes.value)
    }

    @Test fun aSiteThatIsBusyIsLeftAlone() = runBlocking {
        signIn()
        closed = true
        asked.clear()
        val finder = ArtFinder(container.gameArt, container.artPicks, container.foundArt, container.screenScraper, container.steamGridDb)
        finder.wanted(listOf(homebrew), setOf(homebrew.key)).filter { "Cover" !in it.id }.forEach { it.fetch(container.art) }
        assertEquals(1, asked.count { it.encodedPath.startsWith("/api2/") })
        assertFalse("asked again next time", container.foundArt.wasAsked(homebrew.key))
    }

    /** From the Select menu: only the gaps, or everything when asked to. */
    @Test fun artOnRequest() = runBlocking {
        signIn()
        val folder = java.io.File(container.context.cacheDir, "pictures").apply { deleteRecursively(); mkdirs() }
        java.io.File(folder, "Super Metroid.png").writeBytes(picture)
        java.io.File(folder, "Super Metroid-logo.png").writeBytes(picture)
        suspend fun run(site: ArtSite, replace: Boolean, folder: java.io.File? = null): MissingArt.Progress {
            container.missingArt.start(listOf(metroid, homebrew), site, replace, folder)
            return withTimeout(20_000) { container.missingArt.progress.first { it?.running == false } }!!
        }
        run(ArtSite.ScreenScraper, replace = false)
        withTimeout(5_000) { container.artPicks.choices.first { it.map.isNotEmpty() } }
        assertTrue("support" in container.artPicks.choices.value.game(homebrew.key, ArtKind.Cartridge)!!)
        run(ArtSite.Folder, replace = true, folder = folder)
        val choices = withTimeout(5_000) { container.artPicks.choices.first { it.game(metroid.key, ArtKind.Logo) != null } }
        assertTrue(java.io.File(choices.game(metroid.key, ArtKind.Cover)!!).exists())
        assertNull(choices.game(metroid.key, ArtKind.Background))
    }

    @Test fun withoutTheAppsKeyTheSiteIsNotThere() {
        assertFalse(ScreenScraper({ container.httpClient }, container.settings, ScreenScraper.Developer("", "")).available)
    }
}
