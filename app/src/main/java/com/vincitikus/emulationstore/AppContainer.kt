package com.vincitikus.emulationstore

import android.content.Context
import androidx.room.Room
import com.vincitikus.emulationstore.data.bios.BiosInstaller
import com.vincitikus.emulationstore.data.bios.BiosRepository
import com.vincitikus.emulationstore.data.db.AppDatabase
import com.vincitikus.emulationstore.data.download.DownloadRepository
import com.vincitikus.emulationstore.data.download.ThermalGuard
import com.vincitikus.emulationstore.data.net.CertificateStore
import com.vincitikus.emulationstore.data.ra.RetroAchievements
import com.vincitikus.emulationstore.data.library.CoverPreloader
import com.vincitikus.emulationstore.data.library.InstalledIndex
import com.vincitikus.emulationstore.data.library.LibraryRepository
import com.vincitikus.emulationstore.data.library.LibrarySync
import com.vincitikus.emulationstore.data.library.ShelfRepository
import com.vincitikus.emulationstore.data.model.Source
import com.vincitikus.emulationstore.data.romm.RommApi
import com.vincitikus.emulationstore.data.romm.ServerAuthInterceptor
import com.vincitikus.emulationstore.data.romm.ServerConfig
import com.vincitikus.emulationstore.data.settings.ConfigBackup
import com.vincitikus.emulationstore.data.settings.SecretBox
import com.vincitikus.emulationstore.data.settings.SecretCodec
import com.vincitikus.emulationstore.data.settings.SettingsRepository
import com.vincitikus.emulationstore.data.source.EndpointSelector
import com.vincitikus.emulationstore.data.source.SourceGateway
import com.vincitikus.emulationstore.data.util.NetworkDiscovery
import com.vincitikus.emulationstore.feedback.Feedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import com.vincitikus.emulationstore.data.library.GameBadges
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Builds the app's long-lived objects once. Screens get what they need from here. */
class AppContainer(
    val context: Context,
    secrets: SecretCodec = SecretBox(),
    /** Where RetroAchievements is reached; tests point this at a server of their own. */
    retroSite: String = RetroAchievements.Site,
    steamSite: String = com.vincitikus.emulationstore.data.steam.SteamLibrary.Site,
    retroMedia: String = RetroAchievements.Media,
    emuReadySite: String = com.vincitikus.emulationstore.data.emuready.EmuReady.Site,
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

    val httpClient: OkHttpClient = certificates.applyTo(OkHttpClient.Builder())
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(ServerAuthInterceptor(::servers) { settings.current.prefs.allowHttp })
        .build()

    val api = RommApi(httpClient)

    val endpoints = EndpointSelector(httpClient)

    val gateway = SourceGateway(httpClient, endpoints) { settings.current.prefs.syncTimeoutSeconds }

    val database: AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, "library.db")
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

    val installed = InstalledIndex(settings, appScope)

    val steam = com.vincitikus.emulationstore.data.steam.SteamLibrary(httpClient, settings, java.io.File(context.filesDir, "steam-games.json"), steamSite.toHttpUrl())
    val library = LibraryRepository(
        database, settings, endpoints, appScope,
        steam.games.map { games -> games.map(com.vincitikus.emulationstore.data.steam.Steam::toLibraryGame) },
    )

    val shelves = ShelfRepository(database.shelves(), appScope, File(context.filesDir, "collections.json"))

    val bios = BiosRepository(File(context.filesDir, "bios.json"), settings)

    val sync = LibrarySync(context, database, settings, gateway, installed, bios, shelves, appScope).also { it.alsoSync = { steam.refresh() } }

    val downloads = DownloadRepository(context, database.downloads(), library, settings, appScope)

    val retro = RetroAchievements(httpClient, settings, retroSite.toHttpUrl(), retroMedia)

    val thermal = ThermalGuard.of(context) { settings.current.prefs.slowWhenHot }

    val earlyClose = com.vincitikus.emulationstore.data.emulators.EarlyClose()
    val playTimes = com.vincitikus.emulationstore.data.library.PlayTimes(java.io.File(context.filesDir, "play-times.json"))
    init {
        // Emulators whose package is only known once they are installed are found by what the installer noted.
        appScope.launch { settings.settings.collect { com.vincitikus.emulationstore.data.emulators.EmulatorCatalog.learned = it.prefs.addedPackages } }
    }
    val installer = com.vincitikus.emulationstore.data.updates.AppInstaller(context, httpClient, settings)
    val installQueue = com.vincitikus.emulationstore.data.updates.InstallQueue(
        com.vincitikus.emulationstore.data.updates.DeviceInstalls(context, installer), settings, appScope,
    )
    val emuReady = com.vincitikus.emulationstore.data.emuready.EmuReady(
        httpClient, runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0", emuReadySite,
    )
    val playerSettings = com.vincitikus.emulationstore.data.emuready.PlayerSettings(
        context, emuReady, android.os.Environment.getExternalStorageDirectory(),
        com.vincitikus.emulationstore.data.emuready.SettingsMemory(java.io.File(context.filesDir, "player-settings.json")),
    )
    val cores = com.vincitikus.emulationstore.data.emulators.CoreInstaller(context, httpClient)
    val archivePeek = com.vincitikus.emulationstore.data.download.ArchivePeek(library, gateway, api, httpClient)
    val biosInstaller = BiosInstaller(bios, downloads, settings)
    val extras = com.vincitikus.emulationstore.data.extras.GameExtras(settings, library, gateway, httpClient, downloads)

    val badges: StateFlow<GameBadges> = combine(installed.snapshot, library.favorites, downloads.all) { snapshot, favorites, queue ->
        GameBadges(snapshot, favorites, queue.associateBy { it.gameKey })
    }.stateIn(appScope, SharingStarted.Eagerly, GameBadges())

    val covers = CoverPreloader(context, library, appScope)

    val backup = ConfigBackup(settings, database, shelves)

    val discovery = NetworkDiscovery(context)

    val feedback = Feedback(context, settings, appScope)
}
