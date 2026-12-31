package com.vincitikus.brekitt.data

import com.github.luben.zstd.Zstd
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/** Builds small Switch files the way the nsz tool lays them out, compressed and as they were before. */
object SwitchFixtures {
    class Section(val offset: Long, val size: Long, val type: Long, seed: Int) {
        val key = Random(seed).nextBytes(16)
        val counter = Random(seed + 1000).nextBytes(8) + ByteArray(8)
    }

    class Content(val name: String, val original: ByteArray, val packedName: String = name, val packed: ByteArray = original)

    private const val Header = 0x4000

    private fun le(size: Int, fill: ByteBuffer.() -> Unit) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

    /** Contents that compress, but not to nothing. */
    fun plain(size: Int, seed: Int): ByteArray = Random(seed).let { random -> ByteArray(size) { if (it % 7 < 4) (it / 512).toByte() else random.nextInt(16).toByte() } }

    /** A content file with [sections] behind its header, encrypted as in a game, and what nsz makes of it. [block] is the exponent of the block size; null for one stream. */
    fun nca(sections: List<Section>, block: Int? = null, seed: Int = 1, incompressible: Boolean = false): Content {
        val end = (sections.last().offset + sections.last().size).toInt()
        val open = if (incompressible) Random(seed).nextBytes(end) else plain(end, seed)
        Random(seed + 5).nextBytes(Header).copyInto(open)
        val closed = open.copyOf()
        for (one in sections.filter { it.type == 3L || it.type == 4L }) {
            val from = maxOf(one.offset, Header.toLong()).toInt()
            val iv = one.counter.copyOf().also { ByteBuffer.wrap(it).putLong(8, (from / 16).toLong()) }
            val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(one.key, "AES"), IvParameterSpec(iv)) }
            cipher.doFinal(open, from, (one.offset + one.size).toInt() - from).copyInto(closed, from)
        }
        val body = open.copyOfRange(Header, end)
        val packed = ByteArrayOutputStream()
        packed.write(open, 0, Header)
        packed.write("NCZSECTN".toByteArray())
        packed.write(le(8) { putLong(sections.size.toLong()) })
        for (one in sections) {
            packed.write(le(32) { putLong(one.offset); putLong(one.size); putLong(one.type); putLong(0) })
            packed.write(one.key)
            packed.write(one.counter)
        }
        if (block == null) packed.write(Zstd.compress(body, 3)) else {
            val pieces = body.toList().chunked(1 shl block).map { it.toByteArray() }.map { raw -> Zstd.compress(raw, 3).takeIf { it.size < raw.size } ?: raw }
            packed.write("NCZBLOCK".toByteArray())
            packed.write(byteArrayOf(2, 1, 0, block.toByte()))
            packed.write(le(12) { putInt(pieces.size); putLong(body.size.toLong()) })
            pieces.forEach { packed.write(le(4) { putInt(it.size) }) }
            pieces.forEach { packed.write(it) }
        }
        val name = MessageDigest.getInstance("SHA-256").digest(closed).take(16).joinToString("") { "%02x".format(it) }
        return Content("$name.nca", closed, "$name.ncz", packed.toByteArray())
    }

    /** A PFS0 (.nsp, .nsz) or HFS0 (a partition of .xci, .xcz) of [files], with [gap] unused bytes before the first. */
    fun container(files: List<Pair<String, ByteArray>>, cartridge: Boolean = false, gap: Int = 0): ByteArray {
        val names = files.joinToString("") { it.first + "\u0000" }.toByteArray()
        val out = ByteArrayOutputStream()
        out.write((if (cartridge) "HFS0" else "PFS0").toByteArray())
        out.write(le(12) { putInt(files.size); putInt(names.size) })
        var offset = gap.toLong()
        var name = 0
        for ((title, data) in files) {
            out.write(le(24) { putLong(offset); putLong(data.size.toLong()); putInt(name) })
            if (cartridge) out.write(ByteArray(40))
            offset += data.size
            name += title.length + 1
        }
        out.write(names)
        out.write(ByteArray(gap))
        files.forEach { out.write(it.second) }
        return out.toByteArray()
    }

    /** The compressed file and the one it was made from. */
    class Game(val packed: ByteArray, val original: ByteArray)

    fun game(vararg contents: Content, gap: Int = 0) =
        Game(container(contents.map { it.packedName to it.packed }, gap = gap), container(contents.map { it.name to it.original }, gap = gap))

    /** A cartridge image: its header, then a partition of partitions. */
    fun cartridge(vararg contents: Content): Game {
        fun image(files: List<Pair<String, ByteArray>>): ByteArray {
            val head = plain(0xF000, 9).also { "HEAD".toByteArray().copyInto(it, 0x100); ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putLong(0x130, 0xF000) }
            return head + container(listOf("normal" to container(listOf("a.txt" to "hi".toByteArray()), true), "secure" to container(files, true, gap = 64)), true, gap = 32)
        }
        return Game(image(contents.map { it.packedName to it.packed }), image(contents.map { it.name to it.original }))
    }

    fun small(seed: Int = 1, block: Int? = null) = game(nca(listOf(Section(0x4000, 200_000, 3, seed)), block, seed), Content("game.tik", ByteArray(700) { it.toByte() }))
}
