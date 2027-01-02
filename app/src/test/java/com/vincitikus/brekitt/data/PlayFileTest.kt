package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PlayFileTest {
    @get:Rule val folder = TemporaryFolder()

    /** ARMSX2 can't read a cue sheet. */
    @Test fun aPs2DiscIsStartedFromItsTrack() {
        val game = folder.newFolder("Game")
        val sheet = File(game, "Game.cue").apply { writeText("FILE \"Game (Track 1).bin\" BINARY\n  TRACK 01 MODE2/2352\nFILE \"Game (Track 2).bin\" BINARY\n") }
        val track = File(game, "Game (Track 1).bin").apply { writeBytes(ByteArray(200)) }
        File(game, "Game (Track 2).bin").writeBytes(ByteArray(100))
        assertEquals(track, EmulatorCatalog.playFile(game, "ps2"))
        assertEquals(track, EmulatorCatalog.playFile(sheet, "ps2"))
        assertEquals(sheet, EmulatorCatalog.playFile(game, "psx"))
        assertEquals(sheet, EmulatorCatalog.playFile(sheet, "psx"))
    }
}
