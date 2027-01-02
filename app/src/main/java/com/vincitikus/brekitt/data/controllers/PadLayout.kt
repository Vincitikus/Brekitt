package com.vincitikus.brekitt.data.controllers

/** Works out how the buttons of any controller are passed on to one of the app's own, which are laid out like an Xbox controller. */
object PadLayout {
    // Linux's numbers for what the app's own controllers have.
    private const val LeftX = "a0"
    private const val LeftY = "a1"
    private const val LeftTrigger = "a2"
    private const val RightX = "a3"
    private const val RightY = "a4"
    private const val RightTrigger = "a5"
    private const val HatX = "a16"
    private const val HatY = "a17"

    private val Keys = mapOf(
        "BUTTON_A" to "k304", "BUTTON_B" to "k305", "BUTTON_X" to "k307", "BUTTON_Y" to "k308", "BUTTON_L1" to "k310", "BUTTON_R1" to "k311",
        "BUTTON_SELECT" to "k314", "BACK" to "k314", "BUTTON_START" to "k315", "MENU" to "k315", "BUTTON_MODE" to "k316", "HOME" to "k316",
        "BUTTON_THUMBL" to "k317", "BUTTON_THUMBR" to "k318",
        "DPAD_UP" to "$HatY:-1", "DPAD_DOWN" to "$HatY:1", "DPAD_LEFT" to "$HatX:-1", "DPAD_RIGHT" to "$HatX:1",
    )
    private val Crossed = mapOf("BUTTON_A" to "BUTTON_B", "BUTTON_B" to "BUTTON_A", "BUTTON_X" to "BUTTON_Y", "BUTTON_Y" to "BUTTON_X")
    private val LeftTriggers = listOf("LTRIGGER", "BRAKE")
    private val RightTriggers = listOf("RTRIGGER", "GAS", "THROTTLE")

    /**
     * The maps for a controller whose buttons Android names by [layout], a key layout file, in the words the app's helper
     * takes. [axes] are the names of the axes the controller really has: a layout can name more. Buttons keep their place, so
     * those of a Nintendo controller, which Android can go by what is written on them ([byName]), change places.
     */
    fun maps(layout: List<String>, axes: Set<String>, byName: Boolean = false): List<String> {
        val lines = layout.map { it.substringBefore('#').trim().split(Regex("\\s+")) }
        val keys = lines.mapNotNull { if (it.size >= 3 && it[0] == "key") (number(it[1]) ?: return@mapNotNull null) to it[2] else null }
        // "axis 0x01 invert Y" runs the other way. One that is split in two halves is left out.
        val moves = lines.mapNotNull { words ->
            if (words.size < 3 || words[0] != "axis" || words[2] == "split") return@mapNotNull null
            val inverted = words[2] == "invert"
            Triple(number(words[1]) ?: return@mapNotNull null, words.getOrNull(if (inverted) 3 else 2) ?: return@mapNotNull null, inverted)
        }.filter { it.second in axes }
        val crossed = byName || (305 to "BUTTON_A") in keys
        val here = moves.mapTo(HashSet()) { it.second }
        // Either the one pair of axes or the other is the right stick, and what is left then is the triggers.
        val rStick = "RX" in here && "RY" in here
        val triggers = here.any { it in LeftTriggers }
        val to = buildMap {
            put("X", LeftX); put("Y", LeftY); put("HAT_X", HatX); put("HAT_Y", HatY)
            put(if (rStick) "RX" else "Z", RightX); put(if (rStick) "RY" else "RZ", RightY)
            if (triggers) { LeftTriggers.forEach { put(it, LeftTrigger) }; RightTriggers.forEach { put(it, RightTrigger) } }
            else if (rStick) { put("Z", LeftTrigger); put("RZ", RightTrigger) }
        }
        val passed = moves.mapNotNull { (from, name, inverted) -> to[name]?.let { Triple(from, it, inverted) } }.distinctBy { it.second }
        return buildList {
            for ((from, name) in keys) {
                val target = Keys[if (crossed) Crossed[name] ?: name else name]
                    // The helper leaves the button out once the trigger tells how far it is pressed: having an axis for that is no proof.
                    ?: when (name) { "BUTTON_L2" -> "$LeftTrigger:1"; "BUTTON_R2" -> "$RightTrigger:1"; else -> null }
                if (target != null) add("k$from>$target")
            }
            for ((from, target, inverted) in passed) add("a$from>$target" + if (inverted) ":-1" else "")
        }
    }

    private fun number(word: String): Int? = if (word.startsWith("0x", ignoreCase = true)) word.drop(2).toIntOrNull(16) else word.toIntOrNull()
}

/** Which of the app's own controllers each player of a game has. */
enum class Plugs {
    /** One after the other. */
    InOrder,
    /**
     * As on a PlayStation 2 with a Multitap: the second controller is the one in port 2, and the third to fifth are the other
     * three of the Multitap in port 1, where games for three and more look for players 2 to 4. Player 2 is in both places for
     * those, as a game for two looks in port 2.
     */
    Multitap;

    /** The own controllers of player [at], from 0, with [players] in all. Counted from 1, in the order they press. */
    fun of(at: Int, players: Int): List<Int> = when {
        this == InOrder || players < 3 || at == 0 -> listOf(at + 1)
        at == 1 && players < 5 -> listOf(2, 3)
        at < 4 -> listOf(at + 2)
        at == 4 -> listOf(2)
        else -> listOf(at + 1)
    }
    /** How many there have to be for [players]. */
    fun count(players: Int): Int = (0 until players).maxOfOrNull { of(it, players).max() } ?: 0
    /** Who has the own controller [number]. */
    fun playerOf(number: Int, players: Int): Int? = (0 until players).firstOrNull { number in of(it, players) }
}

/**
 * Who sits where during a game: [seats] holds the id of each player's controller, null while it is gone. Nobody moves up in the
 * middle of a game; whoever connects takes the first empty seat, or a new one.
 */
data class Seats(val seats: List<String?>) {
    fun with(playing: List<String>): Seats {
        val now = seats.map { it?.takeIf { id -> id in playing } }.toMutableList()
        for (id in playing) if (id !in now) {
            val free = now.indexOf(null)
            if (free >= 0) now[free] = id else if (now.size < MostPlayers) now += id
        }
        return Seats(now)
    }
}
