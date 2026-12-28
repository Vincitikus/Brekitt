package com.vincitikus.emulationstore.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.emulationstore.data.emuready.EmuReady
import com.vincitikus.emulationstore.data.emuready.PlayerSettings
import com.vincitikus.emulationstore.data.emuready.ReadyEmulator
import com.vincitikus.emulationstore.data.library.LibraryGame
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EmuReadyTest {
    private val work = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "emuready").apply { deleteRecursively(); mkdirs() }

    private fun report(id: String, title: String, rank: Int, up: Int = 0, down: Int = 0, console: String = "nintendo_switch", device: String = "Odin 3 Max") =
        """{"id":"$id","game":{"title":"$title","system":{"key":"$console"}},"device":{"modelName":"$device","brand":{"name":"AYN"},"soc":{"id":"chip","name":"Snapdragon 8 Elite"}},
           "performance":{"rank":$rank,"label":"L$rank"},"upVotes":$up,"downVotes":$down,"createdAt":"2026-12-0$rank"}"""

    /** Answers the way EmuReady does; what was asked is kept in [asked]. */
    private fun server(asked: MutableList<String>, listings: (String) -> List<String>) = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val what = request.url.pathSegments.last()
                val input = request.url.queryParameter("input").orEmpty()
                asked += "$what $input ${request.headers["User-Agent"]}"
                val answer = when (what) {
                    "devices.recognize" -> """{"devices":[{"id":"max"},{"id":"pro"}],"isCertain":false}"""
                    "devices.byId" -> """{"id":"max","soc":{"id":"chip","name":"Snapdragon 8 Elite"}}"""
                    "emulators.get" -> """{"emulators":[{"id":"e1","name":"Eden"},{"id":"a1","name":"Azahar"},{"id":"g1","name":"GameNative"}]}"""
                    "listings.get" -> """{"listings":[${listings(input).joinToString(",")}]}"""
                    "listings.getEmulatorConfig" -> """{"content":"[Core]\nfast=true\n"}"""
                    "games.getBestSwitchTitleId" -> """{"found":true,"titleId":"0100152000022000"}"""
                    else -> return MockResponse.Builder().code(404).build()
                }
                return MockResponse.Builder().body("""{"result":{"data":{"json":$answer}}}""").build()
            }
        }
        start()
    }

    private fun ready(server: MockWebServer) = EmuReady(OkHttpClient(), "1.2", server.url("/api").toString().trimEnd('/'), "AYN", "Odin3")

    private fun game(system: String, title: String, file: String) = LibraryGame(
        key = "$system/$file", system = system, systemName = system, title = title, sortKey = title, fileName = file, coverUrl = null, sizeBytes = 0,
        regions = emptyList(), languages = emptyList(), releaseDate = null, isFolder = false, sourceIds = emptyList(), downloadable = false,
    )

    @Test fun theBestReportFromThisDeviceComesFirst() = runBlocking {
        val asked = mutableListOf<String>()
        server(asked) {
            listOf(
                report("playable", "Metroid Dread", 3), report("good", "Metroid™ Dread", 2, up = 1), report("best", "METROID DREAD", 2, up = 4),
                report("poor", "Metroid Dread", 4), report("disliked", "Metroid Dread", 1, down = 2),
                report("other", "Metroid Dread Demo", 1), report("elsewhere", "Metroid Dread", 1, console = "nintendo_3ds"),
            )
        }.use { server ->
            val found = ready(server).reports(ReadyEmulator.Eden, "Metroid Dread")
            assertEquals(listOf("best", "good", "playable"), found.map { it.id })
            assertTrue(found.all { it.sameDevice && it.device == "AYN Odin 3 Max" })
            assertTrue(asked.toString(), asked.any { it.startsWith("devices.recognize {\"json\":{\"manufacturer\":\"AYN\",\"model\":\"Odin3\"}} EmulationStore/1.2") })
            assertTrue(asked.last().contains("\"deviceIds\":[\"max\",\"pro\"]"))
        }
    }

    @Test fun withoutReportsFromThisDeviceTheSameChipCounts() = runBlocking {
        val asked = mutableListOf<String>()
        server(asked) { if ("socIds" in it) listOf(report("chip", "Metroid Dread", 1, device = "Other")) else emptyList() }.use { server ->
            val found = ready(server).reports(ReadyEmulator.Eden, "Metroid Dread")
            assertEquals(listOf("chip"), found.map { it.id })
            assertTrue(!found.single().sameDevice)
        }
    }

    @Test fun edenAndGameNativeGetTheSettingsWithTheStart() = runBlocking {
        server(mutableListOf()) { listOf(report("r", "Mario Kart 8 Deluxe", 1)) }.use { server ->
            val emuReady = ready(server)
            val settings = PlayerSettings(emuReady, work)
            val one = emuReady.reports(ReadyEmulator.Eden, "Mario Kart 8 Deluxe").single()
            val eden = settings.use(ReadyEmulator.Eden, one, game("switch", "Mario Kart 8 Deluxe", "Mario Kart 8 Deluxe.nsp"), null, "dev.eden.eden_emulator")!!
            assertEquals("dev.eden.eden_emulator.LAUNCH_WITH_CUSTOM_CONFIG", eden.action)
            assertEquals("0100152000022000", eden.getStringExtra("title_id"))
            assertEquals("[Core]\nfast=true\n", eden.getStringExtra("custom_settings"))
            val steam = settings.use(ReadyEmulator.GameNative, one, game("steam", "Hades", "").copy(key = "steam/1145360"), null, "app.gamenative")!!
            assertEquals(1145360, steam.getIntExtra("app_id", 0))
            assertEquals("[Core]\nfast=true\n", steam.getStringExtra("container_config"))
        }
    }

    @Test fun azaharGetsAFileAndTheUsersOwnIsKept() = runBlocking {
        val azahar = File(work, "Emulators/Azahar").apply { File(this, "sdmc").mkdirs(); File(this, "config").mkdirs(); File(this, "config/config.ini").writeText("") }
        val rom = File(work, "game.cci").apply {
            writeBytes(ByteBuffer.allocate(0x200).order(ByteOrder.LITTLE_ENDIAN).apply { position(0x100); put("NCSD".toByteArray()); putLong(0x108, 0x0004000000053F00) }.array())
        }
        server(mutableListOf()) { listOf(report("r", "Super Mario 3D Land", 1, console = "nintendo_3ds")) }.use { server ->
            val emuReady = ready(server)
            val one = emuReady.reports(ReadyEmulator.Azahar, "Super Mario 3D Land").single()
            val target = File(azahar, "config/custom/0004000000053F00.ini").apply { parentFile!!.mkdirs(); writeText("mine") }
            repeat(2) { assertNull(PlayerSettings(emuReady, work).use(ReadyEmulator.Azahar, one, game("3ds", "Super Mario 3D Land", "game.cci"), rom, "x")) }
            assertEquals("[Core]\nfast=true\n", target.readText())
            assertEquals("mine", File(target.path + ".before").readText())
        }
    }

    @Test fun idsAreReadFromNamesAndFiles() {
        assertEquals("0100152000022000", PlayerSettings.switchId("Mario Kart 8 Deluxe [0100152000022800][v1].nsp"))
        assertNull(PlayerSettings.switchId("Mario Kart 8 Deluxe.nsp"))
        // An installer: header, certificates, then the signed ticket.
        val cia = File(work, "a.cia").apply {
            writeBytes(ByteBuffer.allocate(0x3000).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(0, 0x2020); putInt(8, 0xA00)
                order(ByteOrder.BIG_ENDIAN); putInt(0x2040 + 0xA00, 0x10004); putLong(0x2040 + 0xA00 + 0x140 + 0x9C, 0x00040000001B5000)
            }.array())
        }
        assertEquals("00040000001B5000", PlayerSettings.threeDsId(cia))
        assertNull(PlayerSettings.threeDsId(File(work, "b.zip").apply { writeText("zip") }))
    }
}
