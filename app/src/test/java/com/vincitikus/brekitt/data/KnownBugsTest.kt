package com.vincitikus.brekitt.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import com.vincitikus.brekitt.AppContainer
import com.vincitikus.brekitt.BrekittApp
import com.vincitikus.brekitt.data.bios.BiosFile
import com.vincitikus.brekitt.data.bios.BiosStorage
import com.vincitikus.brekitt.data.db.DownloadEntity
import com.vincitikus.brekitt.data.db.DownloadStatus
import com.vincitikus.brekitt.data.db.ShelfSort
import com.vincitikus.brekitt.data.download.DownloadRepository
import com.vincitikus.brekitt.data.download.DownloadRunner
import com.vincitikus.brekitt.data.download.DownloadWorker
import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.extras.ExtraFile
import com.vincitikus.brekitt.data.extras.ExtraKind
import com.vincitikus.brekitt.data.extras.ExtraStorage
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SourceAuth
import com.vincitikus.brekitt.data.model.SourceType
import com.vincitikus.brekitt.data.settings.AppSettings
import com.vincitikus.brekitt.data.settings.SecretCodec
import com.vincitikus.brekitt.data.settings.UserPrefs
import com.vincitikus.brekitt.data.updates.Installable
import com.vincitikus.brekitt.data.updates.Release
import com.vincitikus.brekitt.data.updates.ReleaseFile
import com.vincitikus.brekitt.data.updates.ReleaseSource
import com.vincitikus.brekitt.data.updates.Versions
import com.vincitikus.brekitt.ui.settings.resetApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * One test for each bug found by going through the whole app, so that none of them comes back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class KnownBugsTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var container: AppContainer
    private lateinit var runner: DownloadRunner
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private var answer: (RecordedRequest) -> MockResponse = { MockResponse.Builder().code(404).build() }
    private val roms get() = File(temp.root, "ROMs")
    private val dao get() = container.database.downloads()

    private object PlainText : SecretCodec {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String): String? = encoded
    }

    @Before fun setUp() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                return answer(request)
            }
        }
        server.start()
        val context = ApplicationProvider.getApplicationContext<Application>()
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().setExecutor { }.setTaskExecutor { }.build())
        }
        container = AppContainer(context, PlainText)
        val address = server.url("/").toString()
        container.settings.updatePrefs { UserPrefs(romRoot = roms.absolutePath, simultaneousDownloads = 2) }
        container.settings.updateSources {
            listOf(
                Source("romm", "RomM", SourceType.RomM, endpoints = listOf(address), auth = SourceAuth(token = "t")),
                Source("web", "Web", SourceType.Web, endpoints = listOf(address), priority = 1),
            )
        }
        withTimeout(10_000) { container.settings.settings.first { it.sources.size == 2 && it.romRoot == roms } }
        container.database.shelves().clear()
        dao.clearFinished()
        dao.observeAll().first().forEach { dao.delete(it.gameKey) }
        roms.mkdirs()
        runner = DownloadRunner(context, container, retryDelayMs = { 20 })
    }

    @After fun tearDown() = server.close()

    private fun file(path: String, text: String = "x") = File(roms, path).apply { parentFile!!.mkdirs(); writeText(text) }

    private fun item(name: String, source: String = "web", folder: Boolean = false, extract: Boolean = false, remote: String = "gba/$name") = DownloadEntity(
        gameKey = "gba/${name.lowercase()}", title = name, system = "gba", systemName = "GBA", cover = null, sourceId = source, remoteKey = remote,
        fileName = name, targetPath = RomStorage.target(container.settings.current, "gba", name).absolutePath, isFolder = folder, extract = extract,
        status = DownloadStatus.Queued, bytesTotal = 0,
    )

    private fun ok(bytes: ByteArray) = MockResponse.Builder().code(200).body(Buffer().write(bytes))

    private fun installed(system: String, name: String): Boolean = runBlocking {
        container.installed.refreshNow()
        container.installed.snapshot.value.has(system, name)
    }

    // ---- compressed Switch games ----

    private fun switchItem(name: String, extract: Boolean = false) =
        item(name, extract = extract).copy(system = "switch", targetPath = File(roms, "switch/$name").path)

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray = java.io.ByteArrayOutputStream().also { out ->
        java.util.zip.ZipOutputStream(out).use { zip -> files.forEach { (name, data) -> zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(data) } }
    }.toByteArray()

    private suspend fun fetch(item: DownloadEntity, bytes: ByteArray): DownloadEntity {
        answer = { ok(bytes).build() }
        dao.upsert(item)
        runner.run(dao.claimNext()!!)
        return dao.get(item.gameKey)!!.also { assertEquals(it.error, DownloadStatus.Completed, it.status) }
    }

    private fun names(path: String) = File(roms, path).list()!!.toSet()

    @Test fun aCompressedSwitchGameIsConvertedAfterItsDownload() = runBlocking {
        val game = SwitchFixtures.small()
        // The copy from before Brekitt converted games, which this download replaces.
        file("switch/Zelda.nsz")
        val done = fetch(switchItem("Zelda.nsz"), game.packed)
        assertEquals(setOf("Zelda.nsp"), names("switch"))
        assertArrayEquals(game.original, File(roms, "switch/Zelda.nsp").readBytes())
        assertTrue(installed("switch", "Zelda.nsz"))
        assertEquals("The list shows what was downloaded", game.packed.size.toLong(), done.bytesTotal)
    }

    @Test fun aCompressedSwitchGameInsideAZipIsConverted() = runBlocking {
        val game = SwitchFixtures.small()
        fetch(switchItem("Zelda.zip", extract = true), zip("Zelda [01007EF00011E000].nsz" to game.packed))
        assertEquals(setOf("Zelda.nsp"), names("switch"))
        assertArrayEquals(game.original, File(roms, "switch/Zelda.nsp").readBytes())
    }

    @Test fun everyCompressedFileOfAZippedGameIsConverted() = runBlocking {
        val (game, update) = SwitchFixtures.small(1) to SwitchFixtures.small(2, block = 14)
        fetch(switchItem("Zelda.zip", extract = true), zip("base.nsz" to game.packed, "update/v1.nsz" to update.packed, "dlc/one.nsp" to ByteArray(5)))
        assertEquals(setOf("base.nsp", "update", "dlc"), names("switch/Zelda"))
        assertEquals(setOf("v1.nsp"), names("switch/Zelda/update"))
        assertArrayEquals(game.original, File(roms, "switch/Zelda/base.nsp").readBytes())
        assertArrayEquals(update.original, File(roms, "switch/Zelda/update/v1.nsp").readBytes())
    }

    @Test fun aFileThatCannotBeConvertedIsKeptAsItCame() = runBlocking {
        val done = fetch(switchItem("Odd.nsz"), "not a game".toByteArray())
        assertEquals("not a game", File(roms, "switch/Odd.nsz").readText())
        assertEquals(setOf("Odd.nsz"), names("switch"))
        assertEquals(ApplicationProvider.getApplicationContext<Application>().getString(com.vincitikus.brekitt.R.string.status_kept_compressed), done.error)
    }

    @Test fun aConvertedUpdateCountsAsDownloaded() = runBlocking {
        val update = SwitchFixtures.small()
        val settings = container.settings.current
        val extra = ExtraFile(ExtraKind.Update, "web", 5, "update.nsz", update.packed.size.toLong(), "switch", "Zelda", "Zelda", null)
        file("switch/Zelda.nsp")
        val target = ExtraStorage.target(settings, extra)
        fetch(item("update.nsz").copy(gameKey = extra.downloadKey, system = "switch", targetPath = target.path), update.packed)
        assertEquals(setOf("update.nsp"), names("switch/Zelda/update"))
        assertTrue(ExtraStorage.isInstalled(settings, extra))
        assertEquals(File(target.parentFile, "update.nsp"), ExtraStorage.find(settings, extra, emptyList()))
    }

    // ---- games on the device ----

    /** The older version goes only when the new one is here, and its save comes along. */
    @Test fun anUpdateReplacesTheOlderVersionAndKeepsItsSave() = runBlocking {
        val old = file("gba/Game (USA).gba", "old")
        file("gba/Game (USA).sav", "save")
        val new = item("Game (USA) (Rev 1).gba")
        container.settings.updatePrefs { it.copy(replacing = mapOf(new.gameKey to old.path)) }
        withTimeout(10_000) { container.settings.settings.first { it.prefs.replacing.isNotEmpty() } }
        dao.upsert(new)
        answer = { MockResponse.Builder().code(404).build() }
        runner.run(new)
        assertTrue("kept while the new one is missing", old.exists())
        answer = { ok("new game".toByteArray()).build() }
        runner.run(new)
        assertFalse(old.exists())
        assertEquals("new game", File(roms, "gba/Game (USA) (Rev 1).gba").readText())
        assertEquals("save", File(roms, "gba/Game (USA) (Rev 1).sav").readText())
        assertTrue(File(roms, "gba/Game (USA).sav").exists())
        assertTrue(container.settings.current.prefs.replacing.isEmpty())
    }

    @Test fun updatesAndDlcMoveToTheNewVersionOfTheirGame() = runBlocking {
        val old = file("gba/Game (USA).gba", "old")
        file("gba/Game (USA)/dlc/Pack.gba", "pack")
        val new = item("Game (USA) (Rev 1).gba")
        container.settings.updatePrefs { it.copy(replacing = mapOf(new.gameKey to old.path)) }
        withTimeout(10_000) { container.settings.settings.first { it.prefs.replacing.isNotEmpty() } }
        dao.upsert(new)
        answer = { ok("new game".toByteArray()).build() }
        runner.run(new)
        assertFalse(old.exists())
        assertEquals("pack", File(roms, "gba/Game (USA) (Rev 1)/dlc/Pack.gba").readText())
        assertEquals(setOf("Game (USA) (Rev 1).gba", "Game (USA) (Rev 1)"), File(roms, "gba").list()!!.toSet())
    }

    @Test fun aSaveFileBesideADeletedGameIsNotTheGame() {
        file("gba/Game.sav")
        assertNull(RomStorage.findInstalled(container.settings.current, "gba", "Game.gba"))
    }

    @Test fun gamesStillCountUnderAnyOtherGameEnding() {
        listOf("chd", "zar", "iso", "7z", "m3u").forEach { ending ->
            file("psx/Other $ending.$ending")
            assertEquals("Other $ending.$ending", RomStorage.findInstalled(container.settings.current, "psx", "Other $ending.zip")?.name)
            assertTrue(ending, installed("psx", "Other $ending.zip"))
        }
        listOf("sav", "srm", "state", "state1", "png", "txt").forEach { file("gba/Only Saves.$it") }
        assertFalse(installed("gba", "Only Saves.gba"))
    }

    @Test fun aGameWhoseNameAnSdCardRefusesIsStillInstalledAfterItsDownload() {
        val name = "Zelda: Minish Cap.gba"
        file("gba/" + RomStorage.safeName(name))
        assertTrue(installed("gba", name))
    }

    @Test fun aGameUnpackedToAFolderWithAVersionInItsNameIsInstalled() {
        file("psx/Game v1.0/disc.cue")
        assertTrue(installed("psx", "Game v1.0.zip"))
    }

    @Test fun volumeOneIsNotVolumeTwo() {
        file("psx/Vol.1/disc.cue")
        assertNull(RomStorage.findInstalled(container.settings.current, "psx", "Vol.2"))
    }

    // ---- downloads ----

    @Test fun cancellingADownloadNeverDeletesTheGameThatWasThere() = runBlocking {
        val save = file("gba/Folder Game/save.dat", "my save")
        val item = item("Folder Game", source = "romm", folder = true, remote = "7")
        answer = { request ->
            if (request.url.encodedPath.startsWith("/api/roms")) {
                runBlocking { dao.setStatus(item.gameKey, DownloadStatus.Cancelled) }
                MockResponse.Builder().code(500).build()
            } else ok("{}".toByteArray()).build()
        }
        dao.upsert(item)
        runner.run(dao.claimNext()!!)
        assertTrue("the installed game is gone: ${File(roms, "gba").list()?.toList()}", save.exists())
    }

    @Test fun aNewCopyOfAFolderGameKeepsTheSavesInTheFolder() = runBlocking {
        val save = file("gba/Folder Game/saves/save.dat", "my save")
        file("gba/Folder Game/a.bin", "old")
        answer = {
            val path = it.url.encodedPath
            when {
                path.contains("/content/") -> ok("new a".toByteArray()).build()
                path.startsWith("/api/roms/7") -> ok(
                    """{"full_path":"roms/gba/Folder Game","files":[{"id":1,"file_name":"a.bin","file_path":"roms/gba/Folder Game","file_size_bytes":5},
                       {"id":2,"file_name":"b.bin","file_path":"roms/gba/Folder Game","file_size_bytes":5}]}""".toByteArray(),
                ).build()
                else -> ok("{}".toByteArray()).build()
            }
        }
        val item = item("Folder Game", source = "romm", folder = true, remote = "7")
        dao.upsert(item)
        runner.run(dao.claimNext()!!)
        assertEquals(dao.get(item.gameKey)!!.error, DownloadStatus.Completed, dao.get(item.gameKey)!!.status)
        assertEquals("my save", save.readText())
        assertEquals("new a", File(roms, "gba/Folder Game/a.bin").readText())
        assertEquals(listOf("Folder Game"), File(roms, "gba").list()!!.toList())
    }

    @Test fun aFailedDownloadNeverHidesTheGameThatWasThere() = runBlocking {
        val save = file("gba/Folder Game/save.dat", "my save")
        answer = { if (it.url.encodedPath.startsWith("/api/roms")) MockResponse.Builder().code(403).build() else ok("{}".toByteArray()).build() }
        dao.upsert(item("Folder Game", source = "romm", folder = true, remote = "7"))
        runner.run(dao.claimNext()!!)
        assertTrue("the installed game is gone: ${File(roms, "gba").list()?.toList()}", save.exists())
    }

    @Test fun aBrokenArchiveIsNotDownloadedFourTimes() = runBlocking {
        answer = { ok(ByteArray(50_000) { 5 }).build() }
        val item = item("Broken.zip", extract = true)
        dao.upsert(item)
        runner.run(dao.claimNext()!!)
        assertEquals(DownloadStatus.Failed, dao.get(item.gameKey)!!.status)
        assertEquals(1, requests.count { it.url.encodedPath.endsWith("Broken.zip") })
    }

    @Test fun clearingTheListDeletesWhatAFailedDownloadLeft() = runBlocking {
        val item = item("Game.gba").copy(status = DownloadStatus.Failed)
        val part = DownloadRepository.partFile(item).apply { parentFile!!.mkdirs(); writeText("half") }
        dao.upsert(item)
        container.downloads.clearFinished()
        assertFalse(part.exists())
    }

    @Test fun aDownloadStartedAgainRightAfterACancelIsNotRunTwice() = runBlocking {
        answer = { ok(ByteArray(600_000)).throttleBody(20_000, 100, TimeUnit.MILLISECONDS).build() }
        val item = item("Game.gba")
        dao.upsert(item)
        val first = async(Dispatchers.IO) { runner.run(dao.claimNext()!!) }
        withTimeout(10_000) { while (requests.none { it.url.encodedPath.endsWith("Game.gba") }) delay(20) }
        container.downloads.cancel(item.gameKey)
        container.downloads.retry(item.gameKey)
        val again = dao.claimNext()
        val twice = again != null && DownloadRunner.holds(item.gameKey)
        dao.setStatus(item.gameKey, DownloadStatus.Cancelled)
        first.await()
        assertFalse("the same download was handed out while it was still running", twice)
    }

    @Test fun aCancelInTheLastMomentCounts() = runBlocking {
        val item = item("Game.gba")
        answer = {
            if (it.url.encodedPath.endsWith("Game.gba")) runBlocking { dao.setStatus(item.gameKey, DownloadStatus.Cancelled) }
            ok(ByteArray(1000)).build()
        }
        dao.upsert(item)
        runner.run(dao.claimNext()!!)
        assertEquals(DownloadStatus.Cancelled, dao.get(item.gameKey)!!.status)
    }

    // ---- folders ----

    @Test fun biosAndUpdatesHaveAPlaceWhenTheGamesAreAtTheRootOfACard() {
        val card = "/storage/1234-ABCD"
        val settings = AppSettings(UserPrefs(romRoot = card), emptyList())
        assertTrue(settings.biosRoot.path, settings.biosRoot.path.startsWith("$card/"))
        assertTrue(ExtraStorage.systemDir(settings, "switch").path, ExtraStorage.systemDir(settings, "switch").path.startsWith("$card/"))
    }

    @Test fun aPs3GameWithoutADiscFileKeepsItsFolder() {
        val staging = File(roms, "Game.staging")
        File(staging, "Game/PS3_GAME/USRDIR/EBOOT.BIN").apply { parentFile!!.mkdirs(); writeText("x") }
        File(staging, "Game/PS3_GAME/PARAM.SFO").writeText("x")
        val target = RomStorage.installExtracted(staging, File(roms, "ps3").apply { mkdirs() }, "Game")
        assertTrue(target.walkTopDown().joinToString { it.relativeTo(target).path }, File(target, "PS3_GAME/USRDIR/EBOOT.BIN").exists())
    }

    @Test fun twoUpdatesWithTheSameFileNameAreTwoFiles() {
        fun extra(id: Long) = ExtraFile(ExtraKind.Dlc, "romm", id, "dlc.nsp", 5, "switch", "Game", "Game", null)
        val settings = container.settings.current
        val files = ExtraStorage.withOwnNames(listOf(extra(2), extra(1)))
        assertEquals(listOf("dlc (2).nsp", "dlc.nsp"), files.map { ExtraStorage.target(settings, it).name })
        // Another one later leaves the first two where they are.
        assertEquals(listOf("dlc.nsp", "dlc (2).nsp", "dlc (3).nsp"), ExtraStorage.withOwnNames(listOf(extra(1), extra(2), extra(3))).map { it.savedAs })
    }

    @Test fun aBiosFileFromAWebServerThatRoundsSizesIsInstalled() {
        // 70,000 bytes are listed as "68K", which the app reads as 69,632.
        val file = BiosFile("web", "psx", "scph5501.bin", "bios/psx/scph5501.bin", com.vincitikus.brekitt.data.source.WebSource.parseSize("2026-12-28 16:11   68K"))
        BiosStorage.target(container.settings.current, "psx", "scph5501.bin").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(70_000)) }
        assertTrue(BiosStorage.isInstalled(container.settings.current, file))
    }

    // ---- library ----

    @Test fun aSourceAddedDuringASyncIsReadToo() = runBlocking {
        answer = {
            if (it.url.encodedPath.startsWith("/api/platforms")) ok("[]".toByteArray()).headersDelay(1500, TimeUnit.MILLISECONDS).build()
            else ok("<html><body><pre></pre></body></html>".toByteArray()).build()
        }
        container.sync.start(onlySource = "romm")
        withTimeout(10_000) { container.sync.state.first { it.running } }
        container.settings.saveSource(Source("new", "New", SourceType.Web, endpoints = listOf(server.url("/new/").toString()), priority = 2))
        container.sync.start(onlySource = "new")
        withTimeout(20_000) { container.sync.state.first { !it.running } }
        delay(1500)
        assertTrue("the new source was never asked", requests.any { it.url.encodedPath.startsWith("/new/") })
    }

    /** Such a game showed neither Installed nor Play. */
    @Test fun aGameInAnAddedFolderOnTheDeviceCanBePlayed() = runBlocking {
        val game = temp.newFolder("Mine", "gba").resolve("Own Game.gba").apply { writeText("x") }
        container.settings.saveSource(Source("mine", "Mine", SourceType.Local, path = game.parentFile!!.parent!!, priority = 3))
        container.sync.run(onlySource = "mine")
        val found = withTimeout(10_000) { container.library.library.first { it?.byKey?.containsKey("gba/own game.gba") == true } }!!.byKey.getValue("gba/own game.gba")
        val badges = com.vincitikus.brekitt.data.library.GameBadges(container.installed.snapshot.value)
        assertTrue(badges.isInstalled(found))
        assertFalse("the app would delete it from the user's own folder", badges.isInRomFolder(found))
        assertEquals(game, found.fileHere(container.settings.current))
    }

    /** On a device the sync that followed the save found no such source, and its games only came with the next one. */
    @Test fun aSavedSourceIsKnownAtOnce() = runBlocking {
        repeat(30) { n ->
            container.settings.saveSource(Source("s$n", "S$n", SourceType.Web, endpoints = listOf("http://localhost/$n"), priority = n))
            assertTrue("source $n is not known yet", container.settings.current.source("s$n") != null)
        }
    }

    @Test fun aSyncKeepsTheOrderAndTheGamesTheUserGaveACollectionShelf() = runBlocking {
        container.shelves.mirrorCollections("romm", mapOf("c1" to ("Best" to listOf("a", "b"))))
        val shelf = container.shelves.all().single()
        container.shelves.save(shelf.copy(sort = ShelfSort.Manual, manual = listOf("mine", "b", "a")))
        container.shelves.mirrorCollections("romm", mapOf("c1" to ("Best" to listOf("a", "b"))))
        assertEquals(listOf("mine", "b", "a"), container.shelves.all().single().manual)
    }

    @Test fun aCollectionShelfFollowsTheServerWhereTheUserChangedNothing() = runBlocking {
        fun server(vararg keys: String) = runBlocking { container.shelves.mirrorCollections("romm", mapOf("c1" to ("Best" to keys.toList()))) }
        suspend fun shelf() = container.shelves.all().single()
        server("a", "b")
        server("b", "c", "a")
        assertEquals(listOf("b", "c", "a"), shelf().manual)
        container.shelves.save(shelf().copy(manual = listOf("mine", "a", "b"), excluded = setOf("c")))
        server("b", "c", "d")
        assertEquals(listOf("mine", "b", "d"), shelf().manual)
    }

    // ---- updates and emulators ----

    @Test fun anEmulatorAddedByItsAddressCanBeFetched() = runBlocking {
        answer = { ok(ByteArray(1000)).build() }
        container.installer.add(ReleaseSource("owner", "project"))
        withTimeout(10_000) { container.settings.settings.first { it.prefs.addedApps.isNotEmpty() } }
        val file = ReleaseFile("app.apk", server.url("/app.apk").toString(), 0)
        assertTrue(container.installer.install(container.settings.current.prefs.addedApps.single(), Release("v1", false, listOf(file)), file))
    }

    @Test fun theNextTestVersionAndTheFinalOneAreNewer() {
        assertTrue(Versions.isNewer("v0.6.0-beta2", "0.6.0-beta1"))
        assertTrue(Versions.isNewer("v0.6.0", "0.6.0-beta2"))
    }

    @Test fun installingASecondEmulatorLeavesTheFirstOnesInstallerAlone() = runBlocking {
        answer = {
            if (it.url.encodedPath.endsWith("one.apk")) ok(ByteArray(200_000)).throttleBody(20_000, 100, TimeUnit.MILLISECONDS).build() else ok(ByteArray(1000)).build()
        }
        fun app(id: String) = Installable(id, id, ReleaseSource("o", id))
        fun apk(name: String) = ReleaseFile("$name.apk", server.url("/$name.apk").toString(), 0)
        val installers = File(container.context.cacheDir, "installers")
        val first = async(Dispatchers.IO) { container.installer.install(app("one"), Release("v1", false, listOf(apk("one"))), apk("one")) }
        withTimeout(10_000) { while (!File(installers, "one.apk").exists()) delay(20) }
        launch(Dispatchers.IO) { container.installer.install(app("two"), Release("v1", false, listOf(apk("two"))), apk("two")) }.join()
        first.await()
        assertTrue("one.apk is gone: ${installers.list()?.toList()}", File(installers, "one.apk").exists())
    }

    // ---- settings ----

    @Test fun eraseEverythingErasesPlayTimesAndBiosListsToo() = runBlocking {
        container.playTimes.started("gba/x", now = 0)
        container.playTimes.returned(now = 600_000)
        container.bios.replace("romm", listOf(BiosFile("romm", "psx", "a.bin", "1", 5)))
        resetApp(container)
        assertEquals(emptyMap<String, Any>(), container.playTimes.played.value)
        assertEquals(emptyList<BiosFile>(), container.bios.files.value)
    }

    // ---- found by reading the code, then proven ----

    private fun withChips(vararg abis: String, check: () -> Unit) {
        val before = android.os.Build.SUPPORTED_ABIS
        org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "SUPPORTED_ABIS", abis)
        try { check() } finally { org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "SUPPORTED_ABIS", before) }
    }

    private fun release(vararg names: String) = Release("v1", false, names.map { ReleaseFile(it, "https://example.org/$it", 1) })

    @Test fun eachDeviceGetsTheInstallerForItsOwnChip() {
        val all = release("emu-x86_64.apk", "emu-x86.apk", "emu-arm64-v8a.apk", "emu-armeabi-v7a.apk")
        withChips("arm64-v8a", "armeabi-v7a", "armeabi") { assertEquals("emu-arm64-v8a.apk", all.installer()?.name) }
        withChips("armeabi-v7a", "armeabi") { assertEquals("emu-armeabi-v7a.apk", all.installer()?.name) }
        withChips("x86_64", "x86") { assertEquals("emu-x86_64.apk", all.installer()?.name) }
        withChips("x86") { assertEquals("emu-x86.apk", all.installer()?.name) }
        withChips("armeabi-v7a", "armeabi") { assertEquals("emu-universal.apk", release("emu-arm64-v8a.apk", "emu-universal.apk").installer()?.name) }
        // The kind picked before is only taken again while it fits.
        withChips("armeabi-v7a", "armeabi") { assertEquals("emu-armeabi-v7a.apk", all.installer(Release.kindOf("emu-arm64-v8a.apk"))?.name) }
    }

    @Test fun retroArchForA32BitDeviceIsThe32BitOne() {
        val source = com.vincitikus.brekitt.data.updates.AppInstaller.Known.first { it.id == "retroarch" }.source!!
            .copy(site = server.url("/").toString())
        answer = { ok("""[{"tag_name":"v1.22.0","prerelease":false,"draft":false,"assets":[]}]""".toByteArray()).build() }
        fun name() = runBlocking { com.vincitikus.brekitt.data.updates.ReleaseFeed(container.httpClient).latest(source, false)!!.installer()!!.name }
        withChips("arm64-v8a", "armeabi-v7a") { assertEquals("RetroArch_aarch64.apk", name()) }
        withChips("x86_64", "x86") { assertEquals("RetroArch_aarch64.apk", name()) }
        withChips("armeabi-v7a", "armeabi") { assertEquals("RetroArch_ra32.apk", name()) }
    }

    @Test fun pressingDownloadTwiceLooksIntoTheArchiveOnce() {
        answer = {
            when (it.url.encodedPath) {
                "/" -> ok("""<html><pre><a href="gba/">gba/</a> -</pre></html>""".toByteArray()).build()
                "/gba/" -> ok("""<html><pre><a href="Packed.zip">Packed.zip</a> 5000</pre></html>""".toByteArray()).build()
                "/gba/Packed.zip" -> MockResponse.Builder().code(404).headersDelay(1500, TimeUnit.MILLISECONDS).build()
                else -> MockResponse.Builder().code(404).build()
            }
        }
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        fun until(what: String, met: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!met()) {
                assertTrue("waited in vain: $what", System.currentTimeMillis() < end)
                looper.idle()
                Thread.sleep(20)
            }
        }
        runBlocking { container.sync.run(onlySource = "web") }
        val game = runBlocking { withTimeout(10_000) { container.library.library.first { it?.games?.isNotEmpty() == true } } }!!.games.single()
        val page = com.vincitikus.brekitt.ui.detail.GameDetailViewModel(container, game.key)
        val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Default)
        scope.launch { page.ui.collect { } }
        until("the page") { page.ui.value.game != null }
        page.download("no")
        page.download("no")
        until("the question") { page.unzipQuestion.value != null }
        page.answerUnzip(null, "no")
        val end = System.currentTimeMillis() + 2500
        while (System.currentTimeMillis() < end) { looper.idle(); Thread.sleep(20) }
        assertNull("asked again after the answer", page.unzipQuestion.value)
        assertEquals(1, requests.count { it.url.encodedPath == "/gba/Packed.zip" })
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    @Test fun aSourceSwitchedOnIsRead() = runBlocking {
        answer = { ok("<html><body><pre></pre></body></html>".toByteArray()).build() }
        val source = Source("off", "Off", SourceType.Web, endpoints = listOf(server.url("/off/").toString()), priority = 3, enabled = false)
        container.settings.saveSource(source)
        com.vincitikus.brekitt.ui.sources.switchSource(container, source, true)
        delay(3000)
        assertTrue("never asked", requests.any { it.url.encodedPath.startsWith("/off/") })
    }

    @Test fun archivesWithNamesAnSdCardRefusesAreUnpackedUnderCleanNames() {
        val zip = File(temp.root, "a.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(java.util.zip.ZipEntry("Who? What: Game/disc*1.bin")); out.write(1); out.closeEntry()
        }
        val seven = File(temp.root, "a.7z")
        org.apache.commons.compress.archivers.sevenz.SevenZOutputFile(seven).use { out ->
            out.putArchiveEntry(out.createArchiveEntry(File("x"), "Who? What: Game/disc*1.bin")); out.write(byteArrayOf(1)); out.closeArchiveEntry()
        }
        listOf(zip, seven).forEach { archive ->
            val into = File(temp.root, archive.name + ".out")
            com.vincitikus.brekitt.data.download.Archives.extract(archive, into) { }
            assertEquals(listOf("Who_ What_ Game/disc_1.bin"), into.walk().filter { it.isFile }.map { it.relativeTo(into).path }.toList())
        }
    }

    @Test fun aFolderGameContinuesWithoutFetchingFinishedSubfoldersAgain() = runBlocking {
        var failures = 1
        answer = {
            when (it.url.encodedPath) {
                "/gba/Folder/" -> ok("""<pre><a href="data/">data/</a> -
                    <a href="z.bin">z.bin</a> 3</pre>""".toByteArray()).build()
                "/gba/Folder/data/" -> ok("""<pre><a href="a.bin">a.bin</a> 3</pre>""".toByteArray()).build()
                "/gba/Folder/z.bin" -> if (failures-- > 0) MockResponse.Builder().code(503).build() else ok("zzz".toByteArray()).build()
                else -> ok("aaa".toByteArray()).build()
            }
        }
        val item = item("Folder", folder = true)
        dao.upsert(item)
        runner.run(dao.claimNext()!!)
        assertEquals(DownloadStatus.Completed, dao.get(item.gameKey)!!.status)
        assertEquals(1, requests.count { it.url.encodedPath == "/gba/Folder/data/a.bin" })
        assertEquals(listOf("data/a.bin", "z.bin"), File(roms, "gba/Folder").let { f -> f.walk().filter { it.isFile }.map { it.relativeTo(f).path }.sorted().toList() })
    }

    @Test fun aFolderGameWithoutRoomIsNotStarted() = runBlocking {
        answer = {
            when (it.url.encodedPath) {
                "/gba/Huge/" -> ok("""<pre><a href="a.bin">a.bin</a> 3
                    <a href="b.bin">b.bin</a> 900T</pre>""".toByteArray()).build()
                else -> ok("aaa".toByteArray()).build()
            }
        }
        val item = item("Huge", folder = true)
        dao.upsert(item)
        runner.run(dao.claimNext()!!)
        assertEquals(DownloadStatus.Failed, dao.get(item.gameKey)!!.status)
        assertTrue(dao.get(item.gameKey)!!.error!!, dao.get(item.gameKey)!!.error!!.startsWith("Not enough free space"))
        assertEquals(0, requests.count { it.url.encodedPath.endsWith(".bin") })
    }

    @Test fun anFtpTransferTheServerBreaksOffIsAnError() {
        // A server that says no sizes, sends part of a file and reports that it had to stop.
        java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1")).use { listener ->
            val serve = Thread {
                runCatching {
                    listener.accept().use { control ->
                        val lines = control.getInputStream().bufferedReader()
                        fun say(text: String) = control.getOutputStream().write((text + "\r\n").toByteArray())
                        var data: java.net.ServerSocket? = null
                        say("220 ready")
                        while (true) {
                            val line = lines.readLine() ?: break
                            when (line.substringBefore(' ').uppercase()) {
                                "USER" -> say("331 password")
                                "PASS" -> say("230 in")
                                "TYPE", "CWD" -> say("250 ok")
                                "PASV" -> {
                                    data = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
                                    say("227 Entering Passive Mode (127,0,0,1,${data.localPort / 256},${data.localPort % 256})")
                                }
                                "RETR" -> {
                                    say("150 here it comes")
                                    data!!.accept().use { it.getOutputStream().write(ByteArray(1000)) }
                                    say(if (line.endsWith("whole.bin")) "226 done" else "426 transfer aborted")
                                }
                                else -> say("502 no")
                            }
                        }
                    }
                }
            }.apply { isDaemon = true; start() }
            val source = Source("f", "F", SourceType.Ftp)
            com.vincitikus.brekitt.data.source.FtpSource(source, "127.0.0.1:${listener.localPort}", 5000).use { ftp ->
                assertEquals(1000, ftp.open("whole.bin").use { it.input.readBytes().size })
                assertTrue("a cut-off file passed as whole", runCatching { ftp.open("cut.bin").use { it.input.readBytes() } }.exceptionOrNull() is java.io.IOException)
            }
            serve.interrupt()
        }
    }

    @Test fun aServerThatMovesFromHttpToHttpsStillGetsTheSignIn() {
        val certificate = okhttp3.tls.HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverSide = okhttp3.tls.HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientSide = okhttp3.tls.HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        MockWebServer().use { secure ->
            secure.useHttps(serverSide.sslSocketFactory())
            secure.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) =
                    if (request.headers["Authorization"] == "Bearer t") MockResponse.Builder().body("in").build() else MockResponse.Builder().code(401).build()
            }
            secure.start()
            var to = "localhost"
            answer = { MockResponse.Builder().code(301).addHeader("Location", "https://$to:${secure.port}${it.url.encodedPath}").build() }
            val home = server.url("/").newBuilder().host("localhost").build()
            val config = com.vincitikus.brekitt.data.romm.ServerConfig(home, com.vincitikus.brekitt.data.romm.ServerAuth.Token("t"))
            val client = okhttp3.OkHttpClient.Builder().sslSocketFactory(clientSide.sslSocketFactory(), clientSide.trustManager).hostnameVerifier { _, _ -> true }
                .addInterceptor(com.vincitikus.brekitt.data.romm.ServerAuthInterceptor({ listOf(config) })).build()
            fun ask() = client.newCall(okhttp3.Request.Builder().url(home.newBuilder().addPathSegment("x").build()).build()).execute().use { it.code }
            assertEquals(200, ask())
            // Another machine never gets it.
            to = "127.0.0.1"
            assertEquals(401, ask())
        }
    }

    @Test fun bytesFetchedAgainAreNotCountedTwice() = runBlocking {
        var cut = true
        answer = {
            if (cut) { cut = false; ok(ByteArray(300_000)).onResponseBody(mockwebserver3.SocketEffect.CloseSocket()).build() } else ok(ByteArray(300_000)).build()
        }
        val list = File(temp.root, "list").apply { writeText("1\t300000\ta.bin\n#end\t1\t300000\n") }
        val config = com.vincitikus.brekitt.data.romm.ServerConfig(server.url("/"), com.vincitikus.brekitt.data.romm.ServerAuth.None)
        var counted = 0L
        com.vincitikus.brekitt.data.download.RommFolderDownload(container.httpClient, config).download(list, File(temp.root, "into")) { counted += it }
        assertEquals(2, requests.size)
        assertEquals(300_000L, counted)
    }

    @Test fun sourcesThatCannotBeReadForAMomentAreNotLost() = runBlocking {
        var readable = true
        val codec = object : SecretCodec {
            override fun encrypt(plain: String) = plain
            override fun decrypt(encoded: String) = encoded.takeIf { readable }
        }
        val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Default)
        val settings = com.vincitikus.brekitt.data.settings.SettingsRepository(ApplicationProvider.getApplicationContext<Application>(), scope, codec)
        readable = false
        settings.saveSource(Source("new", "New", SourceType.Web))
        readable = true
        settings.saveSource(Source("newer", "Newer", SourceType.Web))
        val ids = withTimeout(5000) { settings.settings.first { s -> s.sources.any { it.id == "newer" } } }.sources.map { it.id }.toSet()
        assertEquals(setOf("romm", "web", "new", "newer"), ids)
        settings.deleteSource("romm")
        withTimeout(5000) { settings.settings.first { s -> s.sources.none { it.id == "romm" } && s.sources.size == 3 } }
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
    }

    @Test fun oneUnknownValueDoesNotResetEverySetting() {
        val text = """{"romRoot":"/card/ROMs","homeLayout":"FromALaterVersion"}"""
        val prefs = com.vincitikus.brekitt.data.settings.SettingsRepository.Codec.decodeFromString(UserPrefs.serializer(), text)
        assertEquals("/card/ROMs", prefs.romRoot)
    }
}

/** The download queue's own worker, which needs the app's Application. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = BrekittApp::class)
class KnownQueueBugTest {
    @get:Rule val temp = TemporaryFolder()
    private val server = MockWebServer()

    @After fun tearDown() = server.close()

    @Test fun aSecondGameAddedWhileTheFirstDownloadsStartsBesideIt() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse.Builder().code(200).body(Buffer().write(ByteArray(1_200_000))).throttleBody(20_000, 100, TimeUnit.MILLISECONDS).build()
        }
        server.start()
        val app = ApplicationProvider.getApplicationContext<BrekittApp>()
        val container = AppContainer(app, object : SecretCodec {
            override fun encrypt(plain: String) = plain
            override fun decrypt(encoded: String): String? = encoded
        })
        BrekittApp::class.java.getDeclaredField("container").apply { isAccessible = true }.set(app, container)
        container.settings.updatePrefs { UserPrefs(romRoot = temp.root.absolutePath, simultaneousDownloads = 2) }
        container.settings.updateSources { listOf(Source("web", "Web", SourceType.Web, endpoints = listOf(server.url("/").toString()))) }
        withTimeout(10_000) { container.settings.settings.first { it.sources.size == 1 && it.prefs.simultaneousDownloads == 2 } }
        val dao = container.database.downloads()
        fun item(name: String) = DownloadEntity(
            gameKey = "gba/$name", title = name, system = "gba", systemName = "GBA", cover = null, sourceId = "web", remoteKey = "gba/$name",
            fileName = name, targetPath = File(temp.root, "gba/$name").absolutePath, isFolder = false, extract = false, status = DownloadStatus.Queued, bytesTotal = 0,
        )
        dao.upsert(item("one.gba"))
        val worker = launch(Dispatchers.IO) { TestListenableWorkerBuilder<DownloadWorker>(app).build().doWork() }
        withTimeout(10_000) { while ((dao.get("gba/one.gba")?.bytesDone ?: 0) == 0L) delay(50) }
        dao.upsert(item("two.gba"))
        container.downloads.startWorker()
        delay(2000)
        val one = dao.get("gba/one.gba")!!.status
        val two = dao.get("gba/two.gba")!!.status
        worker.cancel()
        assertEquals("the first is still coming, two at a time are allowed", listOf(DownloadStatus.Downloading, DownloadStatus.Downloading), listOf(one, two))
    }
}
