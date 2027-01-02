package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.controllers.Pad
import com.vincitikus.brekitt.data.controllers.PadLink
import com.vincitikus.brekitt.data.controllers.PlayerFiles
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every kind of controller as Android 15 reports it, measured on a device, and where its buttons end up. */
class ControllerTypesTest {
    private val sticks = setOf(0, 1, 15, 16)
    /** [face]: what the right, lower, upper and left button arrive as. */
    private class Type(val name: String, val vendor: Int, val product: Int, val axes: Set<Int>, val face: List<Int>, val keys: Boolean, val byName: Boolean = false, val onTheRight: Boolean = true)
    private val z = setOf(11, 14); private val rx = setOf(12, 13); private val lr = setOf(17, 18); private val pedals = setOf(22, 23)
    private val byPlace = listOf(97, 96, 100, 99)
    private val types = listOf(
        Type("Built-in", 0x2020, 0x0111, sticks + z + pedals, byPlace, true, onTheRight = false),
        Type("Xbox One S", 0x045e, 0x02e0, sticks + z + lr, byPlace, false),
        Type("Xbox One S, newer", 0x045e, 0x02fd, sticks + z + lr, byPlace, false),
        Type("Xbox Series", 0x045e, 0x0b13, sticks + z + lr, byPlace, false),
        Type("Xbox 360", 0x045e, 0x028e, sticks + z + lr, byPlace, false),
        Type("DualSense", 0x054c, 0x0ce6, sticks + z + lr, byPlace, true),
        Type("Switch Pro", 0x057e, 0x2009, sticks + z, listOf(96, 97, 99, 100), true, byName = true),
        Type("8BitDo with buttons", 0x2dc8, 0x6101, sticks + z, byPlace, true, onTheRight = false),
        Type("8BitDo", 0x2dc8, 0x6012, sticks + z + lr, byPlace, true, onTheRight = false),
        Type("Unknown", 0x1234, 0x5678, sticks + z + lr, byPlace, true, onTheRight = false),
        Type("Unknown, other axes", 0x1234, 0x5678, sticks + z + rx, byPlace, true, onTheRight = false),
        Type("Unknown, other axes only", 0x1234, 0x5678, sticks + z + rx, byPlace, false, onTheRight = false),
    )
    private fun pad(type: Type) = Pad("p", "desc", 5, type.name, PadLink.Bluetooth, vendor = type.vendor, product = type.product, axes = type.axes, byName = type.byName, triggerKeys = type.keys)
    private fun Type.rightStick() = if (12 in axes) 12 to 13 else 11 to 14
    private fun Type.triggers() = when { 17 in axes -> 17 to 18; 23 in axes -> 23 to 22; keys -> null; else -> 11 to 14 }
    /** What A, B, X and Y of a Nintendo console should be: by place, or by name where the maker does not tell. */
    private fun Type.nintendo() = if (onTheRight) face else listOf(96, 97, 99, 100)

    @Test fun eden() = types.forEach { type ->
        val lines = PlayerFiles.eden("", listOf(pad(type))).lines()
        fun of(button: String) = lines.first { it.startsWith("player_0_$button") && "default" !in it }.substringAfter('"').removeSuffix("\"").split(',').associate { it.substringBefore(':') to it.substringAfter(':') }
        assertEquals(type.name, type.nintendo(), listOf("a", "b", "x", "y").map { of("button_$it").getValue("button").toInt() })
        val triggers = type.triggers().takeIf { !type.keys }
        assertEquals(type.name, triggers?.let { "${it.first}" to "${it.second}" } ?: ("104" to "105"), if (triggers != null) of("button_zl")["axis"] to of("button_zr")["axis"] else of("button_zl")["button"] to of("button_zr")["button"])
        assertEquals(type.name, type.rightStick().let { "${it.first}" to "${it.second}" }, of("rstick").let { it["axis_x"] to it["axis_y"] })
        assertEquals(type.name, listOf("102", "103", "106", "107", "108", "109"), listOf("l", "r", "lstick", "rstick", "plus", "minus").map { of("button_$it")["button"] })
        assertEquals(type.name, listOf("16-", "16+", "15-", "15+"), listOf("dup", "ddown", "dleft", "dright").map { of("button_$it").let { at -> at["axis"] + at["invert"] } })
    }

    /** Eden's own choice is the trigger's button wherever there is one. */
    @Test fun edensTriggersFollowWhatTheControllerSends() = types.filter { it.keys }.forEach { type ->
        val buttons = pad(type)
        fun zl(text: String) = text.lines().first { it.startsWith("player_0_button_zl") && "default" !in it }.substringAfter('"').removeSuffix("\"")
        val byButton = PlayerFiles.eden("", listOf(buttons))
        assertEquals(type.name, "104", zl(byButton).substringAfter("button:"))
        val byAxis = PlayerFiles.eden(byButton, listOf(buttons.copy(movingTriggers = true)))
        assertEquals(type.name, type.triggers()?.let { "axis:${it.first},threshold:0.25,invert:+" } ?: "button:104", zl(byAxis).substringAfter("port:0,"))
        assertEquals(type.name, zl(byButton), zl(PlayerFiles.eden(byAxis, listOf(buttons))))
        // The person's own choice stays.
        val own = byButton.replace("button:104", "button:106")
        assertEquals(type.name, zl(own), zl(PlayerFiles.eden(own, listOf(buttons.copy(movingTriggers = true)))))
    }

    @Test fun triggersThatMoveAreLearned() {
        val habits = com.vincitikus.brekitt.data.controllers.TriggerHabits()
        assertEquals(listOf(false, true), listOf(habits.pressed("a"), habits.pulled("a")))
        assertEquals("the axis may still come", false, habits.pressed("a"))
        assertEquals(setOf("a"), habits.moving)
        assertEquals("it stayed still", true, habits.pressed("a"))
        assertEquals(emptySet<String>(), habits.moving)
    }

    /** What was set up on one kind of controller has to work on the one that plays now. */
    @Test fun dolphinsButtonsFitTheController() {
        val text = "[GCPad1]\nDevice = Android/1/Built-in\nButtons/A = `Button A`\nTriggers/L = `Axis 23+` | `Button L2` | `Android/9/Other:Trigger L`\nTriggers/R-Analog = `Axis 22+`\nC-Stick/Up = `Axis 14-`\n"
        fun of(type: Type, key: String) = PlayerFiles.dolphin(text, listOf(pad(type))).lines().first { it.startsWith("$key ") || it.startsWith("$key=") }.substringAfter('=').trim()
        fun type(name: String) = types.first { it.name == name }
        assertEquals("`Axis 23+` | `Button L2` | `Android/9/Other:Trigger L`", of(type("Built-in"), "Triggers/L"))
        assertEquals("`Axis 17+` | `Android/9/Other:Trigger L`", of(type("Xbox Series"), "Triggers/L"))
        assertEquals("`Axis 18+`", of(type("Xbox Series"), "Triggers/R-Analog"))
        assertEquals("`Button L2` | `Android/9/Other:Trigger L`", of(type("Switch Pro"), "Triggers/L"))
        assertEquals("`Button R2`", of(type("Switch Pro"), "Triggers/R-Analog"))
        assertEquals("`Axis 17+` | `Button L2` | `Android/9/Other:Trigger L`", of(type("DualSense"), "Triggers/L"))
        types.forEach { assertEquals(it.name, "`Axis 14-`", of(it, "C-Stick/Up")) }
    }

    /** What the person set up for one controller is there again when it plays again, also after another took its place. */
    @Test fun ownButtonsComeBack() {
        val own = pad(types[0]).copy(descriptor = "own"); val xbox = pad(types[3]).copy(descriptor = "xbox")
        val chosen = mutableMapOf<String, Map<String, String>>()

        val dolphin = "[GCPad1]\nDevice = Android/1/Built-in\nButtons/A = `Button Y`\nTriggers/L = `Axis 23+`\n"
        val dolphinAfter = PlayerFiles.dolphin(PlayerFiles.dolphin(dolphin, listOf(xbox), chosen = chosen), listOf(own), chosen = chosen)
        assertEquals(listOf("Buttons/A = `Button Y`", "Triggers/L = `Axis 23+`"), dolphinAfter.lines().map { it.trim() }.filter { "/A" in it || "/L " in it })

        fun eden(text: String) = text.lines().first { it.startsWith("player_0_button_a") && "default" !in it }.substringAfter("button:").removeSuffix("\"")
        val first = PlayerFiles.eden("", listOf(own)).replace("button:96", "button:107")
        assertEquals("107", eden(first))
        val edenOther = PlayerFiles.eden(first, listOf(xbox), chosen)
        assertEquals("97", eden(edenOther))
        assertEquals("107", eden(PlayerFiles.eden(edenOther, listOf(own), chosen)))

        fun cemuA(text: String) = Regex("<mapping>1</mapping>\\s*<button>(\\d+)</button>").find(text)!!.groupValues[1]
        val mine = PlayerFiles.cemu(null, 0, own).replace("<button>96</button>", "<button>107</button>")
        PlayerFiles.cemuChosen(mine, chosen)
        val other = PlayerFiles.cemu(mine, 0, xbox, chosen)
        assertEquals("the buttons of another kind are not taken over", PlayerFiles.cemu(null, 0, xbox), other)
        assertEquals("107", cemuA(PlayerFiles.cemu(other, 0, own, chosen)))
    }

    /** One player's buttons can name another controller, which would then move both. */
    @Test fun noControllerMovesTwoPlayersInDolphin() {
        val one = pad(types[6]).copy(id = "1", number = 1); val two = pad(types[1]).copy(id = "2", number = 2)
        val text = "[GCPad1]\nDevice = Android/1/Switch Pro\nButtons/A = `Button A` | `Android/2/Xbox One S:Button A`\n"
        assertEquals("Buttons/A = `Button A`", PlayerFiles.dolphin(text, listOf(one, two)).lines().first { it.startsWith("Buttons/A") }.trim())
    }

    @Test fun cemu() = types.forEach { type ->
        val file = PlayerFiles.cemu(null, 0, pad(type))
        val buttons = Regex("<mapping>(\\d+)</mapping>\\s*<button>(\\d+)</button>").findAll(file).associate { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        // A, B, X, Y, L, R, ZL, ZR, + and -. It only knows one pair of trigger axes.
        assertEquals(type.name, type.nintendo() + listOf(102, 103) + (if (17 in type.axes && !type.keys) listOf(42, 43) else listOf(104, 105)) + listOf(108, 109), (1..10).map(buttons::get))
    }

    @Test fun dolphin() = types.forEach { type ->
        val file = PlayerFiles.dolphin("", listOf(pad(type)))
        fun of(key: String) = file.lines().first { it.startsWith("$key ") || it.startsWith("$key=") }.substringAfter('=').trim()
        assertEquals(type.name, type.triggers()?.let { if (type.keys) "`Axis ${it.first}+` | `Button L2`" to "`Axis ${it.second}+` | `Button R2`" else "`Axis ${it.first}+`" to "`Axis ${it.second}+`" } ?: ("`Button L2`" to "`Button R2`"), of("Triggers/L") to of("Triggers/R"))
        assertEquals(type.name, type.rightStick().let { "`Axis ${it.first}+`" to "`Axis ${it.second}+`" }, of("C-Stick/Right") to of("C-Stick/Down"))
        assertEquals(type.name, listOf("A", "B", "X", "Y").map { "`Button $it`" }, listOf("A", "B", "X", "Y").map { of("Buttons/$it") })
    }

    private fun binds(text: String, section: String) = text.substringAfter("[$section]").substringBefore("\n[").lines().filter { it.startsWith("bind") }.map { it.substringAfter("= ") }

    /** The file Flycast makes by itself for a controller, shortened. */
    private fun flycastMakes(type: Type) = type.triggers().let { pulls ->
        "[analog]\nbind0 = 0-:btn_analog_left\n" + (pulls?.let { "bind1 = ${it.first}+:btn_trigger_left\nbind2 = ${it.second}+:btn_trigger_right\n" } ?: "") +
            "\n[digital]\nbind0 = 96:btn_a\nbind1 = 97:btn_b\nbind2 = 99:btn_x\nbind3 = 100:btn_y\n" + (if (pulls == null) "bind4 = 102:btn_trigger_left\n" else "") + "\n[emulator]\nversion = 3\n"
    }

    @Test fun flycast() = types.forEach { type ->
        val text = PlayerFiles.flycastButtons(flycastMakes(type), pad(type))
        val digital = binds(text, "digital")
        assertEquals(type.name, type.keys, "104:btn_trigger_left" in digital && "105:btn_trigger_right" in digital)
        // A is the lower button of a Dreamcast, B the right one, X the left and Y the upper.
        assertEquals(type.name, listOf(type.face[1] to "btn_a", type.face[0] to "btn_b", type.face[3] to "btn_x", type.face[2] to "btn_y").map { "${it.first}:${it.second}" }, digital.take(4))
        assertEquals("said once: ${type.name}", text, PlayerFiles.flycastButtons(text, pad(type)))
        // Once the axis was seen moving, the button would be a full pull at the first touch.
        val moving = binds(PlayerFiles.flycastButtons(text, pad(type).copy(movingTriggers = true)), "digital")
        assertEquals(type.name, type.keys && type.triggers() == null, "104:btn_trigger_left" in moving)
    }

    @Test fun flycastKeepsTheButtonsSomeoneChose() {
        val own = "[digital]\nbind0 = 104:btn_a\nbind1 = 96:btn_b\n\n[emulator]\nversion = 3\n"
        assertEquals(listOf("104:btn_a", "96:btn_b", "105:btn_trigger_right"), binds(PlayerFiles.flycastButtons(own, pad(types.first { it.name == "Switch Pro" })), "digital"))
        assertEquals(listOf("mappings/Android_A-B-desc.cfg", "mappings/Android_A-B.cfg"), PlayerFiles.flycastFiles(pad(types.first()).copy(name = "A/B")))
    }
}
