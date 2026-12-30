package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.extras.ExtraFile
import com.vincitikus.brekitt.data.extras.ExtraKind
import com.vincitikus.brekitt.data.extras.ExtraStorage
import com.vincitikus.brekitt.data.extras.RommExtras
import com.vincitikus.brekitt.data.settings.AppSettings
import com.vincitikus.brekitt.data.settings.UserPrefs
import com.vincitikus.brekitt.data.systems.GameName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Games, updates and DLC are recognized on the device under the names people and tools give them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class GameNameTest {
    @get:Rule val folder = TemporaryFolder()

    private val settings get() = AppSettings(UserPrefs(romRoot = File(folder.root, "roms").path), emptyList())

    private fun file(path: String, size: Int = 1) = File(folder.root, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size)) }

    private fun here(system: String, name: String, vararg siblings: String) = RomStorage.findInstalled(settings, system, name, siblings.toList())?.name

    @Test fun theSameGameWrittenAnotherWayIsFound() {
        file("roms/switch-2/The Legend of Zelda Ocarina of Time [0400486024dec000][v131072].nup")
        assertEquals("The Legend of Zelda Ocarina of Time [0400486024dec000][v131072].nup", here("switch-2", "The Legend of Zelda™ Ocarina of Time [0400486024DEC000][v131072].nup"))
        file("roms/gba/Pokemon - Emerald Version (USA, Europe).gba")
        assertEquals("Pokemon - Emerald Version (USA, Europe).gba", here("gba", "Pokémon: Emerald Version (USA, Europe).zip"))
        file("roms/snes/The Legend of Zelda - A Link to the Past (USA).sfc")
        assertEquals("The Legend of Zelda - A Link to the Past (USA).sfc", here("snes", "Legend of Zelda, The - A Link to the Past (USA).zip"))
        // Another title in the file name does not matter when the ID is the same.
        file("roms/switch/Zelda TOTK [0100F2C0115B6000][v0].xci")
        assertEquals("Zelda TOTK [0100F2C0115B6000][v0].xci", here("switch", "The Legend of Zelda Tears of the Kingdom [0100F2C0115B6000][v0].nsp"))
        // A name without the region can be the only game with that title.
        file("roms/psx/Crash Bandicoot.chd")
        assertEquals("Crash Bandicoot.chd", here("psx", "Crash Bandicoot (USA).zip"))
    }

    @Test fun anotherGameIsNotTakenForIt() {
        file("roms/snes/Zelda (Europe).sfc"); file("roms/psx/Final Fantasy VII (USA) (Disc 1).chd"); file("roms/gba/Mario (Hack).gba")
        file("roms/switch/Kart 8 [0100152000022800][v65536].nsp"); file("roms/3ds/Disgaea 1.3ds"); file("roms/psx/Crash.chd"); file("roms/gba/Notes.txt")
        assertNull(here("snes", "Zelda (USA).sfc"))
        assertNull(here("psx", "Final Fantasy VII (USA) (Disc 2).chd"))
        assertNull(here("gba", "Mario.gba"))
        // An update of the game is not the game.
        assertNull(here("switch", "Kart 8 [0100152000022000][v0].nsp"))
        assertNull(here("3ds", "Disgaea 1+.3ds"))
        assertNull(here("gba", "Notes (USA).gba"))
        // It could be either of the two in the library, so it is neither.
        assertNull(here("psx", "Crash (USA).chd", "Crash (Europe).chd"))
        assertEquals("Crash.chd", here("psx", "Crash (USA).chd"))
    }

    @Test fun anOlderVersionIsFoundAndKnownToBeOlder() {
        fun newer(one: String, two: String) = GameName.of(one).newerThan(GameName.of(two))
        file("roms/switch-2/Star Fox [0400E88025B1A000][v65536].nup")
        assertEquals("Star Fox [0400E88025B1A000][v65536].nup", here("switch-2", "Star Fox™ [0400E88025B1A000][v131072].nup"))
        // The older one is a game of its own when the library has it too.
        assertNull(here("switch-2", "Star Fox™ [0400E88025B1A000][v131072].nup", "Star Fox™ [0400E88025B1A000][v65536].nup"))
        assertTrue(newer("Star Fox [v131072].nup", "Star Fox [v65536].nup"))
        assertFalse(newer("Star Fox [v65536].nup", "Star Fox [v131072].nup"))
        assertTrue(newer("Game (USA) (Rev 2).gba", "Game (USA) (Rev 1).gba"))
        assertTrue(newer("Game (USA) (Rev 1).gba", "Game (USA).gba"))
        assertTrue(newer("Game (v1.10).iso", "Game (v1.9).iso"))
        // Names that do not tell claim nothing.
        assertFalse(newer("Game (Rev 1).gba", "Game.gba"))
        assertFalse(newer("Game [v65536].nsp", "Game (v1.0.1).nsp"))
        assertFalse(newer("Game [v65536].nsp", "Game.nsp"))
    }

    private fun extra(kind: ExtraKind, name: String, game: String = "Zelda Tears of the Kingdom [0100F2C0115B6000][v0]") =
        ExtraFile(kind, "romm", 1, name, 10, "switch", game, "Zelda", null)

    private fun find(file: ExtraFile) = ExtraStorage.find(settings, file, ExtraStorage.candidates(settings, file.system, file.game))

    @Test fun updatesAndDlcAreFoundInTheFoldersPeopleUse() {
        File(folder.root, "roms/switch").mkdirs()
        val update = file("updates/Switch/Zelda™: Tears of the Kingdom [0100F2C0115B6800][v262144].nsz")
        assertEquals(update, find(extra(ExtraKind.Update, "Zelda Tears of the Kingdom [0100f2c0115b6800][v262144].nsp")))
        assertNull(find(extra(ExtraKind.Update, "Zelda Tears of the Kingdom [0100F2C0115B6800][v327680].nsp")))
        val dlc = file("dlc/switch/Zelda Tears of the Kingdom Pack 1.nsp")
        assertEquals(dlc, find(extra(ExtraKind.Dlc, "Zelda - Tears of the Kingdom Pack 1.nsp")))
        // "update.nsp" is anybody's, except in the game's own folder.
        file("updates/switch/update.nsp")
        assertNull(find(extra(ExtraKind.Update, "update.nsp")))
        val own = file("roms/switch/Zelda Tears of the Kingdom [0100F2C0115B6000][v0]/update/update.nsp", 10)
        assertEquals(own, find(extra(ExtraKind.Update, "update.nsp")))
    }

    @Test fun whatTheAppSavedBesideTheGamesBeforeIsStillFound() {
        val game = "Zelda Tears of the Kingdom [0100F2C0115B6000][v0]"
        file("roms/switch/$game/game.nsp")
        val old = file("updates and dlc/switch/$game/updates/update.nsp", 10)
        val wanted = extra(ExtraKind.Update, "update.nsp")
        assertEquals(old, find(wanted))
        // A new one goes where RomM has it.
        assertEquals(File(folder.root, "roms/switch/$game/update/update.nsp"), ExtraStorage.target(settings, wanted))
    }

    @Test fun aGameOfOneFileHasItsExtrasInAFolderOfItsName() {
        val game = file("roms/switch/Zelda TOTK [0100F2C0115B6000][v0].xci")
        val wanted = extra(ExtraKind.Dlc, "Pack.nsp")
        val place = File(folder.root, "roms/switch/Zelda TOTK [0100F2C0115B6000][v0]/dlc/Pack.nsp")
        assertEquals(place, ExtraStorage.target(settings, wanted))
        file("roms/switch/Zelda TOTK [0100F2C0115B6000][v0]/dlc/Pack.nsp", 10)
        assertEquals(place, find(wanted))
        // The folder is not taken for the game, and goes when the game goes.
        assertEquals(game, RomStorage.findInstalled(settings, "switch", wanted.game))
        assertTrue(RomStorage.deleteGame(game))
        assertFalse(place.exists())
        file("roms/switch/${wanted.game}/update/update.nsp")
        assertNull(RomStorage.findInstalled(settings, "switch", wanted.game))
        assertNull(RomStorage.findInstalled(settings, "switch", "Zelda™ Tears of the Kingdom [0100F2C0115B6000][v0].nsp"))
    }

    @Test fun oneFolderForBothIsToldApartFileByFile() {
        fun of(name: String, vararg folders: String) = ExtraKind.of(null, folders.toList(), name)
        assertEquals(ExtraKind.Dlc, of("Game Pack [0100F2C0115B7001][v0].nsp", "updates and dlc"))
        assertEquals(ExtraKind.Update, of("Game [0100F2C0115B6800][v65536].nsp", "updates and dlc"))
        assertEquals(ExtraKind.Dlc, of("pack.pkg", "Updates and DLC", "dlc"))
        assertEquals(ExtraKind.Dlc, of("Game (DLC).pkg", "updates and dlc"))
        assertEquals(ExtraKind.Update, of("Game 1.01.pkg", "updates and dlc"))
    }

    @Test fun aNewerUpdateHereIsNoticed() {
        File(folder.root, "roms/switch").mkdirs()
        file("dlc/switch/Kart [0100152000022800][v65536].nsp")
        val here = file("dlc/switch/Kart 8 Deluxe [0100152000022800][USA][v1245184][Update v3.0.3].nsp")
        file("dlc/switch/Kart 8 Deluxe [Booster Course][0100152000023001][v2000000][US].nsp")
        val game = "Kart™ 8 Deluxe [0100152000022000][v0]"
        fun newer(file: ExtraFile) = ExtraStorage.newer(file, ExtraStorage.candidates(settings, file.system, file.game))
        val older = extra(ExtraKind.Update, "Kart™ 8 Deluxe [0100152000022800][v1179648].nsz", game)
        assertNull(find(older))
        assertEquals(here, newer(older))
        assertEquals(here, find(extra(ExtraKind.Update, "Kart™ 8 Deluxe [0100152000022800][v1245184].nsz", game)))
        assertNull(newer(extra(ExtraKind.Update, "Kart™ 8 Deluxe [0100152000022800][v1310720].nsz", game)))
        assertNull(newer(extra(ExtraKind.Dlc, "Kart 8 Deluxe [0100152000023001][v0].nsp", game)))
    }

    @Test fun anUnpackedUpdateStaysWithItsGame() {
        val root = "roms/switch-2/Tennis [0400D4201C6EA000][v327680]"
        val names = listOf("main" to "updates/327680/exefs", "data.bin" to "updates/327680/romfs/a", "main" to "base/exefs", "pack.nsp" to "dlc",
            ".listing" to "updates", ".listing" to "updates/327680/exefs")
        val files = names.mapIndexed { i, (name, at) -> """{"id":${i + 1},"file_name":"$name","file_path":"$root/$at","file_size_bytes":${i + 5}}""" }.joinToString(",")
        val listed = RommExtras.parse("""{"id":5,"full_path":"$root","files":[$files]}""".reader())
        assertEquals(listOf("updates/327680/romfs/a", "updates/327680/exefs", "dlc"), listed.map { it.folders.joinToString("/") })
        assertEquals(listOf(true, true, false), listed.map { ExtraKind.isUnpacked(it.folders) })
        assertEquals(setOf(listOf("updates", "327680")), listed.take(2).map { ExtraKind.wholeOf(it.folders) }.toSet())

        val piece = ExtraFile(ExtraKind.Update, "romm", 1, "main", 5, "switch-2", "Tennis [0400D4201C6EA000][v327680]", "Tennis", null, inside = "updates/327680/exefs/main")
        assertFalse(ExtraStorage.isInstalled(settings, piece))
        val here = file("$root/updates/327680/exefs/main", 5)
        assertEquals(here, ExtraStorage.target(settings, piece))
        assertTrue(ExtraStorage.isInstalled(settings, piece))
        // The server calls the folder "update", this device "updates".
        val other = piece.copy(inside = "update/327680/exefs/main")
        assertEquals(here, ExtraStorage.target(settings, other))
        assertTrue(ExtraStorage.isInstalled(settings, other))
    }

    @Test fun aLooseSwitchUpdateIsToldByItsId() {
        assertEquals(ExtraKind.Update, ExtraKind.of(null, emptyList(), "Game [0100F2C0115B6800][v65536].nsp"))
        assertEquals(ExtraKind.Dlc, ExtraKind.of("game", emptyList(), "Game Pack [0100F2C0115B7001][v0].nsp"))
        assertNull(ExtraKind.of(null, emptyList(), "Game [0100F2C0115B6000][v0].nsp"))
        assertNull(ExtraKind.of(null, emptyList(), "Game.nsp"))
        assertEquals(ExtraKind.Update, ExtraKind.of(null, listOf("Update 1.1"), "main"))
        assertNull(ExtraKind.of(null, listOf("updater"), "main"))
    }
}
