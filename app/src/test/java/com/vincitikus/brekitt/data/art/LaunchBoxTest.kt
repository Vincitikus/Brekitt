package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.systems.SystemCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileInputStream

/** The lists of LaunchBox's pictures that ship with the app. */
class LaunchBoxTest {
    private val lists = File("src/main/assets/launchbox")
    private val box = LaunchBox { FileInputStream(File(lists, it)) }
    private fun find(system: String, file: String, title: String = "", regions: List<String> = emptyList()) = runBlocking { box.find(system, file, title, regions) }

    /** The same numbers as key() in tools/launchbox_lists.py gives. */
    @Test fun namesHaveTheSameKeyAsInTheTool() {
        assertEquals(-2407475854188966400, LaunchBox.key("Super Metroid"))
        assertEquals(-8704239720669438265, LaunchBox.key("Pokémon Red Version"))
        assertEquals(-1020041816821879628, LaunchBox.key("The Legend of Zelda: Ocarina of Time"))
        assertEquals(LaunchBox.key("Legend of Zelda, The - Ocarina of Time".let { "The Legend of Zelda - Ocarina of Time" }), LaunchBox.key("legend of zelda ocarina of time"))
    }

    @Test fun aGameHasItsLogoBackgroundCoverAndCartridge() {
        val metroid = find("snes", "Super Metroid (Japan, USA) (En,Ja).sfc")
        assertEquals(setOf(ArtKind.Logo, ArtKind.Background, ArtKind.Cover, ArtKind.Cartridge), metroid.keys)
        assertTrue(metroid.values.flatten().all { Regex("https://images\\.launchbox-app\\.com/(r2_)?[0-9a-f-]{36}\\.(png|jpg|jpeg|webp|gif)(#cut2(-[a-z]+)?)?").matches(it) })
        assertTrue(find("n64", "Legend of Zelda, The - Ocarina of Time (USA).z64").containsKey(ArtKind.Cartridge))
        assertTrue(find("psx", "Final Fantasy VII (USA)").keys.containsAll(listOf(ArtKind.Case, ArtKind.Cartridge)))
        assertEquals(emptyMap<ArtKind, List<String>>(), find("snes", "No Such Game At All (USA).sfc"))
    }

    @Test fun theGamesOwnRegionComesFirst() {
        val us = find("snes", "Chrono Trigger (USA).sfc")[ArtKind.Cover]!!
        val japan = find("snes", "Chrono Trigger (Japan).sfc")[ArtKind.Cover]!!
        assertEquals(us.toSet(), japan.toSet())
        assertTrue("another picture for Japan", us.first() != japan.first())
        assertEquals("told by the server when the file name does not say", japan.first(), find("snes", "Chrono Trigger.sfc", regions = listOf("Japan"))[ArtKind.Cover]!!.first())
    }

    @Test fun everyListIsForAConsoleAndThere() {
        val lines = File(lists, "consoles.txt").readLines().filter { '=' in it && !it.startsWith("#") }
        assertEquals(emptyList<String>(), lines.map { it.substringBefore('=') }.filter { SystemCatalog.get(it) == null })
        val files = lines.flatMap { it.substringAfter('=').split('|') }.map(LaunchBox::fileOf).toSet()
        assertEquals(emptySet<String>(), lists.list()!!.toSet() - files - "consoles.txt")
    }
}
