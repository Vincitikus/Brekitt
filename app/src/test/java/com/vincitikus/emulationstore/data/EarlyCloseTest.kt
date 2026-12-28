package com.vincitikus.emulationstore.data

import com.vincitikus.emulationstore.data.emulators.EarlyClose
import com.vincitikus.emulationstore.data.emulators.EmulatorCatalog
import com.vincitikus.emulationstore.data.emulators.InstalledEmulator
import com.vincitikus.emulationstore.ui.detail.ownSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EarlyCloseTest {
    private var now = 0L
    private val early = EarlyClose { now }
    private fun emulator(id: String) = InstalledEmulator(EmulatorCatalog.all.first { it.id == id }, "test.$id")

    @Test fun anEmulatorThatClosesWithinSecondsIsReportedOnce() {
        early.started(emulator("dolphin"), "Luigi", "GameCube", others = false)
        now += 3_000
        early.returned()
        assertEquals("Luigi", early.closed.value?.game)
        early.seen()
        early.returned()
        assertNull(early.closed.value)
    }

    @Test fun aGameThatWasPlayedIsNotReported() {
        early.started(emulator("dolphin"), "Luigi", "GameCube", others = false)
        now += 60_000
        early.returned()
        assertNull(early.closed.value)
    }

    @Test fun retroArchClosingAnEarlierGameIsNotTheEnd() {
        early.started(emulator("retroarch"), "Monkey", "ScummVM", others = true)
        now += 400
        early.returned()
        assertNull(early.closed.value)
        now += 2_000
        early.returned()
        assertEquals("RetroArch", early.closed.value?.emulator)
    }

    @Test fun updatesAndDlcAreNotPartOfAGamesSize() {
        assertEquals(600L, ownSize(1_000, 400))
        assertEquals(1_000L, ownSize(1_000, 0))
        assertEquals("a sum that cannot be right is left alone", 1_000L, ownSize(1_000, 1_000))
    }
}
