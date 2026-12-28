package com.vincitikus.emulationstore.data.emulators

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
}
