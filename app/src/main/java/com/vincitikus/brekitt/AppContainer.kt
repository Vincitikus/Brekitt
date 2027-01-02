package com.vincitikus.brekitt

import android.content.Context
import androidx.room.Room
import com.vincitikus.brekitt.data.art.ArtStore
import com.vincitikus.brekitt.data.bios.BiosInstaller
import com.vincitikus.brekitt.data.bios.BiosRepository
import com.vincitikus.brekitt.data.db.AppDatabase
import com.vincitikus.brekitt.data.download.DownloadRepository
import com.vincitikus.brekitt.data.download.ThermalGuard
import com.vincitikus.brekitt.data.net.CertificateStore
import com.vincitikus.brekitt.data.ra.RetroAchievements
import com.vincitikus.brekitt.data.library.CoverPreloader
import com.vincitikus.brekitt.data.library.Wanted
import com.vincitikus.brekitt.data.library.InstalledIndex
import com.vincitikus.brekitt.data.library.LibraryRepository
import com.vincitikus.brekitt.data.library.LibrarySync
import com.vincitikus.brekitt.data.library.ShelfRepository
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.romm.RommApi
import com.vincitikus.brekitt.data.romm.ServerAuthInterceptor
import com.vincitikus.brekitt.data.romm.ServerConfig
import com.vincitikus.brekitt.data.settings.ConfigBackup
import com.vincitikus.brekitt.data.settings.SecretBox
import com.vincitikus.brekitt.data.settings.SecretCodec
import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.source.EndpointSelector
import com.vincitikus.brekitt.data.source.SourceGateway
import com.vincitikus.brekitt.data.util.NetworkDiscovery
import com.vincitikus.brekitt.feedback.Feedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.vincitikus.brekitt.data.library.GameBadges
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import com.vincitikus.brekitt.ui.console.Cartridge
import com.vincitikus.brekitt.ui.console.real

/** Builds the app's long-lived objects once. Screens get what they need from here. */
class AppContainer(
    val context: Context,
    secrets: SecretCodec = SecretBox(),
    /** Where RetroAchievements is reached; tests point this at a server of their own. */
    retroSite: String = RetroAchievements.Site,
    steamSite: String = com.vincitikus.brekitt.data.steam.SteamLibrary.Site,
    retroMedia: String = RetroAchievements.Media,
    emuReadySite: String = com.vincitikus.brekitt.data.emuready.EmuReady.Site,
    artSite: String = com.vincitikus.brekitt.data.art.SteamGridDb.Site,
    screenScraperSite: String = com.vincitikus.brekitt.data.art.ScreenScraper.Site,
    screenScraperKey: com.vincitikus.brekitt.data.art.ScreenScraper.Developer =
        com.vincitikus.brekitt.data.art.ScreenScraper.Developer(BuildConfig.SCREENSCRAPER_ID, BuildConfig.SCREENSCRAPER_PASSWORD),
) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsRepository(context, appScope, secrets)

    /** Every HTTP server the user signed in to, rebuilt only when the sources change. */
    private var serverCache: Pair<List<Source>, List<ServerConfig>> = emptyList<Source>() to emptyList()

    private fun servers(): List<ServerConfig> {
        val sources = settings.current.sources
        if (serverCache.first !== sources) {
            serverCache = sources to sources.filter { it.type.usesHttp && !it.auth.isEmpty }
                .flatMap { source -> source.httpEndpoints.map(source::serverConfig) }
        }
        return serverCache.second
    }

    val certificates = CertificateStore(File(context.filesDir, "certificates"), secrets)

    private val plainClient: OkHttpClient = certificates.applyTo(OkHttpClient.Builder())
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(ServerAuthInterceptor(::servers) { settings.current.prefs.allowHttp })
        .build()

    val screenScraper = com.vincitikus.brekitt.data.art.ScreenScraper({ httpClient }, settings, screenScraperKey, screenScraperSite)

    val httpClient: OkHttpClient = plainClient.newBuilder().addInterceptor(screenScraper.signer).build()

    val api = RommApi(httpClient)

    val endpoints = EndpointSelector(httpClient)

    val gateway = SourceGateway(httpClient, endpoints) { settings.current.prefs.syncTimeoutSeconds }

    val database: AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, "library.db")
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

    val installed = InstalledIndex(settings, appScope)

    val steam = com.vincitikus.brekitt.data.steam.SteamLibrary(httpClient, settings, java.io.File(context.filesDir, "steam-games.json"), steamSite.toHttpUrl())
    /** The pictures the user chose for consoles and games. */
    val artPicks = com.vincitikus.brekitt.data.art.ArtPicks(File(context.filesDir, "own-art.json"), File(context.filesDir, "own-art"))
    /** What the art sites had for games whose own source has no pictures. */
    val foundArt = com.vincitikus.brekitt.data.art.FoundArt(File(context.filesDir, "found-art.json"))
    val library = LibraryRepository(
        database, settings, endpoints, appScope,
        steam.games.map { games -> games.map(com.vincitikus.brekitt.data.steam.Steam::toLibraryGame) },
        artPicks.choices.map { choices -> choices.covers() },
        foundArt.notes.map { notes -> notes.pictures.mapNotNull { (game, kinds) -> kinds[com.vincitikus.brekitt.data.art.ArtKind.Cover]?.let { game to it } }.toMap() }
            // Hundreds can arrive in a row; the lists on screen are only made anew every few seconds.
            .distinctUntilChanged().conflate().transform { emit(it); delay(5_000) },
    )

    val shelves = ShelfRepository(database.shelves(), appScope, File(context.filesDir, "collections.json"))

    val bios = BiosRepository(File(context.filesDir, "bios.json"), settings)

    val sync = LibrarySync(context, database, settings, gateway, installed, bios, shelves, appScope).also { it.alsoSync = { steam.refresh() } }

    val downloads = DownloadRepository(context, database.downloads(), library, settings, appScope)

    val retro = RetroAchievements(httpClient, settings, retroSite.toHttpUrl(), retroMedia)

    val thermal = ThermalGuard.of(context) { settings.current.prefs.slowWhenHot }

    val earlyClose = com.vincitikus.brekitt.data.emulators.EarlyClose()
    val playTimes = com.vincitikus.brekitt.data.library.PlayTimes(java.io.File(context.filesDir, "play-times.json"))
    init {
        // Emulators whose package is only known once they are installed are found by what the installer noted.
        appScope.launch { settings.settings.collect { com.vincitikus.brekitt.data.emulators.EmulatorCatalog.learned = it.prefs.addedPackages } }
    }
    val bridge = com.vincitikus.brekitt.data.bridge.Bridge(context, secrets)
    /** Only where [bridge] is supported. */
    @android.annotation.SuppressLint("NewApi")
    val guide = com.vincitikus.brekitt.data.bridge.SetupGuide(com.vincitikus.brekitt.data.bridge.DeviceGuidePlace(context, bridge), settings, appScope)
    val pads = com.vincitikus.brekitt.data.controllers.Pads(context, settings, appScope)
    val ownPads = com.vincitikus.brekitt.data.controllers.OwnPads(context, pads, bridge, appScope)
    val playerLights = com.vincitikus.brekitt.data.controllers.PlayerLights(context, pads, appScope)
    val players = com.vincitikus.brekitt.data.controllers.EmulatorPlayers(context, pads, bridge, ownPads, playerLights, android.os.Environment::getExternalStorageDirectory)
    val installer = com.vincitikus.brekitt.data.updates.AppInstaller(context, httpClient, settings)
    val installQueue = com.vincitikus.brekitt.data.updates.InstallQueue(
        com.vincitikus.brekitt.data.updates.DeviceInstalls(context, installer, bridge), settings, appScope,
    )
    val emuReady = com.vincitikus.brekitt.data.emuready.EmuReady(
        httpClient, runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0", emuReadySite,
    )
    val playerSettings = com.vincitikus.brekitt.data.emuready.PlayerSettings(
        context, emuReady, android.os.Environment.getExternalStorageDirectory(),
        com.vincitikus.brekitt.data.emuready.SettingsMemory(java.io.File(context.filesDir, "player-settings.json")),
    )
    val cores = com.vincitikus.brekitt.data.emulators.CoreInstaller(context, httpClient)
    val archivePeek = com.vincitikus.brekitt.data.download.ArchivePeek(library, gateway, api, httpClient)
    val biosInstaller = BiosInstaller(bios, downloads, settings)
    val extras = com.vincitikus.brekitt.data.extras.GameExtras(settings, library, gateway, httpClient, downloads)

    val badges: StateFlow<GameBadges> = combine(installed.snapshot, library.favorites, downloads.all) { snapshot, favorites, queue ->
        GameBadges(snapshot, favorites, queue.associateBy { it.gameKey })
    }.stateIn(appScope, SharingStarted.Eagerly, GameBadges())

    /** What each console's page shows. Null until that is known. */
    val consoles: StateFlow<Map<String, com.vincitikus.brekitt.data.library.ConsoleGames>?> = combine(library.library, installed.snapshot) { all, snapshot ->
        all?.let { com.vincitikus.brekitt.data.library.ConsoleGames.of(it, GameBadges(snapshot)) }
    }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(appScope, SharingStarted.Eagerly, null)

    val gameArt = com.vincitikus.brekitt.data.art.GameArt(
        library, artPicks, foundArt, com.vincitikus.brekitt.data.art.LaunchBox { context.assets.open("launchbox/$it") }, { settings.current.prefs.launchBox }, appScope,
    )
    val steamGridDb = com.vincitikus.brekitt.data.art.SteamGridDb(httpClient, settings, artSite)

    /** Every picture the app shows from a server. The backup folder is left out of it: art can be fetched again. */
    val art by lazy { ArtStore(httpClient, File(context.noBackupFilesDir, "art"), { settings.current.sources }, appScope) }

    val missingArt = com.vincitikus.brekitt.data.art.MissingArt(gameArt, artPicks, screenScraper, steamGridDb, { art }, appScope)

    private val artFinder = com.vincitikus.brekitt.data.art.ArtFinder(gameArt, artPicks, foundArt, screenScraper, steamGridDb)

    val covers = CoverPreloader(
        {
            val here = consoles.filterNotNull().first().values.flatMapTo(HashSet()) { console -> console.here.map { it.key } }
            val games = library.library.filterNotNull().first().games
            // What stands in for cartridges without a picture is there without a connection too.
            val standIns = if (settings.current.prefs.launchBox) games.filter { it.key in here }.mapNotNull { Cartridge.of(it.system, it.regions)?.real?.url }.distinct() else emptyList()
            standIns.map(::Wanted) + artFinder.wanted(games, here)
        },
        { art }, appScope, thermal::restForArt, artFinder::save,
    )

    val backup = ConfigBackup(settings, database, shelves)

    val discovery = NetworkDiscovery(context)

    val feedback = Feedback(context, settings, appScope)
}
