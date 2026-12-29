package com.vincitikus.emulationstore.data.systems

import java.util.concurrent.ConcurrentHashMap

/**
 * What a game's file name says, in a form in which two names of the same game compare equal:
 * without capitals, accents, trademark signs and punctuation, and with the title ID and the
 * version read out of the brackets.
 */
class GameName private constructor(
    val title: String,
    val regions: Set<String>,
    val languages: Set<String>,
    /** What else tells copies apart: "disc 2", "beta", "hack"... */
    val tags: Set<String>,
    /** The game's ID on its console, such as 0100F2C0115B6000 or SLUS01234. */
    val id: String?,
    val version: Version?,
) {
    enum class Kind { Counter, Dotted, Revision }

    /** Versions are compared only within one [kind]: "v65536" and "1.0.1" say nothing about each other. */
    class Version(val kind: Kind, val parts: List<Int>, val label: String) {
        fun compareWith(other: Version): Int? {
            if (kind != other.kind) return null
            for (i in 0 until maxOf(parts.size, other.parts.size)) {
                val order = (parts.getOrElse(i) { 0 }).compareTo(other.parts.getOrElse(i) { 0 })
                if (order != 0) return order
            }
            return 0
        }
    }

    /** The same name but for the way it is written. */
    fun sameAs(other: GameName): Boolean = title.isNotEmpty() && title == other.title && regions == other.regions && languages == other.languages &&
        tags == other.tags && id == other.id && sameVersion(other)

    fun sameVersion(other: GameName): Boolean =
        version == null && other.version == null || version != null && other.version != null && version.compareWith(other.version) == 0

    /**
     * The same game, perhaps in another version or with less in its name. An ID decides when
     * both have one. Otherwise the titles must be the same and nothing may speak against it: a
     * name that leaves the region out can be the game, one with another region is not.
     */
    fun sameGame(other: GameName): Boolean = when {
        tags != other.tags -> false
        id != null && other.id != null -> id == other.id
        title.isEmpty() || title != other.title -> false
        else -> agree(regions, other.regions) && (languages == other.languages || languages.isEmpty() || other.languages.isEmpty())
    }

    private fun agree(one: Set<String>, two: Set<String>) = one == two || one.isEmpty() || two.isEmpty()

    /** Whether this is a newer version of the game than [other]. False when the names do not tell. */
    fun newerThan(other: GameName): Boolean = when {
        version == null -> false
        other.version != null -> (version.compareWith(other.version) ?: 0) > 0
        // In names that carry a region the first print has no mark, and "Rev 1" is what came after it.
        else -> version.kind == Kind.Revision && version.parts.any { it > 0 } && regions.isNotEmpty() && regions == other.regions
    }

    companion object {
        private val known = ConcurrentHashMap<String, GameName>()

        fun of(name: String): GameName {
            if (known.size > 20_000) known.clear()
            return known.getOrPut(name) { read(name) }
        }

        private val Signs = Regex("[™®©℠]")
        private val LongId = Regex("[0-9a-f]{16}")
        private val SonyId = Regex("([a-z]{4})[-_. ]?(\\d{3})[._]?(\\d{2})")
        private val Counter = Regex("v(\\d+)")
        private val Dotted = Regex("v?(\\d+(?:\\.\\d+)+)[a-z]?")
        private val Revision = Regex("rev(?:ision)?[ ._]?(\\d+|[a-z])")

        /** Said about the file, not the game. */
        private val Ignored = setOf("", "nsp", "nsz", "xci", "xcz", "nup", "base", "app", "game", "decrypted", "encrypted", "trimmed", "good", "verified")

        private fun read(name: String): GameName {
            val parsed = FileNameTags.parse(name.replace(Signs, " "))
            var id: String? = null
            var version: Version? = null
            val tags = HashSet<String>()
            for (raw in parsed.other) {
                val tag = raw.trim().lowercase()
                val sony = SonyId.matchEntire(tag)
                when {
                    LongId.matches(tag) -> id = tag.uppercase()
                    sony != null -> id = sony.groupValues.drop(1).joinToString("").uppercase()
                    Counter.matches(tag) -> version = tag.drop(1).toIntOrNull()?.let { Version(Kind.Counter, listOf(it), tag) }
                    Dotted.matches(tag) -> version = Version(Kind.Dotted, Dotted.matchEntire(tag)!!.groupValues[1].split('.').map { it.toIntOrNull() ?: 0 }, tag)
                    Revision.matches(tag) -> version = Revision.matchEntire(tag)!!.groupValues[1].let { mark ->
                        Version(Kind.Revision, listOf(mark.toIntOrNull() ?: (mark[0] - 'a' + 1)), raw.trim())
                    }
                    else -> words(tag).takeIf { it !in Ignored }?.let(tags::add)
                }
            }
            return GameName(words(parsed.title), parsed.regions.toSet(), parsed.languages.toSet(), tags, id, version)
        }

        /** The words of [text] in lower case, without accents and punctuation. A "+" stays: it can be all that sets a sequel apart. */
        fun words(text: String): String = FileNameTags.searchKey(text.replace(Signs, " "))
            .replace("&", " and ").replace("+", " + ").replace(Regex("['’`]"), "")
            .replace(Regex("[^\\p{L}\\p{N}+]+"), " ").trim()
    }
}
