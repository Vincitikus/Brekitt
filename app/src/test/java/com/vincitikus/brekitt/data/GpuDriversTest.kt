package com.vincitikus.brekitt.data

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.brekitt.data.drivers.DriverCatalog
import com.vincitikus.brekitt.data.drivers.DriverEmulator
import com.vincitikus.brekitt.data.drivers.DriverInUse
import com.vincitikus.brekitt.data.drivers.DriverPlace
import com.vincitikus.brekitt.data.drivers.GpuChip
import com.vincitikus.brekitt.data.drivers.GpuDriver
import com.vincitikus.brekitt.data.drivers.GpuDrivers
import com.vincitikus.brekitt.data.drivers.NeedsNewerAndroid
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GpuDriversTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var folder: File
    private val shared = File("/storage/emulated/0")
    private val chip = GpuChip("Adreno (TM) 830")

    @Before fun clean() {
        File(context.cacheDir, "gpu-drivers").deleteRecursively()
        folder = File(context.cacheDir, "emulator-files").apply { deleteRecursively(); mkdirs() }
        CoreInstallerTest.PrivateFolder.root = folder
    }

    private fun install(name: String, suffix: String) {
        shadowOf(context.packageManager).installPackage(PackageInfo().apply { packageName = name; applicationInfo = ApplicationInfo().apply { packageName = name } })
        Robolectric.buildContentProvider(CoreInstallerTest.PrivateFolder::class.java).create(
            ProviderInfo().apply {
                authority = name + suffix
                exported = true
                grantUriPermissions = true
                readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
                writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
            },
        )
    }

    private fun zip(minApi: Int = 28, library: String = "driver.so") = ByteArrayOutputStream().also {
        ZipOutputStream(it).use { zip ->
            zip.putNextEntry(ZipEntry("meta.json")); zip.write("""{"schemaVersion":1,"name":"T","minApi":$minApi,"libraryName":"$library"}""".toByteArray())
            zip.putNextEntry(ZipEntry("driver.so")); zip.write("the driver".toByteArray())
        }
    }.toByteArray()

    private fun answer(bytes: ByteArray) = MockResponse.Builder().body(Buffer().write(bytes)).build()
    private fun sum(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun DriverEmulator.tree(id: String = "root/") = DocumentsContract.buildTreeDocumentUri(authority, id)
    private fun releases() = javaClass.getResource("/drivers/stevenmxz.json")!!.readText()

    @Test fun onlyNewerAdrenoChipsTakeDrivers() {
        val arm = listOf("arm64-v8a")
        assertEquals(830, chip.adreno)
        assertEquals("Adreno 830", chip.label)
        assertTrue(chip.takesDrivers(arm))
        assertTrue(GpuChip("Adreno650v2").takesDrivers(arm))
        assertFalse(chip.takesDrivers(emptyList()))
        listOf("Adreno (TM) 540", "Mali-G715", "Xclipse 940", "PowerVR D-Series DXT-48-1536").forEach { assertFalse(it, GpuChip(it).takesDrivers(arm)) }
    }

    /** What the project really answered on 2026-12-31. */
    @Test fun driversAreSortedByTheChipsTheyAreMadeFor() {
        val all = DriverCatalog.parse(releases(), DriverCatalog.Projects[0], "AYN").associateBy { it.file }
        assertEquals(setOf(6, 7), all.getValue("Turnip_v27.0.0-R4.zip").families)
        assertEquals(setOf(8), all.getValue("Turnip_Gen8_V41.zip").families)
        assertEquals(setOf(7), all.getValue("Turnip_v27.0.0-R4-patch.zip").families)
        assertEquals(setOf(6, 7, 8), all.getValue("Turnip_v27.0.0-R3.zip").families)
        assertEquals("Turnip v27.0.0-R3", all.getValue("Turnip_v27.0.0-R3.zip").name)
        assertEquals(setOf(7), all.getValue("v886.6.zip").families)
        assertEquals(33, all.getValue("v886.6.zip").minApi)
        assertEquals(36, all.getValue("891.11.zip").minApi)
        assertEquals("StevenMXZ", all.getValue("v891.17.zip").source)
        assertFalse("Turnip_v27.0.0-R4-Oneui.zip" in all)
        assertTrue(DriverCatalog.parse(releases(), DriverCatalog.Projects[0], "samsung").any { it.file == "Turnip_v27.0.0-R4-Oneui.zip" })
        assertEquals(setOf(6, 7, 8), all.getValue("Turnip_v27.0.0-R4-Unified.zip").families)
        assertEquals("Turnip T31v2", DriverCatalog.name("turnip_mrpurple_T31v2-toasted.adpkg.zip"))
        assertEquals(listOf(11, 12, 12, 13, 15, 16), listOf(30, 31, 32, 33, 35, 36).map(DriverCatalog::androidOf))
        assertEquals(listOf(30, 31, 33, 36), listOf(11, 12, 13, 16).map(DriverCatalog::apiOf))
    }

    /** Releases of the collection Xendroid+ starts with, as they were on 2026-12-31. */
    @Test fun theOldCollectionIsSortedTheSameWay() {
        val project = DriverCatalog.Projects.single { it.owner == "K11MCH1" }
        fun release(title: String, body: String, vararg files: String) = """{"name":"$title","body":"$body","draft":false,"prerelease":false,"published_at":"2026-01-08T00:00:00Z","assets":[${
            files.joinToString { """{"name":"$it","size":5,"browser_download_url":"https://github.com/K11MCH1/AdrenoToolsDrivers/$it"}""" }}]}"""
        val ui = "May work on 6xx, broken on 7/8 gen 2. Can load, but will break whole Android user interface while game is running."
        val all = DriverCatalog.parse(listOf(
            release("v26.0.0 - Revision 8 + super beta 8xx support", "Added working a8xx Turnip.", "turnip_a8xx.zip", "Turnip_v26.0.0_R8.zip", "Turnip_v26.0.0_R8_Gmem.zip"),
            release("07042025", "# Mesa Turnip driver v25.2.0 - Revision 12\\r\\nExpose Vulkan 1.4 on a7xx", "Turnip_v25.2.0_R12.zip", "Turnip_v25.2.0_R12_Gmem.zip"),
            release(" v25.3.0 - Revision 11", "For a710 and 720 support", "Turnip_v25.3.0_R11.zip"),
            release("Qualcomm Driver v840", "- For a7xx. Maybe a6xx.", "Qualcomm_840_adpkg.zip"),
            release("Qualcomm Driver v849", "extracted from iQoo 15.", "Qualcomm_849_adpkg.zip"),
            release("Qualcomm v819.2", "extracted from Meta Quest 3.", "8Elite2-842.6.zip", "Qualcomm_819.2_adpkg.zip"),
            release("05272025", "# Qualcomm Driver v819.1", "v819.zip"),
            release("0972024", "# Qualcomm driver v676.41", "adreno-676.41-adpkg.zip"),
            release("Qualcomm driver v768", ui, "vulkan-786-adpkg.zip"),
            release("03252025", "# Mesa Turnip driver v25.1.0 - Revision 4 (Still broken)", "turnip_v25.1.0_R4.zip"),
            release("Mesa Turnip driver v24.1.0 - Revision 17", "", "turnip-24.1.0.adpkg_a750.zip", "turnip-24.1.0.adpkg_R17-v2.zip"),
            release("Mesa Turnip drivers Adreno A32 Special Edition", "", "turnip_24.2.0_a32.zip"),
            release("Mesa Turnip driver v24.0.0 - Revision 15", "Initial support for a750", "Mesa.Turnip.driver.v24.0.0.-.Revision.15.zip"),
            release("Adrenotools Drivers Downloader v1.2", "", "adrenotools_driver_downloader.apk"),
        ).joinToString(",", "[", "]"), project, "AYN")
        assertEquals(
            listOf(
                "Turnip a8xx [8] 0", "Turnip v26.0.0 R8 [6, 7] 0", "Turnip v26.0.0 R8 Gmem [6, 7] 0", "Turnip v25.2.0 R12 [6, 7] 0", "Turnip v25.2.0 R12 Gmem [6, 7] 0",
                "Turnip v25.3.0 R11 [6, 7] 0", "Qualcomm Driver v840 [6, 7] 35", "Qualcomm Driver v849 [8] 35", "Qualcomm 8Elite2-842.6 [8] 35", "Qualcomm 819.2 [7] 27", "Qualcomm V819 [6] 27",
                "Turnip 24.1.0 R17-v2 [6, 7] 0", "Turnip v24.0.0 R15 [6, 7] 0",
            ),
            all.map { "${it.name} ${it.families.sorted()} ${it.minApi}" },
        )
        assertEquals(listOf("K11MCH1"), all.map { it.source }.distinct())
        assertEquals(5, all.count { it.isSet })
    }

    @Test fun theListIsSortedByProjectAndSurvivesALostConnection() = runBlocking {
        install("dev.eden.eden_emulator", ".user")
        install("info.cemu.cemu", ".provider")
        MockWebServer().use { server ->
            server.dispatcher = object : mockwebserver3.Dispatcher() {
                override fun dispatch(request: mockwebserver3.RecordedRequest) =
                    when {
                        "StevenMXZ" in request.url.encodedPath -> answer(releases().toByteArray())
                        "BioSensor" in request.url.encodedPath -> answer(
                            """[{"name":"BioSensor MK-VI","body":"Adreno 6xx, 7xx, and 8xx. Android 13 or later is required.","published_at":"2026-12-29T20:29:37Z","assets":[{"name":"BioSensor-MK-VI.zip","size":5,"browser_download_url":"x"}]}]""".toByteArray(),
                        )
                        else -> MockResponse.Builder().code(403).build()
                    }
            }
            server.start()
            val drivers = GpuDrivers(context, OkHttpClient(), server.url("/").toString().trimEnd('/'), { shared }, { chip })
            assertEquals(chip, drivers.chip())
            val (eden, cemu) = drivers.emulators()
            assertEquals(listOf("eden", "cemu"), listOf(eden.id, cemu.id))
            val found = drivers.list(eden, chip)
            val list = found.map { it.file }
            // The newest driver of all comes last, in the section of its own project.
            assertEquals(listOf("StevenMXZ", "BioSensor"), found.map { it.source }.distinct())
            assertEquals("BioSensor-MK-VI.zip", list.last())
            assertEquals(found.dropLast(1).sortedByDescending { it.published }, found.dropLast(1))
            assertEquals(java.time.Instant.parse("2026-12-29T20:29:37Z").toEpochMilli(), found.last().publishedAt!!.time)
            assertTrue("Turnip_Gen8_V41.zip" in list)
            // Made for older chips, or for a newer Android than this one.
            assertFalse("Turnip_v27.0.0-R4.zip" in list || "v891.17.zip" in list)
            // Cemu loads a single library, and the maker's drivers are sets of them.
            assertTrue(drivers.list(eden, GpuChip("Adreno (TM) 740")).any { it.isSet })
            assertFalse(drivers.list(cemu, GpuChip("Adreno (TM) 740")).any { it.isSet })
            server.close()
            assertEquals(list, drivers.list(eden, chip).map { it.file })
        }
    }

    @Test fun edenGetsTheZipAndTheSettingForIt() = runBlocking {
        val id = "io.github.vincitikus.dufolium"
        install(id, ".user")
        val save = File(folder, "nand/user/save/game.sav").apply { parentFile!!.mkdirs(); writeText("a save") }
        val config = File(folder, "config/config.ini").apply { parentFile!!.mkdirs(); writeText("[Core]\nuse_multi_core=true\n[GpuDriver]\ndriver_path\\default=true\ndriver_path=\n[UI]\na=b\n") }
        val bytes = zip()
        MockWebServer().use { server ->
            server.enqueue(answer(bytes))
            server.start()
            val drivers = GpuDrivers(context, OkHttpClient(), shared = { shared }, findChip = { chip })
            val dufolium = drivers.emulators().single()
            assertTrue(drivers.needsFolder(dufolium))
            assertNull(drivers.inUse(dufolium))
            assertFalse(drivers.acceptFolder(dufolium, dufolium.tree("root/config")))
            assertTrue(drivers.acceptFolder(dufolium, dufolium.tree()))
            assertEquals(DriverInUse(null), drivers.inUse(dufolium))

            val driver = GpuDriver("T.zip", "T", "someone", server.url("/T.zip").toString(), setOf(8), sha256 = sum(bytes))
            drivers.use(dufolium, driver)
            val path = "/storage/emulated/0/Android/data/$id/files/gpu_drivers/T.zip"
            assertEquals("[Core]\nuse_multi_core=true\n[GpuDriver]\ndriver_path\\default=false\ndriver_path=$path\n[UI]\na=b\n", config.readText())
            assertTrue(File(folder, "gpu_drivers/T.zip").readBytes().contentEquals(bytes))
            assertEquals(DriverInUse("T"), drivers.inUse(dufolium))
            assertEquals(setOf("T.zip"), drivers.downloaded())

            drivers.use(dufolium, null)
            assertEquals("[Core]\nuse_multi_core=true\n[GpuDriver]\ndriver_path\\default=true\ndriver_path=\n[UI]\na=b\n", config.readText())
            assertEquals(DriverInUse(null), drivers.inUse(dufolium))
            // It is not downloaded a second time.
            drivers.use(dufolium, driver)
            assertEquals(1, server.requestCount)
            assertEquals("a save", save.readText())
        }
    }

    @Test fun cemuGetsTheDriverUnpacked() = runBlocking {
        install("info.cemu.cemu", ".provider")
        val settings = File(folder, "settings.xml").apply { writeText("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<content>\n    <mlc_path/>\n</content>\n") }
        MockWebServer().use { server ->
            server.enqueue(answer(zip()))
            server.start()
            val drivers = GpuDrivers(context, OkHttpClient(), shared = { shared }, findChip = { chip })
            val cemu = drivers.emulators().single()
            assertTrue(drivers.acceptFolder(cemu, cemu.tree()))
            drivers.use(cemu, GpuDriver("T.zip", "T", "someone", server.url("/T.zip").toString(), setOf(8)))
            assertEquals("the driver", File(folder, "customDrivers/T/driver.so").readText())
            assertTrue(File(folder, "customDrivers/T/meta.json").isFile)
            val path = "/storage/emulated/0/Android/data/info.cemu.cemu/files/customDrivers/T"
            assertEquals("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<content>\n    <mlc_path/>\n    <custom_driver_path>$path</custom_driver_path>\n</content>\n", settings.readText())
            assertEquals(DriverInUse("T"), drivers.inUse(cemu))
            drivers.use(cemu, null)
            assertEquals(DriverInUse(null), drivers.inUse(cemu))
            assertTrue("<mlc_path/>" in settings.readText())
        }
        assertEquals("", DriverPlace.Folder.read("<content><custom_driver_path/></content>"))
        assertEquals("a&b", DriverPlace.Folder.read(DriverPlace.Folder.change("<content><custom_driver_path/></content>", "a&b")))
        assertTrue(runCatching { DriverPlace.Folder.change("something else", "a") }.isFailure)
    }

    @Test fun aDriverThatIsNoGoodChangesNothing() = runBlocking {
        install("dev.eden.eden_emulator", ".user")
        MockWebServer().use { server ->
            server.start()
            val drivers = GpuDrivers(context, OkHttpClient(), shared = { shared }, findChip = { chip })
            val eden = drivers.emulators().single()
            drivers.acceptFolder(eden, eden.tree())
            suspend fun fails(bytes: ByteArray, sha: String? = null): Throwable? {
                server.enqueue(answer(bytes))
                return runCatching { drivers.use(eden, GpuDriver("T.zip", "T", "someone", server.url("/T.zip").toString(), setOf(8), sha256 = sha)) }.exceptionOrNull()
            }
            assertEquals(36, (fails(zip(minApi = 36)) as NeedsNewerAndroid).api)
            assertTrue(fails(zip(), "0") != null)
            assertTrue(fails(zip(library = "other.so")) != null)
            assertTrue(fails("not a zip".toByteArray()) != null)
            assertFalse(File(folder, "gpu_drivers/T.zip").exists())
            assertFalse(File(folder, "config/config.ini").exists())
            assertEquals(emptyList<String>(), File(context.cacheDir, "gpu-drivers").list()!!.toList())
        }
    }
}
