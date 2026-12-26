package com.vincitikus.emulationstore.data

import com.vincitikus.emulationstore.data.emulators.IisuShortcuts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class IisuShortcutsTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A PARAM.SFO file with these values, laid out the way the console writes it. */
    private fun sfo(vararg entries: Pair<String, String>): ByteArray {
        val keys = entries.joinToString("") { it.first + "\u0000" }.toByteArray()
        val keyStart = 20 + 16 * entries.size
        val valueStart = keyStart + keys.size
        val values = entries.joinToString("") { it.second + "\u0000" }.toByteArray()
        val out = ByteBuffer.allocate(valueStart + values.size).order(ByteOrder.LITTLE_ENDIAN)
        out.put(byteArrayOf(0, 'P'.code.toByte(), 'S'.code.toByte(), 'F'.code.toByte())).putInt(0x101).putInt(keyStart).putInt(valueStart).putInt(entries.size)
        var key = 0
        var value = 0
        for ((name, text) in entries) {
            val length = text.toByteArray().size + 1
            out.putShort(key.toShort()).putShort(0x0204).putInt(length).putInt(length).putInt(value)
            key += name.length + 1
            value += length
        }
        return out.put(keys).put(values).array()
    }

    private fun ps3(dir: File, name: String, id: String): File = File(dir, name).also {
        File(it, "PS3_GAME").mkdirs()
        File(it, "PS3_GAME/PARAM.SFO").writeBytes(sfo("CATEGORY" to "DG", "TITLE" to "Soulcalibur™", "TITLE_ID" to id))
    }

    private fun switch2(dir: File, name: String): File = File(dir, name).also { File(it, "exefs").mkdirs(); File(it, "romfs").mkdirs() }

    private fun create(system: String, dir: File) = IisuShortcuts.create(system, dir, File(tmp.root, "record.txt"))

    @Test fun aSwitch2FolderGetsAFileWithItsPath() {
        val dir = tmp.newFolder("Switch-2")
        val game = switch2(dir, "Mario Kart World [0400C3F00006E000][v0]")
        File(dir, "Notes").mkdirs()
        assertEquals(IisuShortcuts.Result(created = 1), create("switch-2", dir))
        assertEquals(game.absolutePath, File(dir, "Mario Kart World.switch2").readText())
        // A second press changes nothing.
        assertEquals(IisuShortcuts.Result(kept = 1), create("switch-2", dir))
        assertEquals(3, dir.list()!!.size)
    }

    @Test fun aGameOneFolderDeeperIsFound() {
        val dir = tmp.newFolder("s2")
        val inner = switch2(File(dir, "Game (USA)"), "Game")
        create("switch-2", dir)
        assertEquals(inner.absolutePath, File(dir, "Game (USA).switch2").readText())
    }

    @Test fun aPs3FolderGetsAFileWithItsTitleId() {
        val dir = tmp.newFolder("ps3")
        ps3(dir, "Soulcalibur V (USA)", "BLUS30736")
        assertEquals(IisuShortcuts.Result(created = 1), create("ps3", dir))
        assertEquals("BLUS30736", File(dir, "Soulcalibur V (USA).ps3").readText())
    }

    @Test fun aRenamedShortcutCountsAndTwoVersionsDoNotShareOne() {
        val dir = tmp.newFolder("s2b")
        val first = switch2(dir, "Game [A][v0]")
        switch2(dir, "Game [B][v0]")
        File(dir, "My Name.switch2").writeText(first.absolutePath)
        switch2(dir, "Game [C][v0]")
        assertEquals(IisuShortcuts.Result(created = 2, kept = 1), create("switch-2", dir))
        assertTrue(File(dir, "Game.switch2").exists())
        assertTrue(File(dir, "Game [C][v0].switch2").exists())
    }

    @Test fun onlyShortcutsOfDeletedGamesInThisFolderAreRemoved() {
        val dir = tmp.newFolder("s2c")
        File(dir, "Gone.switch2").writeText(File(dir, "Gone [1]").absolutePath)
        File(dir, "Elsewhere.switch2").writeText("/storage/OTHER-CARD/Game")
        assertEquals(IisuShortcuts.Result(removed = 1), create("switch-2", dir))
        assertFalse(File(dir, "Gone.switch2").exists())
        assertTrue(File(dir, "Elsewhere.switch2").exists())
    }

    @Test fun deletingAGameTakesItsShortcutAlong() {
        val dir = tmp.newFolder("ps3b")
        val game = ps3(dir, "One", "BLUS30001")
        ps3(dir, "Two", "BLUS30002")
        create("ps3", dir)
        IisuShortcuts.removeFor("ps3", game)
        assertFalse(File(dir, "One.ps3").exists())
        assertTrue(File(dir, "Two.ps3").exists())
    }

    @Test fun shortcutsFollowAMovedGamesFolder() {
        val old = tmp.newFolder("old")
        switch2(old, "Game [A][v0]")
        switch2(File(old, "Outer"), "Inner")
        create("switch-2", old)
        File(old, "Game.switch2").renameTo(File(old, "My Name.switch2"))
        val dir = File(tmp.root, "new")
        assertTrue(old.renameTo(dir))
        assertEquals(IisuShortcuts.Result(created = 2), create("switch-2", dir))
        assertEquals(File(dir, "Game [A][v0]").absolutePath, File(dir, "My Name.switch2").readText())
        assertEquals(File(dir, "Outer/Inner").absolutePath, File(dir, "Outer.switch2").readText())
        assertEquals(4, dir.list()!!.size)
    }

    @Test fun aShortcutToAGameThatStillExistsElsewhereIsLeftAlone() {
        val other = switch2(tmp.newFolder("card"), "Game")
        val dir = tmp.newFolder("s2d")
        switch2(dir, "Game")
        File(dir, "On Card.switch2").writeText(other.absolutePath)
        assertEquals(IisuShortcuts.Result(created = 1), create("switch-2", dir))
        assertEquals(other.absolutePath, File(dir, "On Card.switch2").readText())
    }

    @Test fun anEmptyShortcutIsWrittenAgain() {
        val dir = tmp.newFolder("mixed")
        switch2(dir, "Game")
        ps3(dir, "Other", "BLUS30003")
        File(dir, "Game.switch2").writeText("")
        File(dir, "Other.ps3").writeText("")
        assertEquals(IisuShortcuts.Result(created = 1), create("switch-2", dir))
        assertEquals(IisuShortcuts.Result(created = 1), create("ps3", dir))
        assertEquals(File(dir, "Game").absolutePath, File(dir, "Game.switch2").readText())
        assertEquals("BLUS30003", File(dir, "Other.ps3").readText())
    }

    @Test fun aPs3GameDeletedOutsideTheAppLosesOnlyItsOwnShortcut() {
        val dir = tmp.newFolder("ps3c")
        val gone = ps3(dir, "Gone", "BLUS30004")
        val damaged = ps3(dir, "Damaged", "BLUS30005")
        File(dir, "From ARMSX3.ps3").writeText("NPUB30006")
        assertEquals(IisuShortcuts.Result(created = 2), create("ps3", dir))
        gone.deleteRecursively()
        File(damaged, "PS3_GAME/PARAM.SFO").writeText("")
        assertEquals(IisuShortcuts.Result(removed = 1), create("ps3", dir))
        assertEquals(setOf("Damaged", "Damaged.ps3", "From ARMSX3.ps3"), dir.list()!!.toSet())
        // It is forgotten too: a file of that name made by something else later stays.
        File(dir, "Gone.ps3").writeText("BLUS30004")
        assertEquals(IisuShortcuts.Result(), create("ps3", dir))
    }

    @Test fun damagedFilesGiveNoTitleId() {
        val file = tmp.newFile("PARAM.SFO")
        assertNull(IisuShortcuts.titleId(file))
        file.writeBytes(sfo("TITLE" to "No ID here"))
        assertNull(IisuShortcuts.titleId(file))
        file.writeBytes(sfo("TITLE_ID" to "BLUS30787").copyOf(40))
        assertNull(IisuShortcuts.titleId(file))
        file.writeBytes(sfo("TITLE_ID" to "../../etc"))
        assertNull(IisuShortcuts.titleId(file))
        assertNull(IisuShortcuts.titleId(File(tmp.root, "missing")))
    }

    @Test fun aShortcutIsNotTheInstalledGame() {
        val dir = tmp.newFolder("roms", "ps3")
        ps3(dir, "Game (USA)", "BLUS30001")
        File(dir, "Game (USA).ps3").writeText("BLUS30001")
        val settings = com.vincitikus.emulationstore.data.settings.AppSettings(
            com.vincitikus.emulationstore.data.settings.UserPrefs(romRoot = dir.parent), emptyList(),
        )
        val find = { com.vincitikus.emulationstore.data.download.RomStorage.findInstalled(settings, "ps3", "Game (USA).zip") }
        assertEquals("Game (USA)", find()!!.name)
        find()!!.deleteRecursively()
        assertNull(find())
    }
}
