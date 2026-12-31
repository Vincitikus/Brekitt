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
        assertEquals("Qualcomm", all.getValue("v891.17.zip").author)
        assertFalse("Turnip_v27.0.0-R4-Oneui.zip" in all)
        assertTrue(DriverCatalog.parse(releases(), DriverCatalog.Projects[0], "samsung").any { it.file == "Turnip_v27.0.0-R4-Oneui.zip" })
        // The one written down in the app is the one the project publishes.
        assertEquals(DriverCatalog.Recommended.copy(minApi = 0), all.getValue(DriverCatalog.Recommended.file))
        assertEquals("Turnip T31v2", DriverCatalog.name("turnip_mrpurple_T31v2-toasted.adpkg.zip"))
        assertEquals(listOf(11, 12, 12, 13, 15, 16), listOf(30, 31, 32, 33, 35, 36).map(DriverCatalog::androidOf))
        assertEquals(listOf(30, 31, 33, 36), listOf(11, 12, 13, 16).map(DriverCatalog::apiOf))
    }

    @Test fun theListStartsWithTheRecommendedDriverAndSurvivesALostConnection() = runBlocking {
        install("dev.eden.eden_emulator", ".user")
        install("info.cemu.cemu", ".provider")
        MockWebServer().use { server ->
            server.dispatcher = object : mockwebserver3.Dispatcher() {
                override fun dispatch(request: mockwebserver3.RecordedRequest) =
                    if ("StevenMXZ" in request.url.encodedPath) answer(releases().toByteArray()) else MockResponse.Builder().code(403).build()
            }
            server.start()
            val drivers = GpuDrivers(context, OkHttpClient(), server.url("/").toString().trimEnd('/'), { shared }, { chip })
            assertEquals(chip, drivers.chip())
            val (eden, cemu) = drivers.emulators()
            assertEquals(listOf("eden", "cemu"), listOf(eden.id, cemu.id))
            val list = drivers.list(eden, chip).map { it.file }
            assertEquals("Turnip_v27.0.0-R4-Unified.zip", list.first())
            assertEquals(1, list.count { it == list.first() })
            assertTrue("Turnip_Gen8_V41.zip" in list)
            // Made for older chips, or for a newer Android than this one.
            assertFalse("Turnip_v27.0.0-R4.zip" in list || "v891.17.zip" in list)
            // Cemu loads a single library, and the maker's drivers are sets of them.
            assertTrue(drivers.list(eden, GpuChip("Adreno (TM) 740")).any { it.isSet })
            assertFalse(drivers.list(cemu, GpuChip("Adreno (TM) 740")).any { it.isSet })
            assertNull(cemu.recommended)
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
            assertTrue(drivers.isDownloaded(driver))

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
