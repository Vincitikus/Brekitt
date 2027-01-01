package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.bridge.Shell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.io.InputStream

class ShellTest {
    /** Gives its bytes a few at a time, as a connection does. */
    private class Slow(private val bytes: ByteArray, private val step: Int) : InputStream() {
        private var at = 0
        override fun read() = if (at < bytes.size) bytes[at++].toInt() and 0xff else -1
        override fun read(into: ByteArray, offset: Int, length: Int): Int {
            if (at == bytes.size) return -1
            val count = minOf(step, length, bytes.size - at)
            bytes.copyInto(into, offset, at, at + count); at += count
            return count
        }
    }
    private val end = "\u0004brekitt-end\u0004"

    @Test fun `the whole answer arrives however it is cut up`() {
        val text = "x".repeat(57_000)
        for (step in listOf(1, 7, 4096, 100_000)) assertEquals(text, Shell.answer(Slow((text + end).toByteArray(), step)).decodeToString())
        assertEquals("", Shell.answer(Slow(end.toByteArray(), 3)).decodeToString())
    }

    @Test fun `an answer without an end is never taken for a whole one`() {
        assertThrows(IOException::class.java) { Shell.answer(Slow("x".repeat(48_903).toByteArray(), 4096)) }
    }

    @Test fun `a real shell says when it is done, also with something left running`() {
        fun run(line: String) = ProcessBuilder("sh", "-c", Shell.command(line)).start().let { it.inputStream.use(Shell::answer).decodeToString().also { _ -> it.destroyForcibly() } }
        assertEquals("one\ntwo", run("echo one; printf two"))
        assertEquals("", run("sleep 3 > /dev/null 2>&1 &"))
    }
}
