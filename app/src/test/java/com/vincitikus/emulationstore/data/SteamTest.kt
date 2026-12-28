package com.vincitikus.emulationstore.data

import androidx.test.core.app.ApplicationProvider
import com.vincitikus.emulationstore.AppContainer
import com.vincitikus.emulationstore.data.ra.RetroAccountException
import com.vincitikus.emulationstore.data.settings.SecretCodec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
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
import com.vincitikus.emulationstore.data.steam.Steam
import com.vincitikus.emulationstore.data.steam.SteamAccountException

/** Steam, played by a local server that answers in the shapes Steam's web API documents. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SteamTest {
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    private lateinit var container: AppContainer

    private object Reversed : SecretCodec {
        override fun encrypt(plain: String) = plain.reversed()
        override fun decrypt(encoded: String): String? = encoded.reversed()
    }

    private val owned = """{"response":{"game_count":3,"games":[
        {"appid":620,"name":"Portal 2","playtime_forever":754,"rtime_last_played":1798000000,"img_icon_url":"x"},
        {"appid":400,"name":"Portal","playtime_forever":0},
        {"appid":999,"playtime_forever":5}]}}"""

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.url
                asked += url.encodedPath + "?" + url.query
                if (request.headers["Authorization"] != null) return MockResponse.Builder().code(500).build()
                if (url.queryParameter("key") != "key123") return MockResponse.Builder().code(403).body("<html>Forbidden</html>").build()
                return when (url.encodedPath) {
                    "/ISteamUser/ResolveVanityURL/v1/" ->
                        if (url.queryParameter("vanityurl") == "player") MockResponse.Builder().body("""{"response":{"steamid":"76561190000000001","success":1}}""").build()
                        else MockResponse.Builder().body("""{"response":{"success":42,"message":"No match"}}""").build()
                    "/IPlayerService/GetOwnedGames/v1/" ->
                        if (url.queryParameter("steamid") == "76561190000000001") MockResponse.Builder().body(owned).build()
                        else MockResponse.Builder().body("""{"response":{}}""").build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        container = AppContainer(ApplicationProvider.getApplicationContext(), Reversed, steamSite = server.url("/").toString())
    }

    @After fun tearDown() {
        server.close()
    }

    @Test fun theAccountsGamesBecomeAConsoleInTheLibrary() = runBlocking {
        container.steam.signIn("https://steamcommunity.com/id/player/", "key123")
        // What was saved reaches the settings a moment later.
        withTimeout(10_000) { container.settings.settings.first { it.prefs.steamId == "76561190000000001" } }
        // The key is kept sealed, never as typed.
        assertEquals("321yek", container.settings.current.prefs.steamKeySealed)
        assertEquals(listOf("Portal", "Portal 2"), container.steam.games.value.map { it.name })
        assertEquals(754, container.steam.games.value.last().minutes)
        assertTrue(asked.any { it.startsWith("/IPlayerService/GetOwnedGames/v1/") && "include_appinfo=1" in it })

        val library = withTimeout(10_000) { container.library.library.first { it?.games?.any { game -> game.system == Steam.System } == true }!! }
        val portal = library.byKey.getValue("steam/620")
        assertEquals("Portal 2", portal.title)
        assertFalse(portal.downloadable)
        assertEquals("Steam", library.systems.single { it.slug == Steam.System }.name)
        assertEquals(2, library.systems.single { it.slug == Steam.System }.count)

        container.steam.signOut()
        withTimeout(10_000) { container.settings.settings.first { it.prefs.steamKeySealed.isEmpty() } }
        assertTrue(container.steam.games.value.isEmpty())
        assertEquals("", container.settings.current.prefs.steamKeySealed)
    }

    @Test fun aWrongKeyOrAnUnknownNameIsRefusedAndNothingIsSaved() = runBlocking {
        assertTrue(runCatching { container.steam.signIn("76561190000000001", "wrong") }.exceptionOrNull() is SteamAccountException)
        assertTrue(runCatching { container.steam.signIn("nobody", "key123") }.exceptionOrNull() is SteamAccountException)
        assertEquals("", container.settings.current.prefs.steamId)
        assertTrue(container.steam.games.value.isEmpty())
    }

    @Test fun aGameIsHandedToGameNativeByItsSteamId() {
        val context: android.content.Context = ApplicationProvider.getApplicationContext()
        assertEquals(620, Steam.appId("steam/620"))
        assertEquals(null, Steam.appId("snes/game.sfc"))
        // Without an app that runs Steam games nothing starts and no sitting is noted.
        assertFalse(Steam.start(context, container.playTimes, "steam/620"))
        assertTrue(container.playTimes.played.value.isEmpty())

        org.robolectric.Shadows.shadowOf(context.packageManager).installPackage(android.content.pm.PackageInfo().apply { packageName = "app.gamenative" })
        assertTrue(Steam.start(context, container.playTimes, "steam/620"))
        val sent = org.robolectric.Shadows.shadowOf(context as android.app.Application).nextStartedActivity
        assertEquals("app.gamenative.LAUNCH_GAME", sent.action)
        assertEquals("app.gamenative", sent.`package`)
        assertEquals(620, sent.getIntExtra("app_id", -1))
        assertEquals("STEAM", sent.getStringExtra("game_source"))
    }
}
