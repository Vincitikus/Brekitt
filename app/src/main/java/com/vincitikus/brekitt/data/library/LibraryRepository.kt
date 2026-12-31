package com.vincitikus.brekitt.data.library

import com.vincitikus.brekitt.data.db.AppDatabase
import com.vincitikus.brekitt.data.db.FavoriteEntity
import com.vincitikus.brekitt.data.db.GameDetail
import com.vincitikus.brekitt.data.db.GameEntity
import com.vincitikus.brekitt.data.db.GameRow
import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SourceType
import com.vincitikus.brekitt.data.settings.AppSettings
import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.source.EndpointSelector
import com.vincitikus.brekitt.data.systems.FileNameTags
import com.vincitikus.brekitt.data.systems.GameName
import com.vincitikus.brekitt.data.systems.SystemCatalog
import com.vincitikus.brekitt.data.systems.SystemInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import java.io.File

/** One game as the library shows it: every source that has it, merged into one entry. */
data class LibraryGame(
    val key: String,
    val system: String,
    val systemName: String,
    val title: String,
    /** Lower-case, accent-free title for sorting and searching. */
    val sortKey: String,
    val fileName: String,
    val coverUrl: String?,
    val sizeBytes: Long,
    val regions: List<String>,
    val languages: List<String>,
    val releaseDate: Long?,
    val isFolder: Boolean,
    /** Ids of the sources that have it, best first. */
    val sourceIds: List<String>,
    /** False when it only exists on this device, so there is nothing to download. */
    val downloadable: Boolean,
    /** Where it is on this device when a source of the kind "Folder on this device" has it. */
    val localPath: String? = null,
    /** The file names of the console's other games with this title or ID, such as other regions and versions. */
    val siblings: List<String> = emptyList(),
    /** False when no source of the game has its cover: [coverUrl] is then a guess, or a screenshot. */
    val coverKnown: Boolean = true,
) {
    /** The game's file or folder on this device, if it is there. */
    fun fileHere(settings: AppSettings): File? =
        RomStorage.findInstalled(settings, system, fileName, siblings) ?: localPath?.let(::File)?.takeIf { it.exists() }
}

data class LibrarySystem(val slug: String, val name: String, val count: Int, val info: SystemInfo?)

class Library(val games: List<LibraryGame>, val systems: List<LibrarySystem>) {
    /** The same library with [covers] in place of the games' own, by game key. */
    fun withCovers(covers: Map<String, String>): Library =
        if (covers.isEmpty()) this else Library(games.map { game -> covers[game.key]?.let { game.copy(coverUrl = it) } ?: game }, systems)

    /** Fills in covers that were [found] elsewhere for the games whose sources have none. */
    fun withFound(found: Map<String, String>): Library =
        if (found.isEmpty()) this else Library(games.map { game -> if (game.coverKnown) game else found[game.key]?.let { game.copy(coverUrl = it) } ?: game }, systems)

    val byKey: Map<String, LibraryGame> by lazy { games.associateBy { it.key } }

    companion object {
        val Empty = Library(emptyList(), emptyList())
    }
}

/**
 * Reads the offline library cache. Everything the screens show comes from here, so browsing
 * works without a connection; [LibrarySync] is what fills the cache.
 */
class LibraryRepository(
    private val database: AppDatabase,
    private val settings: SettingsRepository,
    private val endpoints: EndpointSelector,
    scope: CoroutineScope,
    /** Games that come from an account instead of a source, already in the library's form. */
    accountGames: Flow<List<LibraryGame>> = kotlinx.coroutines.flow.flowOf(emptyList()),
    /** The covers the user chose, by game key. */
    ownCovers: Flow<Map<String, String>> = kotlinx.coroutines.flow.flowOf(emptyMap()),
    /** Covers from an art site for games whose sources have none, by game key. */
    foundCovers: Flow<Map<String, String>> = kotlinx.coroutines.flow.flowOf(emptyMap()),
) {
    /** Null until the first read of the cache finishes. */
    val library: StateFlow<Library?> = combine(
        database.games().observeRows(),
        settings.settings.map { it.sources to it.prefs.duplicateWinners }.distinctUntilChanged(),
        accountGames,
    ) { rows, (sources, winners), others -> merge(rows, sources, winners, others) }
        .combine(foundCovers.distinctUntilChanged()) { library, covers -> library.withFound(covers) }
        .combine(ownCovers.distinctUntilChanged()) { library, covers -> library.withCovers(covers) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, null)

    val favorites: StateFlow<Set<String>> = database.favorites().observeKeys()
        .map { it.toSet() }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    suspend fun toggleFavorite(gameKey: String) {
        val dao = database.favorites()
        if (dao.has(gameKey) > 0) dao.remove(gameKey) else dao.add(FavoriteEntity(gameKey))
    }

    /** Every source's copy of one game, best source first, with its metadata decoded. */
    fun observeCopies(gameKey: String): Flow<List<GameCopy>> =
        combine(database.games().observeByKey(gameKey), settings.settings) { rows, current ->
            rows.mapNotNull { row -> current.source(row.sourceId)?.takeIf { it.enabled }?.let { GameCopy(row, it, decodeDetail(row.detailJson)) } }
                .sortedWith(copyOrder(current.prefs.duplicateWinners))
        }

    suspend fun copies(gameKey: String): List<GameCopy> {
        val current = settings.current
        return database.games().byKey(gameKey)
            .mapNotNull { row -> current.source(row.sourceId)?.takeIf { it.enabled }?.let { GameCopy(row, it, decodeDetail(row.detailJson)) } }
            .sortedWith(copyOrder(current.prefs.duplicateWinners))
    }

    private fun copyOrder(winners: Map<String, String>) = compareBy<GameCopy>(
        { if (winners[duplicateId(it.row.system, it.row.fileName)] == it.source.id) 0 else 1 }, { it.source.priority },
    )

    /**
     * The games that more than one enabled source has, also under file names that differ only
     * in capitals, spacing, punctuation or ending. Sorted by console and title.
     */
    suspend fun duplicates(): List<DuplicateGroup> = withContext(Dispatchers.Default) {
        val current = settings.current
        val byId = current.enabledSources.associateBy { it.id }
        database.games().rows().filter { it.sourceId in byId }
            .groupBy { duplicateId(it.system, it.fileName) }
            .mapNotNull { (id, rows) ->
                val sources = rows.map { it.sourceId }.distinct().map(byId::getValue).sortedBy { it.priority }
                if (sources.size < 2) return@mapNotNull null
                val first = rows.minBy { byId.getValue(it.sourceId).priority }
                DuplicateGroup(id, first.title, first.systemName, rows.map { it.fileName }.distinct(), sources, current.prefs.duplicateWinners[id]?.takeIf { it in byId })
            }
            .sortedWith(compareBy({ it.systemName }, { it.title.lowercase() }))
    }

    /** Makes [sourceId] win the group [duplicateId]; null goes back to the order of the sources. */
    suspend fun setDuplicateWinner(duplicateId: String, sourceId: String?) = settings.updatePrefs {
        it.copy(duplicateWinners = if (sourceId == null) it.duplicateWinners - duplicateId else it.duplicateWinners + (duplicateId to sourceId))
    }

    /** Turns a stored cover or screenshot reference into a URL that can be loaded now. */
    fun resolveUrl(source: Source?, reference: String?): String? {
        if (reference.isNullOrBlank()) return null
        if (reference.startsWith("http://") || reference.startsWith("https://")) return reference
        if (reference.startsWith(Stopgap)) return resolveUrl(source, reference.removePrefix(Stopgap))
        val base = source?.let(endpoints::last)?.trimEnd('/') ?: return null
        return base + "/" + reference.trimStart('/')
    }

    private fun merge(rows: List<GameRow>, sources: List<Source>, winners: Map<String, String>, others: List<LibraryGame> = emptyList()): Library {
        val byId = sources.filter { it.enabled }.associateBy { it.id }
        val order = compareBy<GameRow>(
            { if (winners.isNotEmpty() && winners[duplicateId(it.system, it.fileName)] == it.sourceId) 0 else 1 },
            { byId.getValue(it.sourceId).priority },
        )
        val games = withoutLosers(rows.filter { it.sourceId in byId }, winners).asSequence()
            .groupBy { it.gameKey }
            .map { (key, copies) ->
                val sorted = copies.sortedWith(order)
                val best = sorted.first()
                val withCover = sorted.firstOrNull { it.cover != null && !it.cover.startsWith(Stopgap) } ?: sorted.firstOrNull { it.cover != null }
                LibraryGame(
                    key = key,
                    system = best.system,
                    systemName = best.systemName,
                    title = best.title,
                    sortKey = FileNameTags.searchKey(best.title),
                    fileName = best.fileName,
                    coverUrl = withCover?.let { resolveUrl(byId[it.sourceId], it.cover) } ?: thumbnailUrl(best.system, best.fileName),
                    sizeBytes = sorted.maxOf { it.sizeBytes },
                    regions = split(sorted.firstOrNull { it.regions.isNotEmpty() }?.regions),
                    languages = split(sorted.firstOrNull { it.languages.isNotEmpty() }?.languages),
                    releaseDate = sorted.firstNotNullOfOrNull { it.releaseDate },
                    isFolder = best.isFolder,
                    sourceIds = sorted.map { it.sourceId },
                    downloadable = sorted.any { byId.getValue(it.sourceId).type.isRemote },
                    localPath = sorted.firstOrNull { byId.getValue(it.sourceId).type == SourceType.Local }
                        ?.let { File(byId.getValue(it.sourceId).path, it.remoteKey).path },
                    coverKnown = withCover != null && !withCover.cover!!.startsWith(Stopgap),
                )
            }
            .withSiblings()
            .plus(others)
            .sortedBy { it.sortKey }
        val systems = games.groupBy { it.system }.map { (slug, list) ->
            val info = SystemCatalog.get(slug)
            LibrarySystem(slug, info?.name ?: list.first().systemName, list.size, info)
        }.sortedWith(compareBy({ it.info?.maker ?: "\uFFFF" }, { it.info?.year ?: 0 }, { it.name }))
        return Library(games, systems)
    }

    companion object {
        private val Codec = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /** Before a cover that is only a screenshot, because the server has nothing better. */
        const val Stopgap = "screenshot:"

        fun encodeDetail(detail: GameDetail): String = Codec.encodeToString(GameDetail.serializer(), detail)

        fun decodeDetail(json: String?): GameDetail =
            json?.let { runCatching { Codec.decodeFromString(GameDetail.serializer(), it) }.getOrNull() } ?: GameDetail()

        /**
         * What copies of one game on several sources have in common: the console and the file
         * name without its ending, capitals, spaces and punctuation.
         */
        fun duplicateId(system: String, fileName: String): String =
            system + "|" + FileNameTags.stripExtension(fileName).lowercase().filter { it.isLetterOrDigit() }

        /**
         * Where the user picked a winner, the same game under another file name on the other
         * sources is left out, so it shows once. Copies under the winner's own file name stay
         * and are merged behind it as usual.
         */
        private fun withoutLosers(rows: List<GameRow>, winners: Map<String, String>): List<GameRow> {
            if (winners.isEmpty()) return rows
            val winning = HashMap<String, MutableSet<String>>()
            for (row in rows) {
                val id = duplicateId(row.system, row.fileName)
                if (winners[id] == row.sourceId) winning.getOrPut(id) { HashSet() } += row.gameKey
            }
            if (winning.isEmpty()) return rows
            return rows.filter { row -> winning[duplicateId(row.system, row.fileName)]?.contains(row.gameKey) != false }
        }

        /** Tells each game which others a file here could be meant for as well. */
        private fun List<LibraryGame>.withSiblings(): List<LibraryGame> {
            val names = map { GameName.of(it.fileName) }
            val byTitle = indices.groupBy { this[it].system to names[it].title }
            val byId = indices.filter { names[it].id != null }.groupBy { this[it].system to names[it].id }
            return mapIndexed { i, game ->
                val like = byTitle.getValue(game.system to names[i].title) + names[i].id?.let { byId[game.system to it] }.orEmpty()
                if (like.all { it == i }) game else game.copy(siblings = like.distinct().filter { it != i }.map { this[it].fileName })
            }
        }

        private fun split(text: String?): List<String> = text?.split(',')?.filter { it.isNotBlank() } ?: emptyList()

        /**
         * Box art from the libretro thumbnail library for games whose source has no art, or another
         * [kind] of its pictures: "Named_Logos" or "Named_Snaps".
         * Files there are named after the game's file name, with a few characters replaced.
         */
        fun thumbnailUrl(system: String, fileName: String, kind: String = "Named_Boxarts"): String? {
            val folder = SystemCatalog.get(system)?.libretro ?: return null
            val name = FileNameTags.stripExtension(fileName).replace(Regex("""[&*/:`<>?\\|"]"""), "_")
            return HttpUrl.Builder().scheme("https").host("thumbnails.libretro.com")
                .addPathSegment(folder).addPathSegment(kind).addPathSegment("$name.png")
                .build().toString()
        }
    }
}

/** One game that several sources have, for the user to pick whose copy is used. */
data class DuplicateGroup(
    val id: String,
    val title: String,
    val systemName: String,
    val fileNames: List<String>,
    /** The sources that have it, in their order. */
    val sources: List<Source>,
    /** The picked source's id, or null while the order decides. */
    val winner: String?,
)

/** One source's copy of a game. */
data class GameCopy(val row: GameEntity, val source: Source, val detail: GameDetail)

fun AppSettings.sourceName(id: String): String = source(id)?.name ?: id
