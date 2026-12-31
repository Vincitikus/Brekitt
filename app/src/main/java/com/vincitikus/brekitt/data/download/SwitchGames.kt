package com.vincitikus.brekitt.data.download

import com.github.luben.zstd.ZstdInputStreamNoFinalizer
import com.vincitikus.brekitt.data.util.AppLog
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Turns the compressed Switch files .nsz and .xcz back into the .nsp and .xci they were made
 * from. Most emulators only read those: Eden up to 0.2.1 opens no compressed file at all, and
 * later versions not the ones packed in one piece, which is how .nsz files usually are.
 *
 * Both are containers, a list of files and then the files. In a compressed one the large
 * contents (.nca) are replaced by .ncz: the first 16 KB as they were, a table of sections, and
 * the rest decrypted and packed with Zstandard, in one stream or in blocks. The table has what
 * it takes to encrypt each section again the way it was, so the console's keys are not needed.
 */
object SwitchGames {
    /** What the file [name] is called once converted, or null when it is not a compressed Switch file. */
    fun convertedName(name: String): String? {
        val base = name.substringBeforeLast('.', "").ifEmpty { return null }
        return when (name.substringAfterLast('.').lowercase()) {
            "nsz" -> "$base.nsp"
            "xcz" -> "$base.xci"
            else -> null
        }
    }

    /**
     * Writes [source] to [target] as it was before it was compressed. [onStart] receives the size
     * of the result, [onBytes] what was written since the last call; it may throw to stop.
     *
     * When the storage has less room than that nothing is written and [ArchiveTooBigException]
     * says how much is needed. A file that is damaged or not understood is an [IOException], and
     * [target] is then incomplete.
     */
    suspend fun convert(
        source: File,
        target: File,
        freeSpace: (File) -> Long = { it.usableSpace },
        onStart: (Long) -> Unit = {},
        onBytes: suspend (Long) -> Unit = {},
    ) = RandomAccessFile(source, "r").use { file ->
        val whole = plan(file)
        if (whole.size > freeSpace(target.absoluteFile.parentFile!!)) throw ArchiveTooBigException(whole.size)
        onStart(whole.size)
        FileOutputStream(target).use { out -> whole.write(Output(out, onBytes)) }
        if (target.length() != whole.size) throw IOException("${target.length()} bytes were written instead of ${whole.size}")
    }

    private class Output(private val out: OutputStream, private val onBytes: suspend (Long) -> Unit) {
        val buffer = ByteArray(BufferSize)

        suspend fun write(bytes: ByteArray, count: Int = bytes.size) {
            out.write(bytes, 0, count)
            onBytes(count.toLong())
        }
    }

    /** A stretch of the result, whose size is known before it is written. */
    private abstract class Part {
        abstract val size: Long
        abstract suspend fun write(out: Output)
    }

    /** Bytes made here, such as a changed list of files. */
    private class Bytes(val bytes: ByteArray) : Part() {
        override val size get() = bytes.size.toLong()
        override suspend fun write(out: Output) = out.write(bytes)
    }

    /** Bytes that stay as they are. */
    private class Copy(private val file: RandomAccessFile, private val start: Long, override val size: Long) : Part() {
        override suspend fun write(out: Output) {
            val input = Slice(file, start, size)
            var left = size
            while (left > 0) {
                val count = minOf(left, BufferSize.toLong()).toInt()
                input.readFully(out.buffer, count)
                out.write(out.buffer, count)
                left -= count
            }
        }
    }

    private class Several(private val parts: List<Part>) : Part() {
        override val size = parts.sumOf { it.size }
        override suspend fun write(out: Output) = parts.forEach { it.write(out) }
    }

    private fun plan(file: RandomAccessFile): Part {
        val start = file.bytes(0, minOf(file.length(), 4).toInt()).toString(Charsets.ISO_8859_1)
        if (start == Package) return container(file, 0, file.length(), partitions = false)
        // A cartridge image, which can have the 4 KB of the cartridge's own keys in front.
        val head = listOf(0L, 0x1000L).firstOrNull { file.length() >= it + 0x200 && file.bytes(it + 0x100, 4).toString(Charsets.ISO_8859_1) == "HEAD" }
            ?: throw IOException("Not a Switch game")
        val list = Math.addExact(head, file.bytes(head + 0x130, 8).numbers().getLong())
        if (list < head + 0x200 || list >= file.length()) throw IOException("The cartridge's list of files is missing")
        return Several(listOf(Copy(file, 0, list), container(file, list, file.length() - list, partitions = true)))
    }

    private class Entry(val at: Int, val offset: Long, val size: Long, val nameAt: Int, val name: String)

    /**
     * The container of [length] bytes at [start]. Its list keeps its size and order, only the
     * places, sizes and endings in it change. With [partitions] its files are containers too.
     */
    private fun container(file: RandomAccessFile, start: Long, length: Long, partitions: Boolean): Part {
        val fixed = file.bytes(start, 16)
        val entrySize = when (fixed.copyOf(4).toString(Charsets.ISO_8859_1)) {
            Package -> 0x18
            Partition -> 0x40
            else -> throw IOException("Not a list of files")
        }
        val count = fixed.numbers().getInt(4)
        val namesSize = fixed.numbers().getInt(8)
        if (count !in 0..MaxFiles || namesSize !in 0..MaxNames) throw IOException("The list of files is damaged")
        val names = 16 + count * entrySize
        val listSize = names + namesSize
        val list = file.bytes(start, listSize)
        val numbers = list.numbers()
        val entries = (0 until count).map { index ->
            val at = 16 + index * entrySize
            val nameAt = names + numbers.getInt(at + 16)
            if (nameAt !in names until listSize) throw IOException("The list of files is damaged")
            val end = (nameAt until listSize).firstOrNull { list[it] == 0.toByte() } ?: listSize
            val entry = Entry(at, numbers.getLong(at), numbers.getLong(at + 8), nameAt, String(list, nameAt, end - nameAt, Charsets.UTF_8))
            val room = length - listSize
            if (entry.offset !in 0..room || entry.size !in 0..room - entry.offset) throw IOException("${entry.name} is cut off")
            entry
        }.sortedBy { it.offset }
        // Some files leave room between the list and the first content, and it has to stay.
        val gap = entries.firstOrNull()?.offset ?: 0
        var place = gap
        val contents = entries.map { entry ->
            val from = start + listSize + entry.offset
            val part = when {
                entry.name.endsWith(".ncz", ignoreCase = true) -> {
                    // From "z" to "a", in the capitals of the rest.
                    val last = entry.nameAt + entry.name.toByteArray().size - 1
                    list[last] = (list[last] - ('z' - 'a')).toByte()
                    Content(file, from, entry.size, entry.name)
                }
                partitions && entry.size >= 16 -> {
                    // The checksum here is of the partition's list, which changes. Zero is what the nsz tool writes as well.
                    list.fill(0, entry.at + 20, entry.at + entrySize)
                    container(file, from, entry.size, partitions = false)
                }
                else -> Copy(file, from, entry.size)
            }
            numbers.putLong(entry.at, place)
            numbers.putLong(entry.at + 8, part.size)
            place += part.size
            part
        }
        return Several(listOf(Bytes(list), Copy(file, start + listSize, gap)) + contents)
    }

    private class Section(val offset: Long, val size: Long, val key: ByteArray?, val counter: ByteArray) {
        val end get() = offset + size
    }

    /** The compressed content (.ncz) of [length] bytes at [start]. */
    private class Content(private val file: RandomAccessFile, private val start: Long, private val length: Long, private val name: String) : Part() {
        private val sections: List<Section>
        private val body: Long
        override val size: Long

        init {
            if (length < HeaderSize + 16) throw IOException("$name is too short")
            val head = file.bytes(start + HeaderSize, 16)
            if (head.copyOf(8).toString(Charsets.ISO_8859_1) != "NCZSECTN") throw IOException("$name has no table of sections")
            // The updates of large games have thousands.
            val count = head.numbers().getLong(8)
            if (count !in 1..MaxSections || count * 0x40 > length - HeaderSize - 16) throw IOException("$name has a damaged table of sections")
            val table = file.bytes(start + HeaderSize + 16, count.toInt() * 0x40)
            val numbers = table.numbers()
            val listed = (0 until count.toInt()).map { it * 0x40 }.map { at ->
                val encrypted = numbers.getLong(at + 16) in 3L..4L
                Section(numbers.getLong(at), numbers.getLong(at + 8), if (encrypted) table.copyOfRange(at + 32, at + 48) else null, table.copyOfRange(at + 48, at + 56))
            }
            var reached = HeaderSize
            sections = buildList {
                if (listed[0].offset > HeaderSize) {
                    add(Section(HeaderSize, listed[0].offset - HeaderSize, null, ByteArray(8)))
                    reached = listed[0].offset
                }
                listed.forEachIndexed { index, one ->
                    // Every byte belongs to one section, and the first one can begin inside the header.
                    val follows = if (index == 0) one.offset in 0..reached else one.offset == reached
                    if (!follows || one.size < 0 || one.end < reached || one.offset % 16 != 0L) throw IOException("$name has sections that do not follow each other")
                    add(one)
                    reached = one.end
                }
            }
            size = reached
            body = start + HeaderSize + 16 + count * 0x40
        }

        override suspend fun write(out: Output) {
            // A content is named after its checksum, which tells whether it is what it was.
            val sum = MessageDigest.getInstance("SHA-256")
            val header = file.bytes(start, HeaderSize.toInt())
            sum.update(header)
            out.write(header)
            val closed = ByteArray(BufferSize)
            unpacked().use { input ->
                for (section in sections) {
                    var at = maxOf(section.offset, HeaderSize)
                    if (at >= section.end) continue
                    val cipher = section.key?.let { key ->
                        val counter = ByteBuffer.allocate(16).put(section.counter).putLong(at / 16).array()
                        Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(counter)) }
                    }
                    while (at < section.end) {
                        val count = minOf(section.end - at, BufferSize.toLong()).toInt()
                        input.readFully(out.buffer, count)
                        at += count
                        val bytes = if (cipher == null) out.buffer else closed
                        if (cipher != null) {
                            val done = if (at < section.end) cipher.update(out.buffer, 0, count, closed) else cipher.doFinal(out.buffer, 0, count, closed)
                            if (done != count) throw IOException("$name could not be encrypted")
                        }
                        sum.update(bytes, 0, count)
                        out.write(bytes, count)
                    }
                }
            }
            val id = name.substringBefore('.').lowercase()
            val found = sum.digest().joinToString("") { "%02x".format(it) }
            // Changed games are named after what they were before, and work: this is for the log only.
            if (id.length == 32 && !found.startsWith(id)) AppLog.warn("Switch", "$name does not match its checksum: the file is damaged or was changed before it was compressed")
        }

        /** Everything after the header, decompressed. */
        private fun unpacked(): InputStream {
            val end = start + length
            val head = if (end - body >= 24) file.bytes(body, 24) else ByteArray(0)
            if (head.size < 8 || head.copyOf(8).toString(Charsets.ISO_8859_1) != "NCZBLOCK") {
                return ZstdInputStreamNoFinalizer(Slice(file, body, end - body))
            }
            val exponent = head[11].toInt()
            val count = head.numbers().getInt(12)
            val total = head.numbers().getLong(16)
            if (exponent !in 14..32 || count < 1 || count > (end - body - 24) / 4) throw IOException("$name has a damaged list of blocks")
            return Blocks(file, body + 24 + count * 4L, end, file.bytes(body + 24, count * 4).numbers(), count, 1L shl exponent, total)
        }
    }

    /** Blocks that are compressed one by one, read as one stream. A block that would not get smaller is there as it was. */
    private class Blocks(
        private val file: RandomAccessFile, private var at: Long, private val end: Long,
        private val sizes: ByteBuffer, private val count: Int, private val blockSize: Long, private val total: Long,
    ) : InputStream() {
        private var next = 0
        private var block: InputStream? = null

        override fun read(): Int = throw UnsupportedOperationException()

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            while (true) {
                val open = block ?: openNext() ?: return -1
                val read = open.read(bytes, offset, length)
                if (read >= 0) return read
                close()
            }
        }

        private fun openNext(): InputStream? {
            if (next == count) return null
            val packed = sizes.getInt(next * 4).toLong() and 0xFFFFFFFFL
            val open = if (next == count - 1 && total % blockSize > 0) total % blockSize else blockSize
            next++
            if (packed > end - at) throw IOException("The last blocks are missing")
            val slice = Slice(file, at, minOf(packed, open))
            at += packed
            return (if (packed < open) ZstdInputStreamNoFinalizer(slice) else slice).also { block = it }
        }

        override fun close() {
            block?.close()
            block = null
        }
    }

    /** [left] bytes of [file] from [at] on. The file itself stays open. */
    private class Slice(private val file: RandomAccessFile, private var at: Long, private var left: Long) : InputStream() {
        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xFF }

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (left <= 0) return -1
            file.seek(at)
            val read = file.read(bytes, offset, minOf(length.toLong(), left).toInt())
            if (read > 0) {
                at += read
                left -= read
            }
            return read
        }
    }

    private fun InputStream.readFully(bytes: ByteArray, count: Int) {
        var have = 0
        while (have < count) {
            val read = read(bytes, have, count - have)
            if (read < 0) throw IOException("The file ends too early")
            have += read
        }
    }

    private fun RandomAccessFile.bytes(at: Long, count: Int): ByteArray {
        if (at < 0 || at + count > length()) throw IOException("The file ends too early")
        return ByteArray(count).also { seek(at); readFully(it) }
    }

    private fun ByteArray.numbers(): ByteBuffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)

    private const val Package = "PFS0"
    private const val Partition = "HFS0"
    private const val HeaderSize = 0x4000L
    private const val BufferSize = 1 shl 20
    private const val MaxFiles = 100_000
    private const val MaxNames = 16 shl 20
    private const val MaxSections = 0x10000L
}
