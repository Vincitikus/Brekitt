package com.vincitikus.brekitt.data.art

import com.vincitikus.brekitt.data.systems.FileNameTags
import com.vincitikus.brekitt.data.systems.GameName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.UUID

/**
 * Knows which pictures the LaunchBox Games Database has of each game: its title logo, background and cover, the
 * cartridge, card, tape, disk or disc it came on, and the case of a disc. The lists ship with the app, so no server is
 * asked which game a file is; a picture is downloaded when it is needed. tools/launchbox_lists.py writes them and says
 * how they are built.
 */
class LaunchBox(private val open: (String) -> InputStream) {
    private class Entry(val kind: ArtKind, val region: String, val fan: Boolean, val url: String, val scan: Boolean)

    private val lists = HashMap<String, Names?>()
    private val reading = Mutex()

    /** The pictures of a game of [system], the best first: the real thing before one made by a fan, its own region before others. */
    suspend fun find(system: String, fileName: String, title: String, regions: List<String>): Map<ArtKind, List<String>> = withContext(Dispatchers.IO) {
        val tags = FileNameTags.parse(fileName)
        val names = listOf(key(tags.title), key(title)).distinct()
        val wanted = tags.regions.ifEmpty { regions }
        val shape = when {
            system == "switch" || system == "switch-2" -> Paper.Shape.Card
            system == "psp" -> Paper.Shape.Umd
            cameInCases(system) -> Paper.Shape.Disc
            else -> Paper.Shape.Any
        }
        val found = platforms(system).firstNotNullOfOrNull { platform ->
            list(platform)?.let { list -> names.firstNotNullOfOrNull { name -> list.of(name).ifEmpty { null } } }
        }.orEmpty()
        found.groupBy({ it.kind }) { it }.mapValues { (_, all) ->
            all.sortedBy { distance(it.region, wanted) + if (it.fan) 3 else 0 }.map { if (it.scan) it.url + shape.mark else it.url }.distinct()
        }
    }

    private suspend fun platforms(system: String): List<String> = reading.withLock {
        consoles ?: read("consoles.txt") { stream ->
            stream.bufferedReader().readLines().filter { '=' in it && !it.startsWith("#") }.associate { line -> line.substringBefore('=') to line.substringAfter('=').split('|') }
        }.orEmpty().also { consoles = it }
    }[system].orEmpty()

    private var consoles: Map<String, List<String>>? = null

    private suspend fun list(platform: String): Names? = reading.withLock {
        // Looking around in one console at a time is the usual case.
        if (platform !in lists && lists.size >= 4) lists.clear()
        lists.getOrPut(platform) { read(fileOf(platform)) { Names(ByteBuffer.wrap(it.readBytes())) } }
    }

    private fun <T> read(file: String, how: (InputStream) -> T): T? = try {
        open(file).use(how)
    } catch (_: IOException) {
        null
    }

    /** One platform's list, as it is in its file: only where each game starts is read ahead. */
    private class Names(private val data: ByteBuffer) {
        private val regions = List(byte(0)) { "" }.toMutableList()
        private val places = HashMap<Long, IntArray>()

        init {
            var at = 1
            for (i in regions.indices) {
                regions[i] = String(ByteArray(byte(at)) { n -> data.get(at + 1 + n) })
                at += 1 + byte(at)
            }
            while (at < data.limit()) {
                val names = byte(at)
                val pictures = at + 1 + names * 8
                for (n in 0 until names) places.merge(data.getLong(at + 1 + n * 8), intArrayOf(pictures)) { one, two -> one + two }
                at = pictures + 1 + byte(pictures) * PictureBytes
            }
        }

        fun of(name: Long): List<Entry> = places[name]?.toList().orEmpty().flatMap { at ->
            List(byte(at)) {
                val start = at + 1 + it * PictureBytes
                val region = byte(start)
                val type = byte(start + 1)
                val file = UUID(data.getLong(start + 2), data.getLong(start + 10)).toString() + "." + Types[type and 7]
                val kind = Kinds[type shr 3 and 7]
                // A PNG of a cartridge is see-through around it already. Nothing else can be.
                val scan = kind == ArtKind.Cartridge && Types[type and 7] in listOf("jpg", "jpeg")
                Entry(kind, regions[region and 127], region > 127, Address + (if (type > 127) "r2_" else "") + file, scan)
            }
        }

        private fun byte(at: Int) = data.get(at).toInt() and 0xff
    }

    companion object {
        private const val PictureBytes = 18
        private const val Address = "https://images.launchbox-app.com/"
        private val Types = listOf("png", "jpg", "jpeg", "webp", "gif")
        private val Kinds = listOf(ArtKind.Cartridge, ArtKind.Case, ArtKind.Logo, ArtKind.Background, ArtKind.Cover)
        private val America = setOf("USA", "United States", "North America", "Canada")
        private val Asia = setOf("Asia", "Korea", "China", "Taiwan", "Hong Kong")
        private val Elsewhere = setOf("Japan", "World", "Brazil", "South America", "Latin America", "Russia", "") + America + Asia

        /** The same for every way a game's name is written. As key() in tools/launchbox_lists.py. */
        fun key(name: String): Long {
            var value = -0x340d631b7bdddcdbL
            for (byte in GameName.words(name).removePrefix("the ").replace(" ", "").encodeToByteArray()) {
                value = (value xor (byte.toLong() and 0xff)) * 0x100000001b3L
            }
            return value
        }

        fun fileOf(platform: String): String =
            platform.lowercase().replace("+", " plus").replace(Regex("[^a-z0-9]+"), "-").trim('-') + ".bin"

        /** Countries whose games looked the same are one part of the world. */
        private fun part(region: String): String = when (region) {
            in America -> "America"
            in Asia -> "Asia"
            in Elsewhere -> region
            else -> "Europe"
        }

        /** How far a picture from [region] is from a game of the regions [wanted]. From 3 on it can look like another game. */
        private fun distance(region: String, wanted: List<String>): Int {
            val parts = wanted.map(::part)
            return when {
                region in wanted || part(region) == "America" && "America" in parts -> 0
                part(region) in parts -> 1
                region.isEmpty() || region == "World" -> 2
                // Nothing says where the game is from, or everywhere.
                wanted.isEmpty() || "World" in wanted -> when (part(region)) { "America" -> 0; "Europe" -> 1; else -> 4 }
                part(region) == "America" -> 4
                part(region) == "Europe" -> 5
                else -> 6
            }
        }
    }
}
