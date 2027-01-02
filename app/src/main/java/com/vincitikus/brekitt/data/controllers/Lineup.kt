package com.vincitikus.brekitt.data.controllers

import kotlinx.serialization.Serializable

/** As many players as any emulator takes. */
const val MostPlayers = 8

/**
 * Which controller is which player, by the order they connect, like on a console: [players] holds the id of
 * the controller of each player, null for a free place, and [bench] those that take no part.
 */
@Serializable
data class Lineup(
    val players: List<String?> = List(MostPlayers) { null },
    val bench: List<String> = emptyList(),
    /** The person put the built-in controls where they are, so they no longer step aside by themselves. */
    val builtInSettled: Boolean = false,
) {
    val all: List<String> get() = players.filterNotNull() + bench

    /**
     * The lineup once exactly the controllers in [connected] are there, in the order they came. One that left frees its
     * place, and a new one takes the first free place. The controls built into a handheld ([builtIn]) are
     * Player 1 while they are alone, and step aside for the first controller that connects.
     */
    fun with(connected: List<String>, builtIn: Set<String>): Lineup {
        val others = connected.filter { it !in builtIn }
        val places = players.map { it?.takeIf { id -> id in connected } }.toMutableList()
        val benched = bench.filter { it in connected }.toMutableList()
        if (others.isEmpty()) {
            val own = connected.filter { it in builtIn }
            return Lineup(List(MostPlayers) { own.getOrNull(it) }, own.drop(MostPlayers))
        }
        val settled = builtInSettled && builtIn.any { it in places || it in benched }
        if (!settled) for (id in connected.filter { it in builtIn }) {
            places.indexOf(id).takeIf { it >= 0 }?.let { places[it] = null }
            if (id !in benched) benched += id
        }
        for (id in others) if (id !in places && id !in benched) {
            val free = places.indexOf(null)
            if (free >= 0) places[free] = id else benched += id
        }
        // Only the built-in controls or a benched one left: someone has to be able to play, and the person left the benched one out.
        if (places.all { it == null }) (benched.firstOrNull { it in builtIn } ?: benched.firstOrNull())?.let { places[0] = it; benched -= it }
        return Lineup(places, benched, settled)
    }

    /**
     * The lineup with [id], which just came, in the place at [at] that one of the same kind left a moment ago. Some handhelds put a copy
     * in the place of a controller that connects. Whoever moved up since ([after] tells) moves back; anyone else keeps the place.
     */
    fun takeBack(id: String, at: Int, after: (String) -> Boolean): Lineup {
        val from = players.indexOf(id)
        val there = players[at]
        if (from <= at || (there != null && !after(there))) return this
        val places = players.toMutableList()
        if (there == null) { places[at] = id; places[from] = null } else {
            // Those that came since keep their order, each one place further, around those that were there before.
            val theirs = (at..from).filter { places[it]?.let { who -> who == id || after(who) } == true }
            val before = theirs.map { players[it] }
            theirs.forEachIndexed { nth, place -> places[place] = if (nth == 0) id else before[nth - 1] }
        }
        return copy(players = places)
    }

    /** Makes [id] Player [player], from 1; whoever was that takes its old place. */
    fun move(id: String, player: Int, builtIn: Set<String> = emptySet()): Lineup {
        val from = players.indexOf(id)
        val there = players[player - 1]
        if (there == id || id !in all) return this
        val places = players.toMutableList()
        val benched = bench.toMutableList()
        if (from >= 0) places[from] = there else {
            val at = benched.indexOf(id)
            if (there != null) benched[at] = there else benched.removeAt(at)
        }
        places[player - 1] = id
        return copy(players = places, bench = benched, builtInSettled = builtInSettled || id in builtIn || there in builtIn)
    }

    /** Leaves [id] out. The only player stays. */
    fun bench(id: String, builtIn: Set<String> = emptySet()): Lineup {
        if (id !in players || players.count { it != null } < 2) return this
        return copy(players = players.map { it.takeIf { it != id } }, bench = bench + id, builtInSettled = builtInSettled || id in builtIn)
    }

    /** Puts [id] back in at the first free place. */
    fun playAgain(id: String, builtIn: Set<String> = emptySet()): Lineup {
        val free = players.indexOf(null)
        return if (id !in bench || free < 0) this else move(id, free + 1, builtIn)
    }

    /** What a game gets: nobody can be Player 3 without a Player 2, so the empty places close up. */
    val forGame: List<String> get() = players.filterNotNull()
}
