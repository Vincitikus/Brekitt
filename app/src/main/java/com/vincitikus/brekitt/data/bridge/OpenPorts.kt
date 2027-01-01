package com.vincitikus.brekitt.data.bridge

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.channels.SocketChannel

/** Finds what listens on this device itself. Android tells where Wireless Debugging waits over the network, which now and then says nothing. */
internal object OpenPorts {
    /** Where Linux puts programs that don't ask for a port. */
    private val Usual = 30_000..61_000
    private const val AtOnce = 16
    val Here: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

    suspend fun find(among: IntRange = Usual): List<Int> = coroutineScope {
        among.chunked((among.last - among.first) / AtOnce + 1).map { part -> async(Dispatchers.IO) { part.filter(::isOpen) } }.awaitAll().flatten()
    }

    private fun isOpen(port: Int): Boolean = runCatching {
        SocketChannel.open().use { it.connect(InetSocketAddress(Here, port)) }
    }.getOrDefault(false)
}
