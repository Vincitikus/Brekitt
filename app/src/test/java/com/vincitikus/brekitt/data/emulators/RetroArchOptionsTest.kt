package com.vincitikus.brekitt.data.emulators

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RetroArchOptionsTest {
    @get:Rule val shared = TemporaryFolder()

    private val file get() = File(shared.root, "RetroArch/config/ScummVM/ScummVM.opt")
    private val line = "scummvm_video_hw_acceleration = \"disabled\"\n"

    @Test fun scummVmIsStartedWithoutTheOptionThatClosesRetroArch() {
        assertTrue(RetroArchOptions.prepare("scummvm", shared.root))
        assertEquals(line, file.readText())
        assertFalse(RetroArchOptions.prepare("scummvm", shared.root))
    }

    @Test fun otherOptionsAreKept() {
        file.parentFile!!.mkdirs()
        file.writeText("scummvm_speed = \"1\"")
        assertTrue(RetroArchOptions.prepare("scummvm", shared.root))
        assertEquals("scummvm_speed = \"1\"\n$line", file.readText())
    }

    @Test fun anOptionTheUserSetStays() {
        file.parentFile!!.mkdirs()
        file.writeText("scummvm_video_hw_acceleration = \"enabled\"\n")
        assertFalse(RetroArchOptions.prepare("scummvm", shared.root))
        assertEquals("scummvm_video_hw_acceleration = \"enabled\"\n", file.readText())
    }

    @Test fun otherCoresGetNothing() {
        assertFalse(RetroArchOptions.prepare("snes9x", shared.root))
        assertTrue(shared.root.list()!!.isEmpty())
    }

    @Test fun theGx4000IsPickedForItsOwnGamesOnly() {
        val common = File(shared.root, "RetroArch/config/cap32/cap32.opt").apply { parentFile!!.mkdirs(); writeText("cap32_model = \"464\"\ncap32_scr_crop = \"enabled\"\n") }
        val game = File(shared.root, "roms/amstrad-gx4000/Pang.cpr")
        assertTrue(RetroArchOptions.prepare("cap32", shared.root, "amstrad-gx4000", game))
        val own = File(common.parentFile, "amstrad-gx4000.opt")
        assertEquals("cap32_scr_crop = \"enabled\"\ncap32_model = \"6128+\"\n", own.readText())
        assertFalse(RetroArchOptions.prepare("cap32", shared.root, "amstrad-gx4000", game))
        assertFalse(RetroArchOptions.prepare("cap32", shared.root, "acpc", File(shared.root, "roms/acpc/Game.dsk")))
        assertTrue("464" in common.readText())
    }

    @Test fun theVc4000IsNotTakenForAnArcadia() {
        assertTrue(RetroArchOptions.prepare("amiarcadia", shared.root, "vc-4000", File(shared.root, "roms/vc-4000/Chess.bin")))
        assertEquals("amiarcadia_machine = \"Interton\"\n", File(shared.root, "RetroArch/config/AmiArcadia/vc-4000.opt").readText())
        assertFalse(RetroArchOptions.prepare("amiarcadia", shared.root, "arcadia-2001", File(shared.root, "roms/arcadia-2001/Cat.bin")))
    }
}
