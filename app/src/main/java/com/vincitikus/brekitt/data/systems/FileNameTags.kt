package com.vincitikus.brekitt.data.systems

import java.text.Normalizer

/**
 * What a ROM file name says about the game, following the No-Intro / Redump naming habit:
 * `Chrono Trigger (USA) (En,Fr) (Rev 1) [!].sfc`.
 */
data class FileNameTags(
    val title: String,
    val regions: List<String>,
    val languages: List<String>,
    /** Everything else in brackets: "Rev 1", "Disc 2", "Beta", "Hack"... */
    val other: List<String>,
) {
    companion object {
        private val Bracket = Regex("""[(\[]([^)\]]*)[)\]]""")

        private val Regions = mapOf(
            "usa" to "USA", "us" to "USA", "u" to "USA", "europe" to "Europe", "eu" to "Europe", "e" to "Europe",
            "japan" to "Japan", "jp" to "Japan", "j" to "Japan", "world" to "World", "w" to "World",
            "asia" to "Asia", "australia" to "Australia", "brazil" to "Brazil", "canada" to "Canada",
            "china" to "China", "france" to "France", "germany" to "Germany", "italy" to "Italy",
            "korea" to "Korea", "netherlands" to "Netherlands", "spain" to "Spain", "sweden" to "Sweden",
            "russia" to "Russia", "taiwan" to "Taiwan", "hong kong" to "Hong Kong", "uk" to "UK",
            "latin america" to "Latin America", "scandinavia" to "Scandinavia", "unknown" to "Unknown",
        )

        private val Languages = setOf(
            "en", "ja", "fr", "de", "es", "it", "nl", "pt", "sv", "no", "da", "fi", "zh", "ko", "pl", "ru",
            "cs", "hu", "tr", "el", "ar", "he", "ca", "hr", "ro", "sk", "th", "uk", "id", "vi",
        )

        fun parse(fileName: String): FileNameTags {
            val base = stripExtension(fileName)
            val regions = linkedSetOf<String>()
            val languages = linkedSetOf<String>()
            val other = mutableListOf<String>()
            for (match in Bracket.findAll(base)) {
                val content = match.groupValues[1].trim()
                if (content.isEmpty()) continue
                val parts = content.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                when {
                    parts.all { Regions.containsKey(it.lowercase()) && (it.length > 1 || parts.size == 1) } ->
                        parts.forEach { regions += Regions.getValue(it.lowercase()) }
                    parts.all { isLanguage(it) } -> parts.forEach { languages += it.take(2).lowercase() }
                    else -> other += content
                }
            }
            val title = base.replace(Bracket, " ").replace(Regex("\\s+"), " ").trim().let(::moveArticle)
            return FileNameTags(title.ifEmpty { base }, regions.toList(), languages.toList(), other)
        }

        fun stripExtension(fileName: String): String {
            val dot = fileName.lastIndexOf('.')
            // Extensions are short, have no spaces and are never only digits; "Vol. 2" and "v1.0" do not end in one.
            if (dot > 0 && dot < fileName.length - 1 && fileName.substring(dot + 1).all(Char::isDigit)) return fileName
            return if (dot > 0 && (fileName.length - dot <= 6 && ' ' !in fileName.substring(dot) || fileName.substring(dot + 1).lowercase() in LongEndings)) fileName.substring(0, dot) else fileName
        }

        /** Endings longer than most, which would else be taken for a part of the title. */
        private val LongEndings = setOf("arduboy", "dirksimple", "desktop", "easyrpg", "scummvm", "psvita", "bin777", "ptn777", "tvcwav")

        fun extension(fileName: String): String =
            fileName.substring(stripExtension(fileName).length).removePrefix(".").lowercase()

        /** Lower-case, accent-free text for searching and sorting. */
        fun searchKey(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()

        private fun isLanguage(part: String): Boolean {
            val code = part.lowercase()
            return code in Languages || (code.length == 5 && code[2] == '-' && code.take(2) in Languages)
        }

        /** "Legend of Zelda, The" -> "The Legend of Zelda". */
        private fun moveArticle(title: String): String {
            val match = Regex("""^(.*), (The|A|An)( - .*)?$""").find(title) ?: return title
            return match.groupValues[2] + " " + match.groupValues[1] + match.groupValues[3]
        }
    }
}
