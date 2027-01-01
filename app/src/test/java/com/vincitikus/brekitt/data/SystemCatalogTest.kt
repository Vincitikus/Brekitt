package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import com.vincitikus.brekitt.data.systems.GameFiles
import com.vincitikus.brekitt.data.systems.SystemCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SystemCatalogTest {
    @Test fun findsBySlugAliasOrFolder() {
        assertEquals("SNES", SystemCatalog.find("snes")?.short)
        assertEquals("MD", SystemCatalog.find("genesis-slash-megadrive")?.short)
        assertEquals("PS1", SystemCatalog.find("unknown", "psx")?.short)
        assertNull(SystemCatalog.find("not-a-system"))
    }

    @Test fun slugsAreUnique() {
        val slugs = SystemCatalog.systems.flatMap { listOf(it.slug) + it.aliases }
        assertEquals(slugs.size, slugs.toSet().size)
    }

    @Test fun picoIsPico8AsInRomMAndTheSegaPicoKeepsItsOwnName() {
        assertEquals("pico", SystemCatalog.find("pico")?.slug)
        assertEquals("pico", SystemCatalog.find("PICO-8")?.slug)
        assertEquals("pico", SystemCatalog.find("pico8")?.slug)
        listOf("sega-pico", "segapico", "Sega Pico").forEach { assertEquals("sega-pico", SystemCatalog.find(it)?.slug) }
    }

    /** The entries of RomM's platform list that an Android emulator or a RetroArch core plays, added in 0.5.2. */
    private val romM = (
        "triforce rpg-maker j2me openbor arcadia-2001 interton-vc-4000 vc-4000 bbcmicro pocket-challenge-v2 bennugd bk bk-01 spectravideo doom3 cannonball " +
            "amstrad-gx4000 game-dot-com dice dinothawr win3x win9x ecwolf eduke32 zx80 zx81 symbian ngage ngage2 epoch-super-cassette-vision enterprise vflash " +
            "super-acan galaksija vgmplay gametank colecoadam laseractive sc3000 multivision gong handheld-electronic-lcd hyperscan creativision lowresnx lutro p2000t " +
            "gaelco hyper-neo-geo-64 mame-advmame model2 zinc e-reader-slash-card-e-reader mac z-machine mrboom palm-os nuon ti-83 cavestory videopac-g7400 openlara " +
            "epoch-cassette-vision segacd32 namco2x6 playdia pocketstation doom amiga-cd commodore-cdtv pc-8000 pc-8800-series reminiscence pico sufami-turbo superbroswar " +
            "model3 thomson-mo5 thomson-to tic-80 quake uzebox vmu cpet c-plus-4 c16 vircon32 intel-8086 pc-jr quake2 quake3 wasm-4 x1 commander-x16 chihiro xrick stv"
        ).split(' ')

    @Test fun everyRomMConsoleWithAnEmulatorIsKnownAndCanBePlayed() {
        assertEquals(96, romM.toSet().size)
        val merged = mapOf("interton-vc-4000" to "vc-4000", "bk-01" to "bk")
        romM.forEach { slug ->
            val system = SystemCatalog.find(slug)
            assertEquals(slug, merged[slug] ?: slug, system?.slug)
            // RetroArch's Sinclair core only plays ZX81 games.
            if (slug != "zx80") assertNotNull(slug, EmulatorCatalog.preferred(system!!.slug))
        }
        assertEquals("Dolphin", EmulatorCatalog.preferred("triforce")!!.name)
        assertEquals("J2ME Loader", EmulatorCatalog.preferred("j2me")!!.name)
        // Folder names that RomM reads as these consoles.
        mapOf("bbc" to "bbcmicro", "palm" to "palm-os", "uzdoom" to "doom", "neogeo64" to "hyper-neo-geo-64", "videopac" to "odyssey-2", "tic80" to "tic-80")
            .forEach { (folder, slug) -> assertEquals(slug, SystemCatalog.find(folder)?.slug) }
    }

    @Test fun anEndingWithTwoMeaningsIsAGameOnItsOwnConsoleOnly() {
        assertTrue(GameFiles.isGameFile("Celeste.p8.png", "pico"))
        assertFalse(GameFiles.isGameFile("Celeste.png", "pico"))
        assertFalse(GameFiles.isGameFile("Celeste.p8.png", "snes"))
        listOf("quake" to "pak0.pak", "j2me" to "Snake.jar", "zx81" to "Maze.p", "pocketstation" to "Chocobo.mcr", "lutro" to "main.lua",
            "mrboom" to "Mr. Boom.desktop", "rpg-maker" to "Quest.easyrpg", "dice" to "pong.dmy", "enterprise" to "Game.tvcwav").forEach { (system, file) ->
            assertTrue(file, GameFiles.isGameFile(file, system))
            assertFalse(file, GameFiles.isGameFile(file, "snes"))
        }
        assertTrue(listOf("Monkey Island.scummvm", "Game.psvita").all { GameFiles.isGameFile(it) })
        assertTrue(SystemCatalog.unzipByDefault("quake"))
        assertFalse(SystemCatalog.unzipByDefault("model3"))
    }

    /** A console added without a logo would show a plain badge. The release build is checked for them by checkReleasePictures. */
    @Test fun everyConsoleHasALogo() {
        val folder = listOf("src/main/res/drawable-nodpi", "app/src/main/res/drawable-nodpi").map(::File).first { it.isDirectory }
        val without = SystemCatalog.systems.map { it.slug }.filter { slug ->
            val logo = File(folder, "sys_${slug.replace('-', '_')}.png")
            !logo.isFile || logo.length() < 150
        }
        assertEquals(emptyList<String>(), without)
        // A drawing of a console does not say its name, so the card writes it out: these must be real consoles.
        assertEquals(emptyList<String>(), com.vincitikus.brekitt.ui.components.LogosWithoutName.filter { SystemCatalog.get(it) == null })
    }

    @Test fun fallbackLabel() {
        assertEquals("CI", SystemCatalog.fallbackShort("Casio Imaginary"))
        assertEquals("PLAYD", SystemCatalog.fallbackShort("Playdate"))
    }
}
