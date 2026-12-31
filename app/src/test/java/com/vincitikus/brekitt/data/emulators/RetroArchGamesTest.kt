package com.vincitikus.brekitt.data.emulators

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RetroArchGamesTest {
    @get:Rule val shared = TemporaryFolder()

    private fun game(name: String, content: ByteArray = byteArrayOf(1, 2, 3)) = File(shared.root, "roms/sc3000/$name").apply { parentFile!!.mkdirs(); writeBytes(content) }
    private fun zip(name: String, vararg inside: String) = game(name).apply {
        ZipOutputStream(outputStream()).use { out -> inside.forEach { out.putNextEntry(ZipEntry(it)); out.write(it.toByteArray()); out.closeEntry() } }
    }
    private fun prepare(file: File, system: String = "sc3000") = RetroArchGames.prepare(system, file, shared.root)

    @Test fun sc3000GamesGoToTheCoreThatKnowsTheMachine() {
        assertEquals("picodrive", EmulatorCatalog.retroArchCore("sc3000", game("Star Jacker.sc")) { shared.root })
    }

    @Test fun anSc3000GameWithAGeneralEndingIsGivenUnderItsOwn() {
        val given = prepare(game("Star Jacker.bin"))
        assertEquals("Star Jacker.sc", given.name)
        assertArrayEquals(byteArrayOf(1, 2, 3), given.readBytes())
        assertArrayEquals("a new dump", "newer".toByteArray(), prepare(game("Star Jacker.bin", "newer".toByteArray())).readBytes())
    }

    @Test fun aZippedOneIsTakenOut() {
        assertEquals("Congo.rom", prepare(zip("Congo Bongo.zip", "readme.txt", "Congo.rom")).also { assertEquals("Congo Bongo.sc", it.name) }.readText())
        listOf(zip("Safari.zip", "Safari.sg"), zip("Borderline.zip", "Borderline.sc")).forEach { assertEquals(it, prepare(it)) }
    }

    @Test fun otherGamesAreGivenAsTheyAre() {
        listOf(game("Star Jacker.sc") to "sc3000", game("Girl's Garden.sg") to "sc3000", game("Tape.bin") to "sg1000").forEach { (file, system) -> assertEquals(file, prepare(file, system)) }
        assertTrue(!File(shared.root, "RetroArch").exists())
    }

    @Test fun aScummVmGameGetsItsOptionsWhereverItIsStarted() {
        prepare(game("Drascula.scummvm"), "scummvm")
        assertTrue(File(shared.root, "RetroArch/config/ScummVM/ScummVM.opt").isFile)
    }
}
