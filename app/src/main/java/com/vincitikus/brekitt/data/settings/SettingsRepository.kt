package com.vincitikus.brekitt.data.settings

import android.content.Context
import android.os.Environment
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SystemOptions
import com.vincitikus.brekitt.data.systems.SystemCatalog
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("settings")

@Serializable enum class HomeLayout { ConsoleList, Carousel, Grid, Continue, SideList }

/** How a console's games are shown: one title at a time over its background, as covers, or as cartridges. */
@Serializable enum class GameView { Titles, Covers, Cartridges }

/** The app's colours: the logo's navy, plain black, or deep teal with mint. */
@Serializable enum class AppTheme { Navy, Black, Teal }

/**
 * The pad's button layout. Android reports buttons by position, so on Nintendo pads, where A and
 * B (and X and Y) sit the other way round, the positions are swapped to follow the printed letters.
 */
@Serializable enum class ControllerStyle { Nintendo, Xbox, PlayStation }

@Serializable enum class LibrarySort { NameAsc, NameDesc, Newest, Largest, System }

/** Everything the user can choose that isn't a secret. */
@Serializable
data class UserPrefs(
    val onboarded: Boolean = false,
    /** The guided setup has just ended, and its last page is still to be seen: Android may close the app in between. */
    val setupJustDone: Boolean = false,
    /** The names the person gave to controllers, by the id of each. */
    val padNames: Map<String, String> = emptyMap(),
    val romRoot: String? = null,
    /** Folder for BIOS files; null means a "BIOS" folder beside the ROM folder. */
    val biosRoot: String? = null,
    val systems: Map<String, SystemOptions> = emptyMap(),
    /** Folder names learned from sources (RomM's folder for a platform, a share's folder name). */
    val suggestedFolders: Map<String, String> = emptyMap(),
    val homeLayout: HomeLayout = HomeLayout.ConsoleList,
    /** Null until the user picks one: the Console List opens on titles, the other layouts on covers. */
    val gameView: GameView? = null,
    val theme: AppTheme = AppTheme.Navy,
    val hideEmptySystems: Boolean = true,
    /** 0 (largest covers) to 4 (smallest). */
    val gridZoom: Int = 2,
    /** Size of all text, in percent of the usual size. */
    val textPercent: Int = 100,
    val controllerStyle: ControllerStyle = ControllerStyle.Xbox,
    val haptics: Boolean = true,
    val soundEffects: Boolean = true,
    val music: Boolean = false,
    /** 0 to 100. */
    val effectsVolume: Int = 60,
    val musicVolume: Int = 30,
    val simultaneousDownloads: Int = 2,
    /** Hold downloads back while the device is hot. */
    val slowWhenHot: Boolean = true,
    /** Find and fetch the art of the whole library ahead of time, on Wi-Fi. */
    val autoCovers: Boolean = true,
    /** How often the app was opened since it last synced because of an opening. */
    val opensSinceSync: Int = 0,
    /** Show Install in the Updates and DLC lists. Off until an emulator's install has been seen working on a device. */
    val installButtons: Boolean = false,
    val syncTimeoutSeconds: Int = 30,
    /** 0 turns automatic sync off; anything else means on. Older versions kept an interval in minutes here. */
    val autoSyncMinutes: Int = 60,
    val lastSyncAt: Long = 0,
    val allowHttp: Boolean = true,
    /**
     * The user's pick for games that several sources have: a group of copies (see
     * LibraryRepository.duplicateId) to the id of the source that wins it. Without a pick the
     * order of the sources decides.
     */
    val duplicateWinners: Map<String, String> = emptyMap(),
    /** RetroAchievements user name; empty when no account was added. */
    val raUser: String = "",
    /** The account's web API key, sealed so it is not readable in a backup of the app. */
    val raKeySealed: String = "",
    /** The 17-digit id of the Steam account whose games are shown; blank for none. */
    val steamId: String = "",
    val steamKeySealed: String = "",
    /** The setup page that offers a RetroAchievements account was answered. */
    val raAsked: Boolean = false,
    /** Show a RomM server's collections as shelves. */
    val rommCollections: Boolean = true,
    /** BCP-47 tag, or empty for the system language. */
    val language: String = "",
    val librarySort: LibrarySort = LibrarySort.NameAsc,
    /** Systems for which the user turned down downloading BIOS files along with a game. */
    val biosOfferDeclined: Set<String> = emptySet(),
    /** Consoles for which the user was asked, and answered, whether packed games are unpacked. */
    val unzipAsked: Set<String> = emptySet(),
    /** Look for a new version of the app once a day. */
    val updateChecks: Boolean = true,
    /** Count test versions as updates, for this app and for emulators. */
    val betaUpdates: Boolean = false,
    val updatesCheckedAt: Long = 0,
    /** The version the person said "not now" to; it is not offered again. */
    val updateSkipped: String? = null,
    /** Apps the person added to the Emulators page by their project's address. */
    val addedApps: List<com.vincitikus.brekitt.data.updates.Installable> = emptyList(),
    /** The package each added app turned out to be, by its id. */
    val addedPackages: Map<String, List<String>> = emptyMap(),
    /** Which of a release's installers was picked for an app, by its id. */
    val installerKinds: Map<String, String> = emptyMap(),
    /** The emulators still to be installed in a row, so setup can go on after Android closed the app. */
    val installQueue: List<String> = emptyList(),
    /** The emulator each console's games are started in, by console id and emulator id. */
    val emulators: Map<String, String> = emptyMap(),
    /** The emulator of single games that differ from their console's, by library key and emulator id. */
    val gameEmulators: Map<String, String> = emptyMap(),
    /** The key for pictures from SteamGridDB, sealed like the others. */
    val sgdbKeySealed: String = "",
    /** Whether LaunchBox fills in what the games' own sources have no pictures of. */
    val launchBox: Boolean = true,
    /** The account at ScreenScraper; empty for none. */
    val ssUser: String = "",
    val ssPasswordSealed: String = "",
    /** Which pictures the last sync knew to read. */
    val artVersion: Int = 0,
    /** Whether settings other players use may be looked up on EmuReady. Null until the user was asked. */
    val playerSettings: Boolean? = null,
    /** Games for which they were looked up when Play was pressed, by library key. That happens once. */
    val playerSettingsSeen: Set<String> = emptySet(),
    /** The older copy that goes once its game's new version is here, by library key. */
    val replacing: Map<String, String> = emptyMap(),
    /** RetroArch cores the user starts games with although the app cannot see whether they are there. */
    val trustedCores: Set<String> = emptySet(),
    /** Apps left out of the Android Apps page, by "package/activity". */
    val hiddenApps: Set<String> = emptySet(),
)

/** The top folder of the device's own storage, an SD card or a USB drive. */
private val StorageTop = Regex("""/sdcard|/storage/(emulated/\d+|self/primary|[^/]+)|/mnt/(media_rw/)?[^/]+""")

data class AppSettings(
    val prefs: UserPrefs,
    val sources: List<Source>,
) {
    /** Folder that holds one sub-folder per system, e.g. /storage/emulated/0/ROMs. */
    val romRoot: File get() = File(prefs.romRoot ?: SettingsRepository.DefaultRomRoot.absolutePath)

    /** Folder that holds one sub-folder of BIOS files per system. */
    val biosRoot: File get() = prefs.biosRoot?.let(::File) ?: File(besideOf(romRoot), "BIOS")

    /** The folder that holds [games], or [games] itself when it is the top of a storage, beside which nothing can be made. */
    fun besideOf(games: File): File {
        val dir = games.absoluteFile
        return if (StorageTop.matches(dir.path)) dir else dir.parentFile ?: dir
    }

    val enabledSources: List<Source> get() = sources.filter { it.enabled }.sortedBy { it.priority }

    fun source(id: String): Source? = sources.firstOrNull { it.id == id }

    val gameView: GameView get() = prefs.gameView ?: if (prefs.homeLayout == HomeLayout.ConsoleList || prefs.homeLayout == HomeLayout.Carousel) GameView.Titles else GameView.Covers

    /** The id of the emulator chosen for a game: its own, else its console's. */
    fun emulatorFor(gameKey: String, system: String): String? = prefs.gameEmulators[gameKey] ?: prefs.emulators[system]

    fun options(system: String): SystemOptions = prefs.systems[system] ?: SystemOptions()

    /** Whether a system's zips are unpacked: the user's choice, else what its emulators need. */
    fun unzips(system: String): Boolean = options(system).autoExtract ?: SystemCatalog.unzipByDefault(system)
}

/**
 * Stores preferences as one JSON document and sources as a second, encrypted one (they hold
 * passwords and tokens).
 */
class SettingsRepository(context: Context, scope: CoroutineScope, private val secrets: SecretCodec = SecretBox()) {
    private val store = context.dataStore

    val settings: StateFlow<AppSettings> = store.data
        .map { it.toSettings() }
        .stateIn(scope, SharingStarted.Eagerly, runBlocking { store.data.first().toSettings() })

    val current: AppSettings get() = settings.value

    suspend fun updatePrefs(transform: (UserPrefs) -> UserPrefs) {
        store.edit { prefs ->
            prefs[Keys.Prefs] = Codec.encodeToString(UserPrefs.serializer(), transform(decodePrefs(prefs[Keys.Prefs])))
        }
    }

    suspend fun updateSources(transform: (List<Source>) -> List<Source>) {
        var written = emptyList<Source>()
        store.edit { prefs ->
            val raw = prefs[Keys.Sources]
            val known = readSources(raw)
            if (raw != null && known == null && prefs[Keys.UnreadableSources] == null) {
                AppLog.warn("Settings", "The saved sources can't be read right now; they are kept aside")
                prefs[Keys.UnreadableSources] = raw
            }
            // Sources set aside earlier come back as soon as they can be read again.
            val back = readSources(prefs[Keys.UnreadableSources])
            if (back != null) prefs.remove(Keys.UnreadableSources)
            val current = known.orEmpty()
            val missing = back.orEmpty().filter { lost -> current.none { it.id == lost.id } }
            val all = if (missing.isEmpty()) current else (missing + current).mapIndexed { index, source -> source.copy(priority = index) }
            val next = transform(all)
            prefs[Keys.Sources] = secrets.encrypt(Codec.encodeToString(SourceList, next))
            written = next
        }
        // [current] follows a moment later. What comes next, such as reading the new source, relies on it.
        withTimeoutOrNull(2_000) { settings.first { it.sources == written } }
    }

    suspend fun saveSource(source: Source) = updateSources { list ->
        if (list.any { it.id == source.id }) list.map { if (it.id == source.id) source else it }
        else list + source.copy(priority = (list.maxOfOrNull { it.priority } ?: -1) + 1)
    }

    suspend fun deleteSource(id: String) = updateSources { list -> list.filterNot { it.id == id } }

    suspend fun setSystemOptions(system: String, transform: (SystemOptions) -> SystemOptions) = updatePrefs { p ->
        p.copy(systems = p.systems + (system to transform(p.systems[system] ?: SystemOptions())))
    }

    /** The RetroAchievements web API key, or null without an account. */
    val retroKey: String? get() = current.prefs.raKeySealed.takeIf { it.isNotEmpty() }?.let(secrets::decrypt)?.takeIf { it.isNotEmpty() }

    /** Saves the RetroAchievements account; blank values remove it. */
    suspend fun setRetroAccount(user: String, key: String) = updatePrefs {
        it.copy(raUser = user, raKeySealed = if (key.isEmpty()) "" else secrets.encrypt(key), raAsked = true)
    }

    val steamKey: String? get() = current.prefs.steamKeySealed.takeIf { it.isNotEmpty() }?.let(secrets::decrypt)?.takeIf { it.isNotEmpty() }

    /** Saves the Steam account; blank values remove it. */
    suspend fun setSteamAccount(id: String, key: String) = updatePrefs {
        it.copy(steamId = id, steamKeySealed = if (key.isEmpty()) "" else secrets.encrypt(key))
    }

    /** The user's SteamGridDB key, or null without one. */
    val artKey: String? get() = current.prefs.sgdbKeySealed.takeIf { it.isNotEmpty() }?.let(secrets::decrypt)?.takeIf { it.isNotEmpty() }

    suspend fun setArtKey(key: String) = updatePrefs { it.copy(sgdbKeySealed = if (key.isEmpty()) "" else secrets.encrypt(key)) }

    val screenScraperPassword: String? get() = current.prefs.ssPasswordSealed.takeIf { it.isNotEmpty() }?.let(secrets::decrypt)?.takeIf { it.isNotEmpty() }

    /** Saves the ScreenScraper account; blank values remove it. */
    suspend fun setScreenScraper(user: String, password: String) = updatePrefs {
        it.copy(ssUser = user, ssPasswordSealed = if (password.isEmpty()) "" else secrets.encrypt(password))
    }

    /** Wipes every preference and source. */
    suspend fun clear() {
        store.edit { it.clear() }
    }

    private fun Preferences.toSettings() = AppSettings(decodePrefs(this[Keys.Prefs]), decodeSources(this[Keys.Sources]))

    private fun decodePrefs(raw: String?): UserPrefs =
        raw?.let { runCatching { Codec.decodeFromString(UserPrefs.serializer(), it) }.getOrNull() } ?: UserPrefs()

    private fun decodeSources(raw: String?): List<Source> = readSources(raw).orEmpty()

    /** Null when there are none saved or they can't be read. */
    private fun readSources(raw: String?): List<Source>? =
        raw?.let(secrets::decrypt)?.let { runCatching { Codec.decodeFromString(SourceList, it) }.getOrNull() }

    private object Keys {
        val Prefs = stringPreferencesKey("prefs")
        val Sources = stringPreferencesKey("sources")
        val UnreadableSources = stringPreferencesKey("sources_unreadable")
    }

    companion object {
        /** A choice this version doesn't know falls back to its default, alone. */
        val Codec = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true }
        val SourceList = ListSerializer(Source.serializer())

        @Suppress("DEPRECATION")
        val DefaultRomRoot: File get() = File(Environment.getExternalStorageDirectory(), "ROMs")
    }
}
