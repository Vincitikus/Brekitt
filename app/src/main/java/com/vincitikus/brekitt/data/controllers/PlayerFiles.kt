package com.vincitikus.brekitt.data.controllers

import com.vincitikus.brekitt.data.emuready.GameSettingsFiles

/**
 * Writes who is which player the way each emulator keeps it in its own files. Buttons a person chose
 * in an emulator are kept; a controller that has none there gets the usual ones.
 */
/** What the person, or this app, chose for the buttons of each kind of controller in an emulator, which comes back when that kind plays again. */
typealias Chosen = MutableMap<String, Map<String, String>>

object PlayerFiles {
    private const val AxisZ = 11
    private const val AxisRx = 12
    private const val AxisRy = 13
    private const val AxisRz = 14
    private const val HatX = 15
    private const val HatY = 16
    private const val TriggerL = 17
    private const val TriggerR = 18
    private const val Gas = 22
    private const val Brake = 23
    private const val Nintendo = 0x057e

    /** The values under [title] in [text], a settings file. */
    private fun section(text: String, title: String): Map<String, String> {
        val lines = text.removePrefix("\uFEFF").lines()
        val start = lines.indexOfFirst { it.trim().equals("[$title]", ignoreCase = true) }
        if (start < 0) return emptyMap()
        return lines.drop(start + 1).takeWhile { !it.trimStart().startsWith("[") }.filter { '=' in it }
            .associateTo(LinkedHashMap()) { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    }

    /** The axes of the right stick: left to right, then up to down. */
    private fun rightStick(pad: Pad) = if (AxisRx in pad.axes && AxisRy in pad.axes) AxisRx to AxisRy else AxisZ to AxisRz

    /** The axes of the two triggers. Null where only buttons tell about them. */
    private fun triggers(pad: Pad): Pair<Int, Int>? = when {
        TriggerL in pad.axes && TriggerR in pad.axes -> TriggerL to TriggerR
        Brake in pad.axes && Gas in pad.axes -> Brake to Gas
        // What is left over when the right stick is the other pair. They rest at the far end, so buttons are better where there are some.
        !pad.triggerKeys && AxisRx in pad.axes && AxisRy in pad.axes && AxisZ in pad.axes && AxisRz in pad.axes -> AxisZ to AxisRz
        else -> null
    }

    // RetroArch: a file of the core's own on shared storage. It knows a controller by its maker's numbers.

    private val OurRetroArch = Regex("""input_player\d+_(reserved_device|device_reservation_type)\s*=.*""")

    /** RetroArch's settings for one core in [text], with [pads] as its players. */
    fun retroArch(text: String, pads: List<Pad>): String {
        val others = text.lines().filter { it.isNotBlank() && !OurRetroArch.matches(it.trim()) }
        val ours = pads.flatMapIndexed { at, pad ->
            val device = if (pad.vendor != 0 || pad.product != 0) "%04x:%04x".format(pad.vendor, pad.product) else pad.name.replace("\"", "")
            // "Preferred": another controller may still take the place of one that is not there.
            listOf("""input_player${at + 1}_reserved_device = "$device"""", """input_player${at + 1}_device_reservation_type = "1"""")
        }
        // Without this, RetroArch says at every start that it found such a file.
        val quiet = if (ours.isEmpty() || others.any { it.trim().startsWith(QuietKey) }) emptyList() else listOf("""$QuietKey = "false"""")
        return (others + quiet + ours).joinToString("") { "$it\n" }
    }
    private const val QuietKey = "notification_show_config_override_load"

    /** The same for emulators that take only one thing for a trigger: its button is sure to come, so the axis needs to have been seen moving. */
    private fun sureTriggers(pad: Pad): Pair<Int, Int>? = triggers(pad)?.takeIf { !pad.triggerKeys || pad.movingTriggers }

    // Dolphin: one section for each player, which names the device.

    private fun dolphinButtons(pad: Pad): Map<String, String> {
        val (x, y) = rightStick(pad)
        val (left, right) = triggers(pad)?.let { (l, r) -> 
            if (pad.triggerKeys) "`Axis $l+` | `Button L2`" to "`Axis $r+` | `Button R2`" else "`Axis $l+`" to "`Axis $r+`"
        } ?: ("`Button L2`" to "`Button R2`")
        val hat = HatX in pad.axes && HatY in pad.axes
        return linkedMapOf(
            "Buttons/A" to "`Button A`", "Buttons/B" to "`Button B`", "Buttons/X" to "`Button X`", "Buttons/Y" to "`Button Y`",
            "Buttons/Z" to "`Button R1`", "Buttons/Start" to "`Start`",
            "Main Stick/Up" to "`Axis 1-`", "Main Stick/Down" to "`Axis 1+`", "Main Stick/Left" to "`Axis 0-`", "Main Stick/Right" to "`Axis 0+`",
            "C-Stick/Up" to "`Axis $y-`", "C-Stick/Down" to "`Axis $y+`", "C-Stick/Left" to "`Axis $x-`", "C-Stick/Right" to "`Axis $x+`",
            "Triggers/L" to left, "Triggers/R" to right, "Triggers/L-Analog" to howFar(left, pad), "Triggers/R-Analog" to howFar(right, pad),
            "D-Pad/Up" to if (hat) "`Axis $HatY-`" else "`Up`", "D-Pad/Down" to if (hat) "`Axis $HatY+`" else "`Down`",
            "D-Pad/Left" to if (hat) "`Axis $HatX-`" else "`Left`", "D-Pad/Right" to if (hat) "`Axis $HatX+`" else "`Right`",
            "Rumble/Motor" to "`Motor 0` | `Motor 1`",
        )
    }

    /** [trigger] without its button, which would count as a full pull from the first touch, once the axis is known to move. */
    private fun howFar(trigger: String, pad: Pad) = if (!pad.movingTriggers || "`Axis" !in trigger) trigger else
        trigger.split(" | ").filter { it != "`Button L2`" && it != "`Button R2`" }.joinToString(" | ")

    private fun dolphinDevice(pad: Pad) = "Android/${pad.number}/${pad.name}"

    /**
     * Dolphin's file for GameCube controllers, or for Wii Remotes when [section] is "Wiimote". Which buttons make up
     * a Wii Remote is for the person to say, so those only pass from the players that have some to those that have none.
     */
    fun dolphin(text: String, pads: List<Pad>, section: String = "GCPad", chosen: Chosen = mutableMapOf()): String {
        val before = (1..4).map { section(text, "$section$it") }
        fun mapped(at: Int) = before.getOrNull(at)?.takeIf { "Buttons/A" in it }
        before.indices.reversed().mapNotNull(::mapped).forEach { buttons -> buttons["Device"]?.let { chosen["$section/${it.substringAfterLast('/')}"] = buttons } }
        val changes = LinkedHashMap<String, Map<String, String>>()
        pads.take(4).forEachIndexed { at, pad ->
            // What was chosen for this kind of controller goes with it to its new place.
            val buttons = (chosen["$section/${pad.name}"] ?: mapped(at))?.let { fitting(alone(it, pads - pad), pad) } ?: if (section == "GCPad") dolphinButtons(pad) else mapped(0) ?: return@forEachIndexed
            changes["$section${at + 1}"] = mapOf("Device" to dolphinDevice(pad)) + (buttons - "Device")
        }
        return if (changes.isEmpty()) text else GameSettingsFiles.merge(text, changes)
    }

    /** One input of the player's own controller, as in "`Axis 23+`". */
    private val DolphinInput = Regex("`(Axis (\\d+)([+-])|Button [LR]2)`")

    /** [buttons], which may have been chosen on another kind of controller, with the axes and trigger buttons that [pad] has. */
    private fun fitting(buttons: Map<String, String>, pad: Pad): Map<String, String> {
        val pulls = triggers(pad)
        val (x, y) = rightStick(pad)
        /** The same input on [pad]. */
        fun same(found: MatchResult): String {
            val axis = found.groupValues[2].toIntOrNull()
            val sign = found.groupValues[3]
            fun trigger(at: Int?, button: String) = if (at == null) "`Button $button`" else "`Axis $at+`"
            return when {
                axis == null -> if (pad.triggerKeys) found.value else if ("L2" in found.value) trigger(pulls?.first, "L2") else trigger(pulls?.second, "R2")
                axis in pad.axes -> found.value
                axis == TriggerL || axis == Brake -> trigger(pulls?.first, "L2")
                axis == TriggerR || axis == Gas -> trigger(pulls?.second, "R2")
                axis == AxisZ || axis == AxisRx -> "`Axis $x$sign`"
                axis == AxisRz || axis == AxisRy -> "`Axis $y$sign`"
                else -> found.value
            }
        }
        return buttons.mapValues { (key, value) -> if (DolphinInput.containsMatchIn(value)) value.replace(DolphinInput, ::same).split(" | ").distinct().joinToString(" | ").let { if (key.endsWith("-Analog")) howFar(it, pad) else it } else value }
    }

    /** [buttons] without what names one of [others] in full, who would move this player too. */
    private fun alone(buttons: Map<String, String>, others: List<Pad>) = buttons.mapValues { (_, value) ->
        value.split(" | ").filter { part -> others.none { "${dolphinDevice(it)}:" in part } }.joinToString(" | ")
    }

    /** Dolphin's main settings, with a GameCube controller plugged in for each of [players]. Anything else plugged in stays. */
    fun dolphinPorts(text: String, players: Int): String {
        val core = section(text, "Core")
        val ports = (0 until 4).mapNotNull { port ->
            val now = core["SIDevice$port"] ?: if (port == 0) GameCubeController else "0"
            when {
                port < players && now == "0" -> "SIDevice$port" to GameCubeController
                port >= maxOf(players, 1) && now == GameCubeController -> "SIDevice$port" to "0"
                else -> null
            }
        }.toMap()
        return if (ports.isEmpty()) text else GameSettingsFiles.merge(text, mapOf("Core" to ports))
    }
    private const val GameCubeController = "6"

    // Eden: all players in one section. A controller is its maker's numbers and its place in Android's list.

    private fun edenId(pad: Pad) = "%016x%016x".format(pad.product, pad.vendor)
    /** Makers whose A and B, or X and Y, Eden swaps when it sets a controller up by itself. */
    private val SwapsAb = setOf(0x054c, Nintendo, 0x1532, 0x3537, 0x358a, 0x045e)
    private val SwapsXy = SwapsAb - Nintendo

    private fun edenButtons(pad: Pad): Map<String, String> {
        val who = "engine:android,guid:${edenId(pad)},port:${pad.port}"
        fun key(code: Int) = "$who,button:$code"
        fun half(axis: Int, negative: Boolean, threshold: String = "0.5") = "$who,axis:$axis,threshold:$threshold,invert:${if (negative) "-" else "+"}"
        fun stick(x: Int, y: Int) = "$who,axis_x:$x,axis_y:$y,offset_x:0,offset_y:0,invert_x:+,invert_y:-"
        val hat = HatX in pad.axes && HatY in pad.axes
        val (x, y) = rightStick(pad)
        val swapAb = pad.vendor in SwapsAb && !pad.byName
        val swapXy = pad.vendor in SwapsXy
        return linkedMapOf(
            "button_a" to key(if (swapAb) 97 else 96), "button_b" to key(if (swapAb) 96 else 97),
            "button_x" to key(if (swapXy) 100 else 99), "button_y" to key(if (swapXy) 99 else 100),
            "button_l" to key(102), "button_r" to key(103),
            "button_zl" to (sureTriggers(pad)?.let { half(it.first, false, EarlyPull) } ?: key(104)),
            "button_zr" to (sureTriggers(pad)?.let { half(it.second, false, EarlyPull) } ?: key(105)),
            "button_lstick" to key(106), "button_rstick" to key(107), "button_plus" to key(108), "button_minus" to key(109),
            "button_dup" to if (hat) half(HatY, true) else key(19), "button_ddown" to if (hat) half(HatY, false) else key(20),
            "button_dleft" to if (hat) half(HatX, true) else key(21), "button_dright" to if (hat) half(HatX, false) else key(22),
            "lstick" to stick(0, 1), "rstick" to stick(x, y),
        )
    }

    /** A Switch has no analog triggers, so they count as pressed early. */
    private const val EarlyPull = "0.25"
    /**
     * What to put in the place of [own]'s triggers. Eden takes the button of a trigger where there is one, which some
     * controllers only send late in the pull. What the person chose by hand stays.
     */
    private fun edenTriggers(pad: Pad, own: Map<String, String>): Map<String, String> {
        val good = edenButtons(pad)
        return listOf("button_zl" to 104, "button_zr" to 105).filter { (button, code) ->
            val now = own[button] ?: return@filter false
            if (sureTriggers(pad) != null) now.endsWith("button:$code") else "threshold:$EarlyPull," in now
        }.associate { (button, _) -> button to good.getValue(button) }
    }

    private val EdenGuid = Regex("guid:([0-9a-fA-F]{32})")
    private val EdenPort = Regex("port:\\d+")

    /** Eden's settings in [text], with [pads] as its players. Nobody else is connected. */
    fun eden(text: String, pads: List<Pad>, chosen: Chosen = mutableMapOf()): String {
        val now = section(text, "Controls")
        /** What player [at] has in the file, by button, without the quotes. */
        fun of(at: Int): Map<String, String> = now.filter { (key, value) -> key.startsWith("player_${at}_") && '\\' !in key && "engine:android" in value }
            .entries.associate { (key, value) -> key.removePrefix("player_${at}_") to value.trim('"') }
        for (at in (0 until MostPlayers).reversed()) of(at).let { all ->
            EdenGuid.find(all["button_a"].orEmpty())?.let { chosen["eden/${it.groupValues[1].lowercase()}"] = all }
        }
        val changes = LinkedHashMap<String, String>()
        fun put(key: String, value: String, default: Boolean = false) { changes["$key\\default"] = default.toString(); changes[key] = value }
        pads.take(MostPlayers).forEachIndexed { at, pad ->
            val own = chosen["eden/${edenId(pad)}"]
            // Eden takes for granted that Android calls a Nintendo controller's buttons by their place. Where it is by name, A and B come out swapped.
            val swapped = pad.byName && own != null && mapOf("button_a" to 97, "button_b" to 96).all { (button, code) -> own[button]?.endsWith("button:$code") == true }
            val buttons = own?.let { if (swapped) it + mapOf("button_a" to it.getValue("button_b"), "button_b" to it.getValue("button_a")) else it }?.let { it + edenTriggers(pad, it) }?.mapValues { it.value.replace(EdenPort, "port:${pad.port}") } ?: edenButtons(pad)
            put("player_${at}_connected", "true", at == 0)
            for ((button, value) in buttons) put("player_${at}_$button", "\"$value\"")
        }
        for (at in maxOf(pads.size, 1) until MostPlayers) if (now["player_${at}_connected"] == "true") put("player_${at}_connected", "false", true)
        return GameSettingsFiles.merge(text, mapOf("Controls" to changes))
    }

    // Cemu: a file for each player, which names the device by Android's own descriptor.

    private fun cemuButtons(pad: Pad, gamePad: Boolean): List<Pair<Int, Int>> {
        val hat = HatX in pad.axes && HatY in pad.axes
        val analog = sureTriggers(pad) != null
        val zl = if (analog && TriggerL in pad.axes) 42 else 104
        val zr = if (analog && TriggerR in pad.axes) 43 else 105
        val dpad = if (hat) listOf(34, 35, 36, 37) else listOf(19, 20, 21, 22)
        val sticks = listOf(106, 107, 45, 39, 44, 38, 47, 41, 46, 40)
        // The same as in Eden: A is on the right, except where the maker does not say where its A is.
        val face = if (pad.byName || pad.vendor !in SwapsAb) listOf(96, 97, 99, 100) else listOf(97, 96, 100, 99)
        // A Pro Controller counts its Home button before the cross, a GamePad has it last.
        val inOrder = face + listOf(102, 103, zl, zr, 108, 109) + (if (gamePad) emptyList() else listOf(null)) + dpad + sticks
        return inOrder.mapIndexedNotNull { at, button -> button?.let { at + 1 to it } }
    }

    private fun xml(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    private val CemuController = Regex("<controller>(?:(?!</controller>).)*<api>\\s*Android\\s*</api>.*?</controller>", RegexOption.DOT_MATCHES_ALL)

    private val CemuMappings = Regex("<mappings>.*?</mappings>", RegexOption.DOT_MATCHES_ALL)
    private val CemuUuid = Regex("<uuid>([^<]*)</uuid>")
    /** What is played on in Cemu's file [text], such as "Wii U GamePad". */
    private fun cemuType(text: String) = Regex("<type>([^<]*)</type>").find(text)?.groupValues?.get(1)?.trim()

    /** Keeps in [chosen] which buttons the controller in Cemu's file [text] has. */
    fun cemuChosen(text: String, chosen: Chosen) {
        val block = CemuController.find(text)?.value ?: return
        val uuid = CemuUuid.find(block)?.groupValues?.get(1) ?: return
        CemuMappings.find(block)?.let { chosen["cemu/${cemuType(text)}/$uuid"] = mapOf("mappings" to it.value) }
    }
    private fun cemuMappings(pad: Pad, gamePad: Boolean) = "<mappings>\n" + cemuButtons(pad, gamePad).joinToString("") { (mapping, button) ->
        "\t\t\t<entry>\n\t\t\t\t<mapping>$mapping</mapping>\n\t\t\t\t<button>$button</button>\n\t\t\t</entry>\n"
    } + "\t\t</mappings>"

    /** Cemu's file for the player at [at], from 0: the one it has, for [pad]. */
    fun cemu(old: String?, at: Int, pad: Pad, chosen: Chosen = mutableMapOf()): String {
        val found = old?.let { CemuController.find(it) }
        if (found != null) {
            val type = cemuType(old)
            val another = CemuUuid.find(found.value)?.groupValues?.get(1) != xml(pad.descriptor)
            // The buttons of one kind of controller are wrong for another. What counts as a Wii Remote is for the person to say.
            val mappings = if (!another) null else chosen["cemu/$type/${xml(pad.descriptor)}"]?.get("mappings")
                ?: when (type) { "Wii U GamePad" -> cemuMappings(pad, true); "Wii U Pro Controller" -> cemuMappings(pad, false); else -> null }
            val now = found.value.let { if (mappings == null) it else it.replaceFirst(CemuMappings, Regex.escapeReplacement(mappings)) }
                .replaceFirst(Regex("<uuid>[^<]*</uuid>"), Regex.escapeReplacement("<uuid>${xml(pad.descriptor)}</uuid>"))
                .replaceFirst(Regex("<display_name>[^<]*</display_name>|<display_name\\s*/>"), Regex.escapeReplacement("<display_name>${xml(pad.name)}</display_name>"))
            return old.replaceRange(found.range, now)
        }
        val gamePad = at == 0
        fun range(name: String) = "\t\t<$name>\n\t\t\t<deadzone>0.25</deadzone>\n\t\t\t<range>1</range>\n\t\t</$name>\n"
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<emulated_controller>\n" +
            "\t<type>${if (gamePad) "Wii U GamePad" else "Wii U Pro Controller"}</type>\n" +
            (if (gamePad) "\t<toggle_display>0</toggle_display>\n" else "") +
            "\t<controller>\n\t\t<api>Android</api>\n\t\t<uuid>${xml(pad.descriptor)}</uuid>\n\t\t<display_name>${xml(pad.name)}</display_name>\n" +
            "\t\t<rumble>1</rumble>\n" + range("axis") + range("rotation") + range("trigger") +
            "\t\t${cemuMappings(pad, gamePad)}\n\t</controller>\n</emulated_controller>\n"
    }

    // Flycast: the port of each controller by Android's descriptor, and what is plugged into each port.

    /** Flycast's settings, with [players] on its four ports and everyone else of [all] on none. */
    fun flycast(text: String, players: List<Pad>, all: List<Pad>): String {
        val plugged = section(text, "input")
        val ports = players.take(4)
        val changes = LinkedHashMap<String, String>()
        all.forEach { pad -> if (pad !in ports) changes["maple_${pad.descriptor}"] = "-1" }
        ports.forEachIndexed { at, pad -> changes["maple_${pad.descriptor}"] = "$at" }
        for (at in 1..3) {
            val now = plugged["device${at + 1}"]
            if (at < ports.size && (now == null || now == FlycastNone)) changes["device${at + 1}"] = FlycastController
            if (at >= ports.size && now == FlycastController) changes["device${at + 1}"] = FlycastNone
        }
        return GameSettingsFiles.merge(text, mapOf("input" to changes))
    }
    /** Where Flycast keeps the buttons of [pad], the one that counts first. */
    fun flycastFiles(pad: Pad): List<String> = listOf("-${pad.descriptor}", "").map { "mappings/Android_${(pad.name + it).replace(Regex("[/\\\\:?*|\"<>]"), "-")}.cfg" }

    /**
     * Flycast's buttons for [pad], from the file [old] it has for them. It takes the triggers for axes only, or the shoulders where
     * there are none, so the triggers' own buttons are added until an axis was seen moving.
     */
    fun flycastButtons(old: String?, pad: Pad): String {
        val text = old ?: flycastDefault(pad)
        val digital = section(text, "digital").filterKeys { it.startsWith("bind") }
        val pulls = section(text, "analog").values.count { it.substringAfter(':') in setOf("axis_trigger_left", "axis_trigger_right", "btn_trigger_left", "btn_trigger_right") }
        val ours = mapOf("104" to "btn_trigger_left", "105" to "btn_trigger_right")
        val changes = if (!pad.triggerKeys) emptyMap() else if (pad.movingTriggers && pulls >= 2) {
            // A full pull at the first touch. Saying the first line twice takes one out, as they are counted without a gap.
            digital.filterValues { ours[it.substringBefore(':')] == it.substringAfter(':') }.mapValues { digital["bind0"] ?: return text }
        } else ours.filterKeys { code -> digital.values.none { it.substringBefore(':') == code } }.entries.withIndex().associate { (nth, bind) -> "bind${digital.size + nth}" to "${bind.key}:${bind.value}" }
        return if (changes.isEmpty()) text else GameSettingsFiles.merge(text, mapOf("digital" to changes))
    }

    /** What Flycast sets up for a controller it sees for the first time. */
    private fun flycastDefault(pad: Pad): String {
        val pulls = triggers(pad)
        val (x, y) = rightStick(pad)
        val digital = listOf("96:btn_a", "97:btn_b", "99:btn_x", "100:btn_y", "108:btn_start", "109:btn_menu", "19:btn_dpad1_up", "20:btn_dpad1_down", "21:btn_dpad1_left", "22:btn_dpad1_right") +
            if (pulls != null) listOf("102:btn_z", "103:btn_c") else listOf("102:btn_trigger_left", "103:btn_trigger_right")
        // It calls the triggers by the first name it has for them, also where they are axes.
        val analog = listOf("0-:btn_analog_left", "0+:btn_analog_right", "1-:btn_analog_up", "1+:btn_analog_down") +
            (if (x in pad.axes && y in pad.axes) listOf("$x-:axis2_left", "$x+:axis2_right", "$y-:axis2_up", "$y+:axis2_down") else emptyList()) +
            (pulls?.let { (l, r) -> listOf("$l+:btn_trigger_left", "$r+:btn_trigger_right") }.orEmpty())
        fun binds(all: List<String>) = all.withIndex().joinToString("") { (at, bind) -> "bind$at = $bind\n" }
        return "[analog]\n${binds(analog)}\n[digital]\n${binds(digital)}\n[emulator]\ndead_zone = 10\nmapping_name = Default\nrumble_power = 100\nsaturation = 100\nversion = 3\n"
    }
    private const val FlycastController = "0"
    private const val FlycastNone = "10"
}
