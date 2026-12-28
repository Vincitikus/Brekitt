package com.vincitikus.emulationstore.data.emuready

import android.os.Build
import com.vincitikus.emulationstore.data.systems.FileNameTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** What can be done with the settings players report for an emulator. */
enum class SettingsWay {
    /** EmuReady has a ready settings file, which the emulator is given. */
    Ready,

    /** The reported values are written into the emulator's own file for the game. */
    Written,

    /** The reported values are saved as a file, which the user opens in the emulator. */
    Saved,

    /** They are only shown: the emulator lets no other app near its settings, or the reports name none it keeps per game. */
    Shown,
}

/** An emulator with reports on EmuReady, by its name there. [consoles] are the app's consoles and their keys there. */
enum class ReadyEmulator(val type: String, val label: String, val way: SettingsWay, val consoles: Map<String, String>) {
    Eden("eden", "Eden", SettingsWay.Ready, mapOf("switch" to "nintendo_switch")),
    Azahar("azahar", "Azahar", SettingsWay.Ready, mapOf("3ds" to "nintendo_3ds")),
    GameNative("gamenative", "GameNative", SettingsWay.Ready, mapOf("steam" to "microsoft_windows")),
    Dolphin("dolphin", "Dolphin", SettingsWay.Written, mapOf("ngc" to "nintendo_gamecube", "wii" to "nintendo_wii")),
    Ppsspp("ppsspp", "PPSSPP", SettingsWay.Written, mapOf("psp" to "sony_playstation_portable")),
    Armsx2("armsx2", "ARMSX2", SettingsWay.Saved, mapOf("ps2" to "sony_playstation_2")),
    NetherSx2("nethersx2", "NethersX2", SettingsWay.Shown, mapOf("ps2" to "sony_playstation_2")),
    Cemu("cemu", "Cemu", SettingsWay.Shown, mapOf("wiiu" to "nintendo_wii_u")),
    Vita3k("vita3k", "Vita3K", SettingsWay.Shown, mapOf("psvita" to "sony_playstation_vita")),
    MelonDs("melonds", "melonDS", SettingsWay.Shown, mapOf("nds" to "nintendo_ds")),
    Flycast("flycast", "Flycast", SettingsWay.Shown, mapOf("dc" to "sega_dreamcast")),
    HakuX("hakux", "hakuX", SettingsWay.Shown, mapOf("xbox" to "microsoft_xbox")),
    Armsx3("armsx3", "ARMSX3", SettingsWay.Shown, mapOf("ps3" to "sony_playstation_3")),
    XendroidPlus("xendroid", "Xendroid+", SettingsWay.Shown, mapOf("xbox360" to "microsoft_xbox_360")),
    Xendroid("xendroid", "XenDroid", SettingsWay.Shown, mapOf("xbox360" to "microsoft_xbox_360")),
    YabaSanshiro("yabasanshiro", "Yaba Sanshiro", SettingsWay.Shown, mapOf("saturn" to "sega_saturn")),
    RetroArch(
        "retroarch", "RetroArch", SettingsWay.Shown,
        mapOf("nds" to "nintendo_ds", "psx" to "sony_playstation", "psp" to "sony_playstation_portable", "saturn" to "sega_saturn"),
    ),
}

/** One setting a player reported: its key and its words on EmuReady. */
data class PlayerValue(val name: String, val label: String, val value: String)

/** One player's report on a game, whose settings can be used. [sameDevice] is false when only the chip is the same. */
data class PlayerReport(
    val id: String, val device: String, val chip: String, val sameDevice: Boolean,
    /** 1 is the best. */
    val rank: Int, val label: String, val upVotes: Int, val downVotes: Int, val createdAt: String,
    /** The settings, when EmuReady has no ready file for the emulator. */
    val values: List<PlayerValue> = emptyList(),
)

/**
 * EmuReady, where players report which settings a game runs well with on their device. Its public
 * interface needs no account. It is told the device's maker and model and the game's name, so it
 * is only asked after the user agreed.
 */
class EmuReady(
    private val client: OkHttpClient,
    private val version: String,
    private val base: String = Site,
    private val maker: String = Build.MANUFACTURER.orEmpty(),
    private val model: String = Build.MODEL.orEmpty(),
) {
    private class Device(val ids: List<String>, val chip: String?)

    @Volatile private var device: Device? = null
    @Volatile private var emulators: Map<String, String> = emptyMap()

    /** Reports that say [title], a game of [system], runs well in [emulator]: from this device first, else from devices with its chip. */
    suspend fun reports(emulator: ReadyEmulator, title: String, system: String): List<PlayerReport> = withContext(Dispatchers.IO) {
        val mine = device ?: recognize().also { device = it }
        if (mine.ids.isEmpty()) return@withContext emptyList()
        val emulatorId = emulatorId(emulator) ?: return@withContext emptyList()
        val console = emulator.consoles[system] ?: return@withContext emptyList()
        find(emulator, emulatorId, console, title, "deviceIds", mine.ids, true).ifEmpty {
            mine.chip?.let { find(emulator, emulatorId, console, title, "socIds", listOf(it), false) }.orEmpty()
        }
    }

    /** The settings file [report]'s player used. */
    suspend fun settings(emulator: ReadyEmulator, report: PlayerReport): String = withContext(Dispatchers.IO) {
        ask("listings.getEmulatorConfig", buildJsonObject { put("listingId", report.id); put("emulatorType", emulator.type) })
            .jsonObject.text("content") ?: throw IOException("EmuReady sent no settings")
    }

    /** The id Nintendo gave a Switch game, by its name. */
    suspend fun switchId(title: String): String? = withContext(Dispatchers.IO) {
        ask("games.getBestSwitchTitleId", buildJsonObject { put("gameName", title) }).jsonObject.text("titleId")
    }

    private fun recognize(): Device {
        val known = ask("devices.recognize", buildJsonObject { put("manufacturer", maker); put("model", model) })
            .jsonObject["devices"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject.text("id") }
        // Versions of one device differ in memory and storage, not in the chip.
        val chip = known.firstOrNull()?.let { ask("devices.byId", buildJsonObject { put("id", it) }).jsonObject["soc"] as? JsonObject }?.text("id")
        return Device(known, chip)
    }

    private fun emulatorId(emulator: ReadyEmulator): String? {
        if (emulators.isEmpty()) {
            val answer = ask("emulators.get", buildJsonObject { put("limit", 100) })
            val all = answer as? JsonArray ?: answer.jsonObject["emulators"]?.jsonArray.orEmpty()
            emulators = all.mapNotNull { one -> one.jsonObject.let { (it.text("name") ?: return@mapNotNull null) to (it.text("id") ?: return@mapNotNull null) } }.toMap()
        }
        return emulators[emulator.label]
    }

    private fun find(emulator: ReadyEmulator, emulatorId: String, console: String, title: String, by: String, ids: List<String>, sameDevice: Boolean): List<PlayerReport> {
        fun list(values: List<String>) = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }
        val withValues = emulator.way != SettingsWay.Ready
        val answer = ask("listings.get", buildJsonObject {
            put("limit", 50); put("search", title); put("includeCustomFieldValues", withValues)
            put("emulatorIds", list(listOf(emulatorId))); put(by, list(ids))
        })
        val wanted = nameKey(title)
        return answer.jsonObject["listings"]?.jsonArray.orEmpty().mapNotNull { item ->
            val one = item.jsonObject
            val game = one["game"] as? JsonObject ?: return@mapNotNull null
            if (nameKey(game.text("title").orEmpty()) != wanted || (game["system"] as? JsonObject)?.text("key") != console) return@mapNotNull null
            val speed = one["performance"] as? JsonObject ?: return@mapNotNull null
            val rank = speed.number("rank") ?: return@mapNotNull null
            if (rank > WorstRank) return@mapNotNull null
            val on = one["device"] as? JsonObject
            PlayerReport(
                id = one.text("id") ?: return@mapNotNull null,
                device = listOfNotNull((on?.get("brand") as? JsonObject)?.text("name"), on?.text("modelName")).joinToString(" "),
                chip = (on?.get("soc") as? JsonObject)?.text("name").orEmpty(), sameDevice = sameDevice,
                rank = rank, label = speed.text("label").orEmpty(),
                upVotes = one.number("upVotes") ?: 0, downVotes = one.number("downVotes") ?: 0, createdAt = one.text("createdAt").orEmpty(),
                values = if (withValues) values(one) else emptyList(),
            )
        }.filter { it.downVotes <= it.upVotes && (!withValues || it.values.isNotEmpty()) }
            .sortedWith(compareBy<PlayerReport> { it.rank }.thenByDescending { it.upVotes - it.downVotes }.thenByDescending { it.createdAt })
    }

    /** What the player filled in about settings. Links, speeds and empty answers are left out. */
    private fun values(report: JsonObject): List<PlayerValue> = (report["customFieldValues"] as? JsonArray).orEmpty().mapNotNull { item ->
        val field = (item as? JsonObject)?.get("customFieldDefinition") as? JsonObject ?: return@mapNotNull null
        val name = field.text("name")?.takeIf { it !in NotSettings } ?: return@mapNotNull null
        // A driver comes as "name|||file".
        val value = item.text("value")?.substringBefore("|||")?.trim()?.takeIf { it.isNotEmpty() && it != "N/A" } ?: return@mapNotNull null
        // A slider nobody touched reports one of its ends.
        if (field.text("type") == "RANGE" && Slider.containsMatchIn(name) && (value == "100" || value == "0" && "resolution" in name)) return@mapNotNull null
        val words = (field["options"] as? JsonArray)?.firstOrNull { (it as? JsonObject)?.text("value") == value }?.jsonObject?.text("label")
        PlayerValue(name, field.text("label") ?: name, words ?: value)
    }

    private fun ask(what: String, input: JsonObject): JsonElement {
        val url = "$base/$what".toHttpUrl().newBuilder().addQueryParameter("input", buildJsonObject { put("json", input) }.toString()).build()
        val request = Request.Builder().url(url).header("User-Agent", "EmulationStore/$version").build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $what")
            val answer = Json.parseToJsonElement(response.body.string()).jsonObject
            ((answer["result"] as? JsonObject)?.get("data") as? JsonObject)?.get("json") ?: throw IOException("EmuReady gave no answer to $what")
        }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.number(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    companion object {
        const val Site = "https://www.emuready.com/api/mobile/trpc"

        /** "Playable": below it a report says what does not work, not what to use. */
        private const val WorstRank = 3

        private val NotSettings = setOf("youtube", "media_url", "average_fps", "game_version")
        private val Slider = Regex("resolution|scale|anisotropic|skipping|sync_frames")

        /** Two spellings of one title give the same key: only letters and digits count. */
        fun nameKey(title: String): String = FileNameTags.searchKey(title).filter { it.isLetterOrDigit() }
    }
}
