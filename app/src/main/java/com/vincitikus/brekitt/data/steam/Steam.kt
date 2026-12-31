package com.vincitikus.brekitt.data.steam

import android.content.Context
import android.content.Intent
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.data.systems.FileNameTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** A game the Steam account owns. */
@Serializable
data class SteamGame(val appId: Int, val name: String, val minutes: Int = 0, val lastPlayedAt: Long = 0)

/** The account could not be read: wrong key, or a name Steam does not know. */
class SteamAccountException : IOException("Steam did not accept the account and key")

/** What the app knows about Steam without asking anybody. */
object Steam {
    /** The name Steam games go under in the library, like a console. */
    const val System = "steam"
    const val SystemName = "Steam"

    /** The apps that can run a Steam game, the one to prefer first. */
    val Launchers = listOf("app.gamenative", "app.gamenative.gold")

    fun key(appId: Int): String = "$System/$appId"

    /** The Steam id inside a library key, or null for any other game. */
    fun appId(gameKey: String): Int? = gameKey.takeIf { it.startsWith("$System/") }?.substringAfter('/')?.toIntOrNull()

    /** The tall picture Steam shows in its own library. Newer games may not have one at this address. */
    fun cover(appId: Int): String = "https://shared.cloudflare.steamstatic.com/store_item_assets/steam/apps/$appId/library_600x900.jpg"

    /** The pictures Steam's own library uses. */
    fun art(appId: Int): Map<com.vincitikus.brekitt.data.art.ArtKind, List<String>> {
        val base = cover(appId).substringBeforeLast('/')
        return mapOf(
            com.vincitikus.brekitt.data.art.ArtKind.Logo to listOf("$base/logo.png"),
            com.vincitikus.brekitt.data.art.ArtKind.Background to listOf("$base/library_hero.jpg"),
            com.vincitikus.brekitt.data.art.ArtKind.Cover to listOf(cover(appId)),
            com.vincitikus.brekitt.data.art.ArtKind.Screenshot to listOf("$base/header.jpg"),
        )
    }

    fun launcher(context: Context): String? = Launchers.firstOrNull { name ->
        runCatching { context.packageManager.getPackageInfo(name, 0) }.isSuccess
    }

    /** Asks GameNative to start a Steam game, the way its own shortcuts do. */
    fun intent(launcher: String, appId: Int): Intent = Intent("app.gamenative.LAUNCH_GAME").setPackage(launcher)
        .putExtra("app_id", appId).putExtra("game_source", "STEAM")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /** Starts the Steam game behind [gameKey] and notes the sitting. False when no app that runs Steam games is installed, or it did not take the request. */
    fun start(context: Context, playTimes: com.vincitikus.brekitt.data.library.PlayTimes, gameKey: String): Boolean {
        val id = appId(gameKey) ?: return false
        val with = launcher(context) ?: return false
        return runCatching { context.startActivity(intent(with, id)) }
            .onFailure { AppLog.warn("Steam", "$with did not start Steam game $id", it) }
            .onSuccess { AppLog.info("Steam", "Started Steam game $id in $with"); playTimes.started(gameKey) }.isSuccess
    }

    fun toLibraryGame(game: SteamGame): LibraryGame = LibraryGame(
        key = key(game.appId), system = System, systemName = SystemName, title = game.name, sortKey = FileNameTags.searchKey(game.name),
        fileName = "", coverUrl = cover(game.appId), sizeBytes = 0, regions = emptyList(), languages = emptyList(), releaseDate = null,
        isFolder = false, sourceIds = emptyList(), downloadable = false,
    )
}

/**
 * The games of the player's Steam account, read with their own Steam id and web API key. The
 * list is kept in a file, so it is there without a connection. Nothing is ever written to Steam.
 */
class SteamLibrary(
    private val client: OkHttpClient,
    private val settings: SettingsRepository,
    private val store: File,
    private val site: HttpUrl = Site.toHttpUrl(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _games = MutableStateFlow(
        if (settings.current.prefs.steamId.isBlank()) emptyList()
        else runCatching { json.decodeFromString(ListSerializer(SteamGame.serializer()), store.readText()) }.getOrDefault(emptyList()),
    )
    val games: StateFlow<List<SteamGame>> = _games.asStateFlow()
    private var refreshedAt = 0L

    val signedIn: Boolean get() = settings.current.prefs.steamId.isNotBlank() && settings.steamKey != null

    /**
     * Checks the account with Steam, reads its games and saves both. [account] is the 17-digit
     * Steam id, a profile address, or the name at the end of a custom profile address.
     */
    suspend fun signIn(account: String, key: String) {
        val id = resolve(account.trim(), key.trim())
        val games = fetch(id, key.trim())
        settings.setSteamAccount(id, key.trim())
        save(games)
    }

    suspend fun signOut() {
        settings.setSteamAccount("", "")
        save(emptyList())
    }

    /** Reads the games again. Without [force], at most once in six hours. */
    suspend fun refresh(force: Boolean = true) {
        val id = settings.current.prefs.steamId.takeIf { it.isNotBlank() } ?: return
        val key = settings.steamKey ?: return
        if (!force && now() - refreshedAt < KeepMs) return
        refreshedAt = now()
        runCatching { save(fetch(id, key)) }.onFailure { AppLog.warn("Steam", "The Steam library could not be read", it) }
    }

    private suspend fun resolve(account: String, key: String): String {
        val last = account.trimEnd('/').substringAfterLast('/')
        if (last.matches(Regex("\\d{17}"))) return last
        if (last.isBlank() || key.isBlank()) throw SteamAccountException()
        val answer = call("ISteamUser/ResolveVanityURL/v1/", key) { addQueryParameter("vanityurl", last) }
        return (answer["steamid"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.matches(Regex("\\d{17}")) } ?: throw SteamAccountException()
    }

    private suspend fun fetch(id: String, key: String): List<SteamGame> = parse(
        call("IPlayerService/GetOwnedGames/v1/", key) {
            addQueryParameter("steamid", id).addQueryParameter("include_appinfo", "1").addQueryParameter("include_played_free_games", "1")
        },
    )

    /** Every Steam answer is wrapped in "response". */
    private suspend fun call(page: String, key: String, query: HttpUrl.Builder.() -> HttpUrl.Builder): JsonObject = withContext(Dispatchers.IO) {
        if (key.isBlank()) throw SteamAccountException()
        val url = site.newBuilder().addPathSegments(page).addQueryParameter("key", key).addQueryParameter("format", "json").query().build()
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.code == 401 || response.code == 403) throw SteamAccountException()
            if (!response.isSuccessful) throw IOException("Steam answered ${response.code}")
            runCatching { json.parseToJsonElement(response.body.string()) as JsonObject }.getOrNull()?.get("response") as? JsonObject
                ?: throw IOException("Steam sent an answer that cannot be read")
        }
    }

    internal fun save(games: List<SteamGame>) {
        _games.value = games
        runCatching {
            store.parentFile?.mkdirs()
            if (games.isEmpty()) store.delete() else store.writeText(json.encodeToString(ListSerializer(SteamGame.serializer()), games))
        }
    }

    companion object {
        const val Site = "https://api.steampowered.com/"
        private const val KeepMs = 6 * 60 * 60 * 1000L

        /** Reads the list of owned games, sorted by name. An account that hides its games sends none. */
        fun parse(response: JsonObject): List<SteamGame> = (response["games"] as? JsonArray).orEmpty().mapNotNull { one ->
            val game = one as? JsonObject ?: return@mapNotNull null
            val id = (game["appid"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            val name = (game["name"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            SteamGame(
                id, name,
                (game["playtime_forever"] as? JsonPrimitive)?.intOrNull ?: 0,
                ((game["rtime_last_played"] as? JsonPrimitive)?.longOrNull ?: 0) * 1000,
            )
        }.distinctBy { it.appId }.sortedBy { it.name.lowercase() }
    }
}
