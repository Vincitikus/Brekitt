package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.controllers.Lineup
import com.vincitikus.brekitt.data.controllers.Pad
import com.vincitikus.brekitt.data.controllers.PadLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LineupTest {
    private val own = setOf("own")
    private fun Lineup.on(vararg connected: String) = with(connected.toList(), own)
    private fun Lineup.who() = players.dropLastWhile { it == null }

    @Test fun playersFollowTheOrderOfConnecting() {
        var now = Lineup().on("own")
        assertEquals(listOf("own"), now.who())
        now = now.on("own", "a")
        assertEquals("the first controller takes over from the built-in controls", listOf("a"), now.who())
        assertEquals(listOf("own"), now.bench)
        now = now.on("own", "a", "b", "c")
        assertEquals(listOf("a", "b", "c"), now.who())
    }

    @Test fun aPlaceIsFreedAndTakenByTheNextOne() {
        var now = Lineup().on("own", "a", "b", "c").on("own", "a", "c")
        assertEquals(listOf("a", null, "c"), now.who())
        assertEquals("no Player 3 without a Player 2 in a game", listOf("a", "c"), now.forGame)
        now = now.on("own", "a", "c", "d")
        assertEquals(listOf("a", "d", "c"), now.who())
        assertEquals("whoever comes back is not what it was before", listOf("a", "d", "c", "b"), now.on("own", "a", "c", "d", "b").who())
    }

    @Test fun theBuiltInControlsPlayAgainOnceTheyAreAlone() {
        assertEquals(listOf("own"), Lineup().on("own", "a").on("own").who())
        assertEquals(emptyList<String>(), Lineup().on("own", "a").on("own").bench)
    }

    @Test fun movingChangesPlaces() {
        val now = Lineup().on("own", "a", "b")
        assertEquals(listOf("b", "a"), now.move("b", 1, own).who())
        assertEquals(listOf(null, "b", null, "a"), now.move("a", 4, own).who())
        assertSame(now, now.move("a", 1, own))
        val withOwn = now.move("own", 2, own)
        assertEquals(listOf("a", "own"), withOwn.who())
        assertEquals(listOf("b"), withOwn.bench)
        assertEquals("they were put there, so they stay", listOf("a", "own", "c"), withOwn.on("own", "a", "b", "c").who())
    }

    @Test fun someoneAlwaysPlays() {
        val now = Lineup().on("own", "a", "b").bench("b", own)
        assertEquals(listOf("a"), now.who())
        assertSame("the only player stays", now, now.bench("a", own))
        assertEquals("b was left out, so it stays out", listOf("own"), now.on("own", "b").who())
        assertEquals(listOf("b"), Lineup().with(listOf("a", "b"), own).bench("b", own).with(listOf("b"), own).who())
        assertEquals(listOf("a", "b"), now.playAgain("b", own).who())
    }

    @Test fun theNinthWaits() {
        val all = Lineup().with(('a'..'i').map { "$it" }, own)
        assertEquals(8, all.forGame.size)
        assertEquals(listOf("i"), all.bench)
    }

    @Test fun shortNames() {
        fun short(name: String) = Pad("x", "x", 1, name, PadLink.Wired).shortName
        assertEquals("Xbox", short("Xbox Wireless Controller"))
        assertEquals("Pro Controller", short("Pro Controller"))
        assertEquals("Wireless Controller", short("Wireless Controller"))
        assertEquals("8BitDo Ultimate", short("8BitDo Ultimate"))
    }
}
