package com.vincitikus.brekitt.ui.console

import com.vincitikus.brekitt.data.systems.DeviceKind
import com.vincitikus.brekitt.data.systems.SystemCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CartridgeTest {
    @Test fun everyConsoleNamedHereIsInTheCatalogOnce() {
        val named = Cartridge.entries.flatMap { it.consoles.toList() }
        assertEquals(emptyList<String>(), named - SystemCatalog.systems.map { it.slug }.toSet())
        assertEquals(named.distinct(), named)
    }

    /** A console never borrows the drawing of another one. These have none of their own, and show covers where LaunchBox has no picture. */
    @Test fun consolesWithoutOne() {
        val without = SystemCatalog.systems.filter { it.kind == DeviceKind.Console || it.kind == DeviceKind.Disc }.filter { Cartridge.of(it.slug) == null }.map { it.slug }.toSet()
        assertEquals(
            setOf(
                "fds", "sega-pico", "gametank", "uzebox", "amstrad-gx4000", "vc-4000", "epoch-cassette-vision", "epoch-super-cassette-vision", "laseractive", "multivision",
                "sufami-turbo", "vflash",
            ), without,
        )
    }

    @Test fun labelsAreOnTheirPictures() = Cartridge.entries.forEach {
        assertTrue(it.name, it.label.left >= 0f && it.label.top >= 0f && it.label.right <= 1f && it.label.bottom <= 1f && it.label.width > 0.2f && it.label.height > 0.1f)
    }
}
