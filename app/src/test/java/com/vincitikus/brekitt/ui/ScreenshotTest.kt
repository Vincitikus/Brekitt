package com.vincitikus.brekitt.ui

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.brekitt.AppContainer
import com.vincitikus.brekitt.data.db.DownloadEntity
import com.vincitikus.brekitt.data.db.DownloadStatus
import com.vincitikus.brekitt.data.db.GameDetail
import com.vincitikus.brekitt.data.db.GameEntity
import com.vincitikus.brekitt.data.db.ShelfRule
import com.vincitikus.brekitt.data.library.LibraryRepository
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SourceAuth
import com.vincitikus.brekitt.data.model.SourceType
import com.vincitikus.brekitt.data.settings.ControllerStyle
import com.vincitikus.brekitt.data.settings.HomeLayout
import com.vincitikus.brekitt.data.settings.SecretCodec
import com.vincitikus.brekitt.data.systems.FileNameTags
import com.vincitikus.brekitt.data.systems.SystemCatalog
import com.vincitikus.brekitt.ui.console.real
import com.vincitikus.brekitt.ui.components.LocalControllerConnected
import com.vincitikus.brekitt.ui.components.LocalControllerStyle
import com.vincitikus.brekitt.ui.detail.GameDetailScreen
import com.vincitikus.brekitt.ui.downloads.DownloadsScreen
import com.vincitikus.brekitt.ui.home.HomeScreen
import com.vincitikus.brekitt.ui.home.continueGames
import com.vincitikus.brekitt.ui.home.nextGames
import com.vincitikus.brekitt.ui.library.LibraryScreen
import com.vincitikus.brekitt.ui.onboarding.OnboardingScreen
import com.vincitikus.brekitt.ui.onboarding.RetroSetupScreen
import com.vincitikus.brekitt.ui.search.SearchScreen
import com.vincitikus.brekitt.ui.settings.ConsolesScreen
import com.vincitikus.brekitt.ui.settings.SettingsScreen
import com.vincitikus.brekitt.ui.shelves.ShelfEditScreen
import com.vincitikus.brekitt.ui.sources.SourceEditScreen
import com.vincitikus.brekitt.ui.sources.SourcesScreen
import com.vincitikus.brekitt.ui.theme.BrekittTheme
import com.vincitikus.brekitt.data.art.ArtKind
import com.vincitikus.brekitt.data.settings.GameView
import com.vincitikus.brekitt.ui.theme.Neon
import com.vincitikus.brekitt.ui.theme.palette
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders every screen with a sample library, so layout problems show up without a device.
 * Set SCREENSHOT_DIR to keep the pictures.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w832dp-h420dp-xhdpi", application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var container: AppContainer
    private val marioKey = GameEntity.keyOf("snes", "Super Mario World (USA).sfc")

    private val retroSite = mockwebserver3.MockWebServer()

    @org.junit.After fun stopRetroSite() = retroSite.close()

    /** A stand-in badge picture: a coloured tile with a lighter middle, grey while locked. */
    private fun badge(number: Int, locked: Boolean): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val hue = number * 47f % 360f
        val outer = if (locked) 0xFF3A3A44.toInt() else android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.75f, 0.85f))
        val inner = if (locked) 0xFF5A5A66.toInt() else android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.35f, 1f))
        for (x in 0 until 64) for (y in 0 until 64) bitmap.setPixel(x, y, if (x in 18..45 && y in 18..45) inner else outer)
        return java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private object PlainText : SecretCodec {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String): String? = encoded
    }

    /** LaunchBox's pictures by their file's name. The others can't be had: no test may depend on a server. TEMPLATES is a folder of real ones to look at. */
    private val launchBoxPictures = HashMap<String, File>()

    private suspend fun ofLaunchBox(chain: coil3.intercept.Interceptor.Chain): coil3.request.ImageResult {
        val url = (chain.request.data as? String)?.takeIf { "images.launchbox-app.com/" in it } ?: return chain.proceed()
        val name = url.substringAfterLast('/')
        val file = launchBoxPictures[name] ?: System.getenv("TEMPLATES")?.let { File(it, name) }?.takeIf { it.exists() }
            ?: return coil3.request.ErrorResult(null, chain.request, java.io.IOException("No server in tests"))
        return chain.withRequest(chain.request.newBuilder().data(file).build()).proceed()
    }

    @Before fun seed() = runBlocking {
        // The default size is a 1920x1080 handheld at 369 dpi without its system bars. SCREEN renders another one, like "w890dp-h376dp".
        System.getenv("SCREEN")?.let { org.robolectric.RuntimeEnvironment.setQualifiers("+$it") }
        // Pictures are decoded on the test's own thread: Robolectric's drawing code aborts the
        // process when a background thread decodes one.
        coil3.SingletonImageLoader.setUnsafe(
            coil3.ImageLoader.Builder(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>())
                .decoderCoroutineContext(kotlinx.coroutines.Dispatchers.Main.immediate)
                .components { add(coil3.intercept.Interceptor { chain -> ofLaunchBox(chain) }) }
                .build(),
        )
        // Drawn here and not on the server's thread: the first drawing call has to come from the test's own thread.
        val badges = (1..14).flatMap { n -> listOf(false, true).map { locked -> (n to locked) to badge(n, locked) } }.toMap()
        retroSite.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest): mockwebserver3.MockResponse {
                val path = request.url.encodedPath
                val body = when {
                    path.startsWith("/Badge/") -> okio.Buffer().write(badges[path.substringAfterLast('/').take(2).toInt() to ("_lock" in path)] ?: ByteArray(0))
                    path.startsWith("/emuready/") -> okio.Buffer().writeUtf8("""{"result":{"data":{"json":${emuReady(path.substringAfterLast('/'))}}}}""")
                    path.endsWith("API_GetUserProfile.php") -> okio.Buffer().writeUtf8("""{"User":"Player"}""")
                    else -> okio.Buffer().writeUtf8(
                        (1..14).joinToString(",", """{"Achievements":{""", "}}") { n ->
                            """"$n":{"ID":$n,"Title":"Achievement $n","Description":"Do the thing number $n","Points":${n * 5},"BadgeName":"${"%02d".format(n)}000","DisplayOrder":$n""" +
                                (if (n % 3 == 0 || n < 3) ""","DateEarned":"2026-01-02 10:00:00"""" else "") + "}"
                        },
                    )
                }
                return mockwebserver3.MockResponse.Builder().body(body).build()
            }
        }
        retroSite.start()
        container = AppContainer(
            ApplicationProvider.getApplicationContext(), PlainText,
            retroSite = retroSite.url("/").toString(), retroMedia = retroSite.url("/Badge/").toString(),
            emuReadySite = retroSite.url("/emuready").toString(),
        )
        container.settings.updateSources {
            listOf(
                Source("romm", "Home RomM", SourceType.RomM, endpoints = listOf("http://192.168.1.20:8080", "https://romm.example.com"), auth = SourceAuth(token = "t")),
                Source("nas", "NAS", SourceType.Smb, endpoints = listOf("nas.local"), share = "roms", priority = 1),
            )
        }
        container.settings.updatePrefs { it.copy(onboarded = true, controllerStyle = ControllerStyle.Xbox, homeLayout = HomeLayout.Carousel, raUser = "", raKeySealed = "", launchBox = true, playerSettings = null, playerSettingsSeen = emptySet(), trustedCores = emptySet()) }
        val files = mapOf(
            "snes" to listOf("Super Mario World (USA).sfc", "Super Mario World (Europe).sfc", "Chrono Trigger (USA).sfc", "Super Metroid (Japan, USA) (En,Ja).sfc", "Donkey Kong Country (USA) (Rev 2).sfc"),
            "n64" to listOf("Super Mario 64 (USA).z64", "Mario Kart 64 (Europe).z64"),
            "gba" to listOf("Metroid Fusion (USA).gba", "Golden Sun (Europe) (En,Fr,De,Es,It).gba", "Advance Wars (USA).gba"),
            "psx" to listOf("Final Fantasy VII (USA)", "Crash Bandicoot (Europe).chd"),
            "genesis" to listOf("Sonic the Hedgehog 2 (World).md", "Streets of Rage 2 (USA).md"),
            "dc" to listOf("Jet Set Radio (Europe).chd"),
        )
        files.forEach { (system, names) ->
            val name = SystemCatalog.get(system)!!.name
            val games = names.mapIndexed { index, file ->
                val tags = FileNameTags.parse(file)
                GameEntity(
                    sourceId = "romm", remoteKey = "$system-$index", system = system, systemName = name, fileName = file, title = tags.title,
                    gameKey = GameEntity.keyOf(system, file), sizeBytes = (index + 1) * 3_500_000L, isFolder = '.' !in file, cover = null,
                    regions = tags.regions.joinToString(","), languages = tags.languages.joinToString(","), releaseDate = 660_000_000_000L + index * 40_000_000_000L,
                    detailJson = LibraryRepository.encodeDetail(
                        GameDetail(
                            summary = "A sample description that says what this game is about, long enough to wrap over a couple of lines on the detail page.",
                            genres = listOf("Platform", "Adventure"), developer = "Nintendo EAD", publisher = "Nintendo", players = "1-2", rating = 92.0, raId = 228,
                        ),
                    ),
                )
            }
            container.database.games().replaceSystem("romm", system, games)
            // The NAS has some of the same games, so cards show both sources.
            container.database.games().replaceSystem("nas", system, games.take(2).map { it.copy(id = 0, sourceId = "nas", remoteKey = "$system/${it.fileName}", detailJson = null) })
        }
        container.library.toggleFavorite(marioKey)
        val shelf = container.shelves.create("Mario")
        container.shelves.save(shelf.copy(rules = listOf(ShelfRule("mario"), ShelfRule("kong", listOf("snes")))))
        container.database.downloads().upsert(
            DownloadEntity(marioKey, "Super Mario World", "snes", "Super Nintendo", null, "romm", "1", "Super Mario World (USA).sfc", "/tmp/x", false, false,
                DownloadStatus.Downloading, bytesDone = 1_400_000, bytesTotal = 3_500_000, bytesPerSecond = 820_000),
        )
        container.database.downloads().upsert(
            DownloadEntity("gba/advance wars (usa).gba", "Advance Wars", "gba", "Game Boy Advance", null, "romm", "2", "Advance Wars (USA).gba", "/tmp/y", false, false,
                DownloadStatus.Failed, error = "The server took too long to answer.", createdAt = 5),
        )
        withTimeout(10_000) {
            container.library.library.first { it != null && it.games.size >= 15 }
            container.badges.first { it.downloads.size == 2 && it.favorites.isNotEmpty() }
            container.shelves.shelves.first { it.firstOrNull()?.rules?.size == 2 }
        }
        Unit
    }

    private fun shoot(name: String, waitFor: String, content: @Composable () -> Unit) {
        compose.setContent {
            BrekittTheme {
                CompositionLocalProvider(
                    LocalContainer provides container,
                    LocalControllerConnected provides true,
                    LocalControllerStyle provides container.settings.current.prefs.controllerStyle,
                ) {
                    Box(Modifier.fillMaxSize()) { com.vincitikus.brekitt.ui.components.AppBackdrop(); content() }
                }
            }
        }
        val shown = runCatching {
            compose.waitUntil(10_000) { compose.onAllNodesWithText(waitFor, substring = true).fetchSemanticsNodes().isNotEmpty() }
        }
        compose.waitForIdle()
        save(name)
        shown.getOrThrow()
    }

    private fun save(name: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun oneByOne() {
        compose.onNodeWithText("Ask me one by one instead").performClick()
        compose.waitForIdle()
    }

    /** Where the guided setup works, it is the first page. */
    @Test fun onboarding() {
        shoot("01-onboarding", "Two quick levels") { OnboardingScreen({ _, _ -> }, {}) }
        oneByOne()
        compose.onNodeWithText("Install Emulators").assertExists()
        save("01-onboarding-one-by-one")
    }

    @Config(sdk = [30], qualifiers = "w832dp-h420dp-xhdpi")
    @Test fun onboardingGuidedFromAndroid11() = shoot("01-onboarding-11", "Two quick levels") { OnboardingScreen({ _, _ -> }, {}) }

    @Config(sdk = [29], qualifiers = "w832dp-h420dp-xhdpi")
    @Test fun onboardingNotGuidedBefore() = shoot("01-onboarding-10", "Install Emulators") { OnboardingScreen({ _, _ -> }, {}) }

    /** A permission that was granted says so, and only the other one can still be allowed. */
    @Test fun onboardingAccessGranted() {
        org.robolectric.Shadows.shadowOf(org.robolectric.RuntimeEnvironment.getApplication().packageManager).setCanRequestPackageInstalls(true)
        shoot("01-onboarding-granted", "one by one") { OnboardingScreen({ _, _ -> }, {}) }
        oneByOne()
        save("01-onboarding-granted")
        compose.onNodeWithText("Access Granted").assertExists()
        compose.onNodeWithText("Allow Access").assertExists()
    }

    @Test fun onboardingAccessSmallGerman() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+de-w640dp-h320dp")
        shoot("01-onboarding-small-de-guided", "den Rest macht") { OnboardingScreen({ _, _ -> }, {}) }
        compose.onNodeWithText("Lieber einzeln fragen").performClick()
        compose.waitForIdle()
        save("01-onboarding-small-de")
        compose.onNodeWithText("Berechtigungen").assertExists()
    }

    private fun beside(name: String, state: com.vincitikus.brekitt.data.bridge.GuideState, waitFor: String) =
        shoot(name, waitFor) { com.vincitikus.brekitt.ui.onboarding.GuideBeside(state, {}, {}, {}) }

    @Test fun guideDone() = shoot("01-guide-done", "All set!") { com.vincitikus.brekitt.ui.onboarding.GuidedSetupPage(true, {}, {}) }
    @Config(qualifiers = "w410dp-h420dp-xhdpi")
    @Test fun guideLevel1() = beside("01-guide-1", com.vincitikus.brekitt.data.bridge.GuideState(com.vincitikus.brekitt.data.bridge.GuideStep.SecretMenu), "Build number")
    @Config(qualifiers = "w410dp-h420dp-xhdpi")
    @Test fun guideLevel2() = beside("01-guide-2", com.vincitikus.brekitt.data.bridge.GuideState(com.vincitikus.brekitt.data.bridge.GuideStep.Switch, again = true), "Turn on")
    @Config(qualifiers = "w410dp-h420dp-xhdpi")
    @Test fun guideCode() = beside("01-guide-3", com.vincitikus.brekitt.data.bridge.GuideState(com.vincitikus.brekitt.data.bridge.GuideStep.Code, "482"), "Delete")
    /** Half of a small handheld in the longest language. */
    @Config(qualifiers = "de-w310dp-h300dp-xhdpi")
    @Test fun guideSmall() = beside("01-guide-2-small-de", com.vincitikus.brekitt.data.bridge.GuideState(com.vincitikus.brekitt.data.bridge.GuideStep.Switch), "Schalter")
    @Config(qualifiers = "w310dp-h300dp-xhdpi")
    @Test fun guideCodeSmall() = beside("01-guide-3-small", com.vincitikus.brekitt.data.bridge.GuideState(com.vincitikus.brekitt.data.bridge.GuideStep.Code, "4"), "Delete")

    @Test fun onboardingController() = shoot("01-onboarding-2-controller", "Controller Buttons") { OnboardingScreen({ _, _ -> }, {}, startPage = 1) }

    @Test fun onboardingControllerConsoles() {
        shoot("01-onboarding-2-controller", "Controller Buttons") { OnboardingScreen({ _, _ -> }, {}, startPage = 1) }
        compose.onNodeWithText("Consoles Menu").performClick()
        compose.waitForIdle()
        save("01-onboarding-2-controller-consoles")
    }

    /** Tapping a layout picks and stores it, and the switch above the controller changes what the labels say. */
    @Test fun onboardingControllerPick() {
        shoot("01-onboarding-2-controller", "Controller Buttons") { OnboardingScreen({ _, _ -> }, {}, startPage = 1) }
        compose.onNodeWithText("PlayStation").performClick()
        compose.waitUntil(5_000) { container.settings.current.prefs.controllerStyle == ControllerStyle.PlayStation }
        compose.waitForIdle()
        compose.onNodeWithText("Back / Exit", useUnmergedTree = true).assertExists()
        save("01-onboarding-2-controller-picked")
        compose.onNodeWithText("Consoles Menu").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Zoom Out", useUnmergedTree = true).assertExists()
    }

    @Test fun onboardingNintendo() {
        runBlocking { container.settings.updatePrefs { it.copy(controllerStyle = ControllerStyle.Nintendo) } }
        shoot("01-onboarding-nintendo", "Controller Buttons") { OnboardingScreen({ _, _ -> }, {}, startPage = 1) }
        compose.onNodeWithText("Consoles Menu").performClick()
        compose.waitForIdle()
        save("01-onboarding-nintendo-consoles")
    }

    @Test fun onboardingPlayStation() {
        runBlocking { container.settings.updatePrefs { it.copy(controllerStyle = ControllerStyle.PlayStation) } }
        shoot("01-onboarding-playstation", "Controller Buttons") { OnboardingScreen({ _, _ -> }, {}, startPage = 1) }
        compose.onNodeWithText("Consoles Menu").performClick()
        compose.waitForIdle()
        save("01-onboarding-playstation-consoles")
    }

    /** The size of a 1080p handheld screen, in German to catch long labels. */
    @Config(qualifiers = "de-w830dp-h470dp-xhdpi")
    @Test fun onboardingControllerSmall() {
        shoot("01-onboarding-2-controller-small-de", "Controller-Tasten") { OnboardingScreen({ _, _ -> }, {}, startPage = 1) }
        compose.onNodeWithText("Konsolenmenü").performClick()
        compose.waitForIdle()
        save("01-onboarding-2-controller-small-de-consoles")
    }

    @Config(qualifiers = "w830dp-h470dp-xhdpi")
    @Test fun onboardingRomFolderSmall() = shoot("01-onboarding-3-roms-small", "Where Your Games Are Saved") { OnboardingScreen({ _, _ -> }, {}, startPage = 2) }

    @Test fun onboardingRomFolder() {
        runBlocking { container.settings.updatePrefs { it.copy(romRoot = "/storage/emulated/0/ROMs") } }
        shoot("01-onboarding-3-roms", "Where Your Games Are Saved") { OnboardingScreen({ _, _ -> }, {}, startPage = 2) }
    }

    @Test fun onboardingBios() {
        runBlocking { container.settings.updatePrefs { it.copy(biosRoot = "/storage/emulated/0/BIOS") } }
        shoot("01-onboarding-4-bios", "Where Your BIOS Files Are Saved") { OnboardingScreen({ _, _ -> }, {}, startPage = 3) }
    }

    /** The last page of setup: what the found consoles need is ticked, and one press installs it all. */
    @Test fun onboardingEmulators() {
        installPackage("com.android.vending")
        installedApp("com.flycast.emulator")
        shoot("01-onboarding-7-emulators", "Emulators For Your Consoles") { OnboardingScreen({ _, _ -> }, {}, startPage = 6) }
        compose.onNodeWithText("Install 2 Emulators").assertExists()
        compose.onNodeWithText("Dolphin").performClick()
        compose.onNodeWithText("Install 3 Emulators").assertExists()
    }

    @Test fun onboardingEmulatorsSmallGerman() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+de-w640dp-h320dp")
        shoot("01-onboarding-7-emulators-small-de", "Emulatoren für deine Konsolen") { OnboardingScreen({ _, _ -> }, {}, startPage = 6) }
    }

    @Test fun onboardingFindsConsoles() {
        shoot("01-onboarding-7-finding", "Dreamcast") {
            androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                com.vincitikus.brekitt.ui.onboarding.FindingConsoles(
                    com.vincitikus.brekitt.data.library.SyncState(running = false, errors = mapOf("nas" to "Could not connect")), com.vincitikus.brekitt.ui.onboarding.rememberFoundConsoles(),
                )
            }
        }
    }

    private fun queued(id: String, step: com.vincitikus.brekitt.data.updates.InstallStep, problem: String? = null) =
        com.vincitikus.brekitt.data.updates.QueuedInstall(com.vincitikus.brekitt.data.updates.AppInstaller.Known.first { it.id == id }, step, problem, hasBackup = true)

    @Test fun installingFromGooglePlay() {
        installPackage("com.android.vending")
        val items = listOf(queued("melonds", com.vincitikus.brekitt.data.updates.InstallStep.Installed), queued("ppsspp", com.vincitikus.brekitt.data.updates.InstallStep.Store))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BrekittTheme {
                CompositionLocalProvider(LocalContainer provides container, LocalControllerStyle provides ControllerStyle.Xbox) {
                    com.vincitikus.brekitt.ui.onboarding.InstallQueuePopup(com.vincitikus.brekitt.data.updates.InstallQueueState(items, 1)) {}
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Installing 2 Of 2").assertExists()
        listOf("Google Play", "Website", "Skip", "Stop").forEach { compose.onNodeWithText(it).assertExists() }
        System.getenv("SCREENSHOT_DIR")?.let { dir ->
            val bitmap = compose.onAllNodes(androidx.compose.ui.test.isDialog()).onLast().captureToImage().asAndroidBitmap()
            File(dir, "01-onboarding-8-play.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun installedInARow() {
        val step = com.vincitikus.brekitt.data.updates.InstallStep.Installed
        val items = listOf(queued("melonds", step), queued("ppsspp", step), queued("azahar", com.vincitikus.brekitt.data.updates.InstallStep.Skipped, "Cancelled"), queued("cemu", com.vincitikus.brekitt.data.updates.InstallStep.Failed, "Could not connect. Is the server on and the address right?"))
        shootPopup("01-onboarding-8-summary", "Some Emulators Are Missing") {
            com.vincitikus.brekitt.ui.onboarding.InstallQueuePopup(com.vincitikus.brekitt.data.updates.InstallQueueState(items, 3, finished = true)) {}
        }
        compose.onNodeWithText("Retry").assertExists()
    }

    /** "This Device Only" leads through the first sync to the emulators and only then out of setup. */
    @Test fun setupEndsWithTheEmulators() {
        runBlocking { container.settings.updatePrefs { it.copy(onboarded = false) } }
        var done = false
        shoot("01-onboarding-5-sources", "Where Your Games Come From") { OnboardingScreen({ _, _ -> }, { done = true }, startPage = 4) }
        compose.onNodeWithText("Next").performClick()
        // Where art comes from is asked while the consoles are being found.
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Art For Your Games").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Next").performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty() || compose.onAllNodesWithText("Next").fetchSemanticsNodes().isNotEmpty() }
        org.junit.Assert.assertFalse(done)
        org.junit.Assert.assertFalse(container.settings.current.prefs.onboarded)
        // The sources of this test cannot be reached, which is said here instead of being passed over.
        compose.waitUntil(60_000) { !container.sync.state.value.running }
        compose.waitForIdle()
        if (compose.onAllNodesWithText("Next").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("Next").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Emulators For Your Consoles").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Skip").performClick()
        compose.waitUntil(10_000) { done }
        org.junit.Assert.assertTrue(container.settings.current.prefs.onboarded)
    }

    @Test fun onboardingArt() {
        shoot("01-onboarding-6-art", "Art For Your Games") { OnboardingScreen({ _, _ -> }, {}, startPage = 5) }
        compose.onNodeWithText("LaunchBox").performClick()
        compose.waitUntil(5_000) { !container.settings.current.prefs.launchBox }
        compose.onNodeWithText("ScreenScraper").assertDoesNotExist()
    }

    @Test fun onboardingArtSmallGerman() {
        org.robolectric.RuntimeEnvironment.setQualifiers("+de-w640dp-h320dp")
        shoot("01-onboarding-6-art-small-de", "Bilder für deine Spiele") { OnboardingScreen({ _, _ -> }, {}, startPage = 5) }
    }

    @Test fun onboardingSources() = shoot("01-onboarding-5-sources", "Where Your Games Come From") { OnboardingScreen({ _, _ -> }, {}, startPage = 4) }

    @Test fun homeGrid() {
        runBlocking { container.settings.updatePrefs { it.copy(homeLayout = HomeLayout.Grid) } }
        shoot("03-home-grid", "Super Nintendo") { HomeScreen({}, {}, {}, {}, {}, {}) }
    }

    /** The console list on its side: left and right move, up leaves for the icons at the top. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun homeCarousel() {
        homeWith(HomeLayout.Carousel)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        var opened: String? = null
        shoot("02-home-carousel", "Edit Console") {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch) { HomeScreen({ opened = it }, { opened = "all" }, {}, {}, {}, {}) }
        }
        val systems = container.library.library.value!!.systems
        compose.waitUntil(5_000) { systems.first().name in focusedTexts() }
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        org.junit.Assert.assertEquals(systems[1].slug, opened)
        repeat(5) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
        save("02-home-carousel-turned")
        repeat(2) { press(androidx.compose.ui.input.key.Key.DirectionLeft) }
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        org.junit.Assert.assertEquals("all", opened)
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        org.junit.Assert.assertFalse("${focusedTexts()}", "All Games" in focusedTexts())
    }

    @Config(qualifiers = "w640dp-h360dp-xhdpi")
    @Test fun homeCarouselSmall() { homeWith(HomeLayout.Carousel); shoot("02-home-carousel-small", "Edit Console") { HomeScreen({}, {}, {}, {}, {}, {}) } }

    /** Tall and narrow, as a phone is held. */
    @Config(qualifiers = "w400dp-h850dp-xhdpi")
    @Test fun homeCarouselPhone() { homeWith(HomeLayout.Carousel); shoot("02-home-carousel-phone", "Edit Console") { HomeScreen({}, {}, {}, {}, {}, {}) } }

    @Test fun homeQuickMenu() = shoot("03-home-quick-menu", "Quick Menu") {
        HomeScreen({}, {}, {}, {}, {}, {})
        Box(Modifier.fillMaxSize().background(Neon.Night.copy(alpha = 0.6f)), contentAlignment = androidx.compose.ui.Alignment.Center) {
            com.vincitikus.brekitt.ui.QuickMenuPanel({}, {}, {}, {})
        }
    }

    @Test fun rowsInTheQuickMenu() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        shoot("40-rows-quick-menu", "Quick Menu", content = withPad { com.vincitikus.brekitt.ui.QuickMenuPanel({}, {}, {}, {}) })
        throughAllRows(listOf("Home", "Downloads", "Sync Now", "Home Layout", "Sources", "Settings", "Emulators", "Controllers", "Android Apps", "Android Settings"))
    }

    private fun installApps() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val packages = org.robolectric.Shadows.shadowOf(context.packageManager)
        listOf("Chrome", "Dolphin", "RetroArch", "Settings").forEach { name ->
            val app = android.content.ComponentName("example." + name.lowercase(), "example.Main")
            packages.installPackage(android.content.pm.PackageInfo().apply {
                packageName = app.packageName
                applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = app.packageName; nonLocalizedLabel = name }
            })
            packages.addActivityIfNotPresent(app)
            packages.addIntentFilterForActivity(app, android.content.IntentFilter(android.content.Intent.ACTION_MAIN).apply { addCategory(android.content.Intent.CATEGORY_LAUNCHER) })
        }
    }

    @Test fun otherApps() {
        installApps()
        shoot("18-apps", "RetroArch") { com.vincitikus.brekitt.ui.apps.AppsScreen {} }
        compose.onNodeWithText("Settings").assertExists()
    }

    /** With a gamepad nothing is in touch mode, so items can hold the focus. */
    private object WithoutTouch : androidx.compose.ui.input.InputModeManager {
        override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
        override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = inputMode == this.inputMode
    }

    /** Select opens the menu of the app that has the focus; a hidden app moves to its own list and back. */
    @Test fun otherAppsAreHiddenAndShownAgain() {
        val pad = kotlinx.coroutines.flow.MutableSharedFlow<com.vincitikus.brekitt.ui.components.PadButton>(extraBufferCapacity = 4)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        fun waitFor(text: String) = compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        fun waitUntilGone(text: String) = compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
        fun menu() = check(pad.tryEmit(com.vincitikus.brekitt.ui.components.PadButton.Select))
        installApps()
        shoot("18-apps-hints", "RetroArch") {
            CompositionLocalProvider(
                com.vincitikus.brekitt.ui.components.LocalPad provides pad,
                androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch,
            ) { com.vincitikus.brekitt.ui.apps.AppsScreen {} }
        }
        menu()
        shootPopup("18-apps-menu", "Hide App")
        compose.onNode(inPopup("Chrome")).assertExists()
        compose.onNodeWithText("Hide App").performClick()
        waitUntilGone("Chrome")
        check(container.settings.current.prefs.hiddenApps == setOf("example.chrome/example.Main"))
        // The next app has the focus now, so its menu opens without moving first.
        menu()
        waitFor("View Hidden Apps (1)")
        compose.onNode(inPopup("Dolphin")).assertExists()
        compose.onNodeWithText("View Hidden Apps (1)").performClick()
        waitFor("Hidden Apps")
        compose.onNodeWithText("Chrome").assertExists()
        compose.onNodeWithText("RetroArch").assertDoesNotExist()
        save("18-apps-hidden")
        menu()
        waitFor("Unhide App")
        compose.onNodeWithText("Unhide App").performClick()
        // The last hidden app is back among the others.
        waitFor("Android Apps")
        waitFor("Chrome")
        compose.onNodeWithText("RetroArch").assertExists()
        check(container.settings.current.prefs.hiddenApps.isEmpty())
    }

    /** As Android's home screen the app has nothing to exit to, so Back asks nothing. */
    @Test fun backAsksToExitUnlessTheAppIsTheHomeScreen() {
        var dispatcher: androidx.activity.OnBackPressedDispatcher? = null
        shoot("03-home-back", "Home") {
            dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            com.vincitikus.brekitt.ui.ExitOnBack()
            androidx.compose.material3.Text("Home")
        }
        fun back() { compose.runOnUiThread { dispatcher!!.onBackPressed() }; compose.waitForIdle() }
        back()
        compose.onNodeWithText("Exit the App?").assertExists()
        compose.onNode(inPopup("Back")).performClick()
        compose.waitForIdle()
        com.vincitikus.brekitt.data.device.HomeApp.offer(ApplicationProvider.getApplicationContext())
        back()
        compose.onNodeWithText("Exit the App?").assertDoesNotExist()
    }

    /** A shelf made from a game's Shelves popup has the game on it, and the popup comes back to show it. */
    @Test fun aShelfIsMadeFromAGamesPage() {
        shoot("07-game", "OTHER VERSIONS") { NoTextFocus { GameDetailScreen(marioKey, {}, {}, {}) } }
        compose.onNodeWithText("Shelves").performClick()
        shootPopup("07-game-shelves", "Create Shelf")
        compose.onNode(inPopup("Create Shelf")).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Save").fetchSemanticsNodes().isNotEmpty() }
        // The field takes text once it is selected; until then the keyboard stays closed.
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).assertDoesNotExist()
        compose.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.EditableText)).performClick()
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("Platformers")
        compose.onNode(inPopup("Save")).performClick()
        shootPopup("07-game-shelves-new", "Platformers")
        compose.onNode(inPopup("Create Shelf")).assertExists()
        check(marioKey in container.shelves.shelves.value.single { it.name == "Platformers" }.manual)
    }

    @Test fun theAppIsOfferedAsHomeScreenOnlyWhenAsked() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME).setPackage(context.packageName)
        fun offered() = context.packageManager.queryIntentActivities(home, 0).size
        check(offered() == 0)
        com.vincitikus.brekitt.data.device.HomeApp.offer(context)
        check(offered() == 1)
    }

    @Test fun homeExitDialog() {
        compose.setContent {
            BrekittTheme {
                CompositionLocalProvider(LocalContainer provides container) { com.vincitikus.brekitt.ui.ExitDialog({}, {}) }
            }
        }
        compose.waitForIdle()
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val bitmap = compose.onNode(androidx.compose.ui.test.isDialog()).captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "03-home-exit-dialog.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun library() = shoot("04-library", "Chrono Trigger") { LibraryScreen(null, null, {}, {}, {}, {}) }

    @Test fun libraryShelf() {
        val shelf = container.shelves.shelves.value.first()
        shoot("05-library-shelf", "Donkey Kong") { LibraryScreen(null, shelf.id, {}, {}, {}, {}) }
    }

    @Test fun collectionShelf() {
        val keys = runBlocking { container.library.library.first { it?.games?.isNotEmpty() == true }!!.games.take(6).map { it.key } }
        runBlocking { container.shelves.mirrorCollections("romm", mapOf("c7" to ("Couch Co-op" to keys))) }
        val shelf = runBlocking { container.shelves.all().first { it.name == "Couch Co-op" } }
        shoot("05-collection-shelf", "Couch Co-op") { LibraryScreen(null, shelf.id, {}, {}, {}, {}) }
    }

    @Test fun systemGames() = shoot("06-console-games", "Chrono Trigger") { LibraryScreen("snes", null, {}, {}, {}, {}) }

    @Test fun systemGamesPlayStation() {
        runBlocking { container.settings.updatePrefs { it.copy(controllerStyle = ControllerStyle.PlayStation) } }
        shoot("06-console-games-playstation", "Chrono Trigger") { LibraryScreen("snes", null, {}, {}, {}, {}) }
    }

    @Test fun systemGamesNintendo() {
        runBlocking { container.settings.updatePrefs { it.copy(controllerStyle = ControllerStyle.Nintendo) } }
        shoot("06-console-games-nintendo", "Chrono Trigger") { LibraryScreen("snes", null, {}, {}, {}, {}) }
    }

    /** A page opens on the All tab; coming back from a game selects that game, in a list and in Search. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun comingBackFromAGameSelectsIt() {
        val page = androidx.compose.runtime.mutableStateOf("list")
        val open: (String) -> Unit = { page.value = "game" }
        shoot("06-console-games-back", "Chrono Trigger") {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch) {
                val pages = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                pages.SaveableStateProvider(page.value) {
                    when (page.value) {
                        "list" -> LibraryScreen("snes", null, {}, open, {}, {})
                        "search" -> SearchScreen({}, open)
                        else -> androidx.compose.material3.Button({}) { androidx.compose.material3.Text("The Game") }
                    }
                }
            }
        }
        fun focused(text: String) = compose.waitUntil(10_000) {
            compose.onAllNodes(androidx.compose.ui.test.isFocused().and(androidx.compose.ui.test.hasText(text, substring = true))).fetchSemanticsNodes().isNotEmpty()
        }
        fun thereAndBack(from: String) {
            compose.onNodeWithText("Chrono Trigger").performClick()
            compose.onNodeWithText("The Game").assertExists()
            page.value = from
            focused("Chrono Trigger")
        }
        focused("All")
        thereAndBack("list")
        page.value = "search"
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("chrono")
        thereAndBack("search")
    }

    /** Y opens the Shelves popup on a console's page. */
    @Test fun systemGamesShelves() {
        val pad = kotlinx.coroutines.flow.MutableSharedFlow<com.vincitikus.brekitt.ui.components.PadButton>(extraBufferCapacity = 4)
        shoot("06-console-games-shelves-closed", "Chrono Trigger") {
            CompositionLocalProvider(com.vincitikus.brekitt.ui.components.LocalPad provides pad) { LibraryScreen("snes", null, {}, {}, {}, {}) }
        }
        pad.tryEmit(com.vincitikus.brekitt.ui.components.PadButton.X)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Create Shelf").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val bitmap = compose.onNode(androidx.compose.ui.test.isDialog()).captureToImage().asAndroidBitmap()
        File(dir, "06-console-games-shelves.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The snes games in the download queue. Nothing of them is there before a test asks for it. */
    private fun queuedSnes() = runBlocking { container.database.downloads().observeAll().first() }.filter { it.system == "snes" }

    private fun openDownloadAll() {
        runBlocking { queuedSnes().forEach { container.database.downloads().delete(it.gameKey) } }
        shoot("06-console-games", "Chrono Trigger") { LibraryScreen("snes", null, {}, {}, {}, {}) }
        compose.onNodeWithContentDescription("Download All").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(inPopup("Download")).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Downloading a console's whole list asks a second time, and only that answer starts it. */
    @Test fun downloadAllOfAConsoleAsksTwice() {
        // The queue wants its worker; this one takes the work and never runs it.
        if (!androidx.work.WorkManager.isInitialized()) androidx.work.WorkManager.initialize(
            ApplicationProvider.getApplicationContext(), androidx.work.Configuration.Builder().setExecutor { }.setTaskExecutor { }.build(),
        )
        openDownloadAll()
        shootPopup("06-console-games-download-all-1", "to the download queue?")
        compose.onNode(inPopup("Download")).performClick()
        shootPopup("06-console-games-download-all-2", "Are you sure you want to download all games from your sources?")
        compose.onNodeWithText("to the download queue?", substring = true).assertDoesNotExist()
        org.junit.Assert.assertEquals(emptyList<Any>(), queuedSnes())
        compose.onNode(inPopup("Download")).performClick()
        compose.waitUntil(10_000) { compose.waitForIdle(); queuedSnes().isNotEmpty() }
    }

    /** Back on the second question closes it and downloads nothing. */
    @Test fun downloadAllStopsAtTheSecondQuestion() {
        openDownloadAll()
        compose.onNode(inPopup("Download")).performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(inPopup("Are You Sure?")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(inPopup("Back")).performClick()
        compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.isDialog()).assertDoesNotExist()
        org.junit.Assert.assertEquals(emptyList<Any>(), queuedSnes())
    }

    /** The BIOS button on a console's page opens the list of its BIOS files, one in each state. */
    @Test fun systemGamesBios() {
        fun file(name: String, size: Long) = com.vincitikus.brekitt.data.bios.BiosFile("romm", "psx", name, name, size)
        val files = listOf(file("scph1001.bin", 524_288), file("scph5501.bin", 524_288), file("scph7001.bin", 524_288), file("ps1_rom.bin", 4_089_584))
        runBlocking {
            container.bios.replace("romm", files)
            val onDevice = com.vincitikus.brekitt.data.bios.BiosStorage.target(container.settings.current, "psx", files[0].fileName)
            onDevice.parentFile!!.mkdirs()
            onDevice.writeBytes(ByteArray(524_288))
            fun queued(file: com.vincitikus.brekitt.data.bios.BiosFile, status: DownloadStatus, done: Long = 0, error: String? = null) =
                DownloadEntity(file.downloadKey, file.fileName, "psx", "PlayStation", null, "romm", file.remoteKey, file.fileName, "/tmp/b", false, false, status, done, file.sizeBytes, error = error)
            container.database.downloads().upsert(queued(files[1], DownloadStatus.Downloading, done = 200_000))
            container.database.downloads().upsert(queued(files[3], DownloadStatus.Failed, error = "The server took too long to answer."))
        }
        shoot("06-console-games-bios-closed", "Crash Bandicoot") { LibraryScreen("psx", null, {}, {}, {}, {}) }
        compose.waitUntil(10_000) { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("BIOS Files")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(androidx.compose.ui.test.hasContentDescription("BIOS Files")).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Download All").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        compose.onNodeWithText("2 missing files").assertExists()
        compose.onNodeWithText("512 KB · Downloaded").assertExists()
        compose.onNodeWithText("512 KB · Downloading 38%").assertExists()
        compose.onNodeWithText("512 KB · Missing").assertExists()
        compose.onNodeWithText("3.9 MB · The server took too long to answer.").assertExists()
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val bitmap = compose.onNode(androidx.compose.ui.test.isDialog()).captureToImage().asAndroidBitmap()
        File(dir, "06-console-games-bios.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** A console without BIOS files from any source has no BIOS button. */
    @Test fun systemGamesWithoutBiosHaveNoBiosButton() {
        shoot("06-console-games", "Chrono Trigger") { LibraryScreen("snes", null, {}, {}, {}, {}) }
        compose.onNode(androidx.compose.ui.test.hasContentDescription("BIOS Files")).assertDoesNotExist()
    }

    @Test fun biosOffer() {
        val files = List(3) { com.vincitikus.brekitt.data.bios.BiosFile("romm", "psx", "scph$it.bin", "$it") }
        compose.setContent {
            BrekittTheme {
                com.vincitikus.brekitt.ui.bios.BiosOfferDialog(com.vincitikus.brekitt.ui.bios.BiosOffer("psx", "PlayStation", files), {}, {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Download BIOS Files Too?").assertExists()
        compose.onNodeWithText("PlayStation is missing 3 BIOS files on this device. Download them as well?").assertExists()
        compose.onNodeWithText("Not Now").assertExists()
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val bitmap = compose.onNode(androidx.compose.ui.test.isDialog()).captureToImage().asAndroidBitmap()
        File(dir, "07-game-bios-offer.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theUpdateQuestionNamesBothVersions() = runBlocking {
        val game = container.library.library.first { it?.games?.isNotEmpty() == true }!!.games.first { it.title == "Chrono Trigger" }
        shootPopup("07-game-update", "Keep Both") {
            com.vincitikus.brekitt.ui.detail.UpdateGamePopup(
                game.copy(title = "Star Fox", fileName = "Star Fox™ [0400E88025B1A000][v131072].nup", sizeBytes = 14_200_000_000), "Star Fox [0400E88025B1A000][v65536].nup", {}, {},
            )
        }
    }

    @Test fun detail() = shoot("07-game", "OTHER VERSIONS") { GameDetailScreen(marioKey, {}, {}, {}) }

    @Test fun detailPlay() {
        val game = runBlocking { container.library.library.first { it?.games?.isNotEmpty() == true }!!.games.first { it.title == "Chrono Trigger" } }
        com.vincitikus.brekitt.data.download.RomStorage.target(container.settings.current, game.system, game.fileName).apply { parentFile!!.mkdirs(); writeText("rom") }
        runBlocking { container.installed.refreshNow() }
        val hour = 3_600_000L
        container.playTimes.started(game.key, now = 1_798_250_000_000 - 3 * hour)
        container.playTimes.returned(now = 1_798_250_000_000 - hour / 3)
        listOf(2 to 1, 3 to 3, 9 to 1, 10 to 2, 16 to 1, 30 to 4, 31 to 1, 44 to 2).forEach { (daysAgo, hours) ->
            container.playTimes.started(game.key, now = System.currentTimeMillis() - daysAgo * 24 * hour)
            container.playTimes.returned(now = System.currentTimeMillis() - daysAgo * 24 * hour + hours * hour / 2)
        }
        shoot("07-game-play", "Play") { GameDetailScreen(game.key, {}, {}, {}) }
    }

    private fun downloaded(title: String): com.vincitikus.brekitt.data.library.LibraryGame = runBlocking {
        val game = container.library.library.first { it?.games?.isNotEmpty() == true }!!.games.first { it.title.startsWith(title) }
        com.vincitikus.brekitt.data.download.RomStorage.target(container.settings.current, game.system, game.fileName).apply { parentFile!!.mkdirs(); writeText("rom") }
        container.installed.refreshNow()
        game
    }

    private fun installedApp(name: String) {
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.content.Context>().packageManager)
            .installPackage(android.content.pm.PackageInfo().apply { packageName = name; versionName = "1.0" })
        container.installer.cameBack()
    }

    /** What emulators' projects answer with; null is a project that cannot be reached. */
    private fun releasesAre(tag: String?) {
        container.installer.feed = object : com.vincitikus.brekitt.data.updates.ReleaseFeed(okhttp3.OkHttpClient()) {
            override suspend fun latest(source: com.vincitikus.brekitt.data.updates.ReleaseSource, betas: Boolean) =
                com.vincitikus.brekitt.data.updates.Release(
                    tag ?: throw java.io.IOException("Could not connect"), false,
                    listOf(com.vincitikus.brekitt.data.updates.ReleaseFile("app.apk", "https://example.invalid/app.apk", 1)),
                )
        }
    }

    private fun startedApp(): android.content.Intent? =
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).nextStartedActivity

    /** Play with nothing installed offers the console's emulator, and starts the game once it is there. */
    @Test fun playOffersTheMissingEmulatorAndThenStartsTheGame() {
        val game = downloaded("Jet Set Radio")
        releasesAre("v3.0")
        shoot("07-game-play-missing", "Play") { GameDetailScreen(game.key, {}, {}, {}) }
        compose.onNodeWithText("Play").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("v3.0", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shootPopup("07-install-offer", "Install Flycast?")
        compose.onNode(inPopup("Install")).assertExists()
        installedApp("com.flycast.emulator")
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Install Flycast?").fetchSemanticsNodes().isEmpty() }
        var started: android.content.Intent? = null
        compose.waitUntil(30_000) { started = started ?: startedApp(); started != null }
        check((started!!.component?.packageName ?: started!!.`package`) == "com.flycast.emulator") { started.toString() }
    }

    /** RetroArch starts nothing without a core, so the core to get is named instead of starting the game. */
    @Test fun homePlayOffersRetroArchAndNamesTheCore() {
        homeWith(com.vincitikus.brekitt.data.settings.HomeLayout.Continue)
        downloaded("Chrono Trigger")
        releasesAre("v1.22")
        var opened: String? = null
        shoot("02-home-continue-missing", "Chrono Trigger") { HomeScreen({ opened = it }, {}, {}, {}, {}, {}) }
        compose.onAllNodes((androidx.compose.ui.test.hasContentDescription("Chrono Trigger") or androidx.compose.ui.test.hasText("Chrono Trigger", substring = true)) and androidx.compose.ui.test.hasClickAction()).onFirst().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("v1.22", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shootPopup("07-install-offer-retroarch", "Nintendo - SNES / SFC (Snes9x)")
        installedApp("com.retroarch.aarch64")
        shootPopup("07-install-offer-core", "RetroArch Is Installed")
        check(opened == null && startedApp() == null)
    }

    /** RetroArch is there, but the app cannot see its cores yet: it asks to be let in, and starts the game on the user's word. */
    @Test fun playAsksToInstallRetroArchCoresOnce() {
        val game = downloaded("Chrono Trigger")
        installedApp("com.retroarch.aarch64")
        shoot("07-game-play-core", "Play") { GameDetailScreen(game.key, {}, {}, {}) }
        compose.onNodeWithText("Play").performClick()
        shootPopup("07-core-allow", "Install RetroArch Cores?")
        compose.onNode(androidx.compose.ui.test.hasText("Nintendo - SNES / SFC (Snes9x)", substring = true)).assertExists()
        check(startedApp() == null)
        compose.onNode(inPopup("Play Anyway")).performClick()
        var started: android.content.Intent? = null
        compose.waitUntil(10_000) { compose.waitForIdle(); started = started ?: startedApp(); started != null }
        check(started!!.getStringExtra("LIBRETRO")!!.endsWith("/cores/snes9x_libretro_android.so")) { started.toString() }
    }

    /** A console on EmuReady and what a player reported for Metroid Prime there; null for the reports with ready files. */
    private var reported: Pair<String, List<Pair<String, String>>>? = null

    private fun emuReady(what: String) = when (what) {
        "devices.recognize" -> """{"devices":[{"id":"max"}]}"""
        "devices.byId" -> """{"id":"max","soc":{"id":"chip"}}"""
        "emulators.get" -> """{"emulators":[{"id":"e1","name":"Eden"},{"id":"d1","name":"Dolphin"}]}"""
        "listings.get" -> reported?.let { (key, values) ->
            """{"listings":[{"id":"r","game":{"title":"Metroid Prime","system":{"key":"$key"}},"device":{"modelName":"Odin 3 Max","brand":{"name":"AYN"}},"performance":{"rank":1,"label":"Perfect"},
                "upVotes":4,"downVotes":0,"createdAt":"2026","customFieldValues":[${values.joinToString(",") { (label, value) ->
                """{"value":$value,"customFieldDefinition":{"name":"${label.lowercase().replace(' ', '_')}","label":"$label","type":"SELECT","options":null}}"""
            }}]}]}"""
        } ?: listOf("Perfect" to 12, "Great" to 3, "Playable" to 0).mapIndexed { index, (label, votes) ->
            """{"id":"r$index","game":{"title":"Mario Kart 8 Deluxe","system":{"key":"nintendo_switch"}},"device":{"modelName":"Odin 3 Max","brand":{"name":"AYN"}},
                "performance":{"rank":${index + 1},"label":"$label"},"upVotes":$votes,"downVotes":0,"createdAt":"2026"}"""
        }.joinToString(",", """{"listings":[""", "]}")
        "listings.getEmulatorConfig" -> """{"content":"[Core]"}"""
        else -> "{}"
    }

    private fun switchGame(): com.vincitikus.brekitt.data.library.LibraryGame = runBlocking {
        val file = "Mario Kart 8 Deluxe [0100152000022000][v0].nsp"
        container.database.games().replaceSystem("romm", "switch", listOf(
            GameEntity(
                sourceId = "romm", remoteKey = "switch-0", system = "switch", systemName = "Nintendo Switch", fileName = file, title = "Mario Kart 8 Deluxe",
                gameKey = GameEntity.keyOf("switch", file), sizeBytes = 7_000_000_000, isFolder = false, cover = null, regions = "", languages = "", releaseDate = null, detailJson = null,
            ),
        ))
        container.library.library.first { library -> library?.games?.any { it.system == "switch" } == true }
        downloaded("Mario Kart 8 Deluxe")
    }

    /** With a yes, the first Play shows what players use on this device, and the pick goes to Eden with the start of the game. */
    @Test fun playOffersPlayerSettings() {
        val game = switchGame()
        installedApp("dev.eden.eden_emulator")
        runBlocking {
            container.settings.updatePrefs { it.copy(playerSettings = true) }
            container.settings.settings.first { it.prefs.playerSettings == true }
        }
        shoot("07-game-player-settings", "Community Settings") { GameDetailScreen(game.key, {}, {}, {}) }
        compose.onNodeWithText("Play").performClick()
        shootPopup("07-player-settings", "Odin 3 Max")
        // A touch on the button at the bottom uses the highlighted row.
        compose.onNode(inPopup("Use These")).performClick()
        var started: android.content.Intent? = null
        compose.waitUntil(10_000) { compose.waitForIdle(); started = started ?: startedApp(); started != null }
        check(started!!.getStringExtra("custom_settings") == "[Core]" && started!!.getStringExtra("title_id") == "0100152000022000") { started.toString() }
        check(game.key in container.settings.current.prefs.playerSettingsSeen)
    }

    private fun reportsFor(emulatorId: String, system: String, key: String, vararg values: Pair<String, String>, undo: (suspend () -> Boolean)? = null) {
        reported = key to values.toList()
        runBlocking {
            container.settings.updatePrefs { it.copy(playerSettings = true) }
            container.settings.settings.first { it.prefs.playerSettings == true }
        }
        val emulator = com.vincitikus.brekitt.data.emulators.EmulatorCatalog.all.first { it.id == emulatorId }
        val ready = com.vincitikus.brekitt.data.emuready.ReadyEmulator.entries.first { it.type == emulatorId }
        val ask = com.vincitikus.brekitt.ui.detail.PlayerSettingsAsk(ready, com.vincitikus.brekitt.data.emulators.InstalledEmulator(emulator, emulator.packages.first()), beforePlay = false)
        shootPopup("07-player-settings-$emulatorId", "Odin 3 Max") {
            com.vincitikus.brekitt.ui.detail.PlayerSettingsDialog(ask, "Metroid Prime", system, {}, {}, {}, undo)
        }
    }

    @Test fun dolphinsFolderIsAskedForBeforeSettingsGoIntoIt() {
        reportsFor("dolphin", "ngc", "nintendo_gamecube", "Internal Resolution" to "3")
        compose.onNode(inPopup("Use These")).performClick()
        shootPopup("07-player-settings-folder", "Allow Access To Dolphin?")
        compose.onNode(inPopup("Allow")).assertExists()
    }

    /** Back in the app right after the first start with new settings: another player's are offered, once. */
    @Test fun aQuickReturnOffersOtherSettings() {
        val game = switchGame()
        installedApp("dev.eden.eden_emulator")
        runBlocking {
            container.settings.updatePrefs { it.copy(playerSettings = true) }
            container.settings.settings.first { it.prefs.playerSettings == true }
        }
        val life = object : androidx.lifecycle.LifecycleOwner {
            override val lifecycle = androidx.lifecycle.LifecycleRegistry(this).apply { currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
        }
        fun leaveAndReturn() {
            compose.runOnUiThread {
                life.lifecycle.currentState = androidx.lifecycle.Lifecycle.State.STARTED
                life.lifecycle.currentState = androidx.lifecycle.Lifecycle.State.RESUMED
            }
            compose.waitForIdle()
        }
        shoot("07-game-player-settings", "Community Settings") {
            CompositionLocalProvider(androidx.lifecycle.compose.LocalLifecycleOwner provides life) { GameDetailScreen(game.key, {}, {}, {}) }
        }
        compose.onNodeWithText("Play").performClick()
        shootPopup("07-player-settings", "Perfect · AYN Odin 3 Max")
        compose.onNode(inPopup("Use These")).performClick()
        compose.waitUntil(10_000) { compose.waitForIdle(); startedApp() != null }
        compose.waitForIdle()
        leaveAndReturn()
        shootPopup("07-player-settings-trial", "Did These Settings Work?")
        // Eden's folder is not open to the app, so there is nothing it could put back.
        compose.onNode(inPopup("My Old Settings")).assertDoesNotExist()
        compose.onNode(inPopup("Try Another")).performClick()
        shootPopup("07-player-settings-another", "Great · AYN Odin 3 Max")
        compose.onAllNodesWithText("Perfect · AYN Odin 3 Max", substring = true).fetchSemanticsNodes().let { check(it.isEmpty()) }
        compose.onNode(inPopup("Back")).performClick()
        leaveAndReturn()
        compose.onAllNodesWithText("Did These Settings Work?").fetchSemanticsNodes().let { check(it.isEmpty()) }
    }

    @Test fun oldSettingsCanBePutBack() {
        var undone = 0
        shootPopup("07-player-settings-trial-undo", "My Old Settings") {
            com.vincitikus.brekitt.ui.detail.SettingsTrialDialog("Dolphin", { undone++; true }, {}, {})
        }
        compose.onNode(inPopup("My Old Settings")).performClick()
        shootPopup("07-player-settings-undone", "Your old settings are back.")
        check(undone == 1)
    }

    @Test fun theSettingsPopupOffersUndo() {
        var undone = 0
        reportsFor("dolphin", "ngc", "nintendo_gamecube", "Internal Resolution" to "3") { undone++; true }
        compose.onNode(inPopup("Undo")).performClick()
        shootPopup("07-player-settings-undone", "Your old settings are back.")
        check(undone == 1)
    }

    private class PaintedManual : com.vincitikus.brekitt.data.extras.ManualPages {
        override val count = 3
        @Volatile private var closed = false
        override fun shape(page: Int): Float { check(!closed); return 0.7f }
        override fun draw(page: Int, width: Int, height: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.WHITE)
            val pen = android.graphics.Paint().apply { textSize = height / 12f }
            repeat(10) { android.graphics.Canvas(this).drawText("Page ${page + 1} line ${it + 1}", width / 10f, height * (it + 1) / 11f, pen) }
        }
        override fun close() { closed = true }
    }

    /** The manual opens inside the app; a first try that fails can be repeated, and the buttons turn pages and zoom. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun theManualIsReadWithTheController() {
        val pad = kotlinx.coroutines.flow.MutableSharedFlow<com.vincitikus.brekitt.ui.components.PadButton>(extraBufferCapacity = 4)
        var tries = 0
        shootPopup("21-manual-failed", "The manual could not be opened.") {
            CompositionLocalProvider(com.vincitikus.brekitt.ui.components.LocalPad provides pad, LocalControllerConnected provides true) {
                com.vincitikus.brekitt.ui.detail.ManualDialog("Chrono Trigger", { if (tries++ == 0) throw java.io.IOException("No") else PaintedManual() }) {}
            }
        }
        compose.onNodeWithText("Retry").performClick()
        // Long enough for a manual that was closed too early to be found out.
        compose.waitForIdle(); Thread.sleep(300)
        shootPopup("21-manual", "1 / 3")
        fun press(button: com.vincitikus.brekitt.ui.components.PadButton) { pad.tryEmit(button); compose.waitForIdle() }
        fun key(key: androidx.compose.ui.input.key.Key) { compose.onAllNodes(androidx.compose.ui.test.isDialog()).onLast().performKeyInput { pressKey(key) }; compose.waitForIdle() }
        press(com.vincitikus.brekitt.ui.components.PadButton.R1)
        shootPopup("21-manual-2", "2 / 3")
        // All of the page is in view, so down goes on to the next one, which is the last.
        key(androidx.compose.ui.input.key.Key.DirectionDown)
        key(androidx.compose.ui.input.key.Key.DirectionDown)
        shootPopup("21-manual-3", "3 / 3")
        repeat(3) { press(com.vincitikus.brekitt.ui.components.PadButton.R2) }
        Thread.sleep(300)
        shootPopup("21-manual-zoomed", "3 / 3")
        key(androidx.compose.ui.input.key.Key.DirectionUp)
        compose.onNodeWithText("3 / 3").assertExists()
    }

    @Test fun aZoomedPageStaysOnTheScreen() {
        val start = com.vincitikus.brekitt.ui.detail.PageView(androidx.compose.ui.geometry.Size(1000f, 500f), 0.5f)
        check(start.page == androidx.compose.ui.geometry.Size(250f, 500f) && start.corner.x == 375f)
        val near = start.zoomed(2f)
        // The middle of the page stays in the middle of the screen.
        check(near.at.y == 250f && !near.wide) { near.toString() }
        check(near.moved(androidx.compose.ui.geometry.Offset(0f, 9000f)).at.y == 500f)
        check(near.moved(androidx.compose.ui.geometry.Offset(0f, 9000f)).turned(0.5f, bottom = false).at.y == 0f)
        check(near.turned(0.5f, bottom = true).at.y == 500f)
        check(near.zoomed(0.1f) == start)
    }

    /** The first Play asks before anything is sent to EmuReady; a no starts the game and is not asked again. */
    @Test fun playAsksBeforeLookingForPlayerSettings() {
        val game = switchGame()
        installedApp("dev.eden.eden_emulator")
        shoot("07-game-player-settings-new", "Community Settings") { GameDetailScreen(game.key, {}, {}, {}) }
        compose.onNodeWithText("Play").performClick()
        shootPopup("07-player-settings-ask", "Use Settings From Other Players?")
        check(startedApp() == null)
        compose.onNode(inPopup("No Thanks")).performClick()
        var started: android.content.Intent? = null
        compose.waitUntil(10_000) { compose.waitForIdle(); started = started ?: startedApp(); started != null }
        check(!started!!.hasExtra("custom_settings"))
        check(container.settings.current.prefs.playerSettings == false)
    }

    @Test fun aCoreThatCannotBeInstalledCanBeTriedAgain() {
        val retroArch = com.vincitikus.brekitt.data.emulators.EmulatorCatalog.all.first { it.id == "retroarch" }
        val with = com.vincitikus.brekitt.data.emulators.InstalledEmulator(retroArch, "com.retroarch.aarch64")
        shootPopup("07-core-failed", "Load Core > Download a Core") {
            com.vincitikus.brekitt.ui.detail.CoreOffer(com.vincitikus.brekitt.ui.detail.MissingCore(with, "amiga-cd32", "puae", canInstall = true), {}, {})
        }
        compose.onNodeWithText("Retry").assertExists()
        compose.onNode(inPopup("Play Anyway")).assertDoesNotExist()
    }

    @Test fun anEmulatorWhoseProjectCannotBeReachedHasItsPageToGoTo() {
        releasesAre(null)
        shootPopup("07-install-offer-offline", "Could not connect") {
            com.vincitikus.brekitt.ui.detail.InstallOffer(com.vincitikus.brekitt.data.updates.AppInstaller.forSystem("ngc")!!, "ngc", "Nintendo GameCube", null, {}, {})
        }
        compose.onNodeWithText("Project Page").assertExists()
        compose.onNodeWithText("Retry").assertExists()
    }

    @Test fun anEmulatorWithoutAnInstallerOpensTheAppStore() {
        shootPopup("07-install-offer-store", "Install M64Plus FZ?") {
            com.vincitikus.brekitt.ui.detail.InstallOffer(com.vincitikus.brekitt.data.updates.AppInstaller.forSystem("n64")!!, "n64", "Nintendo 64", null, {}, {})
        }
        compose.onNode(inPopup("Install")).assertDoesNotExist()
        compose.onNodeWithText("App Store").assertExists()
    }

    private fun installPackage(name: String, from: String? = null) {
        val packages = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.content.Context>().packageManager)
        packages.installPackage(android.content.pm.PackageInfo().apply {
            packageName = name; versionName = "1.0"
            applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = name; enabled = true }
        })
        if (from != null) packages.setInstallSourceInfo(name, from, from)
    }

    private fun ppssppOffer(name: String) = shootPopup(name, "Install PPSSPP?") {
        com.vincitikus.brekitt.ui.detail.InstallOffer(com.vincitikus.brekitt.data.updates.AppInstaller.forSystem("psp")!!, "psp", "PlayStation Portable", null, {}, {})
    }

    /** Google Play comes first where the device has it, and the emulator's website is the backup. */
    @Test fun googlePlayIsOfferedBeforeTheWebsite() {
        installPackage("com.android.vending")
        releasesAre("v2.0.2")
        ppssppOffer("07-install-offer-play")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Website").fetchSemanticsNodes().isNotEmpty() }
        save("07-install-offer-play")
        while (startedApp() != null) Unit
        compose.onNodeWithText("Google Play").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals("market://details?id=org.ppsspp.ppsspp", startedApp()?.dataString)
    }

    /** J2ME Loader's website is a page instead of an installer: the backup opens it. */
    @Test fun anEmulatorWithOnlyAPageHasItAsTheBackup() {
        installPackage("com.android.vending")
        shootPopup("07-install-offer-page", "Install J2ME Loader?") {
            com.vincitikus.brekitt.ui.detail.InstallOffer(com.vincitikus.brekitt.data.updates.AppInstaller.forSystem("j2me")!!, "j2me", "J2ME", null, {}, {})
        }
        while (startedApp() != null) Unit
        compose.onNodeWithText("Website").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals("https://f-droid.org/packages/ru.playsoftware.j2meloader/", startedApp()?.dataString)
    }

    @Test fun aDownloadThatFailsSaysSoOnTheEmulatorsPage() {
        releasesAre(null)
        shootPopup("16-emulators-failed", "Could not connect") { com.vincitikus.brekitt.ui.settings.EmulatorsDialog {} }
    }

    @Test fun withoutGooglePlayTheWebsiteIsTheWayToInstall() {
        releasesAre("v2.0.2")
        ppssppOffer("07-install-offer-no-play")
        compose.waitUntil(10_000) { compose.onAllNodes(inPopup("Install")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Google Play").assertDoesNotExist()
        compose.onNodeWithText("Website").assertDoesNotExist()
    }

    /** Android refuses an update that is signed by another place than the installed one. */
    @Test fun anEmulatorIsUpdatedFromWhereItWasInstalled() {
        installPackage("com.android.vending")
        installPackage("org.ppsspp.ppsspp", from = "com.android.vending")
        installPackage("com.flycast.emulator", from = "com.vincitikus.brekitt")
        val rows = container.installer.local().associateBy { it.app.id }
        check(container.installer.playFirst(rows.getValue("ppsspp")))
        check(!container.installer.playFirst(rows.getValue("flycast")))
        check(container.installer.playFirst(rows.getValue("dolphin")))
        check(!container.installer.playFirst(rows.getValue("retroarch")))
    }

    private fun homeWith(layout: com.vincitikus.brekitt.data.settings.HomeLayout) = runBlocking {
        container.settings.updatePrefs { it.copy(homeLayout = layout) }
        container.settings.settings.first { it.prefs.homeLayout == layout }
        val games = container.library.library.first { it?.games?.isNotEmpty() == true }!!.games
        val hour = 3_600_000L
        listOf("Chrono Trigger" to 1, "Advance Wars" to 3, "Mario Kart 64" to 6, "Crazy Taxi" to 9).forEach { (title, daysAgo) ->
            games.firstOrNull { it.title.startsWith(title) }?.let {
                container.playTimes.started(it.key, now = 1_798_250_000_000 - daysAgo * 24 * hour)
                container.playTimes.returned(now = 1_798_250_000_000 - daysAgo * 24 * hour + 2 * hour)
            }
        }
    }

    @Test fun homeContinue() {
        homeWith(com.vincitikus.brekitt.data.settings.HomeLayout.Continue)
        shoot("02-home-continue", "Chrono Trigger") { HomeScreen({}, {}, {}, {}, {}, {}) }
    }

    /** Right goes from the large game to each of the ones beside it, and never up to the buttons at the top. */
    private fun rightInContinue(name: String) {
        listOf("Crazy Taxi", "Super").forEach { runCatching { downloaded(it) } }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        homeWith(HomeLayout.Continue)
        var page: String? = null
        shoot(name, "Chrono Trigger") {
            CompositionLocalProvider(
                com.vincitikus.brekitt.ui.components.LocalPad provides pad, androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch,
            ) { HomeScreen({}, {}, {}, {}, {}, {}, onOpenGame = { page = it }) }
        }
        // A game without a cover says its title as text, one with a cover as the picture's description.
        fun selected() = compose.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().firstNotNullOfOrNull { node ->
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.firstOrNull()?.text
                ?: node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.firstOrNull()
        }
        compose.waitUntil(5_000) { selected() == "Chrono Trigger" }
        val library = runBlocking { container.library.library.first { it != null }!! }
        val here = runBlocking { container.consoles.first { it != null }!! }.values.flatMap { it.here }
        val recent = continueGames(library, container.playTimes.played.value)
        val games = (recent.take(1) + nextGames(recent, here)).map { it.title }
        check(games.size >= 4) { games.toString() }
        val right = games.drop(1).map { press(androidx.compose.ui.input.key.Key.DirectionRight); selected() }
        org.junit.Assert.assertEquals(games.drop(1), right)
        // At the end the selector stays, and does not go up to the buttons at the top.
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        org.junit.Assert.assertEquals(games.last(), selected())
        org.junit.Assert.assertNull(page)
        press(com.vincitikus.brekitt.ui.components.PadButton.L3)
        org.junit.Assert.assertEquals(games.last(), library.byKey[page]?.title)
        val left = games.dropLast(1).map { press(androidx.compose.ui.input.key.Key.DirectionLeft); selected() }
        org.junit.Assert.assertEquals(games.dropLast(1).reversed(), left)
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        org.junit.Assert.assertEquals(games.first(), selected())
        // Up still reaches them, and down the consoles.
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        check(selected() !in games) { selected().toString() }
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        check(selected() in games) { selected().toString() }
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        // On a phone the other games stand below the large one, before the consoles.
        if (selected() in games) press(androidx.compose.ui.input.key.Key.DirectionDown)
        check(selected() !in games) { selected().toString() }
    }

    @Test fun gamesOnTheDeviceFollowThePlayedOnesInContinue() {
        val games = runBlocking { container.library.library.first { it?.games?.isNotEmpty() == true }!! }.games.distinctBy { it.key }.take(5)
        val played = listOf(games[3], games[1])
        org.junit.Assert.assertEquals(listOf(games[1]) + listOf(games[0], games[2]).sortedBy { it.title.lowercase() }, nextGames(played, listOf(games[0], games[1], games[2], games[3])))
        org.junit.Assert.assertEquals(emptyList<Any>(), nextGames(played.take(1), emptyList()))
    }

    @Test fun rightInContinueGoesToTheNextGame() = rightInContinue("02-home-continue-right")

    @Test @Config(qualifiers = "w640dp-h360dp-xhdpi") fun rightInContinueOnASmallScreen() = rightInContinue("02-home-continue-right-small")

    @Test @Config(qualifiers = "w400dp-h850dp-xhdpi") fun rightInContinueOnAPhone() = rightInContinue("02-home-continue-right-phone")

    @Test fun homeSideList() {
        homeWith(com.vincitikus.brekitt.data.settings.HomeLayout.SideList)
        shoot("02-home-side-list", "Super Nintendo") { HomeScreen({}, {}, {}, {}, {}, {}) }
    }

    /** A layout just picked in the settings shows its selector at once, and a console is selected again when its page closes. */
    private fun selectorComesBack(layout: HomeLayout, start: String) {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        homeWith(layout)
        val open = androidx.compose.runtime.mutableStateOf<String?>(null)
        shoot("02-home-selector-${layout.name}", start) {
            val pages = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch) {
                if (open.value == null) pages.SaveableStateProvider("home") { HomeScreen({ open.value = it }, {}, {}, {}, {}, {}) }
            }
        }
        fun isSelected(text: String) = compose.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().any { node ->
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.any { it.text == text } == true ||
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.any { it == text } == true
        }
        compose.waitUntil(5_000) { isSelected(start) }
        compose.onAllNodesWithText("Super Nintendo").onFirst().performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals("snes", open.value)
        open.value = null
        compose.waitUntil(5_000) { isSelected("Super Nintendo") }
    }

    /** Forty games on one console, all of them installed. Their titles, in order. */
    private fun manyGames(): Pair<String, List<String>> {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val system = runBlocking {
            val library = container.library.library.first { it?.systems?.isNotEmpty() == true }!!
            val system = library.systems.first().slug
            val some = container.database.games().byKey(library.games.first { it.system == system }.key).first()
            container.database.games().replaceSystem("romm", system, (10..49).map {
                some.copy(id = 0, remoteKey = "many-$it", fileName = "Many $it.zip", title = "Many $it", gameKey = GameEntity.keyOf(system, "Many $it.zip"))
            })
            container.library.library.first { all -> all!!.games.count { it.system == system } >= 40 }
            system
        }
        install(system, *(10..49).map { "Many $it.zip" }.toTypedArray())
        return system to (10..49).map { "Many $it" }
    }

    /** Right goes through all [cards] one by one, from row to row, and stays on the last; left goes the same way back. */
    private fun throughAllRows(cards: List<String>) {
        fun on(card: String) = focusedTexts().any { it == card }
        fun go(key: androidx.compose.ui.input.key.Key, to: String) {
            press(key)
            runCatching { compose.waitUntil(2_000) { on(to) } }
            org.junit.Assert.assertTrue("$key should go to $to, not ${focusedTexts()}", on(to))
        }
        compose.waitUntil(5_000) { on(cards.first()) }
        cards.drop(1).forEach { go(androidx.compose.ui.input.key.Key.DirectionRight, it) }
        go(androidx.compose.ui.input.key.Key.DirectionRight, cards.last())
        cards.dropLast(1).reversed().forEach { go(androidx.compose.ui.input.key.Key.DirectionLeft, it) }
    }

    @Test fun rowsOfCartridges() {
        val (system, games) = manyGames()
        console("40-rows-cartridges", "40 Installed", GameView.Cartridges, system)
        throughAllRows(games)
        // The shop is before the first game, and nothing is before the shop.
        repeat(2) { press(androidx.compose.ui.input.key.Key.DirectionLeft) }
        org.junit.Assert.assertTrue(focusedTexts().toString(), focusedTexts().any { it.startsWith("Shop") })
    }

    @Test fun rowsOfCovers() {
        val (system, games) = manyGames()
        console("40-rows-covers", "40 Installed", GameView.Covers, system)
        throughAllRows(games)
    }

    private fun withPad(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(
            com.vincitikus.brekitt.ui.components.LocalPad provides pad, androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch, content = content,
        )
    }

    @Test fun rowsInTheLibrary() {
        val (system, games) = manyGames()
        shoot("40-rows-library", "Many 10", content = withPad { LibraryScreen(system, null, {}, {}, {}, {}) })
        repeat(4) { if (focusedTexts().none { it.startsWith("Many") }) press(androidx.compose.ui.input.key.Key.DirectionDown) }
        repeat(8) { if ("Many 10" !in focusedTexts()) press(androidx.compose.ui.input.key.Key.DirectionLeft) }
        // The other source has more games of this console.
        throughAllRows(games + container.library.library.value!!.games.filter { it.system == system && it.title !in games }.map { it.title }.sorted())
    }

    @Test fun rowsInTheSearch() {
        val (_, games) = manyGames()
        shoot("40-rows-search", "Type a game", content = withPad { SearchScreen({}, {}) })
        val field = compose.onNode(androidx.compose.ui.test.hasSetTextAction())
        field.performTextInput("Many")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Many 10").fetchSemanticsNodes().isNotEmpty() }
        field.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionDown) }
        throughAllRows(games)
    }

    @Test fun rowsInTheHomeGrid() {
        homeWith(HomeLayout.Grid)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        shoot("40-rows-home", "All Games", content = withPad { HomeScreen({}, {}, {}, {}, {}, {}) })
        throughAllRows(listOf("All Games") + container.library.library.value!!.systems.map { it.name })
    }

    /** Beside the consoles right goes on in the next row, and left from the first card still goes to the consoles. */
    @Test fun rowsInTheSideList() {
        val (system, games) = manyGames()
        homeWith(HomeLayout.SideList)
        shoot("40-rows-side-list", "Many 10", content = withPad { HomeScreen({}, {}, {}, {}, {}, {}) })
        val console = container.library.library.value!!.systems.first { it.slug == system }.name
        compose.waitUntil(5_000) { console in focusedTexts() }
        games.forEach { game ->
            press(androidx.compose.ui.input.key.Key.DirectionRight)
            runCatching { compose.waitUntil(2_000) { game in focusedTexts() } }
            org.junit.Assert.assertTrue("$game, not ${focusedTexts()}", game in focusedTexts())
        }
    }

    /** From any game, moving left goes back to the console whose games these are, not to the one level with the game. */
    @Test fun sideListGoesBackToItsConsole() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        // Enough games that the grid scrolls: the last row is far below the console, which is at the top of the list.
        val console = runBlocking {
            val library = container.library.library.first { it?.systems?.isNotEmpty() == true }!!
            val system = library.systems.first()
            val some = container.database.games().byKey(library.games.first { it.system == system.slug }.key).first()
            container.database.games().replaceSystem("romm", system.slug, (10..49).map {
                some.copy(id = 0, remoteKey = "many-$it", fileName = "Many $it.zip", title = "Many $it", gameKey = GameEntity.keyOf(system.slug, "Many $it.zip"))
            })
            container.library.library.first { all -> all!!.games.count { it.system == system.slug } >= 40 }
            system
        }
        install(console.slug, *(10..49).map { "Many $it.zip" }.toTypedArray())
        homeWith(HomeLayout.SideList)
        shoot("02-home-side-list-many", "Many 10") {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch) { HomeScreen({}, {}, {}, {}, {}, {}) }
        }
        fun focused() = compose.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().flatMap { node ->
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text } +
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty()
        }
        fun press(key: androidx.compose.ui.input.key.Key) { compose.onRoot().performKeyInput { pressKey(key) }; compose.waitForIdle() }
        compose.waitUntil(5_000) { console.name in focused() }
        for (rows in listOf(0, 1, 2, 7)) {
            press(androidx.compose.ui.input.key.Key.DirectionRight)
            repeat(rows) { press(androidx.compose.ui.input.key.Key.DirectionDown) }
            org.junit.Assert.assertTrue("on a game after $rows rows: ${focused()}", focused().any { it.startsWith("Many") })
            // Once more than it takes, so a game in the middle of a row is no problem either.
            repeat(5) { if (console.name !in focused() && focused().any { it.startsWith("Many") || it == "Shop" }) press(androidx.compose.ui.input.key.Key.DirectionLeft) }
            org.junit.Assert.assertTrue("back on ${console.name} after $rows rows: ${focused()}", console.name in focused())
        }
        // The list itself still moves one console at a time, and the next console is then the one to go back to.
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        val next = focused()
        org.junit.Assert.assertFalse(console.name in next)
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        org.junit.Assert.assertNotEquals(next, focused())
        press(androidx.compose.ui.input.key.Key.DirectionLeft)
        org.junit.Assert.assertEquals(next, focused())
    }

    /** When the console was scrolled out of the list, left still gets into the list. */
    @Test fun sideListIsReachedWhenItsConsoleIsOffTheScreen() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        installSnes()
        val library = runBlocking { container.library.library.first { it?.systems?.isNotEmpty() == true } }!!
        val systems = library.systems + (1..40).map { library.systems.last().copy(slug = "more-$it", name = "More $it") }
        shoot("02-home-side-list-scrolled", "Chrono Trigger") {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch) {
                com.vincitikus.brekitt.ui.home.HomeSideList(library, systems, {}, {}, {}, {}, {}, {})
            }
        }
        compose.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionRight) }
        compose.waitForIdle()
        val list = compose.onAllNodes(androidx.compose.ui.test.hasScrollToIndexAction()).onFirst()
        list.performScrollToIndex(35)
        compose.waitForIdle()
        compose.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionLeft) }
        compose.waitForIdle()
        list.assert(androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.isFocused()))
    }

    /** A sync that adds or takes away consoles leaves the carousel on the card it was on. */
    @Test fun carouselStaysOnItsCardWhenConsolesChange() {
        val all = runBlocking { container.library.library.first { it?.systems?.isNotEmpty() == true } }!!.systems
        val shown = androidx.compose.runtime.mutableStateOf(all)
        var opened: String? = null
        fun openMiddle(): String? {
            opened = null
            compose.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
            compose.waitForIdle()
            return opened
        }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        shoot("02-home-carousel-fewer", "All Games") {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch) {
                com.vincitikus.brekitt.ui.home.HomeConsoleList(shown.value, { opened = it }, { opened = "all" }, {}, {}, carousel = true)
            }
        }
        compose.waitUntil(5_000) { all.first().name in focusedTexts() }
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        org.junit.Assert.assertEquals(all[1].slug, openMiddle())
        shown.value = all.drop(1)
        compose.waitForIdle()
        org.junit.Assert.assertEquals(all[1].slug, openMiddle())
        shown.value = all
        compose.waitForIdle()
        org.junit.Assert.assertEquals(all[1].slug, openMiddle())
        // Its console is gone: back to the first one.
        shown.value = all.filter { it.slug != all[1].slug }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(all.first().slug, openMiddle())
    }

    @Test fun gridSelectorComesBack() = selectorComesBack(HomeLayout.Grid, "All Games")

    @Test fun onlyAnItemOnTheScreenIsSelected() {
        org.junit.Assert.assertEquals("snes", com.vincitikus.brekitt.ui.home.placeInView("snes", listOf("library", "snes")))
        org.junit.Assert.assertEquals("wii", com.vincitikus.brekitt.ui.home.placeInView("library", listOf("wii", "snes")))
        org.junit.Assert.assertEquals("snes", com.vincitikus.brekitt.ui.home.placeInView("snes", emptyList()))
    }

    @Test fun playCalendarFull() {
        val hour = 3_600_000L
        val now = 1_798_200_000_000L
        val sittings = listOf(0 to 1, 1 to 3, 1 to 2, 2 to 1, 6 to 5, 7 to 2, 9 to 1, 14 to 4, 15 to 1, 21 to 2)
            .map { (daysAgo, halves) -> com.vincitikus.brekitt.data.library.PlaySession(now - daysAgo * 24 * hour - 2 * hour, halves * hour / 2) }
        val earned = listOf(1 to 2, 6 to 1, 14 to 3).flatMap { (daysAgo, count) ->
            List(count) { n -> com.vincitikus.brekitt.data.ra.Achievement(daysAgo * 10 + n, listOf("First Steps", "Secret Exit", "No Damage")[n], "", 5 * (n + 1), "", "", true, now - daysAgo * 24 * hour) }
        }
        shootPopup("07-play-calendar-full", "Play Calendar") {
            com.vincitikus.brekitt.ui.detail.PlayCalendarDialog(sittings, earned, {}, now = now)
        }
    }

    @Test fun steamConsole() {
        val names = listOf("Portal 2", "Hollow Depths", "Star Valley", "Rogue Legacy", "Dead Cells", "Hades", "Celeste", "Terraria")
        container.steam.save(names.mapIndexed { index, name -> com.vincitikus.brekitt.data.steam.SteamGame(620 + index, name, 60 * index) })
        runBlocking { container.library.library.first { it?.systems?.any { system -> system.slug == "steam" } == true } }
        shoot("17-steam-console", "Portal 2") { LibraryScreen("steam", null, {}, {}, {}, {}) }
    }

    @Test fun steamAccount() {
        shootPopup("17-steam-account", "Steam ID Or Profile Name") { com.vincitikus.brekitt.ui.settings.SteamAccountDialog {} }
    }

    @Test fun playCalendar() {
        val hour = 3_600_000L
        val now = 1_798_200_000_000L
        val sittings = listOf(0 to 1, 1 to 3, 2 to 1, 6 to 5, 7 to 2, 9 to 1, 14 to 4, 15 to 1, 21 to 2, 30 to 6, 31 to 1, 37 to 3, 44 to 2, 58 to 1, 59 to 5, 72 to 2, 90 to 1)
            .map { (daysAgo, halves) -> com.vincitikus.brekitt.data.library.PlaySession(now - daysAgo * 24 * hour, halves * hour / 2) }
        shoot("07-play-calendar", "Play Calendar") {
            androidx.compose.foundation.layout.Column(Modifier.padding(24.dp)) {
                androidx.compose.material3.Text("Play Calendar")
                val earned = listOf(1 to 2, 6 to 1, 30 to 3, 59 to 1).flatMap { (daysAgo, count) ->
                    List(count) { n -> com.vincitikus.brekitt.data.ra.Achievement(daysAgo * 10 + n, "Badge", "", 5, "", "", true, now - daysAgo * 24 * hour) }
                }
                com.vincitikus.brekitt.ui.detail.PlayCalendar(sittings, Modifier.padding(top = 8.dp), earned, now = now)
            }
        }
    }

    @Test fun downloads() = shoot("08-downloads", "Advance Wars") { DownloadsScreen({}, {}) }

    @Test fun downloadsPaused() {
        runBlocking {
            container.database.downloads().upsert(
                DownloadEntity("n64/mario kart 64 (europe).z64", "Mario Kart 64", "n64", "Nintendo 64", null, "romm", "3", "Mario Kart 64 (Europe).z64", "/tmp/z", false, false,
                    DownloadStatus.Paused, bytesDone = 4_100_000, bytesTotal = 7_000_000, createdAt = 3),
            )
        }
        shoot("08-downloads-paused", "Paused") { DownloadsScreen({}, {}) }
        compose.onNodeWithText("Pause All", useUnmergedTree = true).assertExists()
    }

    @Test fun retroSetup() = shoot("16-retro-setup", "Web API Key") { RetroSetupScreen {} }

    @Test fun detailAchievements() {
        runBlocking {
            container.retro.signIn("player", "key")
            withTimeout(10_000) { container.settings.settings.first { it.prefs.raUser == "Player" } }
        }
        shoot("07-game-achievements", "6 / 14") { GameDetailScreen(marioKey, {}, {}, {}) }
        // Give the badge pictures a moment to arrive.
        runCatching { compose.waitUntil(3_000) { false } }
        save("07-game-achievements")
    }

    @Test fun settingsCertificates() {
        shoot("10-settings-certificates", "ROM folder") { SettingsScreen({}, {}, {}, {}, {}) }
        compose.onNodeWithText("Advanced").performClick()
        compose.waitForIdle()
        save("10-settings-advanced-new")
        compose.onNodeWithText("HTTPS Certificates").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Add Server", useUnmergedTree = true).assertExists()
        save("10-settings-certificates")
    }

    /** The Odin's controller does not say that it has a D-pad, and the field used to keep every press for its cursor. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun downLeavesTheSearchField() {
        shoot("09-search-down", "Type a game") { CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch) { SearchScreen({}, {}) } }
        val field = compose.onNode(androidx.compose.ui.test.hasSetTextAction())
        field.performTextInput("Chrono")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Chrono Trigger").fetchSemanticsNodes().isNotEmpty() }
        field.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.isFocused().and(androidx.compose.ui.test.hasSetTextAction())).assertDoesNotExist()
    }

    @Test fun search() = shoot("09-search", "Type a game") { SearchScreen({}, {}) }

    @Test fun settings() = shoot("10-settings", "ROM folder") { SettingsScreen({}, {}, {}, {}, {}) }

    @Test fun settingsAdvanced() {
        shoot("10-settings-advanced", "ROM folder") { SettingsScreen({}, {}, {}, {}, {}) }
        compose.onNodeWithText("Advanced").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("View App Log").assertExists()
        compose.onNodeWithText("Export App Log").assertExists()
        compose.onNodeWithText("Clear App Log").assertExists()
        save("10-settings-advanced")
    }

    @Test fun appLogViewer() {
        val at = java.time.Instant.parse("2026-12-20T18:02:11.120Z")
        val log = com.vincitikus.brekitt.data.util.AppLog
        val lines = (
            "==== 2026-12-20T18:02:10.901Z · App start · version 0.3.1-debug (4) · Android 15 (API 35) · Google Pixel 8\n" +
                log.format(com.vincitikus.brekitt.data.util.LogLevel.Warning, "Exit", "An earlier run ended at 2026-12-20T17:52:40.310Z: CRASH (uncaught error in the app) · app was on screen · memory 212 MB", null, at) +
                log.format(com.vincitikus.brekitt.data.util.LogLevel.Info, "App", "App ready", null, at) +
                log.format(com.vincitikus.brekitt.data.util.LogLevel.Info, "Sync", "Sync started: 2 source(s)", null, at) +
                log.format(com.vincitikus.brekitt.data.util.LogLevel.Warning, "Sync", "Source \"NAS\" (Smb) failed", java.io.IOException("Connection refused: smb://guest:pw@nas.local/roms"), at) +
                log.format(com.vincitikus.brekitt.data.util.LogLevel.Error, "Download", "Download failed: \"Advance Wars (USA).gba\" (3.5 MB) after 5 retries", null, at)
            ).trimEnd().lines().take(16)
        compose.setContent {
            BrekittTheme {
                CompositionLocalProvider(LocalContainer provides container) {
                    com.vincitikus.brekitt.ui.settings.AppLogDialog(lines, {}, {}, {})
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("App Log").assertExists()
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val bitmap = compose.onNode(androidx.compose.ui.test.isDialog()).captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "10-settings-app-log.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun sources() = shoot("11-sources", "Home RomM") { SourcesScreen({}, { _, _ -> }, {}) }

    @Test fun sourcesDuplicates() {
        shoot("11-sources-numbers", "Home RomM") { SourcesScreen({}, { _, _ -> }, {}) }
        compose.onNodeWithContentDescription("Find Duplicates").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("By order", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        save("11-sources-duplicates")
    }

    @Test fun selectGames() {
        shoot("06-console-select", "Chrono Trigger") { LibraryScreen("snes", null, {}, {}, {}, {}) }
        compose.onNodeWithContentDescription("Select Games").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Chrono Trigger").performClick()
        compose.onNodeWithText("Super Metroid").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("2 selected").assertExists()
        save("06-console-select")
    }

    @Test fun consoleFolder() {
        shoot("14-console-folder", "Super Nintendo") { ConsolesScreen {} }
        compose.onNodeWithText("Super Nintendo").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Games Folder").assertExists()
        compose.onNodeWithText("Updates And DLC Folder").assertExists()
        // A focused text field would open the keyboard over the rows below it.
        compose.onNode(androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.isFocused()).assertDoesNotExist()
        save("14-console-folder")
    }

    @Test fun biosPutInPlace() {
        val shared = java.io.File(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "shared")
        java.io.File(shared, "RetroArch/system").mkdirs()
        runBlocking {
            container.settings.updatePrefs { it.copy(biosRoot = "/storage/emulated/0/Emulation/bios") }
            container.settings.settings.first { it.prefs.biosRoot != null }
        }
        shootPopup("15-bios-install", "Install In RetroArch") {
            com.vincitikus.brekitt.ui.bios.BiosPlaceDialog("ps2", shared) {}
        }
    }

    @Test fun gameUpdates() {
        fun file(id: Long, kind: com.vincitikus.brekitt.data.extras.ExtraKind, name: String, size: Long) =
            com.vincitikus.brekitt.data.extras.ExtraFile(kind, "romm", id, name, size, "switch", "Kart Racer [0100]", "Kart Racer", null)
        val update = com.vincitikus.brekitt.data.extras.ExtraKind.Update
        val states = listOf(
            com.vincitikus.brekitt.data.extras.ExtraStatus(file(1, update, "Kart Racer [v131072].nsp", 1_480_000_000), com.vincitikus.brekitt.data.extras.ExtraState.Installed),
            com.vincitikus.brekitt.data.extras.ExtraStatus(file(2, update, "Kart Racer [v196608].nsp", 1_520_000_000), com.vincitikus.brekitt.data.extras.ExtraState.Missing),
            com.vincitikus.brekitt.data.extras.ExtraStatus(file(3, update, "Kart Racer [v262144].nsp", 1_610_000_000), com.vincitikus.brekitt.data.extras.ExtraState.Missing),
        )
        val settings = container.settings.current.let { it.copy(prefs = it.prefs.copy(romRoot = "/storage/emulated/0/Emulation/roms")) }
        shootPopup("07-game-updates", "Kart Racer [v196608]") {
            com.vincitikus.brekitt.ui.detail.ExtrasDialog(update, states, settings, onDownload = {}) {}
        }
        compose.onNodeWithText("Kart Racer [v196608].nsp").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Download Selected", useUnmergedTree = true).assertExists()
        save("07-game-updates")
    }

    @Test fun emulatorsPage() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        fun installed(name: String, version: String) = org.robolectric.Shadows.shadowOf(context.packageManager)
            .installPackage(android.content.pm.PackageInfo().apply { packageName = name; versionName = version })
        installed("dev.eden.eden_emulator", "0.2.0")
        installed("me.magnum.melonds", "2.0.1")
        installPackage("com.android.vending")
        val latest = mapOf("Brekitt" to "v0.5.0", "eden" to "v0.2.1", "melonDS-android" to "2.0.1", "flycast" to "v2.6", "azahar" to "2125.1", "Cemu" to "0.4", "ARMSX3" to "1.9.10", "Vita3K-Android" to "v15")
        container.installer.feed = object : com.vincitikus.brekitt.data.updates.ReleaseFeed(okhttp3.OkHttpClient()) {
            override suspend fun latest(source: com.vincitikus.brekitt.data.updates.ReleaseSource, betas: Boolean) =
                com.vincitikus.brekitt.data.updates.Release(latest[source.project] ?: "v1.0", false, listOf(com.vincitikus.brekitt.data.updates.ReleaseFile("app.apk", "https://example.invalid/app.apk", 1)))
        }
        shootPopup("16-emulators", "Dolphin") {
            com.vincitikus.brekitt.ui.settings.EmulatorsDialog {}
        }
    }

    @Test fun unzipQuestion() {
        shootPopup("07-unzip-question", "Unpack PlayStation Portable Games?") {
            com.vincitikus.brekitt.ui.detail.UnzipQuestionDialog(
                "PlayStation Portable",
                com.vincitikus.brekitt.data.download.UnzipAdvice.Advice(true, com.vincitikus.brekitt.data.download.UnzipAdvice.Reason.EmulatorNeedsFiles, "PPSSPP"),
            ) {}
        }
    }

    /** Picking a theme in the settings recolours what is on screen; Logo Navy is what a new install has. */
    @Test fun themes() {
        var home by mutableStateOf(false)
        compose.setContent {
            val settings by container.settings.settings.collectAsState()
            BrekittTheme(theme = settings.prefs.theme) {
                CompositionLocalProvider(LocalContainer provides container, LocalControllerConnected provides true, LocalControllerStyle provides ControllerStyle.Xbox) {
                    Box(Modifier.fillMaxSize().background(Neon.Night)) {
                        if (home) HomeScreen({}, {}, {}, {}, {}, {}) else SettingsScreen({}, {}, {}, {}, {})
                    }
                }
            }
        }
        fun ground() = compose.onRoot().captureToImage().asAndroidBitmap().getPixel(2, 400)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Logo Navy").fetchSemanticsNodes().isNotEmpty() }
        val seen = mutableSetOf(ground())
        var now = "Logo Navy"
        for (next in listOf("Black and Yellow", "Teal and Mint", "Logo Navy")) {
            compose.onNodeWithText(now).performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText(next).fetchSemanticsNodes().isNotEmpty() }
            if (now == "Logo Navy") save("10-settings-theme")
            compose.onNodeWithText(next).performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText(now).fetchSemanticsNodes().isEmpty() }
            compose.waitForIdle()
            seen += ground()
            save("10-settings-theme-$next")
            home = true
            compose.waitUntil(10_000) { compose.onAllNodesWithText("All Games").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            save("02-home-theme-$next")
            home = false
            compose.waitUntil(10_000) { compose.onAllNodesWithText(next).fetchSemanticsNodes().isNotEmpty() }
            now = next
        }
        assertEquals(3, seen.size)
    }

    @Test fun largeText() {
        compose.setContent {
            BrekittTheme(textPercent = 130) {
                CompositionLocalProvider(LocalContainer provides container, LocalControllerConnected provides true, LocalControllerStyle provides ControllerStyle.Xbox) {
                    Box(Modifier.fillMaxSize().background(Neon.Night)) { SettingsScreen({}, {}, {}, {}, {}) }
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Text Size").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        save("10-settings-large-text")
    }

    @Test fun sourceEdit() = shoot("12-add-smb", "Share name") { SourceEditScreen(null, SourceType.Smb, false, {}, {}) }

    @Test fun rommEdit() = shoot("13-edit-romm", "API Token") { SourceEditScreen("romm", SourceType.RomM, false, {}, {}) }

    @Test fun rommAdd() = shoot("13-add-romm", "Pairing Code") { SourceEditScreen(null, SourceType.RomM, false, {}, {}) }

    /** Each sign-in method shows only its own fields. */
    @Test fun rommSignInMethods() {
        fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size
        shoot("13-add-romm", "Pairing Code") { SourceEditScreen(null, SourceType.RomM, false, {}, {}) }
        check(count("Pairing code") == 1 && count("Username") == 0 && count("Password") == 0 && count("API token") == 0)
        compose.onNodeWithText("Username & Password").performScrollTo().performClick()
        compose.waitForIdle()
        check(count("Pairing code") == 0 && count("Username") == 1 && count("Password") == 1 && count("API token") == 0)
        compose.onNodeWithText("Password").performScrollTo()
        save("13-add-romm-password")
        compose.onNodeWithText("API Token").performScrollTo().performClick()
        compose.waitForIdle()
        check(count("Pairing code") == 0 && count("Username") == 0 && count("Password") == 0 && count("API token") == 1)
        compose.onNodeWithText("API token").performScrollTo()
        save("13-add-romm-token")
    }

    /** The QR Code method: a scan button with a camera, a plain explanation without one. */
    @Test fun rommSignInQr() {
        fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size
        val camera = androidx.compose.runtime.mutableStateOf(true)
        shoot("13-add-romm", "Pairing Code") {
            val has = camera.value
            androidx.compose.runtime.key(has) {
                CompositionLocalProvider(com.vincitikus.brekitt.ui.setup.LocalCameraCheck provides { has }) {
                    SourceEditScreen(null, SourceType.RomM, false, {}, {})
                }
            }
        }
        compose.onNodeWithText("QR Code").performScrollTo().performClick()
        compose.waitForIdle()
        check(count("Scan QR Code") == 1 && count("This Device Has No Camera") == 0 && count("Pairing code") == 0)
        compose.onNodeWithText("Save").performScrollTo()
        save("13-add-romm-qr")
        camera.value = false
        compose.waitForIdle()
        compose.onNodeWithText("QR Code").performScrollTo().performClick()
        compose.waitForIdle()
        check(count("Scan QR Code") == 0 && count("This Device Has No Camera") == 1)
        compose.onNodeWithText("Save").performScrollTo()
        save("13-add-romm-qr-no-camera")
        camera.value = true
        compose.waitForIdle()
        // A pairing link (what the QR code holds) fills in the address and the code.
        compose.onNodeWithText("Address").performScrollTo().performTextInput("https://romm.example.com/pair?code=abcd1234")
        compose.waitForIdle()
        compose.onNodeWithText("QR Code").performScrollTo().performClick()
        compose.waitForIdle()
        check(count("Scan Again") == 1 && compose.onAllNodesWithText("ABCD-1234", substring = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("Save").performScrollTo()
        save("13-add-romm-qr-scanned")
    }

    @Test fun consoles() = shoot("14-consoles", "Super Nintendo") { ConsolesScreen {} }

    @Test fun shelfEdit() {
        val shelf = container.shelves.shelves.value.first()
        shoot("15-shelf", "RULES") { ShelfEditScreen(shelf.id) {} }
    }

    /** A popup on its own, or the one a screen has just opened. */
    private fun shootPopup(name: String, waitFor: String, content: (@Composable () -> Unit)? = null) {
        // With a gamepad nothing is in touch mode, and the focused item shows its glow.
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        if (content != null) compose.setContent {
            BrekittTheme {
                CompositionLocalProvider(
                    LocalContainer provides container,
                    LocalControllerStyle provides container.settings.current.prefs.controllerStyle,
                    content = content,
                )
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(waitFor, substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val bitmap = compose.onAllNodes(androidx.compose.ui.test.isDialog()).onLast().captureToImage().asAndroidBitmap()
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** A focused text field blinks its cursor for ever and the test would never see the screen settle. */
    @Composable private fun NoTextFocus(content: @Composable () -> Unit) =
        CompositionLocalProvider(androidx.compose.ui.platform.LocalInspectionMode provides true, content = content)

    private fun pad(id: String, name: String, link: com.vincitikus.brekitt.data.controllers.PadLink, battery: Int? = null, device: Int = 1) =
        com.vincitikus.brekitt.data.controllers.Pad(id, id, device, name, link, battery)

    private val odin = pad("odin", "Odin Controller", com.vincitikus.brekitt.data.controllers.PadLink.BuiltIn)
    private var plugged = listOf(
        odin,
        pad("8bitdo", "8BitDo Ultimate", com.vincitikus.brekitt.data.controllers.PadLink.Bluetooth, 80, 2),
        pad("xbox", "Xbox Wireless Controller", com.vincitikus.brekitt.data.controllers.PadLink.Bluetooth, 55, 3),
        pad("ps5", "DualSense Wireless Controller", com.vincitikus.brekitt.data.controllers.PadLink.Wired, null, 4),
    )

    @Test fun controllersNeedWifi() = shoot("30-controllers-wifi", "Play Anyway") {
        val armsx2 = com.vincitikus.brekitt.data.emulators.EmulatorCatalog.all.first { it.id == "armsx2" }
        com.vincitikus.brekitt.ui.controllers.PlayersQuestionDialog(
            com.vincitikus.brekitt.data.emulators.InstalledEmulator(armsx2, "com.armsx2"), com.vincitikus.brekitt.data.controllers.PlayersQuestion.Wifi, {}, {},
        )
    }

    private fun controllers(name: String): com.vincitikus.brekitt.data.controllers.Pads {
        val pads = com.vincitikus.brekitt.data.controllers.Pads(ApplicationProvider.getApplicationContext(), container.settings, container.appScope) { plugged }
        pads.refresh()
        shootPopup(name, "Press any button") { com.vincitikus.brekitt.ui.controllers.ControllersDialog(pads) {} }
        return pads
    }
    private fun savePopup(name: String) {
        compose.waitForIdle()
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val bitmap = compose.onAllNodes(androidx.compose.ui.test.isDialog()).onLast().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Change Player, then the place of someone else: the two change places. */
    @Test fun controllersMove() {
        val pads = controllers("30-controllers")
        compose.onNodeWithText("Xbox").performClick()
        compose.onNodeWithText("Choose a player for Xbox Wireless Controller. The two change places.").assertExists()
        savePopup("30-controllers-move")
        compose.onNodeWithText("8BitDo Ultimate").performClick()
        compose.waitForIdle()
        assertEquals(listOf("xbox", "8bitdo", "ps5"), pads.state.value.lineup.forGame)
        savePopup("30-controllers-moved")
    }

    @Test fun controllersAlone() { plugged = listOf(odin); controllers("30-controllers-alone") }
    @Config(qualifiers = "de-w640dp-h360dp-xhdpi")
    @Test fun controllersSmallGerman() {
        val pads = com.vincitikus.brekitt.data.controllers.Pads(ApplicationProvider.getApplicationContext(), container.settings, container.appScope) { plugged }
        pads.refresh()
        shootPopup("30-controllers-small-de", "Spielt nicht mit") { com.vincitikus.brekitt.ui.controllers.ControllersDialog(pads) {} }
    }
    @Config(qualifiers = "w400dp-h850dp-xhdpi")
    @Test fun controllersPhone() { controllers("30-controllers-phone") }
    @Test fun controllersConsoles() = shootPopup("30-controllers-consoles", "Dolphin") { com.vincitikus.brekitt.ui.controllers.ConsolesThatFollow(true) {} }
    @Test fun controllersConsoles17() = shootPopup("30-controllers-consoles-17", "Dolphin") { com.vincitikus.brekitt.ui.controllers.ConsolesThatFollow(false) {} }

    private fun inPopup(text: String) = androidx.compose.ui.test.hasText(text) and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())

    @Test fun popupConfirm() = shootPopup("20-popup-confirm", "Clear App Log") {
        com.vincitikus.brekitt.ui.components.ConfirmDialog(
            "Clear App Log", "The app log and its crash reports will be removed.", "Clear", {}, {}, destructive = true,
        )
    }

    @Test fun popupChoice() = shootPopup("20-popup-choice", "Sort") {
        com.vincitikus.brekitt.ui.components.ChoiceDialog(
            "Sort", listOf(1 to "Title", 2 to "Recently Added", 3 to "Release Date", 4 to "Size"), 2, {}, {},
        )
    }

    @Test fun popupTextInput() = shootPopup("20-popup-text-input", "New Shelf") {
        NoTextFocus {
            com.vincitikus.brekitt.ui.components.TextInputDialog(
                "New Shelf", "Role-Playing Games", "Shelf Name", {}, {}, hint = "A shelf collects games by rules you set, or one by one from a game page.",
            )
        }
    }

    /** Reset App asks twice, the second time in stronger words; only then is anything erased. */
    @Test fun popupResetAsksTwice() {
        var reset = 0
        shoot("10-settings-advanced", "ROM folder") { SettingsScreen({}, {}, {}, {}, { reset++ }) }
        compose.onNodeWithText("Advanced").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Reset App").performScrollTo().performClick()
        shootPopup("20-popup-reset-1", "setup starts again")
        compose.onAllNodes(inPopup("Reset App"))[1].performClick()
        shootPopup("20-popup-reset-2", "Are You Sure?")
        compose.onNodeWithText("Erase Everything").assertExists()
        check(reset == 0)
        check(container.settings.current.sources.isNotEmpty())
        // Back leaves everything as it was.
        compose.onNode(inPopup("Back")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Are You Sure?").assertDoesNotExist()
        check(reset == 0 && container.settings.current.sources.isNotEmpty())
    }

    @Test fun popupConsole() {
        shoot("14-consoles", "Super Nintendo") { NoTextFocus { ConsolesScreen {} } }
        compose.onNodeWithText("Super Nintendo").performClick()
        shootPopup("20-popup-console", "Save")
    }

    @Test fun popupAddSource() {
        shoot("11-sources", "Home RomM") { SourcesScreen({}, { _, _ -> }, {}) }
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Add Source")).performClick()
        shootPopup("20-popup-add-source", "Select")
    }

    @Test fun popupShelfRule() {
        val shelf = container.shelves.shelves.value.first()
        shoot("15-shelf", "RULES") { NoTextFocus { ShelfEditScreen(shelf.id) {} } }
        // The list is lazy, so on a small screen the row has to be scrolled into existence first.
        compose.onNode(androidx.compose.ui.test.hasScrollToNodeAction()).performScrollToNode(androidx.compose.ui.test.hasText("Add Rule"))
        compose.onNodeWithText("Add Rule").performClick()
        shootPopup("20-popup-shelf-rule", "Save")
    }

    @Test fun popupFilter() {
        val pad = kotlinx.coroutines.flow.MutableSharedFlow<com.vincitikus.brekitt.ui.components.PadButton>(extraBufferCapacity = 4)
        shoot("04-library", "Chrono Trigger") {
            CompositionLocalProvider(com.vincitikus.brekitt.ui.components.LocalPad provides pad) { LibraryScreen(null, null, {}, {}, {}, {}) }
        }
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Filter")).performClick()
        shootPopup("20-popup-filter", "Back")
    }

    @get:Rule val roms = org.junit.rules.TemporaryFolder()

    /** Puts [files] of the sample library on the device. */
    private fun install(system: String, vararg files: String) = runBlocking {
        val folder = File(roms.root, system).apply { mkdirs() }
        files.forEach { File(folder, it).writeText("rom") }
        container.settings.updatePrefs { it.copy(romRoot = roms.root.path) }
        container.settings.settings.first { it.prefs.romRoot == roms.root.path }
        container.installed.refreshNow()
        withTimeout(10_000) { container.consoles.first { it?.get(system)?.here?.size == files.size } }
    }

    private fun installSnes() = install("snes", "Super Mario World (USA).sfc", "Chrono Trigger (USA).sfc", "Super Metroid (Japan, USA) (En,Ja).sfc", "Donkey Kong Country (USA) (Rev 2).sfc")

    /** A picture of the user's own: hills under a sky, or a label on a cartridge. */
    private fun picture(name: String, cartridge: Boolean = false): String {
        val bitmap = if (cartridge) Bitmap.createBitmap(300, 330, Bitmap.Config.ARGB_8888) else Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        if (cartridge) {
            paint.color = 0xFF8A8A96.toInt(); canvas.drawRoundRect(10f, 10f, 290f, 320f, 24f, 24f, paint)
            paint.color = 0xFFB5483A.toInt(); canvas.drawRoundRect(45f, 50f, 255f, 230f, 12f, 12f, paint)
        } else {
            canvas.drawColor(0xFF3F7FC0.toInt())
            paint.color = 0xFF2F8F5B.toInt(); canvas.drawCircle(700f, 760f, 420f, paint)
            paint.color = 0xFF1F6A45.toInt(); canvas.drawCircle(300f, 820f, 430f, paint)
        }
        return File(roms.root, "$name.png").apply { outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }.path
    }

    private fun pick(key: String, kind: ArtKind, picture: String) = runBlocking { container.artPicks.set(key, kind, picture) }
    private val chronoKey = GameEntity.keyOf("snes", "Chrono Trigger (USA).sfc")

    private fun console(name: String, waitFor: String, view: GameView, system: String = "snes", onGame: (String) -> Unit = {}, onShop: () -> Unit = {}) {
        runBlocking { container.settings.updatePrefs { it.copy(gameView = view) }; container.settings.settings.first { it.prefs.gameView == view } }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        shoot(name, waitFor) {
            CompositionLocalProvider(
                com.vincitikus.brekitt.ui.components.LocalPad provides pad, androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch,
            ) { com.vincitikus.brekitt.ui.console.ConsoleScreen(system, {}, onGame, onShop, {}) }
        }
    }

    private val pad = kotlinx.coroutines.flow.MutableSharedFlow<com.vincitikus.brekitt.ui.components.PadButton>(extraBufferCapacity = 8)
    private fun press(button: com.vincitikus.brekitt.ui.components.PadButton) { pad.tryEmit(button); compose.waitForIdle() }
    private fun press(key: androidx.compose.ui.input.key.Key) { compose.onRoot().performKeyInput { pressKey(key) }; compose.waitForIdle() }
    private fun focusedTexts() = compose.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().flatMap { node ->
        node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty()
    }

    @Test fun homeConsoleList() {
        homeWith(HomeLayout.ConsoleList)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        var opened: String? = null
        shoot("30-console-list", "Edit Console") {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch) { HomeScreen({ opened = it }, { opened = "all" }, {}, {}, {}, {}) }
        }
        val systems = container.library.library.value!!.systems
        compose.waitUntil(5_000) { systems.first().name in focusedTexts() }
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        org.junit.Assert.assertEquals(systems[1].slug, opened)
        // Going round: All Games comes before the first console.
        repeat(2) { press(androidx.compose.ui.input.key.Key.DirectionUp) }
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        org.junit.Assert.assertEquals("all", opened)
    }

    @Config(qualifiers = "w640dp-h360dp-xhdpi")
    @Test fun homeConsoleListSmall() { homeWith(HomeLayout.ConsoleList); shoot("30-console-list-small", "Edit Console") { HomeScreen({}, {}, {}, {}, {}, {}) } }

    /** Tall and narrow, as a phone is held. */
    @Config(qualifiers = "w400dp-h850dp-xhdpi")
    @Test fun homeConsoleListPhone() { homeWith(HomeLayout.ConsoleList); shoot("30-console-list-phone", "Edit Console") { HomeScreen({}, {}, {}, {}, {}, {}) } }

    /** An opened console starts on its first game, with the shop above it, and shows nothing that is not installed. */
    @Test fun consoleTitles() {
        installSnes()
        pick(com.vincitikus.brekitt.data.art.ArtKey.game(chronoKey), ArtKind.Background, picture("hills"))
        var shop = false
        var page: String? = null
        console("31-console-titles", "4 Installed", GameView.Titles, onGame = { page = it }) { shop = true }
        compose.waitUntil(5_000) { "Chrono Trigger" in focusedTexts() }
        // Right stays where it is, L3 opens the page of the game in the middle.
        press(androidx.compose.ui.input.key.Key.DirectionRight)
        org.junit.Assert.assertNull(page)
        press(com.vincitikus.brekitt.ui.components.PadButton.L3)
        org.junit.Assert.assertEquals(chronoKey, page)
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        org.junit.Assert.assertTrue("Shop" in focusedTexts())
        save("31-console-titles-shop")
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        org.junit.Assert.assertTrue(shop)
        repeat(9) { press(androidx.compose.ui.input.key.Key.DirectionDown) }
        org.junit.Assert.assertTrue("Super Metroid" in focusedTexts())
        save("31-console-titles-last")
    }

    @Test fun consoleCovers() {
        installSnes()
        console("32-console-covers", "Super Metroid", GameView.Covers)
        compose.waitUntil(5_000) { "Chrono Trigger" in focusedTexts() }
        compose.onNodeWithText("Shop").assertExists()
        save("32-console-covers")
    }

    @Test fun consoleCartridges() {
        installSnes()
        listOf("Chrono Trigger (USA).sfc", "Super Mario World (USA).sfc").forEach { pick(com.vincitikus.brekitt.data.art.ArtKey.game(GameEntity.keyOf("snes", it)), ArtKind.Cartridge, picture("cart", cartridge = true)) }
        var page: String? = null
        console("33-console-cartridges", "Super Metroid", GameView.Cartridges, onGame = { page = it })
        save("33-console-cartridges")
        compose.waitUntil(5_000) { "Chrono Trigger" in focusedTexts() }
        press(com.vincitikus.brekitt.ui.components.PadButton.L3)
        org.junit.Assert.assertEquals(chronoKey, page)
    }

    /** A picture of only the sticker lies on the drawn cartridge, whole, and one of the cartridge itself stays as it is. */
    @Test fun consoleStickers() {
        install("gba", "Metroid Fusion (USA).gba", "Golden Sun (Europe) (En,Fr,De,Es,It).gba")
        val sticker = File(roms.root, "sticker.png").apply {
            val bitmap = Bitmap.createBitmap(388, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2F8F5B.toInt()) }
            android.graphics.Canvas(bitmap).drawRect(20f, 20f, 368f, 180f, android.graphics.Paint().apply { color = 0xFFE0B040.toInt() })
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        pick(com.vincitikus.brekitt.data.art.ArtKey.game(GameEntity.keyOf("gba", "Metroid Fusion (USA).gba")), ArtKind.Cartridge, sticker.path)
        console("33-console-stickers", "Metroid Fusion", GameView.Cartridges, system = "gba")
        save("33-console-stickers")
    }

    /** A game without a picture of its cartridge goes on a picture of a real one, when that can be had. */
    @Test fun consoleRealCartridge() {
        install("gba", "Metroid Fusion (USA).gba")
        val real = com.vincitikus.brekitt.ui.console.Cartridge.GameBoyAdvance.real!!
        launchBoxPictures[real.url.substringAfterLast('/')] = File(roms.root, "real.png").apply {
            outputStream().use { Bitmap.createBitmap(1000, 574, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFF00FF.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        console("33-console-real", "Metroid Fusion", GameView.Cartridges, system = "gba")
        val drawn = compose.onRoot().captureToImage().asAndroidBitmap()
        check((0 until drawn.width step 4).any { x -> (0 until drawn.height step 4).any { y -> drawn.getPixel(x, y) == 0xFFFF00FF.toInt() } }) { "The real cartridge does not show" }
        save("33-console-real")
    }

    /** Every built-in cartridge, card, disc, disk and tape with art on it. */
    @Test fun everyCartridge() {
        val art = picture("hills")
        shoot("37-every-cartridge", "Lynx") {
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(12)) {
                items(com.vincitikus.brekitt.ui.console.Cartridge.entries.size) { at ->
                    val one = com.vincitikus.brekitt.ui.console.Cartridge.entries[at]
                    val game = com.vincitikus.brekitt.data.library.LibraryGame(one.name, "", "", one.name, one.name, "a.bin", art, 0, emptyList(), emptyList(), null, false, emptyList(), false)
                    com.vincitikus.brekitt.ui.console.CartridgePicture(one, game, Modifier.padding(8.dp))
                }
            }
        }
        save("37-every-cartridge")
    }

    /** With nothing installed the shop is the only card, and it is selected. */
    @Test fun consoleWithNothingInstalled() {
        console("34-console-empty", "0 Installed", GameView.Titles, system = "n64")
        compose.waitUntil(5_000) { "Shop" in focusedTexts() }
        save("34-console-empty")
    }

    /** Select opens the menu of the card it was pressed on, in every layout. */
    private fun selectMenu(layout: HomeLayout, expected: String) {
        installSnes()
        homeWith(layout)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        shoot("35-select-$layout", if (layout == HomeLayout.Carousel) "Edit Console" else "All Games") {
            CompositionLocalProvider(
                com.vincitikus.brekitt.ui.components.LocalPad provides pad, androidx.compose.ui.platform.LocalInputModeManager provides WithoutTouch,
            ) { HomeScreen({}, {}, {}, {}, {}, {}) }
        }
        compose.waitUntil(5_000) { focusedTexts().isNotEmpty() }
        // The grid starts on All Games, which has no menu.
        if (layout == HomeLayout.Grid) press(androidx.compose.ui.input.key.Key.DirectionRight)
        press(com.vincitikus.brekitt.ui.components.PadButton.Select)
        shootPopup("35-select-$layout-menu", "Edit Art")
        compose.onNode(inPopup(expected)).assertExists()
        press(com.vincitikus.brekitt.ui.components.PadButton.Select)
        compose.onNode(inPopup("Edit Art")).assertDoesNotExist()
    }

    @Test fun selectInCarousel() = selectMenu(HomeLayout.Carousel, "Console Settings")
    @Test fun selectInGrid() = selectMenu(HomeLayout.Grid, "Console Settings")
    @Test fun selectInContinue() = selectMenu(HomeLayout.Continue, "Game Info")
    @Test fun selectInSideList() = selectMenu(HomeLayout.SideList, "Console Settings")
    @Test fun selectInConsoleList() = selectMenu(HomeLayout.ConsoleList, "Refresh This Console")

    /** The menu of a game marks it as a favorite, and changes and restores its pictures. */
    @Test fun gameMenu() {
        installSnes()
        val own = com.vincitikus.brekitt.data.art.ArtKey.game(chronoKey)
        pick(own, ArtKind.Background, picture("hills"))
        pick(own, ArtKind.Cartridge, picture("cart", cartridge = true))
        console("36-game", "4 Installed", GameView.Titles)
        press(com.vincitikus.brekitt.ui.components.PadButton.Select)
        shootPopup("36-game-menu", "Add To Favorites")
        compose.onNode(inPopup("Add To Favorites")).performClick()
        compose.waitUntil(5_000) { chronoKey in container.library.favorites.value }
        compose.onNode(inPopup("Edit Art")).performClick()
        shootPopup("36-game-art", "LaunchBox")
        compose.onNode(inPopup("ScreenScraper")).assertDoesNotExist()
        compose.onNode(inPopup("Get Art")).performClick()
        shootPopup("36-game-get-art", "A Folder On This Device")
        press(com.vincitikus.brekitt.ui.components.PadButton.R1)
        compose.onNode(inPopup("SteamGridDB")).performClick()
        // There is no key yet, so it is asked for first.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("steamgriddb.com/profile", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun putOriginalsBack() {
        installSnes()
        val own = com.vincitikus.brekitt.data.art.ArtKey.game(chronoKey)
        pick(own, ArtKind.Background, picture("hills"))
        shootPopup("36-art-reset", "Put All Originals Back") {
            com.vincitikus.brekitt.ui.card.CardMenu(com.vincitikus.brekitt.ui.card.CardTarget.Game(container.library.library.value!!.byKey.getValue(chronoKey)), {}, {})
            androidx.compose.material3.Text("Put All Originals Back")
        }
        compose.onNode(inPopup("Edit Art")).performClick()
        compose.waitForIdle()
        compose.onNode(inPopup("Put All Originals Back")).performClick()
        compose.waitForIdle()
        compose.onNode(inPopup("Put Back")).performTouchInput { click() }
        compose.waitUntil(5_000) { container.artPicks.choices.value.map.isEmpty() }
    }

    @Test fun viewsPopup() {
        shootPopup("37-views", "Console List") { com.vincitikus.brekitt.ui.home.ViewsDialog({}, startOnGames = false) }
        compose.onNode(inPopup("Cartridges")).performClick()
        compose.waitUntil(5_000) { container.settings.current.prefs.gameView == GameView.Cartridges }
    }

    /** A pick in Views takes the selected item away; the same game is selected again once the popup is closed. */
    @Test fun aNewViewKeepsTheChosenGame() {
        installSnes()
        console("39-view-changed", "4 Installed", GameView.Titles) {}
        compose.waitUntil(5_000) { "Chrono Trigger" in focusedTexts() }
        press(androidx.compose.ui.input.key.Key.DirectionDown)
        val chosen = "Donkey Kong Country"
        for (view in listOf("Covers", "Titles")) {
            press(com.vincitikus.brekitt.ui.components.PadButton.X)
            compose.onNode(inPopup(view)).performClick()
            compose.waitUntil(5_000) { container.settings.current.gameView == GameView.valueOf(view) }
            compose.waitForIdle()
            press(com.vincitikus.brekitt.ui.components.PadButton.X)
            compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.isDialog()).fetchSemanticsNodes().isEmpty() }
            repeat(12) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
            org.junit.Assert.assertTrue("$view: ${focusedTexts()} instead of $chosen", chosen in focusedTexts())
        }
    }

    @Test fun wavesInEveryTheme() {
        val palettes = com.vincitikus.brekitt.data.settings.AppTheme.entries
        palettes.forEach { theme ->
            val painter = com.vincitikus.brekitt.ui.components.WavePainter()
            val start = System.nanoTime()
            val frame = painter.paint(theme.palette, jump = true).asAndroidBitmap()
            println("WAVES ${(System.nanoTime() - start) / 1e6} ms")
            // Light enough to be seen, dark enough to read on.
            val light = (0 until frame.width step 4).flatMap { x -> (0 until frame.height step 4).map { y -> androidx.core.graphics.ColorUtils.calculateLuminance(frame.getPixel(x, y)) } }
            org.junit.Assert.assertTrue("$theme ${light.average()}", light.average() in 0.005..0.2)
        }
    }
}
