package com.vincitikus.emulationstore.data.emuready

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/** Reads the id a disc gives its game, by which emulators name the game's settings. */
object DiscIds {
    private const val Block = 2048
    private fun RandomAccessFile.bytes(at: Long, count: Int) = ByteArray(count).also { seek(at); readFully(it) }
    private fun ByteArray.text() = String(this, Charsets.ISO_8859_1)

    /** The six characters of a GameCube or Wii game, from a plain disc or one of the packed kinds. */
    fun dolphin(file: File): String? = runCatching {
        RandomAccessFile(file, "r").use { disc ->
            val at = when (disc.bytes(0, 4).text()) {
                "RVZ\u0001", "WIA\u0001" -> 0x58L
                "WBFS" -> 0x200L
                "CISO" -> 0x8000L
                else -> 0L
            }
            disc.bytes(at, 6).text().takeIf { it.matches(Regex("[A-Z0-9]{6}")) }
        }
    }.getOrNull()

    /** The id of a PSP game without its dash ("ULUS10041"), from a disc or a packed disc (.cso). */
    fun psp(file: File): String? = runCatching {
        RandomAccessFile(file, "r").use { disc ->
            // The disc describes itself in its 17th block; the maker's own part of that begins with the id.
            val at = 0x8000L
            val block = if (disc.bytes(0, 4).text() == "CISO") unpacked(disc, at) else disc.bytes(at, Block)
            if (block.copyOfRange(1, 6).text() != "CD001") return@runCatching null
            Regex("([A-Z]{4})-?([0-9]{5})").matchAt(block.copyOfRange(0x373, 0x383).text(), 0)?.let { it.groupValues[1] + it.groupValues[2] }
        }
    }.getOrNull()

    private fun unpacked(disc: RandomAccessFile, at: Long): ByteArray {
        val header = ByteBuffer.wrap(disc.bytes(0, 0x18)).order(ByteOrder.LITTLE_ENDIAN)
        val size = header.getInt(0x10)
        require(size in Block..0x100000)
        val shift = header.get(0x15).toInt()
        val index = ByteBuffer.wrap(disc.bytes(0x18 + at / size * 4, 8)).order(ByteOrder.LITTLE_ENDIAN)
        fun place(entry: Int) = (entry.toLong() and 0x7FFFFFFF) shl shift
        val start = place(index.getInt(0))
        val stored = disc.bytes(start, (place(index.getInt(4)) - start).coerceAtMost(size * 2L).toInt())
        // The highest bit marks a block that was not worth packing.
        val whole = if (index.getInt(0) < 0) stored else ByteArray(size).also { out ->
            Inflater(true).apply { setInput(stored); inflate(out); end() }
        }
        val from = (at % size).toInt()
        return whole.copyOfRange(from, from + Block)
    }
}
