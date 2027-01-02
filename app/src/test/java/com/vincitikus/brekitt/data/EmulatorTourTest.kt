package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.controllers.EmulatorTour
import com.vincitikus.brekitt.data.controllers.Hands
import com.vincitikus.brekitt.data.controllers.Shown
import com.vincitikus.brekitt.data.controllers.Stop
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class EmulatorTourTest {
    private fun node(text: String, at: Int, more: String = "", inside: String = "") =
        """<node text="$text" content-desc="" class="View" package="emu" bounds="[0,${at}][1000,${at + 100}]" $more>$inside</node>"""
    private fun page(vararg nodes: String) = """<?xml version="1.0"?><hierarchy rotation="0"><node text="" package="emu" bounds="[0,0][1000,1000]">${nodes.joinToString("")}</node></hierarchy>"""

    /** An emulator whose pages change with what is touched. */
    private class Emulator(var xml: String, val touched: Emulator.(Int) -> Unit) : Hands {
        val taps = ArrayList<Int>()
        var swipes = 0
        override suspend fun look() = Shown.read(xml, "emu")
        override suspend fun tap(x: Int, y: Int) { taps += y; touched(y) }
        override suspend fun swipe(x: Int, fromY: Int, toY: Int) { swipes++; touched(-1) }
    }

    private val settings = Stop.Tap(setOf("Settings"))
    private val input = Stop.Tap(setOf("Input", "Eingabe"))

    @Test fun `it finds its way to a switch further down and turns it on`() = runTest {
        fun row(on: Boolean) = node("", 300, inside = node("Mapping", 300) + """<node text="" package="emu" checkable="true" checked="$on" bounds="[900,340][960,390]"/>""")
        val other = node("", 100, inside = node("Other", 100) + """<node text="" package="emu" checkable="true" checked="true" bounds="[900,140][960,190]"/>""")
        val list = """<node text="" package="emu" scrollable="true" bounds="[0,0][1000,900]"/>"""
        val emulator = Emulator(page("""<node text="" class="android.widget.ImageButton" clickable="true" package="emu" bounds="[0,0][80,80]"/>""")) { y ->
            xml = when (y) {
                40 -> page(node("Settings", 200))
                250 -> page(node("Settings", 200), node("Eingabe", 400))
                450 -> page(list, other)
                -1 -> page(list, other, row(false))
                365 -> page(list, other, row(true))
                else -> error("Touched $y")
            }
        }
        EmulatorTour(listOf(Stop.Menu(), settings, input), listOf(Stop.Switch(setOf("Mapping"), true))).walk(emulator)
        assertEquals(listOf(40, 250, 450, 365), emulator.taps)
    }

    @Test fun `a switch that is right already and pages that are open stay as they are`() = runTest {
        val emulator = Emulator(page(node("Mapping", 300, "checkable=\"true\" checked=\"true\""))) { error("Touched $it") }
        EmulatorTour(listOf(Stop.Menu(), settings), listOf(Stop.Switch(setOf("Mapping"), true))).walk(emulator)
        assertTrue(emulator.taps.isEmpty())
    }

    @Test fun `a choice waits for its dialog`() = runTest {
        val behind = page(node("Controllers", 0), node("Player 1", 200), node("Brekitt Player 1", 500))
        var looks = 0
        val emulator = object : Hands {
            var xml = behind
            val taps = ArrayList<Int>()
            override suspend fun look(): List<Shown> {
                if (taps.size == 1 && ++looks == 2) xml = page(node("Player 1", 100), node("Brekitt Player 1", 700))
                return Shown.read(xml, "emu")
            }
            override suspend fun tap(x: Int, y: Int) { taps += y; if (y == 750) xml = behind }
            override suspend fun swipe(x: Int, fromY: Int, toY: Int) = Unit
        }
        val title = setOf("Controllers")
        EmulatorTour(listOf(settings), listOf(Stop.Tap(setOf("Player 1")), Stop.Choose(setOf("Brekitt Player 1"), title), Stop.See(title))).walk(emulator)
        assertEquals(listOf(250, 750), emulator.taps)
    }

    @Test fun `a menu that lies over a larger page is the one that is scrolled`() = runTest {
        val games = """<node text="" package="emu" scrollable="true" bounds="[0,100][1000,1000]"/>"""
        val menu = """<node text="" package="emu" scrollable="true" bounds="[0,0][300,1000]"/>"""
        val hands = object : Hands {
            var down = false
            val taps = ArrayList<Int>()
            override suspend fun look() = Shown.read(if (down) page(games, menu, node("Input", 800)) else page(games, menu, node("Audio", 800)), "emu")
            override suspend fun tap(x: Int, y: Int) { taps += y }
            override suspend fun swipe(x: Int, fromY: Int, toY: Int) { assertEquals(150, x); down = fromY > toY }
        }
        EmulatorTour(emptyList(), listOf(input)).walk(hands)
        assertEquals(listOf(850), hands.taps)
    }

    @Test fun `a page that was left further down is scrolled up`() = runTest {
        val list = """<node text="" package="emu" scrollable="true" bounds="[0,0][1000,900]"/>"""
        val hands = object : Hands {
            var at = 2
            val taps = ArrayList<Int>()
            override suspend fun look() = Shown.read(if (at == 0) page(list, node("Player 1", 200)) else page(list, node("Player 4", 200)), "emu")
            override suspend fun tap(x: Int, y: Int) { taps += y }
            override suspend fun swipe(x: Int, fromY: Int, toY: Int) { at = (at + if (fromY > toY) 1 else -1).coerceIn(0, 3) }
        }
        EmulatorTour(emptyList(), listOf(Stop.Tap(setOf("Player 1")))).walk(hands)
        assertEquals(listOf(250), hands.taps)
    }

    @Test fun `the first choice of a dialog is the one below its title`() = runTest {
        val title = setOf("Controllers")
        val emulator = Emulator(page(node("Player 1", 100), node("Automatic: next", 300), node("Pad", 500), node("Cancel", 700))) { xml = page(node("Controllers", 0)) }
        EmulatorTour(emptyList(), listOf(Stop.First(setOf("Player 1"), title), Stop.See(title))).walk(emulator)
        assertEquals(listOf(350), emulator.taps)
    }

    @Test fun `a switch of another label is left alone`() = runTest {
        fun switch(y: Int) = """<node text="" package="emu" checkable="true" checked="false" bounds="[900,${y}][960,${y + 90}]"/>"""
        val list = """<node text="" package="emu" scrollable="true" bounds="[0,0][1000,900]"/>"""
        val emulator = Emulator(page(list, node("Rumble", 300), switch(310), node("Mapping", 900))) { y ->
            xml = if (y == -1) page(list, node("Mapping", 400), switch(410)) else page(list, node("Mapping", 400), switch(410).replace("false", "true"))
        }
        EmulatorTour(emptyList(), listOf(Stop.Switch(setOf("Mapping"), true))).walk(emulator)
        assertEquals(listOf(455), emulator.taps)
    }

    @Test fun `of several windows the one in front counts`() {
        fun window(layer: Int, inside: String) = """<window index="0" layer="$layer"><hierarchy rotation="0">$inside</hierarchy></window>"""
        val xml = "UI hierchary dumped\n<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><displays><display id=\"0\">" + window(1, node("Controllers", 0)) +
            window(9, node("Clock", 0).replace("\"emu\"", "\"system\"")) + window(2, node("Brekitt Player 1", 0)) + "</display></displays>"
        assertEquals(listOf("Brekitt Player 1"), Shown.read(xml.substringAfter('\n'), "emu").map(Shown::label))
    }

    @Test fun `it gives up when the page looks different, and never touches another app`() {
        val emulator = Emulator(page(node("Settings", 200)).replace("\"emu\"", "\"other\"")) { error("Touched $it") }
        assertThrows(IOException::class.java) { runTest { EmulatorTour(listOf(Stop.Menu(), settings), listOf(Stop.See(setOf("x")))).walk(emulator) } }
        assertTrue(emulator.taps.isEmpty())
    }
}
