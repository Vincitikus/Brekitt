package com.vincitikus.emulationstore.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.vincitikus.emulationstore.data.emuready.DiscIds
import com.vincitikus.emulationstore.data.emuready.EmuReady
import com.vincitikus.emulationstore.data.emuready.GameSettingsFiles
import com.vincitikus.emulationstore.data.emuready.PlayerReport
import com.vincitikus.emulationstore.data.emuready.PlayerSettings
import com.vincitikus.emulationstore.data.emuready.ReadyEmulator
import com.vincitikus.emulationstore.data.emuready.SettingsMemory
import com.vincitikus.emulationstore.data.emuready.SettingsTrial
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
import java.util.zip.Deflater

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EmuReadyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val work = File(context.cacheDir, "emuready").apply { deleteRecursively(); mkdirs() }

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
                    "emulators.get" -> """{"emulators":[{"id":"e1","name":"Eden"},{"id":"a1","name":"Azahar"},{"id":"g1","name":"GameNative"},{"id":"d1","name":"Dolphin"},{"id":"p1","name":"PPSSPP"}]}"""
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

    private val memory by lazy { SettingsMemory(File(work, "memory.json")) }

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
            val found = ready(server).reports(ReadyEmulator.Eden, "Metroid Dread", "switch")
            assertEquals(listOf("best", "good", "playable"), found.map { it.id })
            assertTrue(found.all { it.sameDevice && it.device == "AYN Odin 3 Max" })
            assertTrue(asked.toString(), asked.any { it.startsWith("devices.recognize {\"json\":{\"manufacturer\":\"AYN\",\"model\":\"Odin3\"}} EmulationStore/1.2") })
            assertTrue(asked.last().contains("\"deviceIds\":[\"max\",\"pro\"]"))
        }
    }

    @Test fun withoutReportsFromThisDeviceTheSameChipCounts() = runBlocking {
        val asked = mutableListOf<String>()
        server(asked) { if ("socIds" in it) listOf(report("chip", "Metroid Dread", 1, device = "Other")) else emptyList() }.use { server ->
            val found = ready(server).reports(ReadyEmulator.Eden, "Metroid Dread", "switch")
            assertEquals(listOf("chip"), found.map { it.id })
            assertTrue(!found.single().sameDevice)
        }
    }

    @Test fun edenAndGameNativeGetTheSettingsWithTheStart() = runBlocking {
        server(mutableListOf()) { listOf(report("r", "Mario Kart 8 Deluxe", 1)) }.use { server ->
            val emuReady = ready(server)
            val settings = PlayerSettings(context, emuReady, work, memory)
            val one = emuReady.reports(ReadyEmulator.Eden, "Mario Kart 8 Deluxe", "switch").single()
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
            val one = emuReady.reports(ReadyEmulator.Azahar, "Super Mario 3D Land", "3ds").single()
            val target = File(azahar, "config/custom/0004000000053F00.ini").apply { parentFile!!.mkdirs(); writeText("mine") }
            repeat(2) { assertNull(PlayerSettings(context, emuReady, work, memory).use(ReadyEmulator.Azahar, one, game("3ds", "Super Mario 3D Land", "game.cci"), rom, "x")) }
            assertEquals("[Core]\nfast=true\n", target.readText())
            assertEquals("mine", File(target.path + ".before").readText())
            val settings = PlayerSettings(context, emuReady, work, memory)
            val game = game("3ds", "Super Mario 3D Land", "game.cci")
            assertTrue(settings.canUndo(ReadyEmulator.Azahar, game, "x"))
            settings.undo(ReadyEmulator.Azahar, game, rom, "x")
            assertEquals("mine", target.readText())
            assertTrue(!settings.canUndo(ReadyEmulator.Azahar, game, "x"))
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

    private fun value(name: String, value: String, type: String = "SELECT") =
        """{"value":$value,"customFieldDefinition":{"name":"$name","label":"The $name","type":"$type","options":null}}"""

    @Test fun reportsWithoutAReadyFileBringTheirChanges() = runBlocking {
        val asked = mutableListOf<String>()
        fun with(report: String, vararg values: String) = report.dropLast(1) + ""","customFieldValues":[${values.joinToString(",")}]}"""
        server(asked) {
            listOf(
                with(report("wii", "Resident Evil 4", 1, console = "nintendo_wii"), value("vsync", "true", "BOOLEAN")),
                with(
                    report("cube", "Resident Evil 4", 2, console = "nintendo_gamecube"), value("graphics_backend", "\"Vulkan\""), value("youtube", "\"https://x\"", "URL"),
                    value("driver_version", "\"Turnip v26|||a.zip\"", "TEXT"), value("internal_resolution", "100", "RANGE"), value("game_version", "\"\"", "TEXT"),
                ),
                with(report("empty", "Resident Evil 4", 1, console = "nintendo_gamecube"), value("average_fps", "\"60\"", "TEXT")),
            )
        }.use { server ->
            val found = ready(server).reports(ReadyEmulator.Dolphin, "Resident Evil 4", "ngc")
            assertEquals(listOf("cube"), found.map { it.id })
            assertEquals(mapOf("Core" to mapOf("GFXBackend" to "Vulkan")), found.single().changes)
            assertTrue(asked.last().contains("\"includeCustomFieldValues\":true"))
        }
    }

    @Test fun settingsAreWrittenIntoAFileWithoutLosingTheRest() {
        val dolphin = GameSettingsFiles.dolphin(
            mapOf(
                "graphics_backend" to "OpenGL ES (Android)", "enable_dual_core" to "false", "dsp_emulator" to "LLE (Accurate, Slow)", "internal_resolution" to "3",
                "shader_compilation" to "Hybrid Ubershaders", "anti_aliasing" to "4x SSAA", "anisotropic_filtering" to "16", "vsync" to "true", "skip_efb_access" to "true",
            ),
        )
        val old = "[Core]\r\ncputhread = True\r\nMMU = True\r\n\r\n[ActionReplay]\r\n\$Mine\r\n"
        assertEquals(
            "[Core]\nCPUThread = False\nMMU = True\nGFXBackend = OGL\nDSPHLE = False\n\n[ActionReplay]\n\$Mine\n[Video_Hardware]\nVSync = True\n" +
                "[Video_Settings]\nInternalResolution = 3\nShaderCompilationMode = 2\nMSAA = 4\nSSAA = True\n[Video_Enhancements]\nMaxAnisotropy = 4\n[Video_Hacks]\nEFBAccessEnable = False\n",
            GameSettingsFiles.merge(old, dolphin),
        )
        // Sliders that were never set and words nobody knows change nothing.
        assertTrue(GameSettingsFiles.dolphin(mapOf("internal_resolution" to "100", "anisotropic_filtering" to "1", "anti_aliasing" to "Other", "graphics_backend" to "Metal (macOS)")).isEmpty())
    }

    private fun pspDisc() = ByteArray(0x8800).also { disc ->
        "\u0001CD001".toByteArray().copyInto(disc, 0x8000)
        "ULUS-10041|".toByteArray().copyInto(disc, 0x8373)
    }

    @Test fun ppssppsFileForTheGameIsWritten() = runBlocking {
        val rom = File(work, "game.iso").apply { writeBytes(pspDisc()) }
        val card = File(work, "card/Roms/PSP/SYSTEM").apply { mkdirs(); File(this, "ppsspp.ini").writeText("") }
        val emuReady = EmuReady(OkHttpClient(), "1")
        val report = PlayerReport("r", "", "", true, 1, "", 0, 0, "", GameSettingsFiles.ppsspp(mapOf("rendering_resolution" to "4", "texture_filtering" to "Auto Max Quality", "msaa" to "2x MSAA", "backend" to "Vulkan (Recommended)")))
        val settings = PlayerSettings(context, emuReady, File(work, "card"), memory)
        assertNull(settings.use(ReadyEmulator.Ppsspp, report, game("psp", "Go! Puzzle", "game.iso"), rom, "org.ppsspp.ppsspp"))
        assertEquals("[Graphics]\nInternalResolution = 4\nMultiSampleLevel = 1\nTextureFiltering = 4\n", File(card, "ULUS10041_ppsspp.ini").readText().trimStart())

        // Another player's settings leave nothing of these, even after PPSSPP wrote its own values into the file.
        val file = File(card, "ULUS10041_ppsspp.ini").apply { appendText("Extra = 1\n") }
        settings.use(ReadyEmulator.Ppsspp, report.copy(changes = GameSettingsFiles.ppsspp(mapOf("rendering_resolution" to "2"))), game("psp", "Go! Puzzle", "game.iso"), rom, "org.ppsspp.ppsspp")
        assertEquals("[Graphics]\nInternalResolution = 2\n", file.readText().trimStart())
        assertTrue(File(file.path + ".before").readText().endsWith("Extra = 1\n"))
        // The game had no settings of its own, so an undo leaves none.
        settings.undo(ReadyEmulator.Ppsspp, game("psp", "Go! Puzzle", "game.iso"), rom, "org.ppsspp.ppsspp")
        assertTrue(!file.exists())
    }

    @Test fun onlyAQuickReturnFromNewSettingsIsAnswered() {
        fun memory() = SettingsMemory(File(work, "trial.json"))
        val trial = SettingsTrial("psp/a", "ppsspp", setOf("r"), 1_000)
        memory().started(trial)
        assertNull(memory().cameBack("psp/b", 2_000))
        assertEquals(trial, memory().cameBack("psp/a", 61_000))
        assertNull(memory().cameBack("psp/a", 2_000))
        memory().started(trial)
        assertNull(memory().cameBack("psp/a", 61_001))
        assertNull(memory().cameBack("psp/a", 2_000))
    }

    @Test fun idsAreReadFromDiscs() {
        val disc = pspDisc()
        assertEquals("ULUS10041", DiscIds.psp(File(work, "a.iso").apply { writeBytes(disc) }))
        // Packed: header, where each block starts, then the blocks.
        val blocks = disc.toList().chunked(2048).map { block ->
            ByteArray(4096).let { out -> Deflater(9, true).run { setInput(block.toByteArray()); finish(); out.copyOf(deflate(out)) } }
        }
        val head = 0x18 + 4 * (blocks.size + 1)
        val packed = ByteBuffer.allocate(head + blocks.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("CISO".toByteArray()); putInt(0x18); putLong(disc.size.toLong()); putInt(2048); put(1); put(0); putShort(0)
            var at = head
            blocks.forEach { putInt(at); at += it.size }
            putInt(at)
            blocks.forEach { put(it) }
        }.array()
        assertEquals("ULUS10041", DiscIds.psp(File(work, "a.cso").apply { writeBytes(packed) }))
        assertNull(DiscIds.psp(File(work, "b.iso").apply { writeBytes(ByteArray(0x9000)) }))
        fun cube(start: String, at: Int) = File(work, "cube").apply { writeBytes(ByteArray(0x9000).also { start.toByteArray(Charsets.ISO_8859_1).copyInto(it); "GM8E01".toByteArray().copyInto(it, at) }) }
        listOf("" to 0, "RVZ\u0001" to 0x58, "WBFS" to 0x200, "CISO" to 0x8000).forEach { (start, at) -> assertEquals("GM8E01", DiscIds.dolphin(cube(start, at))) }
        assertNull(DiscIds.dolphin(cube("PK\u0003\u0004", 0x100)))
    }
}
