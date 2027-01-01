package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.download.ArchiveTooBigException
import com.vincitikus.brekitt.data.download.IncompleteDownloadException
import com.vincitikus.brekitt.data.download.RetryPolicy
import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.romm.RommApi
import com.vincitikus.brekitt.data.romm.RommException
import com.vincitikus.brekitt.data.romm.ServerAuth
import com.vincitikus.brekitt.data.romm.ServerAuthInterceptor
import com.vincitikus.brekitt.data.romm.UserMessageException
import com.vincitikus.brekitt.data.source.WebSource
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileNotFoundException
import java.net.SocketTimeoutException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class DownloadRulesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun onlyPassingTroubleIsRetried() {
        assertTrue(RetryPolicy.isRetryable(SocketTimeoutException()))
        assertTrue(RetryPolicy.isRetryable(IncompleteDownloadException(5, 10)))
        assertTrue(RetryPolicy.isRetryable(RommException("HTTP 503", 503)))
        assertTrue(RetryPolicy.isRetryable(RommException("HTTP 429", 429)))
        assertFalse(RetryPolicy.isRetryable(RommException("HTTP 401", 401)))
        assertFalse(RetryPolicy.isRetryable(RommException("HTTP 404", 404)))
        assertFalse(RetryPolicy.isRetryable(FileNotFoundException()))
        assertFalse(RetryPolicy.isRetryable(UserMessageException("No space")))
        assertFalse(RetryPolicy.isRetryable(ArchiveTooBigException()))
        assertFalse(RetryPolicy.isRetryable(IllegalStateException()))
    }

    @Test fun retriesWaitLongerEachTime() {
        val waits = (1..3).map { RetryPolicy.delayMs(it, Random(1)) }
        assertTrue(waits[0] in 5_000..6_000)
        assertTrue(waits[1] in 15_000..18_000)
        assertTrue(waits[2] in 45_000..54_000)
    }

    private fun unzip(vararg entries: String): File {
        val zip = temp.newFile()
        ZipOutputStream(zip.outputStream()).use { out ->
            entries.forEach { out.putNextEntry(ZipEntry(it)); out.write(it.toByteArray()); out.closeEntry() }
        }
        val staging = File(temp.root, "game.staging")
        RomStorage.extractZip(zip, staging)
        return staging
    }

    @Test fun aSingleUnpackedFileTakesTheArchiveName() {
        val system = temp.newFolder("snes")
        val placed = RomStorage.installExtracted(unzip("0123 - Chrono.sfc"), system, "Chrono Trigger (USA)")
        assertEquals(File(system, "Chrono Trigger (USA).sfc"), placed)
        assertEquals("0123 - Chrono.sfc", placed.readText())
        assertFalse(File(temp.root, "game.staging").exists())
    }

    @Test fun aReadmeBesideAGameIsNotKept() {
        val system = temp.newFolder("3ds")
        val placed = RomStorage.installExtracted(unzip("0042 - Kirby.3ds", "readme.txt"), system, "Kirby Battle Royale (USA)")
        assertEquals(File(system, "Kirby Battle Royale (USA).3ds"), placed)
        assertEquals("0042 - Kirby.3ds", placed.readText())
        assertEquals(listOf("Kirby Battle Royale (USA).3ds"), system.list()!!.toList())
    }

    @Test fun aKeyBesideItsDiscImageTakesTheImagesName() {
        val system = temp.newFolder("ps3")
        val placed = RomStorage.installExtracted(unzip("Game (USA).iso", "BLUS12345.dkey"), system, "Game (USA)")
        assertEquals(setOf("Game (USA).iso", "Game (USA).dkey"), placed.list()!!.toSet())
        assertEquals("BLUS12345.dkey", File(placed, "Game (USA).dkey").readText())
        // Anything else is left alone: a key that already matches, a third file, no disc image.
        val same = RomStorage.installExtracted(unzip("A.iso", "A.key"), system, "A")
        assertEquals(setOf("A.iso", "A.key"), same.list()!!.toSet())
        val three = RomStorage.installExtracted(unzip("B.iso", "x.dkey", "readme.txt"), system, "B")
        assertEquals(setOf("B.iso", "x.dkey", "readme.txt"), three.list()!!.toSet())
        val noDisc = RomStorage.installExtracted(unzip("C.bin", "x.key"), system, "C")
        assertEquals(setOf("C.bin", "x.key"), noDisc.list()!!.toSet())
    }

    @Test fun anArchiveThatDoesNotFitIsNotUnpacked() {
        val zip = temp.newFile()
        ZipOutputStream(zip.outputStream()).use { out -> out.putNextEntry(ZipEntry("big.iso")); out.write(ByteArray(5000)); out.closeEntry() }
        val staging = File(temp.root, "tight.staging")
        val error = org.junit.Assert.assertThrows(com.vincitikus.brekitt.data.download.ArchiveTooBigException::class.java) {
            RomStorage.extractZip(zip, staging, freeSpace = { 4999 })
        }
        assertEquals(5000L, error.needed)
        assertFalse(staging.exists())
        // With exactly enough room it goes through, whatever its size: there is no other limit.
        RomStorage.extractZip(zip, staging, freeSpace = { 5000 })
        assertEquals(5000L, File(staging, "big.iso").length())
    }

    @Test fun discNumbersAreReadFromFileNames() {
        val number = com.vincitikus.brekitt.data.download.RommFolderDownload.Companion::discNumber
        assertEquals(2, number("Game (USA) (Disc 2).chd"))
        assertEquals(1, number("Game (Disk 1 of 2).cue"))
        assertEquals(2, number("Game (Disc B).iso"))
        assertEquals(3, number("Game (CD3).bin"))
        assertEquals(null, number("Game (CDi).bin"))
        assertEquals(null, number("Game (USA).chd"))
    }

    /** Quake looks at the name of the folder its file is in, and starts nothing when that is the game's title. */
    @Test fun aQuakeGameKeepsTheFolderItKnowsItselfBy() {
        val system = temp.newFolder("quake2")
        val placed = RomStorage.installExtracted(unzip("Quake II (Demo)/baseq2/pak0.pak", "Quake II (Demo)/baseq2/players/male/grunt.pcx"), system, "Quake II")
        assertEquals("Quake II/baseq2/pak0.pak", com.vincitikus.brekitt.data.emulators.EmulatorCatalog.playFile(placed, "quake2")!!.relativeTo(system).invariantSeparatorsPath)
        assertTrue(File(RomStorage.installExtracted(unzip("ID1/PAK0.PAK", "ID1/config.cfg"), system, "Quake"), "ID1/PAK0.PAK").isFile)
    }

    /** The free Quake archive holds "Quake/PAK0.PAK" and nothing else. */
    @Test fun bareQuakeDataGetsTheFolderTheGameLooksIn() {
        val system = temp.newFolder("quake")
        val placed = RomStorage.installExtracted(unzip("Quake/PAK0.PAK"), system, "Quake (Shareware)", "quake")
        assertEquals("Quake (Shareware)/id1/pak0.pak", com.vincitikus.brekitt.data.emulators.EmulatorCatalog.playFile(placed, "quake")!!.relativeTo(system).invariantSeparatorsPath)
        assertEquals("Mod.pak", RomStorage.installExtracted(unzip("x/level.pak"), system, "Mod", "quake").name)
        assertEquals("Other.pak", RomStorage.installExtracted(unzip("x/pak0.pak"), system, "Other", "openbor").name)
    }

    @Test fun severalUnpackedFilesStayTogetherInAFolder() {
        val system = temp.newFolder("psx")
        val placed = RomStorage.installExtracted(unzip("wrap/Game.cue", "wrap/Game (Track 1).bin", "wrap/Game (Track 2).bin"), system, "Game (USA)")
        assertEquals(File(system, "Game (USA)"), placed)
        assertEquals(setOf("Game.cue", "Game (Track 1).bin", "Game (Track 2).bin"), placed.list()!!.toSet())
    }

    @Test fun contentDispositionNamesAreRead() {
        assertEquals("Game (USA).zip", WebSource.dispositionName("attachment; filename=\"Game (USA).zip\""))
        assertEquals("Pokémon.zip", WebSource.dispositionName("attachment; filename*=UTF-8''Pok%C3%A9mon.zip; filename=\"Pokemon.zip\""))
        assertEquals("evil.zip", WebSource.dispositionName("attachment; filename=\"../../evil.zip\""))
        assertNull(WebSource.dispositionName("inline"))
        assertNull(WebSource.dispositionName(null))
    }

    @Test fun pairingNeedsRomm48() {
        assertTrue(RommApi.supportsPairing("4.8.0"))
        assertTrue(RommApi.supportsPairing("v5.0.1"))
        assertTrue(RommApi.supportsPairing("development"))
        assertFalse(RommApi.supportsPairing("4.7.2"))
        assertFalse(RommApi.supportsPairing("3.10.0"))
    }

    @Test fun webFoldersSendTheirOwnLoginAndSkipOddLinks() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder().body(
                    """<a href="../">Parent Directory</a> <a href="Tom%20&amp;%20Jerry%20%231.gba">Tom</a> 12K
                       <a href="http://elsewhere.example/x.gba">x</a> <a href="/abs.gba">abs</a>
                       <a href="sub/">sub/</a> <a href="?C=N;O=D">Name</a>""",
                ).build(),
            )
            val client = OkHttpClient.Builder().addInterceptor(ServerAuthInterceptor({ emptyList() }) { true }).build()
            WebSource(client, server.url("/roms/gba"), ServerAuth.Basic("player", "pw")).use { web ->
                val entries = web.list("")
                assertEquals(listOf("Tom & Jerry #1.gba", "sub"), entries.map { it.name })
                assertEquals(12 * 1024L, entries[0].size)
            }
            val request = server.takeRequest()
            assertEquals("/roms/gba/", request.url.encodedPath)
            assertEquals(okhttp3.Credentials.basic("player", "pw"), request.headers["Authorization"])
        }
    }

    @Test fun unpackingIsRecommendedFromTheFileTheConsoleAndTheEmulatorsInstalled() {
        fun advise(system: String, file: String, vararg installed: String) =
            com.vincitikus.brekitt.data.download.UnzipAdvice.advise(system, file) { it in installed }.let { "${it.unpack} ${it.reason} ${it.emulator}" }
        // A cartridge game stays packed, and RetroArch is named when it is there to open it.
        assertEquals("false ConsoleOpensPacked null", advise("snes", "Game.zip"))
        assertEquals("false EmulatorOpensPacked RetroArch", advise("snes", "Game.7z", "com.retroarch.aarch64"))
        // N64 games are not played in RetroArch, so it is not the reason.
        assertEquals("false ConsoleOpensPacked null", advise("n64", "Game.zip", "com.retroarch.aarch64"))
        // No emulator opens a .rar.
        assertEquals("true RarNeedsUnpacking null", advise("snes", "Game.rar", "com.retroarch"))
        // Disc games are unpacked, and an installed emulator that needs it is the reason given.
        assertEquals("true ConsoleNeedsFiles null", advise("psx", "Game.zip", "com.retroarch"))
        assertEquals("true EmulatorNeedsFiles PPSSPP", advise("psp", "Game.zip", "org.ppsspp.ppsspp", "com.retroarch"))
        assertEquals("true EmulatorNeedsFiles Eden", advise("switch-2", "Game.zip", "dev.eden.eden_emulator"))
        // An arcade set is never unpacked, whatever it is packed with.
        assertEquals("false ArcadeSet null", advise("arcade", "pacman.zip", "com.retroarch"))
        assertEquals("false ArcadeSet null", advise("arcade", "pacman.rar"))
    }

    @Test fun whatIsInsideTheArchiveCountsMoreThanTheConsole() {
        fun advise(system: String, vararg members: String) =
            com.vincitikus.brekitt.data.download.UnzipAdvice.advise(system, "Game.zip", members.toList()) { it == "com.retroarch" }.let { "${it.unpack} ${it.reason}" }
        // A CD game of a cartridge console is unpacked although the console's games usually stay packed.
        assertEquals("true HoldsDiscFiles", advise("tg16", "Game.cue", "Game (Track 1).bin", "Game (Track 2).bin"))
        assertEquals("true HoldsDiscFiles", advise("genesis", "folder/Game.chd"))
        // One cartridge file with a readme beside it stays packed.
        assertEquals("false EmulatorOpensPacked", advise("snes", "Game.sfc", "readme.txt"))
        // Vita3K installs a game from its zip.
        assertEquals("false ConsoleOpensPacked", advise("psvita", "PCSE00001/eboot.bin", "PCSE00001/sce_sys/icon0.png", "PCSE00001/data.bin"))
        // An arcade set stays packed whatever is inside.
        assertEquals("false ArcadeSet", advise("arcade", "a.bin", "b.bin"))
    }

    @Test fun aZipAndA7zAreLookedIntoWithAFewSmallReads() {
        val dir = java.nio.file.Files.createTempDirectory("peek").toFile()
        val zip = java.io.File(dir, "game.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(java.util.zip.ZipEntry("Game.cue")); out.write("cue".toByteArray()); out.closeEntry()
            out.putNextEntry(java.util.zip.ZipEntry("Game.bin")); out.write(java.util.Random(1).let { r -> ByteArray(600_000).also(r::nextBytes) }); out.closeEntry()
        }
        val seven = java.io.File(dir, "game.7z")
        org.apache.commons.compress.archivers.sevenz.SevenZOutputFile(seven).use { out ->
            val data = java.util.Random(2).let { r -> ByteArray(400_000).also(r::nextBytes) }
            out.putArchiveEntry(out.createArchiveEntry(zip, "Game.sfc")); out.write(data); out.closeArchiveEntry()
        }
        for ((file, kind, expected) in listOf(
            Triple(zip, com.vincitikus.brekitt.data.download.Archives.Kind.Zip, listOf("Game.cue", "Game.bin")),
            Triple(seven, com.vincitikus.brekitt.data.download.Archives.Kind.SevenZ, listOf("Game.sfc")),
        )) {
            var reads = 0
            var bytes = 0L
            val names = com.vincitikus.brekitt.data.download.ArchivePeek.names(kind, file.length()) { offset ->
                reads++
                object : java.io.FilterInputStream(file.inputStream().also { it.skip(offset) }) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) bytes += it }
                }
            }
            assertEquals(expected, names)
            // Only the ends of the file are read, never the game itself.
            assertTrue("$reads reads, $bytes bytes of ${file.length()}", reads <= 6 && bytes < file.length() * 3 / 4)
        }
    }

    @Test fun aDamagedZipIsGivenUpAfterAFewRequests() {
        for (size in listOf(3_000, 3_000_000)) {
            val bytes = ByteArray(size) { (it * 31).toByte() }
            var requests = 0
            val result = runCatching {
                com.vincitikus.brekitt.data.download.ArchivePeek.names(com.vincitikus.brekitt.data.download.Archives.Kind.Zip, bytes.size.toLong()) { offset ->
                    requests++
                    java.io.ByteArrayInputStream(bytes, offset.toInt(), bytes.size - offset.toInt())
                }
            }
            org.junit.Assert.assertTrue(result.isFailure)
            org.junit.Assert.assertTrue("$requests requests", requests <= 10)
        }
    }

    @Test fun aZipOfManyFilesIsListedWithAFewRequests() {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zip ->
            zip.setLevel(0)
            repeat(200) { zip.putNextEntry(java.util.zip.ZipEntry("folder/file$it.bin")); zip.write(ByteArray(20_000)); zip.closeEntry() }
        }
        val bytes = out.toByteArray()
        var requests = 0
        val names = com.vincitikus.brekitt.data.download.ArchivePeek.names(com.vincitikus.brekitt.data.download.Archives.Kind.Zip, bytes.size.toLong()) { offset ->
            requests++
            java.io.ByteArrayInputStream(bytes, offset.toInt(), bytes.size - offset.toInt())
        }
        org.junit.Assert.assertEquals(200, names.size)
        org.junit.Assert.assertTrue("$requests requests", requests <= 5)
    }

    @Test fun aScummVmGameIsAlwaysUnpacked() {
        org.junit.Assert.assertTrue(com.vincitikus.brekitt.data.download.UnzipAdvice.advise("scummvm", "Game.zip") { it == "com.retroarch.aarch64" }.unpack)
        org.junit.Assert.assertTrue(com.vincitikus.brekitt.data.systems.GameFiles.isGameFile("Homebrew.dol", "wii"))
        org.junit.Assert.assertFalse(com.vincitikus.brekitt.data.systems.GameFiles.isGameFile("Homebrew.dol", "snes"))
    }
}
