package com.vincitikus.brekitt.data.bridge

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * How a command says that it is done. When the other side closes a connection, libadb forgets what it has not passed on yet,
 * so the end of a longer answer can be missing without anyone noticing. A command therefore says [End] and waits, and it is
 * this side that closes.
 */
internal object Shell {
    private const val End = "\u0004brekitt-end\u0004"
    private const val WaitSeconds = 20

    /** [line], followed by the end. On a line of its own, as [line] may leave something running. */
    fun command(line: String) = "$line\nprintf '\\004brekitt-end\\004'; sleep $WaitSeconds"

    /** Everything [from] gives up to the end. Without an end, something is missing. */
    fun answer(from: InputStream): ByteArray {
        val end = End.toByteArray()
        val all = Bytes()
        val part = ByteArray(16 * 1024)
        while (!all.endsWith(end)) {
            val count = from.read(part)
            if (count < 0) throw IOException("The answer was cut off after ${all.size()} bytes")
            all.write(part, 0, count)
        }
        return all.toByteArray().copyOf(all.size() - end.size)
    }

    private class Bytes : ByteArrayOutputStream() {
        fun endsWith(end: ByteArray) = count >= end.size && end.indices.all { buf[count - end.size + it] == end[it] }
    }
}
