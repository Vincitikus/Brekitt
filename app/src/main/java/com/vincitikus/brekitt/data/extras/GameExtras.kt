package com.vincitikus.brekitt.data.extras

import android.util.JsonReader
import android.util.JsonToken
import com.vincitikus.brekitt.data.util.AppLog
import com.vincitikus.brekitt.data.db.DownloadEntity
import com.vincitikus.brekitt.data.db.DownloadStatus
import com.vincitikus.brekitt.data.download.DownloadRepository
import com.vincitikus.brekitt.data.download.RomStorage
import com.vincitikus.brekitt.data.download.SwitchGames
import com.vincitikus.brekitt.data.library.FolderScanner
import com.vincitikus.brekitt.data.library.LibraryGame
import com.vincitikus.brekitt.data.library.LibraryRepository
import com.vincitikus.brekitt.data.model.SourceType
import com.vincitikus.brekitt.data.romm.RommApi.Companion.api
import com.vincitikus.brekitt.data.romm.RommException
import com.vincitikus.brekitt.data.romm.ServerConfig
import com.vincitikus.brekitt.data.settings.AppSettings
import com.vincitikus.brekitt.data.settings.SettingsRepository
import com.vincitikus.brekitt.data.systems.FileNameTags
import com.vincitikus.brekitt.data.systems.GameName
import com.vincitikus.brekitt.data.source.SourceGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.Reader

/** What a game's extra file is. [folder] is where it is kept inside the game's folder, called what RomM calls it. */
enum class ExtraKind(val folder: String) {
    Update("update"), Dlc("dlc");

    companion object {
        /**
         * The kind of a file of a game: what the server calls it, else what its folder inside the
         * game says, by the rule RomM itself uses (the first folder is "update", "updates",
         * "dlc" or "dlcs", also with more behind it, such as "Update 1.1"). A Switch file lying
         * among the game's own is told by the ID in its [name]. Null for the game's own files
         * and everything else.
         */
        fun of(category: String?, folders: List<String>, name: String = ""): ExtraKind? = when (category?.lowercase()) {
            "update" -> Update
            "dlc" -> Dlc
            null, "", "game" -> folders.firstOrNull()?.lowercase().orEmpty().let { first ->
                when {
                    // One folder for both, "updates and dlc": the file itself or the next folder has to tell.
                    "update" in first && "dlc" in first ->
                        byId(name) ?: folders.getOrNull(1)?.let(ExtraFolders::kindOf) ?: if (DlcWord.containsMatchIn(name)) Dlc else Update
                    UpdateFolder.containsMatchIn(first) -> Update
                    DlcFolder.containsMatchIn(first) -> Dlc
                    else -> byId(name)
                }
            }
            else -> null
        }

        private val UpdateFolder = Regex("^updates?\\b")
        private val DlcFolder = Regex("^dlcs?\\b")
        private val DlcWord = Regex("\\bdlc\\b", RegexOption.IGNORE_CASE)
        private val SwitchFiles = setOf("nsp", "nsz", "nup")

        /** Switch IDs end in 000 for a game, in 800 for its update and in anything else for DLC. */
        private fun byId(name: String): ExtraKind? {
            if (FileNameTags.extension(name) !in SwitchFiles) return null
            val id = GameName.of(name).id?.takeIf { it.length == 16 && (it.startsWith("01") || it.startsWith("04")) } ?: return null
            return if (id.endsWith("000")) null else if (id.endsWith("800")) Update else Dlc
        }

        /** Whether a file in [folders] is a piece of unpacked software, which works only as it lies in the game's folder. */
        fun isUnpacked(folders: List<String>): Boolean = folders.any { it.lowercase() in Pieces }

        private val Pieces = setOf("exefs", "romfs", "code", "content", "meta", "usrdir", "sce_sys")

        /** The folder that an unpacked update or DLC is as a whole: [folders] up to its first piece. */
        fun wholeOf(folders: List<String>): List<String> = folders.takeWhile { it.lowercase() !in Pieces }
    }
}

/** One update or DLC file of a game, on the source that has it. */
data class ExtraFile(
    val kind: ExtraKind,
    val sourceId: String,
    /** The server's id of the file. */
    val fileId: Long,
    val name: String,
    val sizeBytes: Long,
    val system: String,
    /** The game's folder name, which names its folder of extras too. */
    val game: String,
    val title: String,
    val cover: String?,
    /** What it is called here: its [name], or with a number when another file of the game has the same one. */
    val savedAs: String? = null,
    /** Where it lies inside the game's folder, for a piece of unpacked software. Everything else lies straight in the folder of its [kind]. */
    val inside: String? = null,
    /** The pieces of an unpacked update or DLC, which is listed and fetched as one. */
    val pieces: List<ExtraFile> = emptyList(),
) {
    /** Its key in the download queue, where games are keyed by their game key. */
    val downloadKey: String get() = if (pieces.isEmpty()) "$KeyPrefix$sourceId:$fileId" else "$KeyPrefix$sourceId:all:$fileId"

    companion object {
        const val KeyPrefix = "extra:"
    }
}

enum class ExtraState { Installed, Downloading, Missing }

data class ExtraStatus(val file: ExtraFile, val state: ExtraState, val download: DownloadEntity? = null, val here: File? = null,
    /** A later update of the same game that is on this device, when [file] itself is not. */
    val newer: File? = null)

/**
 * Where updates and DLC are kept: in the game's own folder, the way RomM keeps them (see
 * [ExtraFolders]), so that a library looks the same on the server and on the device.
 *
 *     <root>/roms/<console>/<Game>/update/<file>
 *     <root>/roms/<console>/<Game>/dlc/<file>
 *
 * The user can pick another folder per console, which then holds one folder for each game.
 * Until 0.5.2 the app kept them in "updates and dlc" beside the games: what is there still counts.
 */
object ExtraStorage {
    private const val OldFolder = "updates and dlc"

    /** Files of one kind that share a name, from different folders on the server, get a number so that each has its place. */
    fun withOwnNames(files: List<ExtraFile>): List<ExtraFile> {
        val taken = HashSet<String>()
        val names = files.sortedBy { it.fileId }.associate { file ->
            val base = FileNameTags.stripExtension(file.name)
            val name = generateSequence(1) { it + 1 }.map { if (it == 1) file.name else "$base ($it)" + file.name.removePrefix(base) }
                .first { taken.add(file.kind.folder + "/" + RomStorage.matchName(it)) }
            file.fileId to name
        }
        return files.map { it.copy(savedAs = names.getValue(it.fileId)) }
    }

    /** The folder with the folders of [system]'s games in which updates and DLC are kept: the user's pick, else that of the games. */
    fun systemDir(settings: AppSettings, system: String): File =
        settings.options(system).extrasFolder?.takeIf { it.isNotBlank() }?.let(::File) ?: RomStorage.systemDir(settings, system)

    /** Where the app kept [system]'s updates and DLC until 0.5.2, with one folder for each game. */
    private fun oldDir(settings: AppSettings, system: String): File {
        val games = RomStorage.ownDir(settings, system) ?: File(settings.romRoot.path)
        return File(File(settings.besideOf(games), OldFolder), RomStorage.safeName(RomStorage.folderName(settings, system)))
    }

    /** The folder that holds the update and DLC folders of [game], a folder name on the server. */
    private fun home(settings: AppSettings, system: String, game: String): File {
        val picked = settings.options(system).extrasFolder?.takeIf { it.isNotBlank() }
        val own = File(systemDir(settings, system), RomStorage.safeName(game))
        if (picked != null) return own
        return RomStorage.findInstalled(settings, system, game)?.let(ExtraFolders::home) ?: own
    }

    /** Where [file] ends up. The file sits three folders below [systemDir] at most, which is as deep as Eden looks. */
    fun target(settings: AppSettings, file: ExtraFile): File =
        if (file.inside != null) inGame(gameFolder(settings, file) ?: RomStorage.target(settings, file.system, file.game), file.inside)
        else inGame(home(settings, file.system, file.game), file.kind.folder + "/" + RomStorage.safeName(file.savedAs ?: file.name))

    /**
     * The place of [inside] in the game's folder [game]. What the server keeps in "update" can
     * lie in "updates" here, and the other way around: then the folder that is here is used.
     */
    fun inGame(game: File, inside: String): File {
        val top = inside.substringBefore('/')
        val kind = ExtraFolders.kindOf(top)
        if (kind == null || File(game, top).isDirectory) return File(game, inside)
        val here = ExtraFolders.of(game).firstOrNull { ExtraFolders.kindOf(it.name) == kind } ?: return File(game, inside)
        return File(here, inside.substringAfter('/'))
    }

    /** The folder of [file]'s game on this device. */
    fun gameFolder(settings: AppSettings, file: ExtraFile): File? =
        RomStorage.findInstalled(settings, file.system, file.game)?.takeIf { it.isDirectory }

    fun isInstalled(settings: AppSettings, file: ExtraFile): Boolean = inPlace(settings, file) != null

    /** [file] in its own place: whole, or converted from a compressed Switch file, which happens only once it was whole. */
    private fun inPlace(settings: AppSettings, file: ExtraFile): File? {
        val target = target(settings, file)
        if (target.isFile && (file.sizeBytes <= 0 || target.length() == file.sizeBytes)) return target
        return SwitchGames.convertedName(target.name)?.let { File(target.parentFile, it) }?.takeIf { it.isFile }
    }

    /**
     * The files in which an update or DLC of [system] can be: the update and DLC folders of
     * [game], the console's games folder itself, the folder the user picked, the one the app used
     * until 0.5.2, and folders called "updates" and "dlc" beside the games with one folder for
     * each console.
     */
    fun candidates(settings: AppSettings, system: String, game: String): List<File> {
        val games = RomStorage.systemDir(settings, system)
        val beside = settings.besideOf(RomStorage.ownDir(settings, system) ?: File(settings.romRoot.path))
        val console = games.name
        val shared = beside.listFiles()?.filter { it.isDirectory && it.name.lowercase() in SharedFolders }.orEmpty()
        val own = shared.flatMap { it.listFiles()?.filter { one -> one.isDirectory && one.name.equals(console, ignoreCase = true) }.orEmpty() }
        val homes = listOfNotNull(RomStorage.findInstalled(settings, system, game)?.let(ExtraFolders::home), RomStorage.target(settings, system, game)).distinct()
        val inGame = homes.flatMap { it.listFiles()?.toList().orEmpty() }
            .filter { it.isDirectory && ExtraKind.of(null, listOf(it.name)) != null }
        val picked = systemDir(settings, system).takeIf { it != games }
        val deep = (own + inGame + listOfNotNull(picked, oldDir(settings, system))).distinctBy { it.path }.flatMap { root ->
            root.walkTopDown().maxDepth(4).onEnter { !ExtraKind.isUnpacked(listOf(it.name)) }.filter { it.isFile }.toList()
        }
        return (deep + (shared + games).flatMap { it.listFiles()?.filter(File::isFile).orEmpty() })
            .filter { !RomStorage.isPartial(it.name) && it.length() > 0 }.distinctBy { it.path }
    }

    /** The latest of [candidates] that is a newer version of the update [file], told by its ID. */
    fun newer(file: ExtraFile, candidates: List<File>): File? {
        if (file.kind != ExtraKind.Update) return null
        val wanted = GameName.of(file.name)
        if (wanted.id == null) return null
        return candidates.filter { GameName.of(it.name).run { id == wanted.id && newerThan(wanted) } }
            .reduceOrNull { best, one -> if (GameName.of(one.name).newerThan(GameName.of(best.name))) one else best }
    }

    private val SharedFolders = setOf("update", "updates", "dlc", "dlcs")

    /**
     * Where [file] is on this device: in its place, else among [candidates] under the same ID
     * and version or the same name, whatever its ending. A name like "update.nsp" says nothing
     * by itself, so it counts only in a folder of the game's name.
     */
    fun find(settings: AppSettings, file: ExtraFile, candidates: List<File>): File? {
        inPlace(settings, file)?.let { return it }
        if (file.inside != null) return null
        val wanted = GameName.of(file.name)
        val place = target(settings, file).path
        val title = GameName.of(file.game).title
        return candidates.firstOrNull { one ->
            // In its own place only the whole file counts, and [isInstalled] has looked at that.
            if (one.path == place) return@firstOrNull false
            val name = GameName.of(one.name)
            when {
                wanted.id != null && name.id != null -> wanted.id == name.id && wanted.sameVersion(name)
                !wanted.sameAs(name) -> false
                else -> title.isNotEmpty() && (title in name.title || generateSequence(one.parentFile) { it.parentFile }.take(3).any { GameName.of(it.name).title == title })
            }
        }
    }
}

/** Reads which update and DLC files a RomM game has. */
object RommExtras {
    class Listed(val kind: ExtraKind, val id: Long, val name: String, val size: Long, val folders: List<String> = emptyList())

    private class Raw(val id: Long, val size: Long, val name: String, val folder: String, val category: String?)

    /** A note somebody wrote about the game on the server. */
    class Note(val title: String, val author: String, val text: String)

    /** What the server says about one game beyond the library list. */
    class Details(val extras: List<Listed>, val manualPath: String?, val manualFile: Listed?, val notes: List<Note>)

    fun fetch(client: OkHttpClient, config: ServerConfig, romId: String): Details {
        val request = Request.Builder().url(config.baseUrl.api("roms", romId).build()).build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw RommException("HTTP ${response.code}", response.code)
            details(response.body.charStream())
        }
    }

    fun parse(answer: Reader): List<Listed> = details(answer).extras

    /** A game can have a great many files, so the answer is read as it arrives and only the extras are kept. */
    fun details(answer: Reader): Details {
        var manualPath: String? = null
        val notes = ArrayList<Note>()
        var base: String? = null
        var folder: String? = null
        var name: String? = null
        val raw = ArrayList<Raw>()
        JsonReader(answer).use { json ->
            json.beginObject()
            while (json.hasNext()) {
                when (json.nextName()) {
                    "full_path" -> base = json.textOrNull()
                    "fs_path" -> folder = json.textOrNull()
                    "fs_name" -> name = json.textOrNull()
                    "path_manual" -> manualPath = json.textOrNull()?.takeIf { it.isNotBlank() }
                    "all_user_notes" -> {
                        if (json.peek() != JsonToken.BEGIN_ARRAY) { json.skipValue(); continue }
                        json.beginArray()
                        while (json.hasNext()) readNote(json)?.let(notes::add)
                        json.endArray()
                    }
                    "files" -> {
                        if (json.peek() != JsonToken.BEGIN_ARRAY) { json.skipValue(); continue }
                        json.beginArray()
                        while (json.hasNext()) readFile(json)?.let(raw::add)
                        json.endArray()
                    }
                    else -> json.skipValue()
                }
            }
        }
        val root = (base ?: listOfNotNull(folder, name).joinToString("/")).trim('/')
        val manuals = raw.filter { it.category?.lowercase() == Manual }
        val extras = (raw - manuals.toSet()).mapNotNull { file ->
            val folders = below(root, file.folder)
            val kind = ExtraKind.of(file.category, folders, file.name) ?: return@mapNotNull null
            Listed(kind, file.id, file.name, file.size, folders)
        }.sortedWith(compareBy({ it.kind }, { it.name.lowercase() }))
        return Details(extras, manualPath, manuals.minByOrNull { it.name.lowercase() }?.let { Listed(ExtraKind.Update, it.id, it.name, it.size) }, notes)
    }

    private fun readNote(json: JsonReader): Note? {
        var title = ""
        var author = ""
        var text = ""
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "title" -> title = json.textOrNull().orEmpty()
                "username" -> author = json.textOrNull().orEmpty()
                "content" -> text = json.textOrNull().orEmpty()
                else -> json.skipValue()
            }
        }
        json.endObject()
        return if (text.isBlank() && title.isBlank()) null else Note(title.trim(), author.trim(), text.trim())
    }

    /** The folders of [path] inside the game's folder [root]. */
    fun below(root: String, path: String): List<String> {
        val trimmed = path.trim('/')
        val inside = when {
            trimmed == root -> ""
            trimmed.startsWith("$root/") -> trimmed.removePrefix("$root/")
            else -> ""
        }
        return inside.split('/').filter { it.isNotBlank() }
    }

    private fun readFile(json: JsonReader): Raw? {
        var id = 0L
        var size = 0L
        var name: String? = null
        var folder: String? = null
        var category: String? = null
        var missing = false
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "id" -> id = json.nextLong()
                "file_size_bytes" -> size = json.nextLong()
                "file_name" -> name = json.textOrNull()
                "file_path" -> folder = json.textOrNull()
                "category" -> category = json.textOrNull()
                "missing_from_fs" -> if (json.peek() == JsonToken.BOOLEAN) missing = json.nextBoolean() else json.skipValue()
                else -> json.skipValue()
            }
        }
        json.endObject()
        val file = name?.takeIf { it.isNotBlank() } ?: return null
        // No update or DLC is a hidden file, and one missing among its pieces does not make it incomplete.
        if (missing || id <= 0 || FolderScanner.isJunk(file) || file.startsWith(".")) return null
        // Kept only when it can still turn out to be an extra: the rest of a large game is dropped here.
        val named = folder.orEmpty().lowercase().split('/').any { ExtraKind.of(null, listOf(it)) != null } || ExtraKind.of(null, emptyList(), file) != null
        val manual = category?.lowercase() == Manual && file.endsWith(".pdf", ignoreCase = true)
        if (category?.lowercase() !in Categories && !named && !manual) return null
        return Raw(id, size, file, folder.orEmpty(), category)
    }

    private fun JsonReader.textOrNull(): String? =
        if (peek() == JsonToken.NULL) { nextNull(); null } else if (peek() == JsonToken.STRING) nextString() else { skipValue(); null }

    private val Categories = setOf("update", "dlc")
    private const val Manual = "manual"
}

/** A note about a game, written by somebody on the server. */
data class GameNote(val title: String, val author: String, val text: String)

data class GamePage(val extras: List<ExtraFile> = emptyList(), val manualUrl: String? = null, val notes: List<GameNote> = emptyList())

/** Lists a game's updates and DLC, knows which are on this device, and queues the others. */
class GameExtras(
    private val settings: SettingsRepository,
    private val library: LibraryRepository,
    private val gateway: SourceGateway,
    private val client: OkHttpClient,
    private val downloads: DownloadRepository,
) {
    private val fetchingManual = Mutex()

    /** The update and DLC files of [game]. Only RomM knows them, and only for a game kept as a folder. */
    suspend fun list(game: LibraryGame): List<ExtraFile> = page(game).extras

    /** What a RomM server adds to [game]'s page: updates and DLC, a manual, and notes written on the server. */
    suspend fun page(game: LibraryGame): GamePage = withContext(Dispatchers.IO) {
        // The server reads every file of the game to answer, so one answer serves a while.
        known[game.key]?.takeIf { System.currentTimeMillis() - it.first < KeepMs }?.let { return@withContext it.second }
        fetch(game).also { known[game.key] = System.currentTimeMillis() to it }
    }

    private suspend fun fetch(game: LibraryGame): GamePage {
        val copy = library.copies(game.key).firstOrNull { it.source.type == SourceType.RomM } ?: return GamePage()
        val config = gateway.rommConfig(copy.source)
        val details = RommExtras.fetch(client, config, copy.row.remoteKey)
        val extras = if (!copy.row.isFolder) emptyList() else listed(details.extras, game, copy.source.id, copy.row.fileName)
        val manual = details.manualPath?.let { config.resolve("/assets/romm/resources/" + it.trimStart('/')) }
            ?: details.manualFile?.let { config.baseUrl.api("roms", it.id.toString(), "files", "content", it.name).build().toString() }
        return GamePage(extras, manual, details.notes.map { GameNote(it.title, it.author, it.text) })
    }

    /** [extras] as the page lists them: packed files one by one, and the pieces of each unpacked update or DLC as one. */
    internal fun listed(extras: List<RommExtras.Listed>, game: LibraryGame, sourceId: String, folder: String): List<ExtraFile> {
        fun file(one: RommExtras.Listed) = ExtraFile(one.kind, sourceId, one.id, one.name, one.size, game.system, folder, game.title, game.coverUrl)
        val (pieces, packed) = extras.partition { ExtraKind.isUnpacked(it.folders) }
        val whole = pieces.groupBy { it.kind to ExtraKind.wholeOf(it.folders) }.map { (of, parts) ->
            val name = of.second.lastOrNull().orEmpty()
            file(parts.minBy { it.id }).copy(
                name = if (name.isNotEmpty() && name.all(Char::isDigit)) "v$name" else if (of.second.size > 1) name else folder,
                sizeBytes = parts.sumOf { it.size },
                pieces = parts.map { file(it).copy(inside = (it.folders + it.name).joinToString("/") { part -> RomStorage.safeName(part) }) },
            )
        }
        return (ExtraStorage.withOwnNames(packed.map(::file)) + whole).sortedWith(compareBy({ it.kind }, { it.name.lowercase() }))
    }

    /** Opens the manual at [url], which is fetched into [folder] once. */
    suspend fun manual(game: LibraryGame, url: String, folder: File): ManualPages = withContext(Dispatchers.IO) {
        fetchingManual.withLock {
            val target = File(folder, RomStorage.safeName(game.system + " " + game.title).take(80) + ".pdf")
            if (!target.isFile || target.length() == 0L) {
                folder.mkdirs()
                val part = File(target.path + ".part")
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) throw RommException("HTTP ${response.code}", response.code)
                    part.outputStream().use { out -> response.body.byteStream().copyTo(out) }
                }
                if (!part.renameTo(target)) throw java.io.IOException("The manual could not be saved")
            }
            // What cannot be read is fetched again the next time.
            runCatching { PdfManual(target) }.onFailure { target.delete() }.getOrThrow()
        }
    }

    /** [files] with their state, kept current while downloads run. */
    fun observe(files: List<ExtraFile>): Flow<List<ExtraStatus>> {
        var looked: Pair<Triple<AppSettings, Int, Int>, Map<Pair<String, String>, Pair<File?, List<File>>>>? = null
        return combine(downloads.all, settings.settings, deleted) { queue, current, gone ->
            val queued = queue.associateBy { it.gameKey }
            // The folders are looked through again only when something arrived or was deleted, not at every step of a download.
            val now = Triple(current, queue.count { it.status == DownloadStatus.Completed }, gone)
            if (looked?.first != now) looked = now to files.distinctBy { it.system to it.game }.associate { (it.system to it.game) to (ExtraStorage.gameFolder(current, it) to ExtraStorage.candidates(current, it.system, it.game)) }
            fun status(file: ExtraFile): ExtraStatus {
                if (file.pieces.isNotEmpty()) return whole(file, file.pieces.map(::status))
                val download = queued[file.downloadKey]
                val (folder, candidates) = looked!!.second.getValue(file.system to file.game)
                val here = when {
                    download?.status?.isActive == true -> null
                    file.inside != null -> folder?.let { ExtraStorage.inGame(it, file.inside) }?.takeIf { it.isFile && it.length() == file.sizeBytes }
                    else -> ExtraStorage.find(current, file, candidates)
                }
                val state = if (download?.status?.isActive == true) ExtraState.Downloading else if (here != null) ExtraState.Installed else ExtraState.Missing
                return ExtraStatus(file, state, download, here, if (state == ExtraState.Missing) ExtraStorage.newer(file, candidates) else null)
            }
            files.map(::status)
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    /** Says that a game was deleted, whose updates and DLC may have gone with it. */
    fun gameDeleted() = deleted.update { it + 1 }

    private val deleted = MutableStateFlow(0)

    /** The state of an unpacked update or DLC, from those of its pieces. */
    private fun whole(file: ExtraFile, pieces: List<ExtraStatus>): ExtraStatus {
        val active = pieces.mapNotNull { it.download?.takeIf { _ -> it.state == ExtraState.Downloading } }
        return when {
            active.isNotEmpty() -> {
                val done = pieces.sumOf { if (it.state == ExtraState.Installed) it.file.sizeBytes else it.download?.bytesDone ?: 0 }
                val shown = active.firstOrNull { it.status == DownloadStatus.Downloading } ?: active.first()
                ExtraStatus(file, ExtraState.Downloading, shown.copy(bytesDone = done, bytesTotal = file.sizeBytes))
            }
            pieces.all { it.state == ExtraState.Installed } -> ExtraStatus(file, ExtraState.Installed)
            else -> ExtraStatus(file, ExtraState.Missing, pieces.also { all ->
                val absent = all.filter { it.state == ExtraState.Missing }
                AppLog.info(Tag, "${file.name}: ${absent.size} of ${all.size} pieces not here, such as ${absent.take(5).map { it.file.inside }}")
            }.firstNotNullOfOrNull { one -> one.download?.takeIf { it.status == DownloadStatus.Failed } })
        }
    }

    /** Queues [files] of [game]. The pieces of unpacked software go into the game's folder, so without that the game comes first, and brings them. */
    suspend fun download(files: List<ExtraFile>, game: LibraryGame? = null) = withContext(Dispatchers.IO) {
        val (whole, packed) = files.partition { it.pieces.isNotEmpty() }
        packed.forEach { downloads.enqueueExtra(it) }
        if (whole.isEmpty()) return@withContext
        val folder = ExtraStorage.gameFolder(settings.current, whole.first())
        if (folder == null) { game?.let { downloads.enqueue(it) }; return@withContext }
        whole.flatMap { it.pieces }.filterNot { ExtraStorage.inGame(folder, it.inside!!).run { isFile && length() == it.sizeBytes } }.forEach { downloads.enqueueExtra(it) }
    }

    private val known = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, GamePage>>()

    private companion object {
        const val Tag = "Extras"
        const val KeepMs = 10 * 60 * 1000L
    }
}
