package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.bridge.OpenPorts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

class OpenPortsTest {
    @Test fun `it finds what listens here in a few seconds`() = runBlocking {
        ServerSocket(0, 5, OpenPorts.Here).use { server ->
            val began = System.nanoTime()
            assertTrue(server.localPort in OpenPorts.find(30_000..61_000))
            assertTrue((System.nanoTime() - began) / 1_000_000 < 10_000)
        }
    }
}
