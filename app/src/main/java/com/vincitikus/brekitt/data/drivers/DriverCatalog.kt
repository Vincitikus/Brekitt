package com.vincitikus.brekitt.data.drivers

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** A graphics driver that can be downloaded: a zip with the driver and a "meta.json" about it. */
@Serializable
data class GpuDriver(
    /** The zip's name, by which emulators keep it apart from others. */
    val file: String,
    val name: String, val author: String, val url: String,
    /** The Adreno families it is made for: 8 for the 800s. */
    val families: Set<Int>,
    /** The oldest Android it runs on, as an API level; 0 when nothing is said. */
    val minApi: Int = 0,
    /** The checksum the project lists for the zip. */
    val sha256: String? = null,
    /** A driver by the chip's maker comes as a set of libraries, and not every emulator loads all of them. */
    val isSet: Boolean = false,
    /** When it was published, in a form that sorts by date. */
    val published: String = "",
) {
    fun fits(chip: GpuChip, api: Int): Boolean = chip.family in families && api >= minApi
}

/** Reads the drivers out of what their projects publish on GitHub. */
object DriverCatalog {
    /** [releases]: how many of the newest are read. [unsaid]: the chips of its Turnip drivers, for a project that names other chips only in passing. */
    class Project(val owner: String, val name: String, val releases: Int = 8, val unsaid: Set<Int> = emptySet())

    val Projects = listOf(
        Project("StevenMXZ", "Adreno-Tools-Drivers"), Project("MrPurple666", "purple-turnip"), Project("CamilleLaVey", "BioSensor-Turnip"),
        // The collection many emulators offer, back to the first drivers. Its Turnips came before the 800s; the one for those says so.
        Project("K11MCH1", "AdrenoToolsDrivers", releases = 100, unsaid = setOf(6, 7)),
    )

    private class Fact(val minApi: Int, val families: Set<Int>? = null)

    /** What a release leaves out about its file: the Android version asked for inside the zip, and the chips of the device it was taken from. */
    private val Facts = mapOf(
        "Qualcomm_849_adpkg.zip" to Fact(35, setOf(8)), "8Elite2-842.6.zip" to Fact(35, setOf(8)),
        "Qualcomm_840_adpkg.zip" to Fact(35), "Qualcomm_837_adpkg.zip" to Fact(35),
        "Qualcomm_819.2_adpkg.zip" to Fact(27, setOf(7)), "v819.zip" to Fact(27, setOf(6)),
    )

    /**
     * The driver recommended for Eden and Dufolium. The release also has files for single
     * families; this one is made for all of them. It is written down here so that it can be
     * offered when the list of a project cannot be read.
     */
    val Recommended = GpuDriver(
        file = "Turnip_v27.0.0-R4-Unified.zip", name = "Turnip v27.0.0-R4 Unified", author = "StevenMXZ",
        url = "https://github.com/StevenMXZ/Adreno-Tools-Drivers/releases/download/v27-r4/Turnip_v27.0.0-R4-Unified.zip",
        families = setOf(6, 7, 8), minApi = 28, sha256 = "ca48c45e297cd8d946d07eadb06758d861d710fd58747b379357849f7218fb4e", published = "2026-12-13T08:07:09Z",
    )

    private fun JsonObject.text(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

    /** The drivers in [json], the list of [project]'s releases. One whose chips are not said anywhere is left out. */
    fun parse(json: String, project: Project, maker: String): List<GpuDriver> = Json.parseToJsonElement(json).jsonArray.flatMap { release ->
        runCatching { drivers(release, project, maker) }.getOrDefault(emptyList())
    }

    private fun drivers(json: JsonElement, project: Project, maker: String): List<GpuDriver> {
        val release = json.jsonObject
        if (release.text("draft") == "true" || release.text("prerelease") == "true") return emptyList()
        val title = release.text("name")
        val body = release.text("body")
        val about = title + "\n" + body
        // Some take the whole screen down with them, by their own description.
        if (Broken.containsMatchIn(title + " " + body.lineSequence().first()) || Breaks.containsMatchIn(body)) return emptyList()
        val files = release["assets"]!!.jsonArray.map { it.jsonObject }.filter { it.text("name").endsWith(".zip", ignoreCase = true) }
        val isSet = "qualcomm" in (title + " " + body.lineSequence().first()).lowercase()
        return files.mapNotNull { asset ->
            val file = asset.text("name")
            if (OneChip.containsMatchIn(file) || Trial.containsMatchIn(file) || file.none(Char::isDigit)) return@mapNotNull null
            val fact = Facts[file]
            val families = fact?.families ?: families(file, about, files.map { it.text("name") }, maker, project.unsaid.takeIf { !isSet }.orEmpty())
            if (families.isEmpty() || !file.matches(SafeName) || (asset["size"]?.jsonPrimitive?.longOrNull ?: 0) > MaxSize) return@mapNotNull null
            GpuDriver(
                file, if (files.size == 1 && title.any(Char::isLetter) && (isSet || project.unsaid.isEmpty())) name(title.trim()) else (if (isSet && "qualcomm" !in file.lowercase()) "Qualcomm " else "") + name(file), if (isSet) "Qualcomm" else project.owner, asset.text("browser_download_url"), families,
                minApi = fact?.minApi ?: if (file.contains(NeedsAndroid16)) 36 else MinAndroid.find(about)?.groupValues?.get(1)?.toInt()?.let(::apiOf) ?: 0,
                sha256 = asset.text("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"), isSet = isSet, published = release.text("published_at"),
            )
        }
    }

    /** Which Adreno families [file] is for: by its own name, by the files [beside] it, or by what the release says. */
    private fun families(file: String, about: String, beside: List<String>, maker: String, unsaid: Set<Int>): Set<Int> {
        val name = file.lowercase()
        return when {
            "unified" in name -> setOf(6, 7, 8)
            "gen8" in name -> setOf(8)
            // One UI is what Samsung calls its Android.
            "oneui" in name -> if (maker.equals("samsung", ignoreCase = true)) setOf(7) else emptySet()
            Mentioned.containsMatchIn(name) -> mentioned(name)
            // Next to a file for the 800s, the plain one is for the older chips.
            beside.any { "gen8" in it.lowercase() || "a8xx" in it.lowercase() } -> setOf(6, 7)
            unsaid.isNotEmpty() -> unsaid
            else -> mentioned(about)
        }
    }

    private fun mentioned(text: String): Set<Int> = Mentioned.findAll(text).map { it.groupValues[1].toInt() }.toSet()

    /** "turnip_mrpurple_T31v2-toasted.adpkg.zip" as a person would write it: "Turnip T31v2". */
    fun name(text: String): String = text.removeSuffix(".zip").replace(Regex("[._-]adpkg"), "").removeSuffix("-toasted").replace("mrpurple_", "")
        .replace("Mesa.Turnip.driver.", "Turnip ").replace(".-.Revision.", " R").replace('_', ' ').replace("-Unified", " Unified").replace(Regex("^turnip-(?=\\d)", RegexOption.IGNORE_CASE), "Turnip ").replaceFirstChar(Char::uppercase)

    /** The API level of an Android version, for the versions these drivers run on. */
    fun apiOf(android: Int): Int = if (android <= 11) android + 19 else if (android == 12) 31 else android + 20

    /** The Android version of an API level. */
    fun androidOf(api: Int): Int = if (api <= 30) api - 19 else if (api <= 32) 12 else api - 20

    private val Mentioned = Regex("(?<!\\d)([678])xx", RegexOption.IGNORE_CASE)
    private val MinAndroid = Regex("Android (\\d{2})\\s*(?:\\+|or (?:later|newer))", RegexOption.IGNORE_CASE)

    /** Qualcomm's 891 drivers say only inside the zip that they need Android 16. */
    private val NeedsAndroid16 = Regex("^v?891\\.")
    private val Broken = Regex("\\bbroken\\b", RegexOption.IGNORE_CASE)
    private val Breaks = Regex("\\bbroken on\\b|will break", RegexOption.IGNORE_CASE)

    /** A build for one chip alone, like "a750" or "a32", and one that was put up to be tried out. */
    private val OneChip = Regex("(?<![a-z])a(?:\\d{3}|\\d{2})(?!\\d)|adreno_32", RegexOption.IGNORE_CASE)
    private val Trial = Regex("experimental|unsupported|_test\\b", RegexOption.IGNORE_CASE)
    private val SafeName = Regex("[A-Za-z0-9][A-Za-z0-9._ @+-]*\\.zip", RegexOption.IGNORE_CASE)
    private const val MaxSize = 200L * 1024 * 1024
}
