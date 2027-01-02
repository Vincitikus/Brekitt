package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.controllers.Pad
import com.vincitikus.brekitt.data.controllers.PadLink
import com.vincitikus.brekitt.data.controllers.Pads
import com.vincitikus.brekitt.data.controllers.PlayerFiles
import com.vincitikus.brekitt.data.controllers.RetroArchFolders
import com.vincitikus.brekitt.data.emulators.EmulatorCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerFilesTest {
    private val sticks = setOf(0, 1, 11, 14, 15, 16)
    private val xbox = Pad("x", "desc-x", 5, "Xbox Wireless Controller", PadLink.Bluetooth, vendor = 0x045e, product = 0x02e0, number = 2, axes = sticks + setOf(17, 18), port = 1)
    private val eight = Pad("8", "desc-8", 7, "8BitDo & Friends", PadLink.Bluetooth, vendor = 0x2dc8, product = 0x6012, number = 3, axes = sticks + setOf(22, 23), port = 3)

    @Test fun retroArchKeepsTheRestAndChangesOnlyThePlayers() {
        val first = PlayerFiles.retroArch("video_smooth = \"true\"\n", listOf(xbox, eight))
        assertTrue(first, "input_player1_reserved_device = \"045e:02e0\"" in first && "input_player2_reserved_device = \"2dc8:6012\"" in first)
        val swapped = PlayerFiles.retroArch(first, listOf(eight))
        assertTrue("input_player1_reserved_device = \"2dc8:6012\"" in swapped)
        assertFalse("nobody is Player 2 any more", "input_player2" in swapped)
        assertEquals(1, Regex("notification_show").findAll(swapped).count())
        assertTrue(PlayerFiles.retroArch(swapped, emptyList()).startsWith("video_smooth = \"true\"\n"))
    }

    @Test fun everyCoreHasItsFolder() =
        assertEquals(emptyList<String>(), EmulatorCatalog.RetroArchCores.values.distinct().filter { RetroArchFolders.of(it) == null })

    @Test fun dolphinGetsWholeControllers() {
        val made = PlayerFiles.dolphin("", listOf(xbox, eight))
        assertTrue(made, "[GCPad1]\nDevice = Android/2/Xbox Wireless Controller\n" in made)
        assertTrue("[GCPad2]\nDevice = Android/3/8BitDo & Friends\n" in made)
        assertTrue("its triggers are the brake and the gas", "Triggers/L = `Axis 23+`" in made)
        assertEquals("the same players change nothing", made, PlayerFiles.dolphin(made, listOf(xbox, eight)))
    }

    @Test fun dolphinButtonsGoWithTheController() {
        val own = PlayerFiles.dolphin("", listOf(xbox)).replace("Buttons/A = `Button A`", "Buttons/A = `Button Y`")
        val moved = PlayerFiles.dolphin(own, listOf(eight, xbox))
        val (one, two) = moved.split("[GCPad2]")
        assertTrue(two, "Buttons/A = `Button Y`" in two && "Device = Android/2/Xbox" in two)
        assertTrue(one, "Device = Android/3/8BitDo" in one)
    }

    @Test fun wiiRemotesAreOnlyPassedOn() {
        assertEquals("", PlayerFiles.dolphin("", listOf(xbox), "Wiimote"))
        val made = PlayerFiles.dolphin("[Wiimote1]\nDevice = Android/9/Old\nButtons/A = `Button A`\nSource = 1\n", listOf(xbox, eight), "Wiimote")
        assertTrue(made, "[Wiimote2]\nDevice = Android/3/8BitDo & Friends\nButtons/A = `Button A`\nSource = 1\n" in made)
    }

    @Test fun dolphinPlugsInAsManyAsPlay() {
        val two = PlayerFiles.dolphinPorts("[Core]\nSIDevice2 = 5\n", 3)
        assertTrue(two, "SIDevice1 = 6" in two && "SIDevice2 = 5" in two)
        assertFalse("the first one is plugged in already", "SIDevice0" in two)
        assertTrue("SIDevice1 = 0" in PlayerFiles.dolphinPorts(two, 1))
    }

    @Test fun edenConnectsExactlyThePlayers() {
        val two = PlayerFiles.eden("[Controls]\nplayer_0_type\\default=true\nplayer_0_type=0\n[Core]\nx=1\n", listOf(xbox, eight))
        assertTrue(two, "player_1_connected = true" in two && "player_1_connected\\default = false" in two)
        assertTrue("player_0_button_b = \"engine:android,guid:00000000000002e0000000000000045e,port:1,button:96\"" in two)
        assertTrue("its A is where Android says", "player_1_button_a = \"engine:android,guid:00000000000060120000000000002dc8,port:3,button:96\"" in two)
        assertTrue(two.trim().endsWith("[Core]\nx=1"))
        val alone = PlayerFiles.eden(two, listOf(eight))
        assertTrue("player_1_connected = false" in alone)
        assertTrue("player_0_button_a = \"engine:android,guid:00000000000060120000000000002dc8,port:3,button:96\"" in alone)
    }

    @Test fun edenHasAOnTheRightOfANintendoController() {
        val pro = eight.copy(vendor = 0x057e, product = 0x2009)
        val byPlace = PlayerFiles.eden("", listOf(pro))
        fun a(text: String) = text.lines().first { it.startsWith("player_0_button_a") && "default" !in it }.substringAfterLast(":")
        assertEquals("97\"", a(byPlace))
        // What Eden chose by itself, wrong where Android goes by the names.
        val byName = PlayerFiles.eden(byPlace, listOf(pro.copy(byName = true)))
        assertEquals("96\"", a(byName))
        // But not what a person chose.
        val chosen = byPlace.replace("button:97", "button:105")
        assertEquals(chosen, PlayerFiles.eden(chosen, listOf(pro.copy(byName = true))))
        assertTrue(Pads.rightIsA("# x\nkey 304   BUTTON_B\nkey 305   BUTTON_A\n"))
        assertTrue(Pads.rightIsA("key 0x130   BUTTON_B\nkey 0x131   BUTTON_A\n"))
        assertFalse(Pads.rightIsA("key 305 BUTTON_B"))
        assertEquals(listOf(true, true, false, null), listOf(305 to 96, 304 to 97, 305 to 97, 307 to 99).map { (scan, key) -> Pads.rightIsA(scan, key) })
    }

    @Test fun edenKeepsChosenButtonsAndFollowsThePort() {
        val own = PlayerFiles.eden("", listOf(xbox)).replace("port:1,button:96\"", "port:1,button:104\"")
        val now = PlayerFiles.eden(own, listOf(eight, xbox.copy(port = 2)))
        assertTrue(now, "player_1_button_b = \"engine:android,guid:00000000000002e0000000000000045e,port:2,button:104\"" in now)
    }

    @Test fun cemuGetsAGamePadAndProControllers() {
        val one = PlayerFiles.cemu(null, 0, xbox)
        assertTrue(one, "<type>Wii U GamePad</type>" in one && "<uuid>desc-x</uuid>" in one)
        // "Up" is the 11th button of a GamePad and the 12th of a Pro Controller.
        assertTrue("<mapping>11</mapping>\n\t\t\t\t<button>34</button>" in one)
        val two = PlayerFiles.cemu(null, 1, eight)
        assertTrue(two, "<type>Wii U Pro Controller</type>" in two && "<mapping>12</mapping>\n\t\t\t\t<button>34</button>" in two && "8BitDo &amp; Friends" in two)
        val changed = PlayerFiles.cemu(one.replace("<button>34<", "<button>99<"), 0, eight)
        assertTrue("its buttons stay", "<button>99<" in changed && "<uuid>desc-8</uuid>" in changed && "desc-x" !in changed)
    }

    @Test fun flycastGetsAPortForEachPlayer() {
        val built = Pad("b", "desc-b", 1, "Built-in", PadLink.BuiltIn)
        val two = PlayerFiles.flycast("[config]\nx = 1\n\n[input]\ndevice2 = 10\ndevice3 = 0\n", listOf(xbox, eight), listOf(built, xbox, eight))
        assertTrue(two, "maple_desc-x = 0" in two && "maple_desc-8 = 1" in two && "maple_desc-b = -1" in two && "x = 1" in two)
        assertTrue(two, "device2 = 0" in two && "device3 = 10" in two)
        val alone = PlayerFiles.flycast(two, listOf(built), listOf(built))
        assertTrue(alone, "maple_desc-b = 0" in alone && "device2 = 10" in alone)
    }
}
