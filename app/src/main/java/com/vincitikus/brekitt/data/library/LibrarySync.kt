package com.vincitikus.brekitt.data.library

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import android.content.Context
import com.vincitikus.brekitt.data.bios.BiosFile
import com.vincitikus.brekitt.data.bios.BiosRepository
import com.vincitikus.brekitt.data.bios.BiosScanner
import com.vincitikus.brekitt.data.art.ArtKind
import com.vincitikus.brekitt.data.db.AppDatabase
import com.vincitikus.brekitt.data.db.GameDetail
import com.vincitikus.brekitt.data.db.GameEntity
import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SourceType
import com.vincitikus.brekitt.data.romm.Firmware
import com.vincitikus.brekitt.data.romm.Platform
import com.vincitikus.brekitt.data.romm.Rom
import com.vincitikus.brekitt.data.source.LocalSource
import com.vincitikus.brekitt.data.romm.ServerConfig
import com.vincitikus.brekitt.data.romm.RommException
import com.vincitikus.brekitt.data.romm.RommApi
import com.vincitikus.brekitt.data.romm.friendlyMessage
import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.source.FileSource
import com.vincitikus.brekitt.data.source.RemoteEntry
import com.vincitikus.brekitt.data.source.SourceGateway
import com.vincitikus.brekitt.data.source.SourceLayout
import com.vincitikus.brekitt.data.systems.FileNameTags
import com.vincitikus.brekitt.data.systems.SystemCatalog
import com.vincitikus.brekitt.data.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SyncState(
    val running: Boolean = false,
    /** What is being read right now, e.g. "My RomM · Super Nintendo". */
    val current: String? = null,
    val done: Int = 0,
    val total: Int = 0,
    /** Source id -> why its last sync failed. */
    val errors: Map<String, String> = emptyMap(),
    val finishedAt: Long = 0,
)

/**
 * Copies each source's game list into the offline cache, and its BIOS file list into [bios].
 * One sync runs at a time; a source that fails keeps its previous games and reports its error
 * without stopping the others.
 */
class LibrarySync(
    private val context: Context,
    private val database: AppDatabase,
    private val settings: SettingsRepository,
    private val gateway: SourceGateway,
    private val installed: InstalledIndex,
    private val bios: BiosRepository,
    private val shelves: ShelfRepository,
    private val scope: CoroutineScope,
) {
    /** Run with every full sync, for libraries that are not sources. */
    var alsoSync: (suspend () -> Unit)? = null

    private val _state = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = _state.asStateFlow()
    private val lock = Mutex()

    /** What a sync was asked to read; null means everything. */
    private data class Request(val system: String?, val source: String?)

    private var current: Request? = null
    private val waiting = LinkedHashSet<Request>()

    /**
     * Syncs everything, or only [onlySystem] / [onlySource] when given. Returns at once. While
     * another sync runs, one that asks for more than that one reads waits its turn: a source
     * added meanwhile is not part of a sync that began before it.
     */
    @Synchronized
    fun start(onlySystem: String? = null, onlySource: String? = null) {
        val request = Request(onlySystem, onlySource)
        val running = current
        if (running != null) {
            if (onlySource != null || running != request && running != Request(null, null)) waiting += request
            return
        }
        current = request
        // Said at once, so a screen opened right after this already sees the sync.
        _state.update { it.copy(running = true, current = null, done = 0, errors = emptyMap()) }
        scope.launch {
            var next: Request? = request
            try {
                while (next != null) {
                    run(next.system, next.source)
                    next = following()
                }
            } finally {
                if (next != null) stopped()
            }
        }
    }

    @Synchronized
    private fun following(): Request? {
        val next = waiting.firstOrNull()?.also { waiting.remove(it) }
        current = next
        return next
    }

    @Synchronized
    private fun stopped() {
        current = null
        waiting.clear()
    }

    private var lastOpenAt = 0L

    /**
     * Counts the app coming to the front and syncs at every third opening, unless automatic sync
     * is off. A library that was never synced is synced at once. Coming back from a file picker
     * or the camera within a few minutes is not a new opening.
     */
    fun startOnOpen(now: Long = System.currentTimeMillis()) {
        val prefs = settings.current.prefs
        if (prefs.autoSyncMinutes <= 0 || settings.current.enabledSources.isEmpty()) return
        if (now - lastOpenAt < ReopenGapMs) return
        lastOpenAt = now
        val opens = prefs.opensSinceSync + 1
        // After an update that reads more pictures from the sources, the next opening reads them.
        val due = opens >= OpensPerSync || prefs.lastSyncAt == 0L || prefs.artVersion < ArtVersion
        scope.launch {
            settings.updatePrefs { it.copy(opensSinceSync = if (due) 0 else opens, artVersion = ArtVersion) }
            if (!due) return@launch
            // Wi-Fi often needs a moment after the device wakes up; asked too early, every server fails.
            awaitNetwork()
            start()
            val failed = state.first { !it.running && it.finishedAt >= now }.errors.keys
            if (failed.isEmpty()) return@launch
            delay(RetryAfterMs)
            awaitNetwork()
            AppLog.info("Sync", "Trying ${failed.size} source(s) again that could not be read when the app opened")
            // Anything the user started meanwhile has read them already.
            if (!state.value.running && state.value.errors.keys.any { it in failed }) start()
        }
    }

    /** Waits, for a while at most, until the device has a network, when a source needs one. */
    private suspend fun awaitNetwork() {
        if (settings.current.enabledSources.none { it.type.isRemote }) return
        val networks = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return
        repeat(30) {
            if (networks.activeNetwork != null) return
            delay(1_000)
        }
    }

    suspend fun run(onlySystem: String? = null, onlySource: String? = null) = lock.withLock {
        val sources = settings.current.enabledSources.filter { onlySource == null || it.id == onlySource }
        _state.value = SyncState(running = true, total = sources.size)
        val errors = mutableMapOf<String, String>()
        val startedAt = System.currentTimeMillis()
        AppLog.info(
            "Sync",
            "Sync started: ${sources.size} source(s)" + (onlySystem?.let { ", only system $it" } ?: "") + (if (onlySource != null) ", one source only" else ""),
        )
        try {
            // Rows of sources that were deleted or switched off have no owner any more.
            if (onlySystem == null && onlySource == null) {
                val existing = settings.current.sources.map { it.id }
                database.games().deleteSourcesExcept(existing)
                bios.retainSources(existing)
                shelves.retainMirrors(if (settings.current.prefs.rommCollections) existing else emptyList())
            }
            sources.forEachIndexed { index, source ->
                _state.update { it.copy(current = source.name, done = index) }
                try {
                    if (source.type == SourceType.RomM) syncRomm(source, onlySystem) else syncFolders(source, onlySystem)
                    AppLog.info("Sync", "Source \"${source.name}\" (${source.type}) synced")
                } catch (e: CancellationException) {
                    AppLog.info("Sync", "Sync cancelled while reading \"${source.name}\" (${source.type})")
                    throw e
                } catch (e: Throwable) {
                    errors[source.id] = e.friendlyMessage(context)
                    AppLog.warn("Sync", "Source \"${source.name}\" (${source.type}) failed", e)
                }
            }
            if (onlySystem == null && onlySource == null) {
                alsoSync?.invoke()
                settings.updatePrefs { it.copy(lastSyncAt = System.currentTimeMillis()) }
            }
            installed.refreshNow()
        } finally {
            _state.value = SyncState(running = false, errors = errors, done = sources.size, total = sources.size, finishedAt = System.currentTimeMillis())
            AppLog.info("Sync", "Sync ended after ${System.currentTimeMillis() - startedAt} ms: ${sources.size} source(s), ${errors.size} failed")
        }
    }

    private suspend fun syncRomm(source: Source, onlySystem: String?) {
        val api = gateway.rommApi()
        val config = gateway.rommConfig(source)
        val platforms = api.platforms(config)
        val bySystem = platforms.groupBy { systemOf(it) }
        rememberFolders(bySystem.mapValues { it.value.first().fsSlug.ifBlank { it.value.first().slug } })
        val firmware = bySystem.filterKeys { onlySystem == null || it == onlySystem }.flatMap { (system, group) ->
            group.flatMap { it.firmware }.filterNot { it.missingFromFs }.map { it.toBiosFile(source.id, system) }
        }
        bios.replace(source.id, firmware, onlySystem)
        val keyByRom = HashMap<String, String>()
        for ((system, group) in bySystem) {
            if (onlySystem != null && system != onlySystem) continue
            val name = SystemCatalog.get(system)?.name ?: group.first().displayName
            _state.update { it.copy(current = "${source.name} · $name") }
            val games = group.flatMap { platform -> api.romsForPlatform(config, platform.id) }
                .map { it.toEntity(source.id, system, name) }
                .distinctBy { it.gameKey }
            games.forEach { keyByRom[it.remoteKey] = it.gameKey }
            database.games().replaceSystem(source.id, system, games)
        }
        if (onlySystem == null) {
            database.games().deleteSystemsExcept(source.id, bySystem.keys.toList())
            if (settings.current.prefs.rommCollections) syncCollections(source, api, config, keyByRom)
        }
    }

    /**
     * Turns the server's collections into shelves of the same name. Trouble here (a server too
     * old to have collections, a token without the right to read them) never fails the sync.
     */
    private suspend fun syncCollections(source: Source, api: RommApi, config: ServerConfig, keyByRom: Map<String, String>) {
        try {
            val made = api.collections(config).map { "c${it.id}" to it }
            val smart = try {
                api.collections(config, smart = true).map { "s${it.id}" to it }
            } catch (e: RommException) {
                emptyList()
            }
            val mirrored = (made + smart).mapNotNull { (id, collection) ->
                val keys = collection.romIds.mapNotNull { keyByRom[it.toString()] }.distinct()
                if (keys.isEmpty() || collection.name.isBlank()) null else id to (collection.name to keys)
            }.toMap()
            shelves.mirrorCollections(source.id, mirrored)
            AppLog.info("Sync", "Collections of \"${source.name}\": ${mirrored.size} shown as shelves")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.warn("Sync", "Collections of \"${source.name}\" could not be read", e)
        }
    }

    private suspend fun syncFolders(source: Source, onlySystem: String?) = withContext(Dispatchers.IO) {
        val current = settings.current
        gateway.openFiles(source).use { files ->
            // On the ROM folder itself, folders the user renamed still belong to their system.
            val known = if (source.type == SourceType.Local) {
                current.prefs.suggestedFolders + current.prefs.systems.mapNotNull { (k, v) -> v.folder?.let { k to it } }
            } else emptyMap()
            val layout = gateway.layout(source, files)
            val mappings = gateway.mappings(source, files, known, layout)
            if (source.type != SourceType.Local) rememberFolders(mappings.mapValues { it.value.substringAfterLast('/') })
            for ((system, path) in mappings) {
                if (onlySystem != null && system != onlySystem) continue
                if (source.type == SourceType.Local && RomStorage.ownDir(current, system) != null) continue
                val name = SystemCatalog.get(system)?.name ?: path.substringAfterLast('/')
                _state.update { it.copy(current = "${source.name} · $name") }
                val games = FolderScanner.scan(files, path, system)
                    .map { it.toEntity(source.id, system, name) }
                    .distinctBy { it.gameKey }
                database.games().replaceSystem(source.id, system, games)
            }
            // Consoles whose games the user keeps outside the ROM folder are read from there.
            val elsewhere = if (source.type == SourceType.Local) {
                current.prefs.systems.keys.mapNotNull { system -> RomStorage.ownDir(current, system)?.takeIf { it.isDirectory }?.let { system to it } }.toMap()
            } else emptyMap()
            for ((system, dir) in elsewhere) {
                if (onlySystem != null && system != onlySystem) continue
                val name = SystemCatalog.get(system)?.name ?: dir.name
                LocalSource(dir).use { own ->
                    val games = FolderScanner.scan(own, "", system).map { it.toEntity(source.id, system, name) }.distinctBy { it.gameKey }
                    database.games().replaceSystem(source.id, system, games)
                }
            }
            if (onlySystem == null) database.games().deleteSystemsExcept(source.id, (mappings.keys + elsewhere.keys).toList())
            syncBios(source, files, layout, mappings, onlySystem)
        }
    }

    /** Reads the source's BIOS folder. Trouble there is logged and never fails the games sync. */
    private suspend fun syncBios(source: Source, files: FileSource, layout: SourceLayout, mappings: Map<String, String>, onlySystem: String?) {
        try {
            val found = gateway.biosFolders(files, layout, mappings)
                .filterKeys { onlySystem == null || it == onlySystem }
                .flatMap { (system, path) -> BiosScanner.scan(files, path).map { it.toBiosFile(source.id, system) } }
            bios.replace(source.id, found, onlySystem)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            AppLog.warn("Sync", "BIOS files of \"${source.name}\" (${source.type}) could not be listed", e)
        }
    }

    /** Remembers what sources call each system's folder, for systems the user hasn't named. */
    private suspend fun rememberFolders(folders: Map<String, String>) {
        val current = settings.current
        val fresh = folders.filter { (system, folder) ->
            folder.isNotBlank() && system !in current.prefs.suggestedFolders &&
                // A folder already on the device under another common name keeps being used.
                !RomStorage.systemDir(current, system).isDirectory
        }.mapValues { (system, folder) -> existingFolder(system) ?: folder }
        if (fresh.isNotEmpty()) settings.updatePrefs { it.copy(suggestedFolders = fresh + it.suggestedFolders) }
    }

    private fun existingFolder(system: String): String? =
        settings.current.romRoot.listFiles()?.firstOrNull { it.isDirectory && SystemCatalog.find(it.name)?.slug == system }?.name

    companion object {
        /** Coming back to the app sooner than this after a sync does not sync again. */
        const val ReopenGapMs = 5 * 60_000L
        const val OpensPerSync = 3
        private const val ArtVersion = 1
        private const val RetryAfterMs = 30_000L

        fun systemOf(platform: Platform): String =
            SystemCatalog.find(platform.slug, platform.fsSlug)?.slug ?: platform.slug.lowercase().ifBlank { platform.fsSlug.lowercase() }

        fun Rom.toEntity(sourceId: String, system: String, systemName: String): GameEntity {
            val meta = metadatum
            val detail = GameDetail(
                summary = summary?.takeIf { it.isNotBlank() },
                genres = meta?.genres.orEmpty(),
                ageRatings = meta?.ageRatings.orEmpty(),
                players = meta?.playerCount?.takeIf { it.isNotBlank() },
                rating = meta?.averageRating,
                developer = developer,
                publisher = publisher,
                franchises = meta?.franchises.orEmpty(),
                gameModes = meta?.gameModes.orEmpty(),
                revision = revision?.takeIf { it.isNotBlank() },
                screenshots = screenshots,
                raId = raId?.takeIf { it > 0 },
                art = art(),
            )
            return GameEntity(
                sourceId = sourceId,
                remoteKey = id.toString(),
                system = system,
                systemName = systemName,
                fileName = fsName,
                title = title,
                gameKey = GameEntity.keyOf(system, fsName),
                sizeBytes = sizeBytes,
                isFolder = isServedAsZip,
                cover = pathCoverLarge?.takeIf { it.isNotBlank() } ?: pathCoverSmall?.takeIf { it.isNotBlank() }
                    ?: urlCover?.takeIf { it.isNotBlank() } ?: screenshots.firstOrNull()?.let { LibraryRepository.Stopgap + it },
                regions = regions.joinToString(","),
                languages = languages.joinToString(","),
                releaseDate = meta?.firstReleaseDate,
                detailJson = LibraryRepository.encodeDetail(detail),
            )
        }

        /** The pictures of a game besides its cover: what the server keeps itself comes first. */
        private fun Rom.art(): Map<ArtKind, List<String>> {
            fun kept(path: String?) = listOfNotNull(path?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("/") || "://" in it) it else "$RommResources/$it" })
            fun box(vararg types: String) = launchBox?.images.orEmpty().filter { it.type in types && it.url.isNotBlank() }.sortedBy { types.indexOf(it.type) }.map { it.url }
            return mapOf(
                ArtKind.Logo to kept(screenScraper?.logo) + box("Clear Logo"),
                ArtKind.Background to kept(screenScraper?.fanart) + box("Fanart - Background"),
                ArtKind.Cover to kept(screenScraper?.box),
                ArtKind.Screenshot to kept(screenScraper?.titleScreen),
                ArtKind.Cartridge to kept(screenScraper?.physical) + box("Cart - Front", "Disc"),
                ArtKind.Case to kept(screenScraper?.case) + box("Box - 3D"),
            ).mapValues { (_, urls) -> urls.distinct().take(MaxArt) }.filterValues { it.isNotEmpty() }
        }

        /** Where a RomM server serves the pictures it keeps. */
        private const val RommResources = "/assets/romm/resources"
        private const val MaxArt = 8

        fun Firmware.toBiosFile(sourceId: String, system: String): BiosFile =
            BiosFile(sourceId, system, fileName, remoteKey = id.toString(), sizeBytes = sizeBytes, md5 = md5?.takeIf { it.isNotBlank() })

        /** For an entry found by [BiosScanner], whose name is its path inside the console's BIOS folder. */
        fun RemoteEntry.toBiosFile(sourceId: String, system: String): BiosFile =
            BiosFile(sourceId, system, fileName = name, remoteKey = path, sizeBytes = size)

        fun RemoteEntry.toEntity(sourceId: String, system: String, systemName: String): GameEntity {
            val tags = FileNameTags.parse(name)
            return GameEntity(
                sourceId = sourceId,
                remoteKey = path,
                system = system,
                systemName = systemName,
                fileName = name,
                title = tags.title,
                gameKey = GameEntity.keyOf(system, name),
                sizeBytes = size,
                isFolder = isDirectory,
                cover = null,
                regions = tags.regions.joinToString(","),
                languages = tags.languages.joinToString(","),
                releaseDate = null,
                detailJson = if (tags.other.isEmpty()) null else LibraryRepository.encodeDetail(GameDetail(tags = tags.other)),
            )
        }
    }
}
