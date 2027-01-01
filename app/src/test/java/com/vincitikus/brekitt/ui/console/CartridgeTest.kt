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
                "gametank", "uzebox", "epoch-cassette-vision", "laseractive", "sufami-turbo", "vflash",
            ), without,
        )
    }

    @Test fun labelsAreOnTheirPictures() = Cartridge.entries.forEach {
        assertTrue(it.name, it.label.left >= 0f && it.label.top >= 0f && it.label.right <= 1f && it.label.bottom <= 1f && it.label.width > 0.2f && it.label.height > 0.1f)
    }

    /** Every one has a real thing standing in for it, with the label where the picture has it. */
    @Test fun realOnes() {
        assertEquals(emptyList<Cartridge>(), Cartridge.entries.filter { it.real == null })
        assertEquals(Cartridge.entries.size, Cartridge.entries.map { it.real!!.url }.distinct().size)
        for (one in Cartridge.entries) with(one.real!!) {
            assertTrue(one.name, label.left >= 0f && label.top >= 0f && label.right <= 1f && label.bottom <= 1f && label.width > 0.2f && label.height > 0.1f)
            // It is as large on the screen as the drawing that may stand in for it.
            assertEquals(one.name, 1f, aspect / one.aspect, 0.25f)
        }
    }
}
