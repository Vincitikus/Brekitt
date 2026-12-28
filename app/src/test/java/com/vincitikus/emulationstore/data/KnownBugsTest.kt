package com.vincitikus.emulationstore.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import com.vincitikus.emulationstore.AppContainer
import com.vincitikus.emulationstore.EmulationStoreApp
import com.vincitikus.emulationstore.data.bios.BiosFile
import com.vincitikus.emulationstore.data.bios.BiosStorage
import com.vincitikus.emulationstore.data.db.DownloadEntity
import com.vincitikus.emulationstore.data.db.DownloadStatus
import com.vincitikus.emulationstore.data.db.ShelfSort
import com.vincitikus.emulationstore.data.download.DownloadRepository
import com.vincitikus.emulationstore.data.download.DownloadRunner
import com.vincitikus.emulationstore.data.download.DownloadWorker
import com.vincitikus.emulationstore.data.download.RomStorage
import com.vincitikus.emulationstore.data.extras.ExtraFile
import com.vincitikus.emulationstore.data.extras.ExtraKind
import com.vincitikus.emulationstore.data.extras.ExtraStorage
import com.vincitikus.emulationstore.data.model.Source
import com.vincitikus.emulationstore.data.model.SourceAuth
import com.vincitikus.emulationstore.data.model.SourceType
import com.vincitikus.emulationstore.data.settings.AppSettings
import com.vincitikus.emulationstore.data.settings.SecretCodec
import com.vincitikus.emulationstore.data.settings.UserPrefs
import com.vincitikus.emulationstore.data.updates.Installable
import com.vincitikus.emulationstore.data.updates.Release
import com.vincitikus.emulationstore.data.updates.ReleaseFile
import com.vincitikus.emulationstore.data.updates.ReleaseSource
import com.vincitikus.emulationstore.data.updates.Versions
import com.vincitikus.emulationstore.ui.settings.resetApp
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

    // ---- games on the device ----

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
        assertTrue(ExtraStorage.defaultDir(settings, "switch").path, ExtraStorage.defaultDir(settings, "switch").path.startsWith("$card/"))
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
        val file = BiosFile("web", "psx", "scph5501.bin", "bios/psx/scph5501.bin", com.vincitikus.emulationstore.data.source.WebSource.parseSize("2026-12-28 16:11   68K"))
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
}

/** The download queue's own worker, which needs the app's Application. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = EmulationStoreApp::class)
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
        val app = ApplicationProvider.getApplicationContext<EmulationStoreApp>()
        val container = AppContainer(app, object : SecretCodec {
            override fun encrypt(plain: String) = plain
            override fun decrypt(encoded: String): String? = encoded
        })
        EmulationStoreApp::class.java.getDeclaredField("container").apply { isAccessible = true }.set(app, container)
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
