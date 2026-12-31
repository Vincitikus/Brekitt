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

    /** Consoles that were sold with cartridges, cards or discs all have a picture of one. */
    @Test fun everyConsoleHasOne() {
        val without = SystemCatalog.systems.filter { it.kind == DeviceKind.Console || it.kind == DeviceKind.Disc }.filter { Cartridge.of(it.slug) == null }.map { it.slug }
        assertEquals(emptyList<String>(), without)
    }

    @Test fun labelsAreOnTheirPictures() = Cartridge.entries.forEach {
        assertTrue(it.name, it.label.left >= 0f && it.label.top >= 0f && it.label.right <= 1f && it.label.bottom <= 1f && it.label.width > 0.2f && it.label.height > 0.2f)
    }
}
