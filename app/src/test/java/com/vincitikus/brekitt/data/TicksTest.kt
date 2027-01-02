package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.download.DownloadRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TicksTest {
    @Test fun aRestDoesNotBringTheNextOne() {
        var now = 10_000L
        val ticks = DownloadRunner.Ticks(500) { now }
        ticks.start()
        now += 499
        assertNull(ticks.next())
        now += 1
        assertEquals(500L, ticks.next())
        now += 1_000
        ticks.rested()
        now += 10
        assertNull("only 10 ms of work since the rest", ticks.next())
        now += 490
        assertEquals("the speed counts the rest", 1_500L, ticks.next())
    }
}
