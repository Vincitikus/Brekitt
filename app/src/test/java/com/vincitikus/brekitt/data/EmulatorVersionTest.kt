package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.controllers.EmulatorPlayers
import org.junit.Assert.assertEquals
import org.junit.Test

class EmulatorVersionTest {
    @Test fun knowsWhichVersionsTakeThePlayers() {
        val versions = listOf("1.9.10", "1.10.4", "", "nightly", "1.10.5", "v1.10.5-beta", "1.10.12", "1.11", "2.0")
        assertEquals(listOf("1.10.5", "v1.10.5-beta", "1.10.12", "1.11", "2.0"), versions.filter { EmulatorPlayers.atLeast(it, "1.10.5") })
    }
}
