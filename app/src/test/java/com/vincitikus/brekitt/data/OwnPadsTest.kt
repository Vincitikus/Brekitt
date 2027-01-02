package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.controllers.OwnPads
import com.vincitikus.brekitt.data.controllers.Pad
import com.vincitikus.brekitt.data.controllers.PadLayout
import com.vincitikus.brekitt.data.controllers.PadLink
import com.vincitikus.brekitt.data.controllers.Plugs
import com.vincitikus.brekitt.data.controllers.Seats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnPadsTest {
    @Test fun rightStickOnZ() {
        val maps = PadLayout.maps(
            listOf("# comment", "key 304   BUTTON_A", "key 0x220 DPAD_UP", "key 312 BUTTON_L2", "key usage 0x0c0223 HOME", "axis 0x02 Z", "axis 0x05 RZ", "axis 0x0a BRAKE", "axis 0x09 GAS flat 15", "axis 0x01 invert Y", "axis 0x03 RX"),
            setOf("Z", "RZ", "BRAKE", "GAS", "Y"),
        )
        assertEquals(listOf("k304>k304", "k544>a17:-1", "k312>a2:1", "a2>a3", "a5>a4", "a10>a2", "a9>a5", "a1>a1:-1"), maps)
    }

    @Test fun triggersOnZ() {
        val maps = PadLayout.maps(listOf("axis 0x02 Z", "axis 0x05 RZ", "axis 0x03 RX", "axis 0x04 RY"), setOf("Z", "RZ", "RX", "RY"))
        assertEquals(setOf("a2>a2", "a5>a5", "a3>a3", "a4>a4"), maps.toSet())
    }

    @Test fun triggersThatAreButtons() =
        assertEquals(listOf("k312>a2:1", "k313>a5:1"), PadLayout.maps(listOf("key 312 BUTTON_L2", "key 313 BUTTON_R2"), emptySet()))

    @Test fun theSameControllerTwice() {
        val nodes = OwnPads.nodes(
            listOf("node /dev/input/event1 0", "node /dev/input/event4 1", "node /dev/input/event5 1") + listOf(1 to "k", 4 to "d", 5 to "d").flatMap { (n, d) ->
                listOf("info Path: /dev/input/event$n", "info Descriptor: $d", "info KeyLayoutFile: /vendor/usr/keylayout/V.kl")
            },
        )
        fun pad(id: String) = Pad(id, id.substringBefore('#'), 3, "Pad", PadLink.Wired)
        assertEquals("/dev/input/event4", OwnPads.pathOf(pad("d"), nodes)?.path)
        assertEquals("/dev/input/event5", OwnPads.pathOf(pad("d#2"), nodes)?.path)
        assertNull("only controllers", OwnPads.pathOf(pad("k"), nodes))
        assertTrue(nodes.all { it.layout == "/vendor/usr/keylayout/V.kl" })
    }

    @Test fun whereAMultitapHasItsPlayers() {
        fun all(players: Int) = (0 until players).map { Plugs.Multitap.of(it, players) }
        assertEquals(listOf(listOf(1), listOf(2)), all(2))
        assertEquals(listOf(listOf(1), listOf(2, 3), listOf(4)), all(3))
        assertEquals(listOf(listOf(1), listOf(2, 3), listOf(4), listOf(5)), all(4))
        assertEquals(listOf(1, 3, 4, 5, 2, 6, 7, 8), all(8).map { it.single() })
        assertEquals(listOf(1, 2, 4, 5, 5, 8), listOf(1, 2, 3, 4, 5, 8).map(Plugs.Multitap::count))
        assertEquals(1, Plugs.Multitap.playerOf(3, 4))
        assertEquals(listOf(1, 2, 3), (0..2).map { Plugs.InOrder.of(it, 3).single() })
    }

    @Test fun nobodyMovesUpDuringAGame() {
        val three = Seats(emptyList()).with(listOf("a", "b", "c"))
        val two = three.with(listOf("b", "c"))
        assertEquals(listOf(null, "b", "c"), two.seats)
        assertEquals(listOf("d", "b", "c", "e"), two.with(listOf("b", "c", "d", "e")).seats)
    }

    @Test fun buttonsKeepTheirPlace() {
        val nintendo = listOf("key 304 BUTTON_B", "key 305 BUTTON_A", "key 307 BUTTON_X", "key 308 BUTTON_Y")
        assertEquals(listOf("k304>k304", "k305>k305", "k307>k308", "k308>k307"), PadLayout.maps(nintendo, emptySet(), byName = true))
        assertEquals(PadLayout.maps(nintendo, emptySet(), byName = true), PadLayout.maps(nintendo, emptySet()))
        // A handheld's copy of it: the right button is the one that Linux calls the lower one.
        assertEquals(listOf("k304>k305", "k305>k304"), PadLayout.maps(listOf("key 304 BUTTON_A", "key 305 BUTTON_B"), emptySet(), byName = true))
        assertEquals(listOf("k304>k304", "k305>k305"), PadLayout.maps(listOf("key 304 BUTTON_A", "key 305 BUTTON_B"), emptySet()))
    }
}
