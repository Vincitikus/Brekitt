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

/** An emulator EmuReady writes settings files for, by its name and the console's key there. */
enum class ReadyEmulator(val type: String, val label: String, val console: String) {
    Eden("eden", "Eden", "nintendo_switch"),
    Azahar("azahar", "Azahar", "nintendo_3ds"),
    GameNative("gamenative", "GameNative", "microsoft_windows"),
}

/** One player's report on a game, whose settings can be used. [sameDevice] is false when only the chip is the same. */
data class PlayerReport(
    val id: String, val device: String, val chip: String, val sameDevice: Boolean,
    /** 1 is the best. */
    val rank: Int, val label: String, val upVotes: Int, val downVotes: Int, val createdAt: String,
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

    /** Reports that say [title] runs well in [emulator]: from this device first, else from devices with its chip. */
    suspend fun reports(emulator: ReadyEmulator, title: String): List<PlayerReport> = withContext(Dispatchers.IO) {
        val mine = device ?: recognize().also { device = it }
        if (mine.ids.isEmpty()) return@withContext emptyList()
        val emulatorId = emulatorId(emulator) ?: return@withContext emptyList()
        find(emulator, emulatorId, title, "deviceIds", mine.ids, true).ifEmpty {
            mine.chip?.let { find(emulator, emulatorId, title, "socIds", listOf(it), false) }.orEmpty()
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

    private fun find(emulator: ReadyEmulator, emulatorId: String, title: String, by: String, ids: List<String>, sameDevice: Boolean): List<PlayerReport> {
        fun list(values: List<String>) = buildJsonArray { values.forEach { add(JsonPrimitive(it)) } }
        val answer = ask("listings.get", buildJsonObject {
            put("limit", 50); put("search", title); put("includeCustomFieldValues", false)
            put("emulatorIds", list(listOf(emulatorId))); put(by, list(ids))
        })
        val wanted = nameKey(title)
        return answer.jsonObject["listings"]?.jsonArray.orEmpty().mapNotNull { item ->
            val one = item.jsonObject
            val game = one["game"] as? JsonObject ?: return@mapNotNull null
            if (nameKey(game.text("title").orEmpty()) != wanted || (game["system"] as? JsonObject)?.text("key") != emulator.console) return@mapNotNull null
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
            )
        }.filter { it.downVotes <= it.upVotes }
            .sortedWith(compareBy<PlayerReport> { it.rank }.thenByDescending { it.upVotes - it.downVotes }.thenByDescending { it.createdAt })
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

        /** Two spellings of one title give the same key: only letters and digits count. */
        fun nameKey(title: String): String = FileNameTags.searchKey(title).filter { it.isLetterOrDigit() }
    }
}
