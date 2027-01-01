package com.vincitikus.brekitt.ui.console

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** The numbers are those of real pictures: width to height, and how much of the picture is not see-through. */
class CartridgeCheckTest {
    private fun check(expected: Shows, console: String, aspect: Float, filled: Float = 1f) = assertEquals("$console $aspect", expected, CartridgeCheck.of(console, aspect) { filled })

    @Test fun stickersGoOnTheCartridge() {
        check(Shows.Sticker, "switch-2", 0.828f, 0.998f)
        check(Shows.Sticker, "switch", 0.83f, 0.998f)
        check(Shows.Sticker, "gba", 1.94f)
        check(Shows.Sticker, "gb", 1.13f, 0.977f)
        check(Shows.Sticker, "gamegear", 1.20f)
        check(Shows.Sticker, "nes", 0.56f)
        check(Shows.Sticker, "n64", 0.88f, 0.96f)
    }

    /** A sticker fills the label of the drawing, so the two must have nearly the same shape. */
    @Test fun labelsHaveTheShapeOfTheStickers() {
        for ((console, shapes) in CartridgeCheck.stickers) {
            val drawn = Cartridge.of(console)!!
            val label = drawn.real!!.run { aspect * label.width / label.height }
            val sticker = (shapes.start + shapes.endInclusive) / 2
            assertEquals(console, 1f, label / sticker, 0.2f)
        }
    }

    @Test fun otherThingsAreNotCartridges() {
        check(Shows.Other, "switch", 1f)
        check(Shows.Other, "switch", 2.99f, 0.06f)
        check(Shows.Other, "switch", 1.47f, 0.94f)
    }

    @Test fun cartridgesStay() {
        check(Shows.Cartridge, "switch", 0.67f)
        check(Shows.Cartridge, "switch", 0.78f, 0.989f)
        check(Shows.Cartridge, "switch-2", 0.69f)
        check(Shows.Cartridge, "gba", 1.74f)
        check(Shows.Cartridge, "gba", 2.02f, 0.907f)
        check(Shows.Cartridge, "gba", 1.96f, 0.934f)
        check(Shows.Cartridge, "gb", 1.01f)
        check(Shows.Cartridge, "nds", 0.92f)
        check(Shows.Cartridge, "3ds", 1f)
        check(Shows.Cartridge, "nes", 1.52f)
        check(Shows.Cartridge, "genesis", 0.93f)
        check(Shows.Cartridge, "colecovision", 1.28f)
    }

    @Test fun pixelsAreOnlyLookedAtWhenTheyMatter() {
        CartridgeCheck.of("snes", 1.35f) { fail("looked"); 0f }
        CartridgeCheck.of("switch", 0.68f) { fail("looked"); 0f }
    }
}
