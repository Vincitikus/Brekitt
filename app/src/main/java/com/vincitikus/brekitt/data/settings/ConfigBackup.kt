package com.vincitikus.brekitt.data.settings

import com.vincitikus.brekitt.data.db.AppDatabase
import com.vincitikus.brekitt.data.db.FavoriteEntity
import com.vincitikus.brekitt.data.db.ShelfRule
import com.vincitikus.brekitt.data.db.ShelfSort
import com.vincitikus.brekitt.data.library.Shelf
import com.vincitikus.brekitt.data.library.ShelfRepository
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SourceAuth
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** The app's setup as one JSON document, for moving to another device. */
@Serializable
data class ConfigDocument(
    val app: String = "brekitt",
    val version: Int = 1,
    val prefs: UserPrefs = UserPrefs(),
    val sources: List<Source> = emptyList(),
    val favorites: List<String> = emptyList(),
    val shelves: List<ShelfDocument> = emptyList(),
)

@Serializable
data class ShelfDocument(
    val id: String,
    val name: String,
    val position: Int = 0,
    val sort: ShelfSort = ShelfSort.Alphabetical,
    val rules: List<ShelfRule> = emptyList(),
    val manual: List<String> = emptyList(),
    val excluded: List<String> = emptyList(),
)

class ConfigBackup(
    private val settings: SettingsRepository,
    private val database: AppDatabase,
    private val shelves: ShelfRepository,
) {
    /** [withSecrets] false leaves passwords and tokens out, so the file is safe to share. */
    suspend fun export(withSecrets: Boolean): String {
        val current = settings.current
        val document = ConfigDocument(
            // The RetroAchievements key is sealed for this device only, so it never travels.
            prefs = current.prefs.copy(lastSyncAt = 0, raKeySealed = "", steamKeySealed = "", sgdbKeySealed = "", ssUser = "", ssPasswordSealed = "", steamId = "", installQueue = emptyList(), artVersion = 0),
            sources = current.sources.map { if (withSecrets) it else it.copy(auth = SourceAuth(username = it.auth.username, domain = it.auth.domain)) },
            favorites = database.favorites().keys(),
            shelves = shelves.all().map { ShelfDocument(it.id, it.name, it.position, it.sort, it.rules, it.manual, it.excluded.toList()) },
        )
        return Codec.encodeToString(ConfigDocument.serializer(), document)
    }

    /** Replaces the current setup with [json]. Throws when the text isn't a config file. */
    suspend fun import(json: String) {
        // Known by its parts, not by the name in it, so files from any version open.
        val parts = runCatching { Codec.parseToJsonElement(json).jsonObject }.getOrNull()
        require(parts != null && parts.keys.containsAll(Parts)) { "Not a Brekitt config file." }
        val document = Codec.decodeFromJsonElement(ConfigDocument.serializer(), parts)
        settings.updatePrefs { document.prefs.copy(onboarded = true, lastSyncAt = 0, raKeySealed = "", steamKeySealed = "", sgdbKeySealed = "", ssUser = "", ssPasswordSealed = "", steamId = "", installQueue = emptyList(), artVersion = 0) }
        settings.updateSources { document.sources }
        database.favorites().clear()
        document.favorites.forEach { database.favorites().add(FavoriteEntity(it)) }
        shelves.replaceAll(document.shelves.map { Shelf(it.id, it.name, it.position, it.sort, it.rules, it.manual, it.excluded.toSet()) })
        database.games().clear()
    }

    private companion object {
        val Parts = setOf("app", "version", "prefs", "sources")
        val Codec = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    }
}
