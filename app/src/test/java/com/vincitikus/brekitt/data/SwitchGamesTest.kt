package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.SwitchFixtures.Section
import com.vincitikus.brekitt.data.download.ArchiveTooBigException
import com.vincitikus.brekitt.data.download.SwitchGames
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** A compressed Switch game comes out as exactly the file it was made from. */
class SwitchGamesTest {
    @get:Rule val temp = TemporaryFolder()

    private fun convert(packed: ByteArray): ByteArray = runBlocking {
        val source = temp.newFile().apply { writeBytes(packed) }
        val target = File(temp.root, "out")
        SwitchGames.convert(source, target)
        target.readBytes()
    }

    private fun check(game: SwitchFixtures.Game) = assertArrayEquals(game.original, convert(game.packed))

    @Test fun onlyCompressedSwitchGamesGetAnotherName() {
        assertEquals("Zelda [v0].nsp", SwitchGames.convertedName("Zelda [v0].nsz"))
        assertEquals("Zelda.xci", SwitchGames.convertedName("Zelda.XCZ"))
        assertNull(SwitchGames.convertedName("Zelda.nsp"))
        assertNull(SwitchGames.convertedName("Zelda.zip"))
        assertNull(SwitchGames.convertedName("nsz"))
    }

    @Test fun aGameInOneStream() = check(SwitchFixtures.small())

    @Test fun aGameInBlocks() = check(SwitchFixtures.small(block = 14))

    @Test fun blocksThatDidNotGetSmallerAreKeptAsTheyWere() =
        check(SwitchFixtures.game(SwitchFixtures.nca(listOf(Section(0x4000, 100_001, 3, 1)), block = 15, incompressible = true)))

    @Test fun severalSectionsWithTheirOwnKeysAndOneWithoutAny() = check(
        SwitchFixtures.game(
            SwitchFixtures.nca(listOf(Section(0x4000, 0x8000, 3, 1), Section(0xC000, 0x200000, 4, 2), Section(0x20C000, 0x4200, 1, 3))),
            SwitchFixtures.nca(listOf(Section(0x4000, 5000, 3, 4)), seed = 8),
        ),
    )

    /** Nothing says how the bytes between the header and the first section are encrypted, because they are not. */
    @Test fun bytesBeforeTheFirstSectionAreCopied() =
        check(SwitchFixtures.game(SwitchFixtures.nca(listOf(Section(0x4C00, 60_000, 3, 1)))))

    @Test fun aSectionThatBeginsInsideTheHeader() =
        check(SwitchFixtures.game(SwitchFixtures.nca(listOf(Section(0xC00, 60_000, 3, 1)))))

    @Test fun theRoomBeforeTheFirstFileStays() = check(SwitchFixtures.game(SwitchFixtures.nca(listOf(Section(0x4000, 9000, 3, 1))), gap = 48))

    @Test fun aCartridge() = check(SwitchFixtures.cartridge(SwitchFixtures.nca(listOf(Section(0x4000, 90_000, 3, 1)), block = 14)))

    @Test fun progressAddsUpToTheWholeFile() = runBlocking {
        val game = SwitchFixtures.small()
        var total = 0L
        var done = 0L
        SwitchGames.convert(temp.newFile().apply { writeBytes(game.packed) }, File(temp.root, "out"), onStart = { total = it }) { done += it }
        assertEquals(game.original.size.toLong(), total)
        assertEquals(total, done)
    }

    @Test fun withoutRoomNothingIsWritten() {
        val game = SwitchFixtures.small()
        val source = temp.newFile().apply { writeBytes(game.packed) }
        val target = File(temp.root, "out")
        val error = assertThrows(ArchiveTooBigException::class.java) { runBlocking { SwitchGames.convert(source, target, freeSpace = { 1000 }) } }
        assertEquals(game.original.size.toLong(), error.needed)
        assertTrue(!target.exists())
    }

    @Test fun aCutOrForeignFileIsAnError() {
        val packed = SwitchFixtures.small().packed
        assertThrows(IOException::class.java) { convert(packed.copyOf(packed.size / 2)) }
        assertThrows(IOException::class.java) { convert(ByteArray(5000) { 3 }) }
        assertThrows(IOException::class.java) { convert(ByteArray(0)) }
        // Damage where the compressed part begins, right behind the table of one section.
        val table = String(packed, Charsets.ISO_8859_1).indexOf("NCZSECTN")
        assertThrows(IOException::class.java) { convert(packed.copyOf().also { it[table + 16 + 64] = 0 }) }
    }
}
